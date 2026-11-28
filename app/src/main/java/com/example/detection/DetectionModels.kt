package com.example.detection

import kotlinx.serialization.Serializable

enum class PayloadType(val label: String) {
    URL("HTTPS/HTTP URL"),
    DANGEROUS_SCHEME("Executable / Dangerous URI"),
    ANDROID_INTENT("Android Intent URI"),
    DEEP_LINK("App Deep Link"),
    WIFI("Wi-Fi Configuration"),
    PAYMENT_UPI("UPI Payment URI"),
    PAYMENT_CRYPTO("Crypto Payment URI"),
    SMS("SMS Action"),
    TEL("Phone Call"),
    MAILTO("Email Link"),
    VCARD("Contact Card (vCard/MeCard)"),
    GEO("Geo Coordinates"),
    PLAIN_TEXT("Plain Text"),
}

enum class EvidenceFamily(
    val code: String,
    val title: String,
    val shortLabel: String,
    val weight: Double,
) {
    QR_NATIVE("A", "QR-Native & Payload", "QR", 0.16),
    LEXICAL("B", "Lexical & Homograph", "Lexical", 0.24),
    DOMAIN("C", "Domain & Hosting", "Domain", 0.14),
    DNS_NET("D", "DNS & Network", "Network", 0.06),
    TLS("E", "TLS & Transport", "TLS", 0.08),
    REDIRECT("F", "Redirect & Cloaking", "Redirect", 0.10),
    CONTENT("G", "Payload & Download Intent", "Content", 0.10),
    VISUAL("H", "Visual Brand Spoof", "Visual", 0.04),
    INTEL("I", "Threat Intelligence", "Intel", 0.05),
    CONTEXT("J", "Physical & Device Context", "Context", 0.03),
}

enum class DetectorStatus(val label: String) {
    REAL("REAL"),
    DEGRADED("DEGRADED"),
    DISABLED("DISABLED"),
}

enum class AuthenticityStatus(val code: String, val label: String) {
    A0_UNSIGNED("A0", "Unsigned (Neutral)"),
    A1_VERIFIED("A1", "Issuer-Verified"),
    A2_VERIFIED_TRUSTED("A2", "Verified & Clean Domain"),
    AX_INVALID("AX", "Signature Invalid / Unverifiable"),
}

enum class Verdict(val label: String) {
    SAFE("SAFE"),
    RISKY("RISKY"),
    HIGHLY_MALICIOUS("BLOCKED"),
}

enum class PolicyAction(val label: String) {
    ALLOW("ALLOW"),
    WARN("WARN"),
    BLOCK("BLOCK"),
}

enum class Severity {
    INFO,
    LOW,
    MEDIUM,
    HIGH,
    CRITICAL,
}

enum class UserRole(val label: String) {
    USER("User"),
    ANALYST("Analyst"),
    ADMIN("Admin"),
}

enum class ScanSource(val label: String) {
    CAMERA("Camera"),
    GALLERY("Gallery"),
    PASTE("Manual Input"),
    SHARE_SHEET("Shared"),
    CLIPBOARD("Clipboard"),
    DEMO_LAB("Demo Lab"),
}

@Serializable
data class ConfusableSpan(
    val startIndex: Int,
    val endIndex: Int,
    val char: String,
    val codePointHex: String,
    val scriptName: String,
    val lookalikeAscii: String,
)

@Serializable
data class QrAuthFragment(
    val version: String,
    val kid: String,
    val iat: Long,
    val exp: Long,
    val sigB64Url: String,
)

@Serializable
data class AuthenticityResult(
    val status: String = AuthenticityStatus.A0_UNSIGNED.name,
    val signingDomain: String = "",
    val kid: String = "",
    val validUntilIso: String = "",
    val reason: String = "No QR-Auth signature. Checked with standard QRShield detectors.",
    val verificationLatencyMs: Long = 0L,
    val keyCacheHit: Boolean = false,
)

@Serializable
data class PageSnapshot(
    val finalUrl: String,
    val finalRegistrableDomain: String,
    val tlsCertSha256: String? = null,
    val formActions: List<String> = emptyList(),
    val hasPasswordField: Boolean = false,
    val domStructuralHash: String = "",
    val redirectChain: List<String> = emptyList(),
    val capturedAtMillis: Long = System.currentTimeMillis(),
)

