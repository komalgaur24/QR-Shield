package com.example

import com.example.detection.DetectionEngine
import com.example.detection.DetectionInput
import com.example.detection.PayloadParser
import com.example.detection.PayloadType
import com.example.detection.PolicyAction
import com.example.detection.PolicySettings
import com.example.detection.ScanSource
import com.example.detection.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetectionEngineTest {

    @Test
    fun safeWikipediaUrlReturnsSafeAllow() {
        val result = DetectionEngine.analyze(
            DetectionInput(
                rawPayload = "https://en.wikipedia.org/wiki/QR_code",
                source = ScanSource.PASTE,
            )
        )
        assertEquals(Verdict.SAFE, result.verdict)
        assertEquals(PolicyAction.ALLOW, result.policyAction)
        assertTrue(result.riskScore < 30)
        assertTrue(result.parsed.defangedDisplay.startsWith("hxxps://"))
    }

    @Test
    fun cyrillicHomographImpersonationTriggersBlock() {
        val result = DetectionEngine.analyze(
            DetectionInput(
                rawPayload = "https://ex\u0430mplebank-verify.xyz/login/confirm-pin",
                source = ScanSource.CAMERA,
            )
        )
        assertEquals(Verdict.HIGHLY_MALICIOUS, result.verdict)
        assertEquals(PolicyAction.BLOCK, result.policyAction)
        assertTrue(result.riskScore >= 85)
        assertTrue(result.parsed.confusableSpans.isNotEmpty())
        assertTrue(result.findings.any { it.id == "L11" })
    }

    @Test
    fun rawIpApkSideloadTriggersDriveByHardRule() {
        val result = DetectionEngine.analyze(
            DetectionInput(
                rawPayload = "http://198.51.100.42:8080/update/ExampleBank-Security.apk",
                source = ScanSource.CAMERA,
            )
        )
        assertEquals(Verdict.HIGHLY_MALICIOUS, result.verdict)
        assertEquals(PolicyAction.BLOCK, result.policyAction)
        assertNotNull(result.hardRuleTriggered)
        assertTrue(result.findings.any { it.id == "C14" })
        assertTrue(result.findings.any { it.id == "L4" })
    }

    @Test
    fun userinfoSpoofWithLureTriggersBlock() {
        val result = DetectionEngine.analyze(
            DetectionInput(
                rawPayload = "https://examplebank.com@login-verify-session.top/oauth/token?otp=1234",
                source = ScanSource.PASTE,
            )
        )
        assertEquals(Verdict.HIGHLY_MALICIOUS, result.verdict)
        assertEquals(PolicyAction.BLOCK, result.policyAction)
        assertTrue(result.parsed.redactedPayload.contains("otp=[REDACTED]"))
        assertFalse(result.parsed.redactedPayload.contains("1234"))
    }

    @Test
    fun javascriptUriTriggersDangerousSchemeHardRule() {
        val result = DetectionEngine.analyze(
            DetectionInput(
                rawPayload = "javascript:alert(1)",
                source = ScanSource.PASTE,
            )
        )
        assertEquals(PayloadType.DANGEROUS_SCHEME, result.parsed.payloadType)
        assertEquals(Verdict.HIGHLY_MALICIOUS, result.verdict)
        assertEquals(PolicyAction.BLOCK, result.policyAction)
    }

    @Test
    fun urlShortenerIsRiskyWarnAndBlockedUnderStrictMode() {
        val normal = DetectionEngine.analyze(
            DetectionInput(
                rawPayload = "https://bit.ly/3xVerifyParcel82",
                source = ScanSource.CAMERA,
            )
        )
        assertEquals(Verdict.RISKY, normal.verdict)
        assertEquals(PolicyAction.WARN, normal.policyAction)

        val strict = DetectionEngine.analyze(
            DetectionInput(
                rawPayload = "https://bit.ly/3xVerifyParcel82",
                source = ScanSource.CAMERA,
                policy = PolicySettings(strictMode = true),
            )
        )
        assertEquals(PolicyAction.BLOCK, strict.policyAction)
    }

    @Test
    fun multiQrInceptionAndStickerOverlayRaiseRisk() {
        val result = DetectionEngine.analyze(
            DetectionInput(
                rawPayload = "https://example.com/menu",
                source = ScanSource.CAMERA,
                detectedCodeCount = 2,
                userReportedSticker = true,
            )
        )
        assertTrue(result.findings.any { it.id == "Q2" })
        assertTrue(result.findings.any { it.id == "Q3" })
        assertTrue(result.verdict == Verdict.RISKY || result.verdict == Verdict.HIGHLY_MALICIOUS)
    }

    @Test
    fun openBrandWifiQrIsFlagged() {
        val result = DetectionEngine.analyze(
            DetectionInput(
                rawPayload = "WIFI:T:nopass;S:ExampleBank_Free_Guest;H:false;;",
                source = ScanSource.CAMERA,
            )
        )
        assertEquals(PayloadType.WIFI, result.parsed.payloadType)
        assertTrue(result.findings.any { it.id == "Q6" })
        assertTrue(result.verdict != Verdict.SAFE)
    }

    @Test
    fun allowlistOverridesWarningUnlessDangerousScheme() {
        val allowed = DetectionEngine.analyze(
            DetectionInput(
                rawPayload = "https://portal.examplebank.com/login",
                source = ScanSource.PASTE,
                allowlistPatterns = listOf("*.examplebank.com"),
            )
        )
        assertEquals(Verdict.SAFE, allowed.verdict)
        assertEquals(PolicyAction.ALLOW, allowed.policyAction)
    }

    @Test
    fun malformedEmptyPayloadFailsClosedToRisky() {
        val parsed = PayloadParser.parse("   ")
        assertNotNull(parsed.parseError)
        val result = DetectionEngine.analyze(
            DetectionInput(rawPayload = "   ", source = ScanSource.PASTE)
        )
        assertTrue(result.incompleteAnalysis)
        assertEquals(Verdict.RISKY, result.verdict)
    }
}
