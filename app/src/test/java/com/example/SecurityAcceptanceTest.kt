package com.example

import com.example.data.local.AuditCheckpointEntity
import com.example.data.local.AuditEntryEntity
import com.example.data.local.CryptoAuditManager
import com.example.data.local.CryptoAuditManager.toHex
import com.example.detection.DetectionEngine
import com.example.detection.DetectionInput
import com.example.detection.DetectorStatus
import com.example.detection.EvidenceFamily
import com.example.detection.ScanSource
import com.example.detection.Verdict
import com.example.network.DnsResolver
import com.example.network.HttpFetchConfig
import com.example.network.SsrfBlockedException
import com.example.network.SsrfSafeHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec

class SecurityAcceptanceTest {

    @Test
    fun ssrfBlocksLoopbackPrivateMetadataAndObfuscatedIps() {
        val blockedUrls = listOf(
            "http://127.0.0.1/admin",
            "http://localhost/health",
            "http://169.254.169.254/latest/meta-data/",
            "http://10.0.0.1/",
            "http://172.16.5.4/",
            "http://192.168.1.1/",
            "http://100.64.0.1/",
            "http://[::1]/",
            "http://[::]/",
            "http://[::ffff:127.0.0.1]/",
            "http://[::ffff:169.254.169.254]/latest/meta-data/",
            "http://2130706433/",
            "http://0177.0.0.1/",
            "http://0x7f000001/",
        )
        for (url in blockedUrls) {
            var threw = false
            try {
                SsrfSafeHttpClient.fetch(url, HttpFetchConfig(productionMode = true))
            } catch (_: SsrfBlockedException) {
                threw = true
            }
            assertTrue("Expected SSRF block for $url", threw)
        }
    }

    @Test
    fun ssrfBlocksIpv6TeredoNat64AndPrivate6to4() {
        val blockedV6 = listOf(
            "2001:0000:4136:e378:8000:63bf:3fff:fdd2", // Teredo
            "2002:0a00:0001::1", // 6to4 embedding 10.0.0.1
            "64:ff9b::127.0.0.1", // NAT64 embedding 127.0.0.1
            "fe80::1", // Link-local
            "fc00::1", // ULA
        )
        for (ip in blockedV6) {
            val addr = InetAddress.getByName(ip)
            assertFalse("Expected IPv6 $ip to be rejected as non-public", SsrfSafeHttpClient.isPublicInetAddress(addr))
        }
    }

    @Test
    fun ssrfBlocksDnsResolutionToPrivateAndRejectsFixtureHostsInProd() {
        val privateResolver = DnsResolver { listOf(InetAddress.getByAddress(byteArrayOf(10, 20, 30, 40))) }
        var blockedDns = false
        try {
            SsrfSafeHttpClient.resolveAndValidateAll("rebind.example.com", privateResolver)
        } catch (_: SsrfBlockedException) {
            blockedDns = true
        }
        assertTrue(blockedDns)

        // Reject fixtureHosts when productionMode = true
        var blockedFixtureInProd = false
        try {
            SsrfSafeHttpClient.fetch(
                "http://127.0.0.1:8080/",
                HttpFetchConfig(productionMode = true, fixtureHosts = setOf("127.0.0.1")),
            )
        } catch (_: SsrfBlockedException) {
            blockedFixtureInProd = true
        }
        assertTrue(blockedFixtureInProd)
    }

    @Test
    fun auditChainDetectsEditInsertReorderDeleteMiddleAndDeleteTail() {
        fun buildChain(count: Int): List<AuditEntryEntity> {
            val out = mutableListOf<AuditEntryEntity>()
            var prev = CryptoAuditManager.GENESIS_HASH
            for (i in 1..count) {
                val ts = 1000L * i
                val hash = CryptoAuditManager.computeAuditHash(prev, ts, "USER", "EVENT_$i", "obj-$i", "detail-$i")
                out += AuditEntryEntity(i.toLong(), ts, "USER", "EVENT_$i", "obj-$i", "detail-$i", prev, hash)
                prev = hash
            }
            return out
        }

        val entries = buildChain(4)
        val last = entries.last()
        val (kid, sig) = CryptoAuditManager.signCheckpoint(last.seq, last.entryHash, last.timestampMillis)
        val checkpoint = AuditCheckpointEntity(1L, last.seq, last.entryHash, last.timestampMillis, kid, sig)

        assertTrue(CryptoAuditManager.verifyChain(entries, checkpoint).isValid)

        // 1. Edit
        val edited = entries.toMutableList().apply { this[1] = this[1].copy(details = "tampered") }
        assertFalse(CryptoAuditManager.verifyChain(edited, checkpoint).isValid)

        // 2. Insert
        val inserted = entries.toMutableList().apply {
            add(2, AuditEntryEntity(99, 2500L, "USER", "FAKE", "x", "y", entries[1].entryHash, "deadbeef"))
        }
        assertFalse(CryptoAuditManager.verifyChain(inserted, checkpoint).isValid)

        // 3. Reorder
        val reordered = listOf(entries[0], entries[2], entries[1], entries[3])
        assertFalse(CryptoAuditManager.verifyChain(reordered, checkpoint).isValid)

        // 4. Delete middle
        val deletedMiddle = listOf(entries[0], entries[1], entries[3])
        assertFalse(CryptoAuditManager.verifyChain(deletedMiddle, checkpoint).isValid)

        // 5. Delete tail (caught by signed checkpoint!)
        val deletedTail = entries.dropLast(1)
        assertFalse(CryptoAuditManager.verifyChain(deletedTail, checkpoint).isValid)
    }

