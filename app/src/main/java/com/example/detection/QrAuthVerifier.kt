package com.example.detection

import com.example.network.HttpFetchConfig
import com.example.network.SsrfSafeHttpClient
import com.google.crypto.tink.subtle.Ed25519Sign
import com.google.crypto.tink.subtle.Ed25519Verify
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class QrShieldJwk(
    val kty: String = "OKP",
    val crv: String = "Ed25519",
    val kid: String,
    val x: String, // Base64url 32-byte Ed25519 public key
    @SerialName("not_before") val notBefore: Long = 0L,
    @SerialName("not_after") val notAfter: Long = Long.MAX_VALUE,
    val status: String = "active", // "active" | "revoked"
)

@Serializable
data class QrShieldJwkSet(
    val issuer: String = "",
    val keys: List<QrShieldJwk> = emptyList(),
)

data class CachedKeySet(
    val keySet: QrShieldJwkSet,
    val fetchedAtMillis: Long,
    val sourceHost: String,
)

/**
 * N12: Issuer-Verified QR ("QR-Auth") using RFC 8032 Ed25519 (Tink), RFC 7517 JWK,
 * and RFC 8615 `/.well-known/qrshield-keys.json` discovery through SsrfSafeHttpClient.
 */
object QrAuthVerifier {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val keyCache = ConcurrentHashMap<String, CachedKeySet>()
    private const val CACHE_TTL_MS = 15 * 60 * 1000L

    fun canonicalSigningInput(
        canonicalUrlWithoutFragment: String,
        kid: String,
        iat: Long,
        exp: Long,
    ): ByteArray {
        val text = "QRS1\n$canonicalUrlWithoutFragment\n$kid\n$iat\n$exp"
        return text.toByteArray(StandardCharsets.UTF_8)
    }

    fun generateIssuerKeyPair(kid: String, validDays: Long = 365L): Pair<ByteArray, QrShieldJwk> {
        val kp = Ed25519Sign.KeyPair.newKeyPair()
        val nowSec = System.currentTimeMillis() / 1000L
        val jwk = QrShieldJwk(
            kid = kid,
            x = base64UrlEncode(kp.publicKey),
            notBefore = nowSec - 60L,
            notAfter = nowSec + validDays * 86400L,
            status = "active",
        )
        return kp.privateKey to jwk
    }

    fun signUrl(
        rawUrl: String,
        kid: String,
        privateKey32: ByteArray,
        iatSec: Long = System.currentTimeMillis() / 1000L,
        expSec: Long = iatSec + 365L * 86400L,
    ): String {
        val parsed = PayloadParser.parse(rawUrl)
        val canonical = parsed.canonicalUrlWithoutFragment
        val msg = canonicalSigningInput(canonical, kid, iatSec, expSec)
        val signer = Ed25519Sign(privateKey32)
        val sig = signer.sign(msg)
        val token = "qrs=v1.$kid.$iatSec.$expSec.${base64UrlEncode(sig)}"
        val existingFrag = rawUrl.substringAfter('#', "")
        val base = rawUrl.substringBefore('#')
        return if (existingFrag.isNotBlank() && !existingFrag.startsWith("qrs=")) {
            "$base#$existingFrag&$token"
        } else {
            "$base#$token"
        }
    }

    fun cacheIssuerKeys(host: String, keySet: QrShieldJwkSet) {
        val normHost = host.lowercase(Locale.ROOT)
        keyCache[normHost] = CachedKeySet(
            keySet = keySet,
            fetchedAtMillis = System.currentTimeMillis(),
            sourceHost = normHost,
        )
    }

    fun clearCache() {
        keyCache.clear()
    }

