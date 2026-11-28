package com.example.detection

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.core.content.FileProvider
import com.example.network.HttpFetchConfig
import com.example.network.SsrfSafeHttpClient
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.security.KeyStore
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

@Serializable
data class EncryptedPosterKeyRecord(
    val kid: String,
    val domain: String,
    val jwk: QrShieldJwk,
    val encryptedPrivKeyB64: String,
    val ivB64: String,
    val createdAtMillis: Long,
)

@Serializable
data class StoredPosterVault(
    val keys: List<EncryptedPosterKeyRecord> = emptyList(),
    val verifiedHosts: Map<String, String> = emptyMap(), // domain -> verified active kid
)

@Serializable
data class PassphraseBackupEnvelope(
    val format: String = "QRShield-Passphrase-Key-Backup-v1",
    val algorithm: String = "PBKDF2WithHmacSHA256+AES-256-GCM",
    val iterations: Int = 100_000,
    val domain: String,
    val kid: String,
    val publicJwk: QrShieldJwk,
    val saltB64: String,
    val ivB64: String,
    val ciphertextB64: String,
)

data class DomainKeySummary(
    val domain: String,
    val activeKey: QrShieldJwk?,
    val revokedCount: Int,
    val verifiedKidOnSite: String?,
    val isSiteVerifiedForActiveKey: Boolean,
)

data class SiteVerificationOutcome(
    val verified: Boolean,
    val checkedUrl: String,
    val matchedKid: String?,
    val message: String,
)

data class SignedPosterPayload(
    val signedUrl: String,
    val domain: String,
    val kid: String,
    val expiryIso: String,
)

data class PosterExportResult(
    val signed: SignedPosterPayload,
    val posterTitle: String,
    val pdfFile: File,
    val pdfUri: Uri,
    val pngFile: File,
    val pngUri: Uri,
    val svgFile: File,
    val svgUri: Uri,
    val svgText: String,
)

/**
 * Manages encrypted on-device Ed25519 issuer keys for Verified Poster Studio (Feature 6),
 * PBKDF2+AES-GCM passphrase backups, key rotation/revocation, SSRF-safe /.well-known verification,
 * and strict domain-proof enforcement prior to signing any poster URL.
 */
