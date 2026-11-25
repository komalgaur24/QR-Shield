package com.example

import com.example.data.local.AuditEntryEntity
import com.example.data.local.CryptoAuditManager
import com.example.data.local.ReportGenerator
import com.example.data.local.SignedInvestigationReport
import com.example.detection.DetectionEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CryptoAuditTest {

    @Test
    fun auditHashChainDetectsTampering() {
        val h1 = CryptoAuditManager.computeAuditHash(
            prevHash = CryptoAuditManager.GENESIS_HASH,
            timestampMillis = 1000L,
            actorRole = "USER",
            action = "SCAN_SAFE",
            targetObject = "scan-1",
            details = "score=5",
        )
        val e1 = AuditEntryEntity(
            seq = 1,
            timestampMillis = 1000L,
            actorRole = "USER",
            action = "SCAN_SAFE",
            targetObject = "scan-1",
            details = "score=5",
            prevHash = CryptoAuditManager.GENESIS_HASH,
            entryHash = h1,
        )

        val h2 = CryptoAuditManager.computeAuditHash(
            prevHash = h1,
            timestampMillis = 2000L,
            actorRole = "ANALYST",
            action = "POLICY_OVERRIDE",
            targetObject = "scan-2",
            details = "justification=verified",
        )
        val e2 = AuditEntryEntity(
            seq = 2,
            timestampMillis = 2000L,
            actorRole = "ANALYST",
            action = "POLICY_OVERRIDE",
            targetObject = "scan-2",
            details = "justification=verified",
            prevHash = h1,
            entryHash = h2,
        )

        val validResult = CryptoAuditManager.verifyChain(listOf(e1, e2))
        assertTrue(validResult.isValid)
        assertEquals(2, validResult.totalEntries)

        // Tamper with e1 details without updating hash
        val tampered = e1.copy(details = "score=0")
        val tamperedResult = CryptoAuditManager.verifyChain(listOf(tampered, e2))
        assertFalse(tamperedResult.isValid)
        assertEquals(1L, tamperedResult.brokenAtSeq)
    }

    @Test
    fun signedManifestVerificationRejectsModification() {
        val manifest = """{"scanId":"abc-123","verdict":"HIGHLY_MALICIOUS","riskScore":95}"""
        val (sig, pub, kid) = CryptoAuditManager.signManifest(manifest)
        val sha = DetectionEngine.sha256Hex(manifest)

        val report = SignedInvestigationReport(
            manifestJson = manifest,
            manifestSha256 = sha,
            kid = kid,
            signatureB64 = sig,
            publicKeyB64 = pub,
            signatureValid = true,
            authenticityVerified = true,
        )
        val okRes = ReportGenerator.verifyReport(report)
        assertTrue(okRes.isAuthenticityValid)

        val forged = report.copy(manifestJson = manifest.replace("95", "10"))
        val badRes = ReportGenerator.verifyReport(forged)
        assertFalse(badRes.isAuthenticityValid)
    }
}