    fun verify(
        parsed: ParsedPayload,
        offlineOnly: Boolean,
        nowEpochSec: Long = System.currentTimeMillis() / 1000L,
        fetchConfig: HttpFetchConfig = HttpFetchConfig(httpsOnly = true, timeoutMs = 2500),
    ): AuthenticityResult {
        val startNs = System.nanoTime()

        if (parsed.qrAuthMalformedReason != null) {
            return AuthenticityResult(
                status = AuthenticityStatus.AX_INVALID.name,
                signingDomain = parsed.host,
                reason = parsed.qrAuthMalformedReason,
                verificationLatencyMs = elapsedMs(startNs),
            )
        }

        val frag = parsed.qrAuthFragment
            ?: return AuthenticityResult(
                status = AuthenticityStatus.A0_UNSIGNED.name,
                reason = "No signature. This is normal; we checked it with our standard tests.",
                verificationLatencyMs = elapsedMs(startNs),
            )

        if (parsed.scheme != "https" && parsed.scheme != "http") {
            return AuthenticityResult(
                status = AuthenticityStatus.AX_INVALID.name,
                kid = frag.kid,
                reason = "QR-Auth signatures are only supported for HTTP/HTTPS URLs.",
                verificationLatencyMs = elapsedMs(startNs),
            )
        }

        val host = parsed.punycodeHost.ifEmpty { parsed.host }.lowercase(Locale.ROOT)
        if (host.isEmpty()) {
            return AuthenticityResult(
                status = AuthenticityStatus.AX_INVALID.name,
                kid = frag.kid,
                reason = "Missing destination host for domain-bound verification.",
                verificationLatencyMs = elapsedMs(startNs),
            )
        }

        // Lifetime / clock checks
        if (frag.exp < frag.iat) {
            return AuthenticityResult(
                status = AuthenticityStatus.AX_INVALID.name,
                signingDomain = host,
                kid = frag.kid,
                reason = "Invalid signature window (exp precedes iat).",
                verificationLatencyMs = elapsedMs(startNs),
            )
        }
        if (nowEpochSec > frag.exp + 60L) {
            return AuthenticityResult(
                status = AuthenticityStatus.AX_INVALID.name,
                signingDomain = host,
                kid = frag.kid,
                reason = "QR-Auth signature expired at ${formatIso(frag.exp)}.",
                verificationLatencyMs = elapsedMs(startNs),
            )
        }
        if (nowEpochSec + 300L < frag.iat) {
            return AuthenticityResult(
                status = AuthenticityStatus.AX_INVALID.name,
                signingDomain = host,
                kid = frag.kid,
                reason = "QR-Auth signature is not yet valid (iat in future).",
                verificationLatencyMs = elapsedMs(startNs),
            )
        }

        // Key lookup: cache first, then HTTPS /.well-known/qrshield-keys.json on SAME host or registrable domain
        val (keySet, cacheHit, fetchErr) = resolveKeysForHost(host, parsed.registrableDomain, offlineOnly, fetchConfig)
        if (keySet == null) {
            return AuthenticityResult(
                status = AuthenticityStatus.AX_INVALID.name,
                signingDomain = host,
                kid = frag.kid,
                reason = fetchErr ?: "Signature present, cannot verify offline (no cached issuer key).",
                verificationLatencyMs = elapsedMs(startNs),
                keyCacheHit = false,
            )
        }

        // Domain binding check: issuer key set must belong to exact host or registrable parent domain
        val boundDomain = keySet.issuer.ifEmpty { host }.lowercase(Locale.ROOT)
        val domainBound = host == boundDomain || host.endsWith(".$boundDomain")
        if (!domainBound) {
            return AuthenticityResult(
                status = AuthenticityStatus.AX_INVALID.name,
                signingDomain = host,
                kid = frag.kid,
                reason = "Domain binding rejected: key issuer '$boundDomain' does not own '$host'.",
                verificationLatencyMs = elapsedMs(startNs),
                keyCacheHit = cacheHit,
            )
        }

        val matchingKey = keySet.keys.firstOrNull { it.kid == frag.kid }
            ?: return AuthenticityResult(
                status = AuthenticityStatus.AX_INVALID.name,
                signingDomain = boundDomain,
                kid = frag.kid,
                reason = "Unknown key ID '${frag.kid}' in issuer key set.",
                verificationLatencyMs = elapsedMs(startNs),
                keyCacheHit = cacheHit,
            )

        if (!matchingKey.status.equals("active", ignoreCase = true)) {
            return AuthenticityResult(
                status = AuthenticityStatus.AX_INVALID.name,
                signingDomain = boundDomain,
                kid = frag.kid,
                reason = "Issuer key '${frag.kid}' is ${matchingKey.status}.",
                verificationLatencyMs = elapsedMs(startNs),
                keyCacheHit = cacheHit,
            )
        }
        if (nowEpochSec < matchingKey.notBefore || nowEpochSec > matchingKey.notAfter) {
            return AuthenticityResult(
                status = AuthenticityStatus.AX_INVALID.name,
                signingDomain = boundDomain,
                kid = frag.kid,
                reason = "Issuer key '${frag.kid}' outside validity window.",
                verificationLatencyMs = elapsedMs(startNs),
                keyCacheHit = cacheHit,
            )
        }
        if (!matchingKey.kty.equals("OKP", true) || !matchingKey.crv.equals("Ed25519", true)) {
            return AuthenticityResult(
                status = AuthenticityStatus.AX_INVALID.name,
                signingDomain = boundDomain,
                kid = frag.kid,
                reason = "Unsupported key curve '${matchingKey.crv}' (requires Ed25519).",
                verificationLatencyMs = elapsedMs(startNs),
                keyCacheHit = cacheHit,
            )
        }

        val pubBytes = runCatching { base64UrlDecode(matchingKey.x) }.getOrNull()
        val sigBytes = runCatching { base64UrlDecode(frag.sigB64Url) }.getOrNull()
        if (pubBytes == null || pubBytes.size != 32 || sigBytes == null || sigBytes.size != 64) {
            return AuthenticityResult(
                status = AuthenticityStatus.AX_INVALID.name,
                signingDomain = boundDomain,
                kid = frag.kid,
                reason = "Malformed Ed25519 public key or signature bytes.",
                verificationLatencyMs = elapsedMs(startNs),
                keyCacheHit = cacheHit,
            )
        }

        val canonicalMsg = canonicalSigningInput(
            canonicalUrlWithoutFragment = parsed.canonicalUrlWithoutFragment,
            kid = frag.kid,
            iat = frag.iat,
            exp = frag.exp,
        )
        val sigValid = runCatching {
            Ed25519Verify(pubBytes).verify(sigBytes, canonicalMsg)
            true
        }.getOrDefault(false)

        if (!sigValid) {
            return AuthenticityResult(
                status = AuthenticityStatus.AX_INVALID.name,
                signingDomain = boundDomain,
                kid = frag.kid,
                reason = "Signature invalid. This QR payload may have been altered.",
                verificationLatencyMs = elapsedMs(startNs),
                keyCacheHit = cacheHit,
            )
        }

        val validUntil = formatIso(minOf(frag.exp, matchingKey.notAfter))
        return AuthenticityResult(
            status = AuthenticityStatus.A1_VERIFIED.name,
            signingDomain = boundDomain,
            kid = frag.kid,
            validUntilIso = validUntil,
            reason = "Signed by $boundDomain (valid until $validUntil). Verify this matches who you expected.",
            verificationLatencyMs = elapsedMs(startNs),
            keyCacheHit = cacheHit,
        )
    }

