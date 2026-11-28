package com.example.detection

import android.content.Intent
import android.net.Uri
import com.example.data.local.ScanEntity
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

/**
 * Pure Kotlin/Android security & plain-language communication helper for
 * Feature 5 (Family Guard & Read-Aloud):
 * - Salted SHA-256 PIN storage/verification (never stores plaintext PINs)
 * - Plain-words EN & HI Read-Aloud summaries for seniors/everyday users
 * - Defanged "Ask Family" share intent (zero background network traffic)
 * - Safe National Cyber Crime Helpline 1930 dialler intent (ACTION_DIAL, no CALL_PHONE needed)
 */
object FamilyGuardHelper {

    const val HELPLINE_NUMBER = "1930"

    fun isValidPinFormat(pin: String): Boolean {
        return pin.length in 4..8 && pin.all { it.isDigit() }
    }

    fun generateSaltHex(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun hashPin(pin: String, saltHex: String): String {
        val input = "$saltHex:$pin".toByteArray(Charsets.UTF_8)
        val digest = MessageDigest.getInstance("SHA-256").digest(input)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun verifyPin(pin: String, saltHex: String?, expectedHashHex: String?): Boolean {
        if (saltHex.isNullOrBlank() || expectedHashHex.isNullOrBlank()) return false
        if (!isValidPinFormat(pin)) return false
        val actual = hashPin(pin, saltHex)
        return MessageDigest.isEqual(
            actual.toByteArray(Charsets.UTF_8),
            expectedHashHex.toByteArray(Charsets.UTF_8),
        )
    }

    fun resolveSpeechLocale(voiceLanguageCode: String, defaultLocale: Locale = Locale.getDefault()): Locale {
        return when (voiceLanguageCode.lowercase(Locale.US)) {
            "hi" -> Locale.forLanguageTag("hi-IN")
            "en" -> Locale.ENGLISH
            else -> if (defaultLocale.language.equals("hi", ignoreCase = true)) {
                Locale.forLanguageTag("hi-IN")
            } else {
                Locale.ENGLISH
            }
        }
    }

    fun plainReasonSummary(
        findings: List<DetectorFinding>,
        isHindi: Boolean,
    ): String {
        val top = findings
            .filter { it.status != DetectorStatus.DISABLED.name && it.score >= 0.25 }
            .maxByOrNull { it.score }
            ?: return if (isHindi) "कोई बड़ा खतरा नहीं मिला" else "no suspicious signs found"

        val id = top.id.uppercase(Locale.US)
        return when {
            id in setOf("L11", "L12", "L16") ->
                if (isHindi) "मिलते-जुलते नकली अक्षर" else "look-alike letters in the website name"
            id in setOf("L10", "L7", "H1") ->
                if (isHindi) "ब्रांड या बैंक की नकल" else "possible fake brand look-alike"
            id in setOf("F2", "F1") ->
                if (isHindi) "छुपा हुआ छोटा लिंक" else "hidden short link that masks the real destination"
            id in setOf("C14", "Q1") ->
                if (isHindi) "खतरनाक ऐप या फ़ाइल डाउनलोड" else "dangerous app download or command"
            id == "E1" ->
                if (isHindi) "असुरक्षित बिना ताला वेबसाइट" else "unencrypted website without HTTPS lock"
            id == "I5_BLOCK" ->
                if (isHindi) "ब्लॉक की गई सूची में शामिल" else "matched your personal blocklist"
            id in setOf("L3", "L4", "L5") ->
                if (isHindi) "भटकाने वाला पता" else "misleading web address format"
            else -> top.title
        }
    }

    fun formatSpokenSummary(
        scan: ScanEntity,
        findings: List<DetectorFinding>,
        locale: Locale,
    ): String {
        val isHindi = locale.language.equals("hi", ignoreCase = true)
        val domainOrType = scan.registrableDomain.ifBlank { scan.payloadType }
        val reason = plainReasonSummary(findings, isHindi)
        val verdict = runCatching { Verdict.valueOf(scan.verdict) }.getOrDefault(Verdict.RISKY)

        return if (isHindi) {
            when (verdict) {
                Verdict.SAFE ->
                    "यह सुरक्षित लगता है। यह $domainOrType से जुड़ा है। पैसे भेजने या पासवर्ड डालने से पहले कृपया जांच लें।"
                Verdict.RISKY ->
                    "सावधान रहें। खोलने से पहले किसी भरोसेमंद व्यक्ति से पूछें। कारण: $reason।"
                Verdict.HIGHLY_MALICIOUS ->
                    "इसे न खोलें। किसी भरोसेमंद व्यक्ति से पूछें। कारण: $reason। मदद के लिए परिवार से पूछें या 1930 पर कॉल करें।"
            }
        } else {
            when (verdict) {
                Verdict.SAFE ->
                    "This looks safe. It goes to $domainOrType. Double check before sending money."
                Verdict.RISKY ->
                    "Be careful. Ask someone you trust before opening this. Reason: $reason."
                Verdict.HIGHLY_MALICIOUS ->
                    "Do not open this. Ask someone you trust. Reason: $reason. Tap Ask Family or Call 1930 if you need help."
            }
        }
    }

    fun formatDemoPreviewSentence(locale: Locale): String {
        return if (locale.language.equals("hi", ignoreCase = true)) {
            "नमस्ते। QRShield बोलकर आपको बताएगा कि कोई QR कोड सुरक्षित है या खतरनाक।"
        } else {
            "Hello. QRShield can read every QR safety result aloud in plain words."
        }
    }

    fun buildAskFamilyMessage(
        scan: ScanEntity,
        findings: List<DetectorFinding>,
        isHindi: Boolean,
    ): String {
        val verdictLabel = when (runCatching { Verdict.valueOf(scan.verdict) }.getOrDefault(Verdict.RISKY)) {
            Verdict.SAFE -> if (isHindi) "सुरक्षित (SAFE)" else "SAFE"
            Verdict.RISKY -> if (isHindi) "सावधान / जोखिम (RISKY)" else "RISKY"
            Verdict.HIGHLY_MALICIOUS -> if (isHindi) "खतरनाक / ब्लॉक (BLOCKED)" else "BLOCKED (Dangerous)"
        }
        val reason = plainReasonSummary(findings, isHindi)
        return if (isHindi) {
            "QRShield परिवार जांच:\n" +
                "परिणाम: $verdictLabel (स्कोर ${scan.riskScore}/100)\n" +
                "पता (सुरक्षित रूप से दिखाया गया): ${scan.defangedDisplay}\n" +
                "मुख्य कारण: $reason\n" +
                "कृपया बताएं क्या मुझे यह QR कोड खोलना चाहिए?"
        } else {
            "QRShield Family Check:\n" +
                "Verdict: $verdictLabel (Score ${scan.riskScore}/100)\n" +
                "Link (safely defanged): ${scan.defangedDisplay}\n" +
                "Main reason: $reason\n" +
                "Please let me know if this QR code is safe for me to open."
        }
    }

    fun buildAskFamilyShareIntent(
        scan: ScanEntity,
        findings: List<DetectorFinding>,
        isHindi: Boolean,
        chooserTitle: String,
    ): Intent {
        val body = buildAskFamilyMessage(scan, findings, isHindi)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "QRShield Family Check (${scan.verdict})")
            putExtra(Intent.EXTRA_TEXT, body)
        }
        return Intent.createChooser(sendIntent, chooserTitle)
    }

    fun buildHelplineDialIntent(): Intent {
        return Intent(Intent.ACTION_DIAL, Uri.parse("tel:$HELPLINE_NUMBER"))
    }
}
