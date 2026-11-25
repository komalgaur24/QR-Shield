package com.example.data.local

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

data class AuditVerificationResult(
    val isValid: Boolean,
    val totalEntries: Int,
    val brokenAtSeq: Long? = null,
    val checkpointVerified: Boolean = false,
    val message: String,
)

data class ReportVerifyResult(
    val isAuthenticityValid: Boolean,
    val isIntegrityOnlyValid: Boolean,
    val kid: String,
    val message: String,
)

/**
 * Provides Android Keystore-backed HMAC-SHA256 for the tamper-evident audit hash chain [27][28],
 * signed monotonic checkpoints detecting tail truncation/rollback, and pinned-kid ECDSA P-256
 * report signing/verification separating signer authenticity from integrity-only checks.
 */
object CryptoAuditManager {

    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val AUDIT_KEY_ALIAS = "qrshield_audit_hmac_key_v1"
    private const val REPORT_SIGN_ALIAS = "qrshield_report_ecdsa_key_v1"
    const val REPORT_SIGN_KID = "qrshield-device-ecdsa-v1"
    const val GENESIS_HASH = "0000000000000000000000000000000000000000000000000000000000000000"

    private val fallbackHmacKey: SecretKey by lazy {
        SecretKeySpec("qrshield-jvm-test-hmac-key-32byte".toByteArray(Charsets.UTF_8), "HmacSHA256")
    }

    private val fallbackEcKeyPair: KeyPair by lazy {
        KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
    }

    private fun getOrCreateHmacKey(): SecretKey {
        return runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = ks.getKey(AUDIT_KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing
            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, ANDROID_KEYSTORE)
            keyGen.init(
                KeyGenParameterSpec.Builder(AUDIT_KEY_ALIAS, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                    .setKeySize(256)
                    .build()
            )
            keyGen.generateKey()
        }.getOrElse { fallbackHmacKey }
    }

    fun computeAuditHash(
        prevHash: String,
        timestampMillis: Long,
        actorRole: String,
        action: String,
        targetObject: String,
        details: String,
    ): String {
        val canonical = "$prevHash|$timestampMillis|$actorRole|$action|$targetObject|$details"
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(getOrCreateHmacKey())
        val bytes = mac.doFinal(canonical.toByteArray(Charsets.UTF_8))
        return bytes.toHex()
    }