    private fun resolveKeysForHost(
        host: String,
        registrableDomain: String,
        offlineOnly: Boolean,
        fetchConfig: HttpFetchConfig,
    ): Triple<QrShieldJwkSet?, Boolean, String?> {
        val now = System.currentTimeMillis()
        val cached = keyCache[host] ?: keyCache[registrableDomain]
        if (cached != null && (now - cached.fetchedAtMillis) < CACHE_TTL_MS) {
            return Triple(cached.keySet, true, null)
        }

        if (offlineOnly) {
            return Triple(null, false, "Signature present, cannot verify offline (local-only mode enabled).")
        }

        val candidates = listOf(host, registrableDomain).filter { it.isNotEmpty() }.distinct()
        var lastError: String? = null
        for (targetHost in candidates) {
            val wellKnownUrl = "https://$targetHost/.well-known/qrshield-keys.json"
            val result = runCatching {
                val resp = SsrfSafeHttpClient.fetch(wellKnownUrl, fetchConfig.copy(httpsOnly = true))
                if (resp.statusCode !in 200..299) {
                    error("HTTP ${resp.statusCode} fetching /.well-known/qrshield-keys.json")
                }
                val parsedSet = json.decodeFromString(QrShieldJwkSet.serializer(), resp.bodyText)
                val normalized = parsedSet.copy(issuer = parsedSet.issuer.ifEmpty { targetHost })
                cacheIssuerKeys(targetHost, normalized)
                normalized
            }
            if (result.isSuccess) {
                return Triple(result.getOrThrow(), false, null)
            } else {
                lastError = result.exceptionOrNull()?.message
            }
        }
        return Triple(null, false, "Signature present, cannot verify issuer key: ${lastError ?: "network unavailable"}")
    }

    private fun elapsedMs(startNs: Long): Long = maxOf(1L, (System.nanoTime() - startNs) / 1_000_000L)

    private fun formatIso(epochSec: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return fmt.format(Date(epochSec * 1000L))
    }

    fun base64UrlEncode(bytes: ByteArray): String {
        return com.google.crypto.tink.subtle.Base64.urlSafeEncode(bytes)
    }

    fun base64UrlDecode(text: String): ByteArray {
        return com.google.crypto.tink.subtle.Base64.urlSafeDecode(text)
    }
}