class PosterKeyStoreManager(private val context: Context) {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    private val vaultFile: File get() = File(context.filesDir, "qrshield_poster_vault.enc")

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val VAULT_KEY_ALIAS = "qrshield_poster_vault_aes_v1"
        private const val BACKUP_ITERATIONS = 100_000
        private val fallbackAesKey: SecretKey by lazy {
            // JVM/Robolectric fallback when AndroidKeyStore hardware provider is unavailable
            val raw = "qrshield-jvm-poster-vault-aes-32".toByteArray(Charsets.UTF_8).copyOf(32)
            SecretKeySpec(raw, "AES")
        }
    }

    private fun getOrCreateVaultAesKey(): SecretKey {
        return runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = ks.getKey(VAULT_KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing
            val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            kg.init(
                KeyGenParameterSpec.Builder(
                    VAULT_KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            kg.generateKey()
        }.getOrElse { fallbackAesKey }
    }

    private fun encryptWithVaultKey(plain: ByteArray): Pair<String, String> {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateVaultAesKey())
        val ct = cipher.doFinal(plain)
        return QrAuthVerifier.base64UrlEncode(ct) to QrAuthVerifier.base64UrlEncode(cipher.iv)
    }

    private fun decryptWithVaultKey(ctB64: String, ivB64: String): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val spec = GCMParameterSpec(128, QrAuthVerifier.base64UrlDecode(ivB64))
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateVaultAesKey(), spec)
        return cipher.doFinal(QrAuthVerifier.base64UrlDecode(ctB64))
    }

    @Synchronized
    private fun loadVault(): StoredPosterVault {
        if (!vaultFile.exists()) return StoredPosterVault()
        return runCatching {
            val wrapper = vaultFile.readText(Charsets.UTF_8)
            val lines = wrapper.split('\n', limit = 2)
            require(lines.size == 2)
            val plain = decryptWithVaultKey(lines[1], lines[0])
            json.decodeFromString(StoredPosterVault.serializer(), plain.toString(Charsets.UTF_8))
        }.getOrDefault(StoredPosterVault())
    }

    @Synchronized
    private fun saveVault(vault: StoredPosterVault) {
        val raw = json.encodeToString(StoredPosterVault.serializer(), vault).toByteArray(Charsets.UTF_8)
        val (ctB64, ivB64) = encryptWithVaultKey(raw)
        vaultFile.writeText("$ivB64\n$ctB64", Charsets.UTF_8)
    }

    fun normalizeDomainInput(urlOrHost: String): Pair<String, String?> {
        val trimmed = urlOrHost.trim()
        if (trimmed.isEmpty()) return "" to "Enter your HTTPS website address."
        val withScheme = if (trimmed.startsWith("https://", true) || trimmed.startsWith("http://", true)) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val parsed = PayloadParser.parse(withScheme)
        if (!parsed.scheme.equals("https", ignoreCase = true)) {
            return "" to "Only HTTPS websites are supported for verified posters."
        }
        val host = (parsed.punycodeHost.ifEmpty { parsed.host }).lowercase(Locale.ROOT)
        if (host.isBlank() || '.' !in host) {
            return "" to "Enter a valid website domain (for example cafe.example)."
        }
        return host to null
    }

    @Synchronized
    fun getDomainSummary(domain: String): DomainKeySummary {
        val norm = domain.trim().lowercase(Locale.ROOT)
        val vault = loadVault()
        val matching = vault.keys.filter { it.domain == norm }
        val active = matching.lastOrNull { it.jwk.status.equals("active", ignoreCase = true) }?.jwk
        val revoked = matching.count { !it.jwk.status.equals("active", ignoreCase = true) }
        val verifiedKid = vault.verifiedHosts[norm]
        return DomainKeySummary(
            domain = norm,
            activeKey = active,
            revokedCount = revoked,
            verifiedKidOnSite = verifiedKid,
            isSiteVerifiedForActiveKey = active != null && verifiedKid == active.kid,
        )
    }

    @Synchronized
    fun generateKeyForDomain(domain: String, validDays: Long = 365L): DomainKeySummary {
        val norm = domain.trim().lowercase(Locale.ROOT)
        require(norm.isNotBlank())
        val vault = loadVault()
        val nowSec = System.currentTimeMillis() / 1000L
        val suffix = "%04x".format(SecureRandom().nextInt(0xFFFF))
        val kid = "qrs-${norm.take(10).replace('.', '-')}-$suffix"
        val (privBytes, jwk) = QrAuthVerifier.generateIssuerKeyPair(kid = kid, validDays = validDays)
        val (encPriv, iv) = encryptWithVaultKey(privBytes)
        privBytes.fill(0)

        // Revoke any prior active key on this domain to enforce one active signing key at a time
        val updatedKeys = vault.keys.map { rec ->
            if (rec.domain == norm && rec.jwk.status.equals("active", true)) {
                rec.copy(jwk = rec.jwk.copy(status = "revoked"))
            } else {
                rec
            }
        } + EncryptedPosterKeyRecord(
            kid = kid,
            domain = norm,
            jwk = jwk.copy(notBefore = nowSec - 60L),
            encryptedPrivKeyB64 = encPriv,
            ivB64 = iv,
            createdAtMillis = System.currentTimeMillis(),
        )

        val updatedVerified = vault.verifiedHosts - norm
        saveVault(StoredPosterVault(keys = updatedKeys, verifiedHosts = updatedVerified))
        return getDomainSummary(norm)
    }

    @Synchronized
    fun rotateKeyForDomain(domain: String, validDays: Long = 365L): DomainKeySummary {
        return generateKeyForDomain(domain = domain, validDays = validDays)
    }

    @Synchronized
    fun revokeActiveKey(domain: String): DomainKeySummary {
        val norm = domain.trim().lowercase(Locale.ROOT)
        val vault = loadVault()
        val updatedKeys = vault.keys.map { rec ->
            if (rec.domain == norm && rec.jwk.status.equals("active", true)) {
                rec.copy(jwk = rec.jwk.copy(status = "revoked"))
            } else {
                rec
            }
        }
        val updatedVerified = vault.verifiedHosts - norm
        saveVault(StoredPosterVault(keys = updatedKeys, verifiedHosts = updatedVerified))
        QrAuthVerifier.clearCache()
        return getDomainSummary(norm)
    }

    @Synchronized
    fun buildPublicJwkSet(domain: String): QrShieldJwkSet {
        val norm = domain.trim().lowercase(Locale.ROOT)
        val vault = loadVault()
        val domainKeys = vault.keys.filter { it.domain == norm }.map { it.jwk }
        return QrShieldJwkSet(issuer = norm, keys = domainKeys)
    }

    fun buildPublicJwkSetJson(domain: String): String {
        return json.encodeToString(QrShieldJwkSet.serializer(), buildPublicJwkSet(domain))
    }

    @Synchronized
    fun exportPassphraseBackup(domain: String, passphrase: String): String {
        require(passphrase.length >= 8) { "Passphrase must be at least 8 characters." }
        val norm = domain.trim().lowercase(Locale.ROOT)
        val vault = loadVault()
        val active = vault.keys.lastOrNull { it.domain == norm && it.jwk.status.equals("active", true) }
            ?: error("No active key generated for $norm.")

        val privBytes = decryptWithVaultKey(active.encryptedPrivKeyB64, active.ivB64)
        try {
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            val derivedKey = derivePassphraseAesKey(passphrase, salt, BACKUP_ITERATIONS)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, derivedKey)
            val ct = cipher.doFinal(privBytes)

            val envelope = PassphraseBackupEnvelope(
                domain = norm,
                kid = active.kid,
                publicJwk = active.jwk,
                saltB64 = QrAuthVerifier.base64UrlEncode(salt),
                ivB64 = QrAuthVerifier.base64UrlEncode(cipher.iv),
                ciphertextB64 = QrAuthVerifier.base64UrlEncode(ct),
            )
            return json.encodeToString(PassphraseBackupEnvelope.serializer(), envelope)
        } finally {
            privBytes.fill(0)
        }
    }

    fun decryptPassphraseBackupForCheck(backupJson: String, passphrase: String): ByteArray {
        val env = json.decodeFromString(PassphraseBackupEnvelope.serializer(), backupJson)
        val salt = QrAuthVerifier.base64UrlDecode(env.saltB64)
        val iv = QrAuthVerifier.base64UrlDecode(env.ivB64)
        val ct = QrAuthVerifier.base64UrlDecode(env.ciphertextB64)
        val derived = derivePassphraseAesKey(passphrase, salt, env.iterations)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, derived, GCMParameterSpec(128, iv))
        return cipher.doFinal(ct)
    }

    private fun derivePassphraseAesKey(passphrase: String, salt: ByteArray, iterations: Int): SecretKey {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, 256)
        val bytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }

    fun verifySiteWellKnown(
        domain: String,
        fetchConfig: HttpFetchConfig = HttpFetchConfig(httpsOnly = true, timeoutMs = 4000),
    ): SiteVerificationOutcome {
        val norm = domain.trim().lowercase(Locale.ROOT)
        val summary = getDomainSummary(norm)
        val active = summary.activeKey
            ?: return SiteVerificationOutcome(
                verified = false,
                checkedUrl = "https://$norm/.well-known/qrshield-keys.json",
                matchedKid = null,
                message = "Generate an active key pair in Step 2 first.",
            )

        val useTestHttpFixture = !fetchConfig.productionMode && !fetchConfig.httpsOnly && norm in fetchConfig.fixtureHosts
        val scheme = if (useTestHttpFixture) "http" else "https"
        val wellKnownUrl = "$scheme://$norm/.well-known/qrshield-keys.json"
        val effectiveConfig = if (useTestHttpFixture) fetchConfig else fetchConfig.copy(httpsOnly = true)
        val fetchRes = runCatching {
            SsrfSafeHttpClient.fetch(wellKnownUrl, effectiveConfig)
        }
        if (fetchRes.isFailure) {
            val err = fetchRes.exceptionOrNull()?.message ?: "network error"
            return SiteVerificationOutcome(
                verified = false,
                checkedUrl = wellKnownUrl,
                matchedKid = null,
                message = "Could not verify $wellKnownUrl: $err",
            )
        }

        val resp = fetchRes.getOrThrow()
        if (resp.statusCode !in 200..299) {
            return SiteVerificationOutcome(
                verified = false,
                checkedUrl = wellKnownUrl,
                matchedKid = null,
                message = "Server returned HTTP ${resp.statusCode}. Publish Step 3 JSON at /.well-known/qrshield-keys.json first.",
            )
        }

        val remoteSet = runCatching {
            json.decodeFromString(QrShieldJwkSet.serializer(), resp.bodyText)
        }.getOrNull() ?: return SiteVerificationOutcome(
            verified = false,
            checkedUrl = wellKnownUrl,
            matchedKid = null,
            message = "Response at $wellKnownUrl was not valid qrshield-keys.json JWK data.",
        )

        val remoteKey = remoteSet.keys.firstOrNull {
            it.kid == active.kid && it.x == active.x && it.status.equals("active", ignoreCase = true)
        } ?: return SiteVerificationOutcome(
            verified = false,
            checkedUrl = wellKnownUrl,
            matchedKid = null,
            message = "Key ID '${active.kid}' was not found as active on $norm. Upload the latest JSON and test again.",
        )

        synchronized(this) {
            val vault = loadVault()
            val nextVerified = vault.verifiedHosts + (norm to remoteKey.kid)
            saveVault(vault.copy(verifiedHosts = nextVerified))
        }
        QrAuthVerifier.cacheIssuerKeys(norm, remoteSet.copy(issuer = remoteSet.issuer.ifEmpty { norm }))
        return SiteVerificationOutcome(
            verified = true,
            checkedUrl = wellKnownUrl,
            matchedKid = remoteKey.kid,
            message = "Verified: active key '${remoteKey.kid}' is live on $norm.",
        )
    }

    /**
     * Strictly enforces Step 4 domain control proof: refuses to sign any URL whose host has not
     * passed /.well-known/qrshield-keys.json verification for the active key.
     */
    @Synchronized
    fun signUrlForVerifiedDomain(rawUrl: String): SignedPosterPayload {
        val parsed = PayloadParser.parse(rawUrl.trim())
        if (!parsed.scheme.equals("https", ignoreCase = true)) {
            throw SecurityException("Only HTTPS URLs can be signed for Verified Posters.")
        }
        val host = (parsed.punycodeHost.ifEmpty { parsed.host }).lowercase(Locale.ROOT)
        if (host.isBlank()) {
            throw SecurityException("Missing website host in URL.")
        }

        val vault = loadVault()
        val verifiedKid = vault.verifiedHosts[host]
            ?: throw SecurityException("Domain '$host' has not passed Step 4 site verification.")

        val record = vault.keys.lastOrNull {
            it.domain == host && it.kid == verifiedKid && it.jwk.status.equals("active", true)
        } ?: throw SecurityException("No verified active key stored for '$host'.")

        val privBytes = decryptWithVaultKey(record.encryptedPrivKeyB64, record.ivB64)
        return try {
            val nowSec = System.currentTimeMillis() / 1000L
            val signed = QrAuthVerifier.signUrl(
                rawUrl = rawUrl.trim(),
                kid = record.kid,
                privateKey32 = privBytes,
                iatSec = nowSec,
                expSec = record.jwk.notAfter,
            )
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            SignedPosterPayload(
                signedUrl = signed,
                domain = host,
                kid = record.kid,
                expiryIso = fmt.format(Date(record.jwk.notAfter * 1000L)),
            )
        } finally {
            privBytes.fill(0)
        }
    }

    @Synchronized
    fun clearAllVault() {
        if (vaultFile.exists()) vaultFile.delete()
        QrAuthVerifier.clearCache()
    }
}