@Serializable
data class DriftDiff(
    val hasDrift: Boolean,
    val timedOutOrFailed: Boolean,
    val summary: String,
    val changes: List<String> = emptyList(),
    val beforeSnapshot: PageSnapshot? = null,
    val afterSnapshot: PageSnapshot? = null,
)

data class ParsedPayload(
    val rawPayload: String,
    val redactedPayload: String,
    val normalizedUrl: String,
    val canonicalUrlWithoutFragment: String,
    val defangedDisplay: String,
    val payloadType: PayloadType,
    val scheme: String,
    val host: String,
    val registrableDomain: String,
    val subdomain: String,
    val path: String,
    val query: String,
    val port: Int?,
    val userInfo: String?,
    val punycodeHost: String,
    val unicodeHost: String,
    val confusableSpans: List<ConfusableSpan>,
    val qrAuthFragment: QrAuthFragment? = null,
    val qrAuthMalformedReason: String? = null,
    val parseError: String? = null,
)

@Serializable
data class DetectorFinding(
    val id: String,
    val family: String,
    val title: String,
    val score: Double,
    val confidence: Double,
    val severity: String,
    val evidence: String,
    val explanation: String,
    val referenceIds: List<Int>,
    val where: String = "ONDEVICE",
    val status: String = DetectorStatus.REAL.name,
)

@Serializable
data class FamilyScore(
    val family: String,
    val title: String,
    val shortLabel: String,
    val probability: Double,
    val triggeredCount: Int,
    val status: String = DetectorStatus.REAL.name,
)

@Serializable
data class AttackChainStep(
    val stage: String,
    val detail: String,
    val mitreTag: String,
    val status: String,
)

@Serializable
data class PolicySettings(
    val policyVersion: String = "v2.5.0",
    val role: String = UserRole.USER.name,
    val strictMode: Boolean = false,
    val blockNonHttps: Boolean = false,
    val blockShorteners: Boolean = false,
    val kioskAllowlistOnly: Boolean = false,
    val privacyLocalOnly: Boolean = true,
)

data class DetectionInput(
    val rawPayload: String,
    val source: ScanSource,
    val detectedCodeCount: Int = 1,
    val userReportedSticker: Boolean = false,
    val isDemo: Boolean = false,
    val policy: PolicySettings = PolicySettings(),
    val allowlistPatterns: List<String> = emptyList(),
    val blocklistPatterns: List<String> = emptyList(),
    val brandDomains: Map<String, Set<String>> = emptyMap(),
    val priorMaliciousDomainHits: Int = 0,
    val devicePostureRisky: Boolean = false,
    val devicePostureReason: String = "",
    val authenticity: AuthenticityResult? = null,
    val injectTestFailureFamily: EvidenceFamily? = null,
)

data class ScanAnalysisResult(
    val scanId: String,
    val timestampMillis: Long,
    val source: ScanSource,
    val parsed: ParsedPayload,
    val riskScore: Int,
    val confidence: Double,
    val verdict: Verdict,
    val policyAction: PolicyAction,
    val hardRuleTriggered: String?,
    val incompleteAnalysis: Boolean,
    val corroboratingFamilies: Int,
    val familyScores: List<FamilyScore>,
    val findings: List<DetectorFinding>,
    val attackChain: List<AttackChainStep>,
    val payloadSha256: String,
    val detectedCodeCount: Int,
    val userReportedSticker: Boolean,
    val isDemo: Boolean = false,
    val authenticity: AuthenticityResult = AuthenticityResult(),
    val calibrationMode: String = "none",
    val attributionMethod: String = "linear_contributions",
    val modelVersion: String = "qrshield-rule-v2.5",
    val ruleVersion: String = "rules-2026.11",
    val policyVersion: String,
    val analysisLatencyMs: Long,
    val isPreliminary: Boolean = true,
)

data class ReferenceCitation(
    val id: Int,
    val citation: String,
    val focus: String,
)