    @Test
    fun attackerKeyCannotForgePinnedReportAuthenticity() {
        val manifest = """{"scanId":"test-1","verdict":"SAFE"}"""
        val attackerKp = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
        val attackerSig = Signature.getInstance("SHA256withECDSA").run {
            initSign(attackerKp.private)
            update(manifest.toByteArray(Charsets.UTF_8))
            sign().toHex()
        }
        val attackerPubHex = attackerKp.public.encoded.toHex()

        val pinnedCheck = CryptoAuditManager.verifyManifestWithKeyMode(
            manifestJson = manifest,
            signatureHex = attackerSig,
            kid = "attacker-kid",
            suppliedPublicKeyHex = attackerPubHex,
            allowUnpinnedIntegrityCheck = false,
        )
        assertFalse(pinnedCheck.isAuthenticityValid)

        val integrityOnly = CryptoAuditManager.verifyManifestWithKeyMode(
            manifestJson = manifest,
            signatureHex = attackerSig,
            kid = "attacker-kid",
            suppliedPublicKeyHex = attackerPubHex,
            allowUnpinnedIntegrityCheck = true,
        )
        assertFalse(integrityOnly.isAuthenticityValid)
        assertTrue(integrityOnly.isIntegrityOnlyValid)
    }

    @Test
    fun failClosedAndNoSubstringShortcutsAndDisabledConfidenceExclusion() {
        // R5: injected failure fails closed to RISKY + incompleteAnalysis
        val failed = DetectionEngine.analyze(
            DetectionInput(
                rawPayload = "https://en.wikipedia.org/wiki/QR_code",
                source = ScanSource.PASTE,
                injectTestFailureFamily = EvidenceFamily.LEXICAL,
            )
        )
        assertTrue(failed.incompleteAnalysis)
        assertEquals(Verdict.RISKY, failed.verdict)

        // R1: Benign URLs containing 'download' or 'examplebank' in path must NOT be blocked
        val benignDownload = DetectionEngine.analyze(
            DetectionInput(
                rawPayload = "https://github.com/android/security-samples/download-guide",
                source = ScanSource.PASTE,
            )
        )
        assertEquals(Verdict.SAFE, benignDownload.verdict)
        assertFalse(benignDownload.findings.any { it.id == "C14" })

        val benignArticle = DetectionEngine.analyze(
            DetectionInput(
                rawPayload = "https://en.wikipedia.org/wiki/ExampleBank_case_study",
                source = ScanSource.PASTE,
            )
        )
        assertEquals(Verdict.SAFE, benignArticle.verdict)
        assertFalse(benignArticle.findings.any { it.id == "L10" })

        // R2: Server-only detectors are explicitly marked DISABLED and excluded from triggering count
        assertTrue(benignDownload.findings.any { it.status == DetectorStatus.DISABLED.name })
        assertTrue(benignDownload.familyScores.any { it.status == DetectorStatus.DISABLED.name && it.probability == 0.0 })
        assertEquals("none", benignDownload.calibrationMode)
        assertEquals("linear_contributions", benignDownload.attributionMethod)
    }

    @Test
    fun regressionFixturesMaintainParity() {
        val openWifi = DetectionEngine.analyze(
            DetectionInput("WIFI:T:nopass;S:CoffeeShop_Free;;", ScanSource.CAMERA)
        )
        assertTrue(openWifi.verdict == Verdict.RISKY || openWifi.verdict == Verdict.HIGHLY_MALICIOUS)

        val typo = DetectionEngine.analyze(
            DetectionInput("https://paypa1-account-verify.xyz/signin", ScanSource.CAMERA)
        )
        assertTrue(typo.findings.any { it.id == "L12" })
        assertTrue(typo.verdict == Verdict.RISKY || typo.verdict == Verdict.HIGHLY_MALICIOUS)

        val homograph = DetectionEngine.analyze(
            DetectionInput("https://p\u0430ypal.verify-login.xyz/auth", ScanSource.CAMERA)
        )
        assertEquals(Verdict.HIGHLY_MALICIOUS, homograph.verdict)

        val cleanTranco = DetectionEngine.analyze(
            DetectionInput("https://developer.android.com/training/basics/firstapp", ScanSource.PASTE)
        )
        assertEquals(Verdict.SAFE, cleanTranco.verdict)

        val jsUri = DetectionEngine.analyze(
            DetectionInput("javascript:alert(document.domain)", ScanSource.CAMERA)
        )
        assertEquals(Verdict.HIGHLY_MALICIOUS, jsUri.verdict)
    }
}