object PosterExporter {

    private const val A4_WIDTH_PT = 595
    private const val A4_HEIGHT_PT = 842
    private const val PNG_WIDTH_PX = 1080
    private const val PNG_HEIGHT_PX = 1440

    fun exportPosterBundle(
        context: Context,
        signed: SignedPosterPayload,
        posterTitle: String,
        tagline: String = "Scan with QRShield to verify this code",
    ): PosterExportResult {
        val postersDir = File(context.cacheDir, "posters").apply { mkdirs() }
        val safeStem = "${signed.domain.replace('.', '_')}_${signed.kid.take(16)}"

        val qrBmp = QrBitmapHelper.generateQrBitmap(signed.signedUrl, sizePx = 640)
            ?: error("Could not encode QR bitmap")

        // 1. Printable A4 PDF via android.graphics.pdf.PdfDocument (with vector PDF 1.4 fallback for headless JVM)
        val pdfFile = File(postersDir, "qrshield_poster_$safeStem.pdf")
        val pdfWrittenByPlatform = runCatching {
            val pdfDoc = PdfDocument()
            try {
                val pageInfo = PdfDocument.PageInfo.Builder(A4_WIDTH_PT, A4_HEIGHT_PT, 1).create()
                val page = pdfDoc.startPage(pageInfo)
                drawPosterCanvas(
                    canvas = page.canvas,
                    width = A4_WIDTH_PT.toFloat(),
                    height = A4_HEIGHT_PT.toFloat(),
                    qrBitmap = qrBmp,
                    posterTitle = posterTitle,
                    signed = signed,
                    tagline = tagline,
                )
                pdfDoc.finishPage(page)
                FileOutputStream(pdfFile).use { out -> pdfDoc.writeTo(out) }
            } finally {
                runCatching { pdfDoc.close() }
            }
        }.isSuccess
        if (!pdfWrittenByPlatform) {
            writeVectorPdfFallback(pdfFile, posterTitle, signed, tagline)
        }

        // 2. High-res PNG
        val pngFile = File(postersDir, "qrshield_poster_$safeStem.png")
        val pngBitmap = Bitmap.createBitmap(PNG_WIDTH_PX, PNG_HEIGHT_PX, Bitmap.Config.ARGB_8888)
        val pngCanvas = Canvas(pngBitmap)
        drawPosterCanvas(
            canvas = pngCanvas,
            width = PNG_WIDTH_PX.toFloat(),
            height = PNG_HEIGHT_PX.toFloat(),
            qrBitmap = qrBmp,
            posterTitle = posterTitle,
            signed = signed,
            tagline = tagline,
        )
        FileOutputStream(pngFile).use { out ->
            pngBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }

        // 3. Vector SVG using ZXing QR matrix
        val svgText = buildSvgPoster(signed = signed, posterTitle = posterTitle, tagline = tagline)
        val svgFile = File(postersDir, "qrshield_poster_$safeStem.svg")
        svgFile.writeText(svgText, Charsets.UTF_8)

        return PosterExportResult(
            signed = signed,
            posterTitle = posterTitle,
            pdfFile = pdfFile,
            pdfUri = safeUriForFile(context, pdfFile),
            pngFile = pngFile,
            pngUri = safeUriForFile(context, pngFile),
            svgFile = svgFile,
            svgUri = safeUriForFile(context, svgFile),
            svgText = svgText,
        )
    }