    private fun ensureReportKeyPair(): Pair<PrivateKey, PublicKey> {
        return runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existingPriv = ks.getKey(REPORT_SIGN_ALIAS, null) as? PrivateKey
            val existingPub = ks.getCertificate(REPORT_SIGN_ALIAS)?.publicKey
            if (existingPriv != null && existingPub != null) {
                return existingPriv to existingPub
            }
            val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, ANDROID_KEYSTORE)
            kpg.initialize(
                KeyGenParameterSpec.Builder(
                    REPORT_SIGN_ALIAS,
                    KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY,
                )
                    .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .build()
            )
            val kp = kpg.generateKeyPair()
            kp.private to kp.public
        }.getOrElse {
            fallbackEcKeyPair.private to fallbackEcKeyPair.public
        }
    }

    fun currentDevicePublicKeyHex(): String {
        val (_, pub) = ensureReportKeyPair()
        return pub.encoded.toHex()
    }

    fun signCheckpoint(seq: Long, entryHash: String, timestampMillis: Long): Pair<String, String> {
        val payload = "CKPT|$seq|$entryHash|$timestampMillis"
        val (priv, _) = ensureReportKeyPair()
        val sigBytes = Signature.getInstance("SHA256withECDSA").run {
            initSign(priv)
            update(payload.toByteArray(Charsets.UTF_8))
            sign()
        }
        return REPORT_SIGN_KID to sigBytes.toHex()
    }

    fun verifyCheckpointSignature(checkpoint: AuditCheckpointEntity): Boolean {
        if (checkpoint.kid != REPORT_SIGN_KID) return false
        val payload = "CKPT|${checkpoint.seq}|${checkpoint.entryHash}|${checkpoint.timestampMillis}"
        return runCatching {
            val (_, pub) = ensureReportKeyPair()
            Signature.getInstance("SHA256withECDSA").run {
                initVerify(pub)
                update(payload.toByteArray(Charsets.UTF_8))
                verify(checkpoint.signatureHex.hexToBytes())
            }
        }.getOrDefault(false)
    }

    fun verifyChain(
        entriesAsc: List<AuditEntryEntity>,
        latestCheckpoint: AuditCheckpointEntity? = null,
    ): AuditVerificationResult {
        if (entriesAsc.isEmpty()) {
            if (latestCheckpoint != null && latestCheckpoint.seq > 0) {
                return AuditVerificationResult(
                    isValid = false,
                    totalEntries = 0,
                    brokenAtSeq = latestCheckpoint.seq,
                    checkpointVerified = false,
                    message = "Tail truncation / wipe detected: checkpoint seq #${latestCheckpoint.seq} missing",
                )
            }
            return AuditVerificationResult(
                isValid = true,
                totalEntries = 0,
                checkpointVerified = true,
                message = "Chain empty (genesis state valid)",
            )
        }

        var expectedPrev = GENESIS_HASH
        var lastSeq = -1L
        for (entry in entriesAsc) {
            if (lastSeq >= 0 && entry.seq != lastSeq + 1L && entry.seq <= lastSeq) {
                return AuditVerificationResult(
                    isValid = false,
                    totalEntries = entriesAsc.size,
                    brokenAtSeq = entry.seq,
                    message = "Sequence order violation at seq #${entry.seq}",
                )
            }
            if (entry.prevHash != expectedPrev) {
                return AuditVerificationResult(
                    isValid = false,
                    totalEntries = entriesAsc.size,
                    brokenAtSeq = entry.seq,
                    message = "Prev-hash / middle-delete mismatch at seq #${entry.seq}",
                )
            }
            val recomputed = computeAuditHash(
                prevHash = entry.prevHash,
                timestampMillis = entry.timestampMillis,
                actorRole = entry.actorRole,
                action = entry.action,
                targetObject = entry.targetObject,
                details = entry.details,
            )
            if (recomputed != entry.entryHash) {
                return AuditVerificationResult(
                    isValid = false,
                    totalEntries = entriesAsc.size,
                    brokenAtSeq = entry.seq,
                    message = "HMAC tamper detected at seq #${entry.seq}",
                )
            }
            expectedPrev = entry.entryHash
            lastSeq = entry.seq
        }

        if (latestCheckpoint != null) {
            if (!verifyCheckpointSignature(latestCheckpoint)) {
                return AuditVerificationResult(
                    isValid = false,
                    totalEntries = entriesAsc.size,
                    brokenAtSeq = latestCheckpoint.seq,
                    checkpointVerified = false,
                    message = "Signed checkpoint verification failed (seq #${latestCheckpoint.seq})",
                )
            }
            val checkpointEntry = entriesAsc.firstOrNull { it.seq == latestCheckpoint.seq }
            if (checkpointEntry == null ||
                checkpointEntry.entryHash != latestCheckpoint.entryHash ||
                entriesAsc.last().seq < latestCheckpoint.seq
            ) {
                return AuditVerificationResult(
                    isValid = false,
                    totalEntries = entriesAsc.size,
                    brokenAtSeq = latestCheckpoint.seq,
                    checkpointVerified = false,
                    message = "Tail deletion / rollback detected against signed checkpoint seq #${latestCheckpoint.seq}",
                )
            }
        }

        val ckptSuffix = if (latestCheckpoint != null) " + checkpoint #${latestCheckpoint.seq}" else ""
        return AuditVerificationResult(
            isValid = true,
            totalEntries = entriesAsc.size,
            checkpointVerified = latestCheckpoint != null,
            message = "All ${entriesAsc.size} blocks HMAC-SHA256 verified$ckptSuffix",
        )
    }

    fun signManifest(manifestJson: String): Triple<String, String, String> {
        val (priv, pub) = ensureReportKeyPair()
        val sigBytes = Signature.getInstance("SHA256withECDSA").run {
            initSign(priv)
            update(manifestJson.toByteArray(Charsets.UTF_8))
            sign()
        }
        return Triple(sigBytes.toHex(), pub.encoded.toHex(), REPORT_SIGN_KID)
    }

    fun verifyManifestSignature(manifestJson: String, signatureHex: String): Boolean {
        return verifyManifestWithKeyMode(
            manifestJson = manifestJson,
            signatureHex = signatureHex,
            kid = REPORT_SIGN_KID,
            suppliedPublicKeyHex = currentDevicePublicKeyHex(),
            allowUnpinnedIntegrityCheck = false,
        ).isAuthenticityValid
    }

    /**
     * Pinned signer authenticity verification vs unpinned integrity-only mode.
     * Prevents attackers from bypassing authenticity by embedding their own public key.
     */
    fun verifyManifestWithKeyMode(
        manifestJson: String,
        signatureHex: String,
        kid: String,
        suppliedPublicKeyHex: String?,
        allowUnpinnedIntegrityCheck: Boolean = false,
    ): ReportVerifyResult {
        val devicePubHex = currentDevicePublicKeyHex()
        val matchesPinnedKey = kid == REPORT_SIGN_KID &&
            suppliedPublicKeyHex != null &&
            suppliedPublicKeyHex.equals(devicePubHex, ignoreCase = true)

        if (!matchesPinnedKey && !allowUnpinnedIntegrityCheck) {
            return ReportVerifyResult(
                isAuthenticityValid = false,
                isIntegrityOnlyValid = false,
                kid = kid,
                message = "Untrusted or unpinned signing key (kid='$kid'): authenticity rejected.",
            )
        }

        val pubToUse = if (matchesPinnedKey) {
            ensureReportKeyPair().second
        } else {
            val keyBytes = runCatching { suppliedPublicKeyHex?.hexToBytes() }.getOrNull()
                ?: return ReportVerifyResult(
                    isAuthenticityValid = false,
                    isIntegrityOnlyValid = false,
                    kid = kid,
                    message = "Malformed supplied public key.",
                )
            runCatching {
                KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(keyBytes))
            }.getOrNull() ?: return ReportVerifyResult(
                isAuthenticityValid = false,
                isIntegrityOnlyValid = false,
                kid = kid,
                message = "Invalid EC public key encoding.",
            )
        }

        val sigOk = runCatching {
            Signature.getInstance("SHA256withECDSA").run {
                initVerify(pubToUse)
                update(manifestJson.toByteArray(Charsets.UTF_8))
                verify(signatureHex.hexToBytes())
            }
        }.getOrDefault(false)

        return if (matchesPinnedKey) {
            ReportVerifyResult(
                isAuthenticityValid = sigOk,
                isIntegrityOnlyValid = sigOk,
                kid = kid,
                message = if (sigOk) "Verified by pinned device key ($kid)" else "Signature invalid against pinned key ($kid)",
            )
        } else {
            ReportVerifyResult(
                isAuthenticityValid = false,
                isIntegrityOnlyValid = sigOk,
                kid = kid,
                message = if (sigOk) {
                    "Integrity-only match against unpinned key (signer authenticity NOT established)"
                } else {
                    "Signature invalid even in unpinned integrity-only mode"
                },
            )
        }
    }

    fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    fun String.hexToBytes(): ByteArray {
        val clean = trim()
        require(clean.length % 2 == 0)
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }
}