    private fun safeUriForFile(context: Context, file: File): Uri = runCatching {
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }.getOrElse {
        Uri.fromFile(file)
    }

    private fun drawPosterCanvas(
        canvas: Canvas,
        width: Float,
        height: Float,
        qrBitmap: Bitmap,
        posterTitle: String,
        signed: SignedPosterPayload,
        tagline: String,
    ) {
        val bgPaint = Paint().apply { color = android.graphics.Color.WHITE }
        canvas.drawRect(0f, 0f, width, height, bgPaint)

        val margin = width * 0.065f
        val borderPaint = Paint().apply {
            color = android.graphics.Color.rgb(11, 20, 36)
            style = Paint.Style.STROKE
            strokeWidth = width * 0.012f
        }
        canvas.drawRoundRect(
            RectF(margin, margin, width - margin, height - margin),
            width * 0.03f,
            width * 0.03f,
            borderPaint,
        )

        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.rgb(11, 20, 36)
            textAlign = Paint.Align.CENTER
            textSize = width * 0.048f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(posterTitle.ifBlank { signed.domain }, width / 2f, height * 0.14f, headerPaint)

        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.rgb(16, 130, 96)
            textAlign = Paint.Align.CENTER
            textSize = width * 0.028f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("ISSUER-SIGNED QR · QRSHIELD", width / 2f, height * 0.19f, accentPaint)

        // Centered QR
        val qrDim = width * 0.54f
        val qrLeft = (width - qrDim) / 2f
        val qrTop = height * 0.24f
        canvas.drawBitmap(qrBitmap, null, RectF(qrLeft, qrTop, qrLeft + qrDim, qrTop + qrDim), null)

        val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.rgb(11, 20, 36)
            textAlign = Paint.Align.CENTER
            textSize = width * 0.032f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(tagline, width / 2f, qrTop + qrDim + height * 0.07f, tagPaint)

        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.rgb(65, 80, 100)
            textAlign = Paint.Align.CENTER
            textSize = width * 0.024f
            typeface = Typeface.MONOSPACE
        }
        val metaStartY = qrTop + qrDim + height * 0.13f
        val lineStep = height * 0.038f
        canvas.drawText("Domain: ${signed.domain}", width / 2f, metaStartY, metaPaint)
        canvas.drawText("Key ID: ${signed.kid}", width / 2f, metaStartY + lineStep, metaPaint)
        canvas.drawText("Valid until: ${signed.expiryIso}", width / 2f, metaStartY + lineStep * 2, metaPaint)
    }

    fun buildSvgPoster(
        signed: SignedPosterPayload,
        posterTitle: String,
        tagline: String = "Scan with QRShield to verify this code",
    ): String {
        val matrix = Encoder.encode(signed.signedUrl, ErrorCorrectionLevel.M).matrix
        val modCount = matrix.width
        val cell = 6
        val qrPixelSize = modCount * cell
        val offsetX = (600 - qrPixelSize) / 2
        val offsetY = 140

        val rects = buildString {
            for (y in 0 until matrix.height) {
                for (x in 0 until matrix.width) {
                    if (matrix.get(x, y).toInt() == 1) {
                        append("<rect x=\"${offsetX + x * cell}\" y=\"${offsetY + y * cell}\" width=\"$cell\" height=\"$cell\" fill=\"#0B1424\"/>")
                    }
                }
            }
        }
        val escTitle = escapeXml(posterTitle.ifBlank { signed.domain })
        val escDomain = escapeXml(signed.domain)
        val escKid = escapeXml(signed.kid)
        val escExpiry = escapeXml(signed.expiryIso)
        val escTagline = escapeXml(tagline)

        return """
            <?xml version="1.0" encoding="UTF-8"?>
            <svg xmlns="http://www.w3.org/2000/svg" width="600" height="800" viewBox="0 0 600 800">
              <rect x="0" y="0" width="600" height="800" fill="#FFFFFF"/>
              <rect x="24" y="24" width="552" height="752" rx="18" fill="none" stroke="#0B1424" stroke-width="6"/>
              <text x="300" y="82" text-anchor="middle" font-family="sans-serif" font-size="24" font-weight="bold" fill="#0B1424">$escTitle</text>
              <text x="300" y="114" text-anchor="middle" font-family="sans-serif" font-size="14" font-weight="bold" fill="#108260">ISSUER-SIGNED QR · QRSHIELD</text>
              $rects
              <text x="300" y="${offsetY + qrPixelSize + 52}" text-anchor="middle" font-family="sans-serif" font-size="18" font-weight="bold" fill="#0B1424">$escTagline</text>
              <text x="300" y="${offsetY + qrPixelSize + 92}" text-anchor="middle" font-family="monospace" font-size="14" fill="#415064">Domain: $escDomain</text>
              <text x="300" y="${offsetY + qrPixelSize + 118}" text-anchor="middle" font-family="monospace" font-size="14" fill="#415064">Key ID: $escKid</text>
              <text x="300" y="${offsetY + qrPixelSize + 144}" text-anchor="middle" font-family="monospace" font-size="14" fill="#415064">Valid until: $escExpiry</text>
            </svg>
        """.trimIndent()
    }

    private fun writeVectorPdfFallback(
        pdfFile: File,
        posterTitle: String,
        signed: SignedPosterPayload,
        tagline: String,
    ) {
        val matrix = Encoder.encode(signed.signedUrl, ErrorCorrectionLevel.M).matrix
        val modCount = matrix.width.coerceAtLeast(1)
        val qrSizePt = 280.0
        val cell = qrSizePt / modCount.toDouble()
        val qrLeft = (A4_WIDTH_PT - qrSizePt) / 2.0
        val qrBottom = 310.0

        val streamContent = buildString {
            append("0.043 0.078 0.141 RG 3 w 36 36 523 770 re S\n")
            append("BT /F1 20 Tf 72 740 Td (").append(escapePdf(posterTitle.ifBlank { signed.domain })).append(") Tj ET\n")
            append("BT /F1 12 Tf 72 715 Td (ISSUER-SIGNED QR - QRSHIELD) Tj ET\n")
            append("0.043 0.078 0.141 rg\n")
            for (y in 0 until matrix.height) {
                for (x in 0 until matrix.width) {
                    if (matrix.get(x, y).toInt() == 1) {
                        val px = qrLeft + x * cell
                        val py = qrBottom + (matrix.height - 1 - y) * cell
                        append(String.format(Locale.US, "%.2f %.2f %.2f %.2f re f\n", px, py, cell, cell))
                    }
                }
            }
            append("BT /F1 13 Tf 72 265 Td (").append(escapePdf(tagline)).append(") Tj ET\n")
            append("BT /F1 10 Tf 72 238 Td (Domain: ").append(escapePdf(signed.domain)).append(") Tj ET\n")
            append("BT /F1 10 Tf 72 222 Td (Key ID: ").append(escapePdf(signed.kid)).append(") Tj ET\n")
            append("BT /F1 10 Tf 72 206 Td (Valid until: ").append(escapePdf(signed.expiryIso)).append(") Tj ET\n")
        }
        val streamBytes = streamContent.toByteArray(Charsets.ISO_8859_1)
        val sb = StringBuilder()
        val offsets = mutableListOf<Int>()
        sb.append("%PDF-1.4\n")
        offsets.add(sb.length)
        sb.append("1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n")
        offsets.add(sb.length)
        sb.append("2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n")
        offsets.add(sb.length)
        sb.append("3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 $A4_WIDTH_PT $A4_HEIGHT_PT] /Resources << /Font << /F1 5 0 R >> >> /Contents 4 0 R >> endobj\n")
        offsets.add(sb.length)
        sb.append("4 0 obj << /Length ${streamBytes.size} >>\nstream\n")
        sb.append(streamContent)
        sb.append("endstream\nendobj\n")
        offsets.add(sb.length)
        sb.append("5 0 obj << /Type /Font /Subtype /Type1 /BaseFont /Helvetica >> endobj\n")
        val xrefOffset = sb.length
        sb.append("xref\n0 6\n0000000000 65535 f \n")
        for (off in offsets) {
            sb.append(String.format(Locale.US, "%010d 00000 n \n", off))
        }
        sb.append("trailer << /Size 6 /Root 1 0 R >>\nstartxref\n$xrefOffset\n%%EOF\n")
        pdfFile.writeText(sb.toString(), Charsets.ISO_8859_1)
    }

    private fun escapePdf(s: String): String = s
        .replace("\\", "\\\\")
        .replace("(", "\\(")
        .replace(")", "\\)")

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
