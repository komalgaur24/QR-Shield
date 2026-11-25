package com.example.detection

import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * Pure Kotlin side-effect-free on-device detection engine implementing QRShield's
 * 10-family evidence model, explicit capability status (REAL / DEGRADED / DISABLED),
 * Noisy-OR fusion [39], fail-closed handling, and N12 authenticity integration.
 */
object DetectionEngine {

    val defaultProtectedBrands = mapOf(
        "paypal" to setOf("paypal.com"),
        "google" to setOf("google.com", "accounts.google.com"),
        "microsoft" to setOf("microsoft.com", "login.microsoftonline.com"),
        "apple" to setOf("apple.com", "icloud.com"),
        "amazon" to setOf("amazon.com", "amazon.in"),
        "chase" to setOf("chase.com"),
        "hdfcbank" to setOf("hdfcbank.com"),
        "icicibank" to setOf("icicibank.com"),
        "sbi" to setOf("onlinesbi.sbi", "sbi.co.in"),
        "binance" to setOf("binance.com"),
        "coinbase" to setOf("coinbase.com"),
        "whatsapp" to setOf("whatsapp.com"),
    )

    // Compact on-device Tranco subset (DEGRADED capability without full server Bloom filter, Ref [31])
    private val trancoCompactSet = setOf(
        "wikipedia.org", "en.wikipedia.org", "github.com", "android.com",
        "developer.android.com", "google.com", "microsoft.com", "apple.com",
        "mozilla.org", "ietf.org", "w3.org", "cloudflare.com", "paypal.com",
        "amazon.com", "nist.gov", "owasp.org",
    )

    private val highRiskTlds = setOf(
        "tk", "ml", "ga", "cf", "gq", "xyz", "top", "click",
        "loan", "zip", "mov", "icu", "work", "support", "buzz", "monster",
    )

    private val shortenerDomains = setOf(
        "bit.ly", "tinyurl.com", "t.co", "is.gd", "rb.gy", "cutt.ly",
        "ow.ly", "goo.gl", "buff.ly", "shorturl.at", "tiny.cc", "rebrand.ly",
    )

    private val abusedHostingDomains = setOf(
        "ngrok.io", "ngrok-free.app", "trycloudflare.com", "serveo.net",
        "duckdns.org", "no-ip.com", "herokuapp.com", "pages.dev",
        "workers.dev", "vercel.app", "netlify.app", "blogspot.com",
        "firebaseapp.com", "web.app", "glitch.me",
    )

    private val lureKeywords = listOf(
        "login", "signin", "verify", "secure", "account", "wallet", "invoice",
        "refund", "password", "update", "kyc", "suspend", "unlock", "confirm",
        "claim", "prize", "urgent", "expire", "otp", "pin", "webscr",
    )

    private val credentialPathTokens = setOf(
        "login", "signin", "auth", "verify", "oauth", "password", "otp", "pin", "confirm",
    )

    private val openRedirectParams = setOf(
        "url", "next", "redirect", "redirect_uri", "dest", "destination",
        "return", "returnurl", "continue", "target", "goto", "redir",
    )

    private val dangerousExtensions = listOf(
        ".apk", ".exe", ".scr", ".iso", ".msi", ".bat", ".ps1", ".dmg", ".vbs",
    )

    private val exfilEndpoints = listOf(
        "api.telegram.org/bot", "discord.com/api/webhooks",
        "discordapp.com/api/webhooks", "webhook.site", "requestbin",
    )

    fun analyze(input: DetectionInput): ScanAnalysisResult {
        val startNanos = System.nanoTime()
        val parsed = PayloadParser.parse(input.rawPayload)
        val findings = mutableListOf<DetectorFinding>()
        val sha256 = sha256Hex(input.rawPayload)
        var incomplete = parsed.parseError != null
        val brands = if (input.brandDomains.isNotEmpty()) input.brandDomains else defaultProtectedBrands

        val isUrlLike = parsed.payloadType == PayloadType.URL ||
            parsed.payloadType == PayloadType.DEEP_LINK ||
            parsed.payloadType == PayloadType.ANDROID_INTENT

        // Run each family inside fail-closed try/catch (R5)
        runFamilySafely(EvidenceFamily.QR_NATIVE, input, findings, onFailure = { incomplete = true }) {
            runFamilyA(input, parsed, brands, findings)
        }

        if (isUrlLike || parsed.host.isNotEmpty()) {
            runFamilySafely(EvidenceFamily.LEXICAL, input, findings, onFailure = { incomplete = true }) {
                runFamilyB(parsed, input, brands, findings)
            }
        }

        if (parsed.host.isNotEmpty()) {
            runFamilySafely(EvidenceFamily.DOMAIN, input, findings, onFailure = { incomplete = true }) {
                runFamilyC(parsed, input, findings)
            }
        }

        // Server-only families reported explicitly as DISABLED (R2)
        emitDisabledServerDetectors(parsed, input, findings)

        // Family E: Transport (T4 REAL on-device)
        runFamilySafely(EvidenceFamily.TLS, input, findings, onFailure = { incomplete = true }) {
            if (parsed.scheme.equals("http", ignoreCase = true)) {
                val score = if (input.policy.blockNonHttps) 0.72 else 0.42
                findings.add(
                    DetectorFinding(
                        id = "T4",
                        family = EvidenceFamily.TLS.name,
                        title = "Unencrypted HTTP Transport",
                        score = score,
                        confidence = 0.95,
                        severity = if (input.policy.blockNonHttps) Severity.HIGH.name else Severity.MEDIUM.name,
                        evidence = "scheme=http:// (no TLS/HSTS protection)",
                        explanation = "The scanned link uses plaintext HTTP instead of HTTPS, exposing traffic to interception.",
                        referenceIds = listOf(21),
                        status = DetectorStatus.REAL.name,
                    )
                )
            }
        }

        // Family G: Download & exfil intent (on-device REAL)
        runFamilySafely(EvidenceFamily.CONTENT, input, findings, onFailure = { incomplete = true }) {
            runFamilyG(parsed, findings)
        }

        // Family I: Local lists (REAL only when rules exist; DISABLED when empty)
        var allowHit: String? = null
        var blockHit: String? = null
        runFamilySafely(EvidenceFamily.INTEL, input, findings, onFailure = { incomplete = true }) {
            allowHit = matchesAnyPattern(parsed, input.allowlistPatterns)
            blockHit = matchesAnyPattern(parsed, input.blocklistPatterns)
            when {
                blockHit != null -> findings.add(
                    DetectorFinding(
                        id = "I5_BLOCK",
                        family = EvidenceFamily.INTEL.name,
                        title = "Local Blocklist Rule Match",
                        score = 0.98,
                        confidence = 0.99,
                        severity = Severity.CRITICAL.name,
                        evidence = "Matched rule: $blockHit",
                        explanation = "Destination matches an active organization or user blocklist pattern.",
                        referenceIds = listOf(7, 24),
                        status = DetectorStatus.REAL.name,
                    )
                )
                allowHit != null -> findings.add(
                    DetectorFinding(
                        id = "I5_ALLOW",
                        family = EvidenceFamily.INTEL.name,
                        title = "Allowlist Pattern Match",
                        score = 0.0,
                        confidence = 0.95,
                        severity = Severity.INFO.name,
                        evidence = "Matched allowlist rule: $allowHit",
                        explanation = "Domain matches an explicitly trusted allowlist rule.",
                        referenceIds = listOf(31),
                        status = DetectorStatus.REAL.name,
                    )
                )
                input.allowlistPatterns.isEmpty() && input.blocklistPatterns.isEmpty() -> findings.add(
                    DetectorFinding(
                        id = "I5_LOCAL",
                        family = EvidenceFamily.INTEL.name,
                        title = "Local Allow/Blocklists Empty",
                        score = 0.0,
                        confidence = 0.0,
                        severity = Severity.INFO.name,
                        evidence = "No local rules configured; cloud threat feeds unavailable offline",
                        explanation = "No local list matched. Feed absence never guarantees safety [7][24].",
                        referenceIds = listOf(7, 24),
                        status = DetectorStatus.DISABLED.name,
                    )
                )
            }
        }

        // Family J: Physical / History / Posture / N12 Authenticity
        val auth = input.authenticity ?: AuthenticityResult(AuthenticityStatus.A0_UNSIGNED.name)
        runFamilySafely(EvidenceFamily.CONTEXT, input, findings, onFailure = { incomplete = true }) {
            runFamilyJ(input, parsed, auth, findings)
        }

        // --- NOISY-OR AGGREGATION PER FAMILY over NON-DISABLED detectors (Ref [39], R2) ---
        val familyScores = EvidenceFamily.entries.map { fam ->
            val famFindings = findings.filter { it.family == fam.name }
            val activeFindings = famFindings.filter {
                it.status != DetectorStatus.DISABLED.name && it.score > 0.0
            }
            val anyEnabled = famFindings.any { it.status != DetectorStatus.DISABLED.name }
            val famStatus = when {
                famFindings.isNotEmpty() && !anyEnabled -> DetectorStatus.DISABLED.name
                famFindings.any { it.status == DetectorStatus.DEGRADED.name } -> DetectorStatus.DEGRADED.name
                else -> DetectorStatus.REAL.name
            }

            val pFam = if (activeFindings.isEmpty()) {
                0.0
            } else {
                var prod = 1.0
                for (f in activeFindings) {
                    val contrib = (f.score * f.confidence).coerceIn(0.0, 0.99)
                    prod *= (1.0 - contrib)
                }
                (1.0 - prod).coerceIn(0.0, 1.0)
            }
            FamilyScore(
                family = fam.name,
                title = fam.title,
                shortLabel = fam.shortLabel,
                probability = pFam,
                triggeredCount = activeFindings.size,
                status = famStatus,
            )
        }

        val activeFamilies = familyScores.filter {
            it.status != DetectorStatus.DISABLED.name && it.probability >= 0.35
        }
        val maxFamilyProb = familyScores.filter { it.status != DetectorStatus.DISABLED.name }
            .maxOfOrNull { it.probability } ?: 0.0
        val enabledFamilies = familyScores.filter { it.status != DetectorStatus.DISABLED.name }
        val totalWeight = enabledFamilies.sumOf { EvidenceFamily.valueOf(it.family).weight }.coerceAtLeast(0.01)
        val weightedSum = enabledFamilies.sumOf { fs ->
            fs.probability * EvidenceFamily.valueOf(fs.family).weight
        }
        val normalizedWeighted = (weightedSum / totalWeight).coerceIn(0.0, 1.0)

        val corroborationBoost = if (activeFamilies.size >= 2) {
            min(0.28, (activeFamilies.size - 1) * 0.11)
        } else {
            0.0
        }
        var combinedProb = (0.48 * normalizedWeighted + 0.52 * maxFamilyProb + corroborationBoost).coerceIn(0.0, 1.0)

        // Hard rules
        val hasDangerousScheme = parsed.payloadType == PayloadType.DANGEROUS_SCHEME ||
            findings.any { it.id == "Q1" && it.score >= 0.85 && it.status != DetectorStatus.DISABLED.name }
        val hasApkDriveBy = findings.any { it.id == "C14" && it.score >= 0.85 && it.status != DetectorStatus.DISABLED.name }
        val hasHomographAndBrand = findings.any { it.id == "L11" } &&
            (findings.any { it.id == "L10" || it.id == "L12" || it.id == "L7" })
        val hasUserinfoBrand = findings.any { it.id == "L3" } &&
            (findings.any { it.id == "L7" || it.id == "L10" || it.id == "L12" })

        var hardRule: String? = null
        when {
            blockHit != null -> hardRule = "BLOCKLIST_MATCH ($blockHit)"
            hasDangerousScheme -> hardRule = "DANGEROUS_EXECUTABLE_SCHEME (${parsed.scheme}:)"
            hasApkDriveBy -> hardRule = "DRIVE_BY_EXECUTABLE_DOWNLOAD (.apk/.exe)"
            hasHomographAndBrand -> hardRule = "IDN_HOMOGRAPH_IMPERSONATION"
            hasUserinfoBrand -> hardRule = "USERINFO_SPOOF_WITH_LURE"
        }

        if (hardRule != null) {
            combinedProb = max(combinedProb, 0.92)
        } else if (allowHit != null && !hasDangerousScheme && !hasApkDriveBy) {
            combinedProb = min(combinedProb, 0.12)
        }

        // N12 Authenticity upgrade: if A1 verified and no malicious signals, promote to A2;
        // apply capped -8 reduction ONLY if no hard rule and fewer than 2 corroborating malicious families.
        var finalAuth = auth
        if (auth.status == AuthenticityStatus.A1_VERIFIED.name) {
            val cleanIssuerDomain = hardRule == null &&
                findings.none { it.id in setOf("L10", "L11", "L12", "D4", "L8") && it.score >= 0.45 }
            if (cleanIssuerDomain) {
                finalAuth = auth.copy(status = AuthenticityStatus.A2_VERIFIED_TRUSTED.name)
            }
            if (hardRule == null && activeFamilies.size < 2) {
                combinedProb = max(0.0, combinedProb - 0.08)
            }
        }

        val riskScore = (combinedProb * 100.0).toInt().coerceIn(0, 100)

        val verdict = when {
            hardRule != null -> Verdict.HIGHLY_MALICIOUS
            allowHit != null -> Verdict.SAFE
            input.policy.kioskAllowlistOnly && allowHit == null -> Verdict.HIGHLY_MALICIOUS
            riskScore >= 70 && activeFamilies.size >= 2 -> Verdict.HIGHLY_MALICIOUS
            incomplete -> Verdict.RISKY // Fail closed (R5)
            riskScore >= 30 -> Verdict.RISKY
            activeFamilies.size == 1 && maxFamilyProb >= 0.55 -> Verdict.RISKY
            else -> Verdict.SAFE
        }

        val policyAction = when {
            verdict == Verdict.HIGHLY_MALICIOUS -> PolicyAction.BLOCK
            verdict == Verdict.RISKY && input.policy.strictMode -> PolicyAction.BLOCK
            verdict == Verdict.RISKY -> PolicyAction.WARN
            else -> PolicyAction.ALLOW
        }

        // R2: Confidence is computed ONLY over non-DISABLED detectors
        val nonDisabledFindings = findings.filter { it.status != DetectorStatus.DISABLED.name && it.confidence > 0.0 }
        val avgConfidence = if (nonDisabledFindings.isEmpty()) {
            0.55
        } else {
            val rawAvg = nonDisabledFindings.map { it.confidence }.average()
            // Penalize confidence slightly if server families are disabled
            val realFraction = enabledFamilies.size.toDouble() / EvidenceFamily.entries.size.toDouble()
            (rawAvg * (0.65 + 0.35 * realFraction)).coerceIn(0.35, 0.96)
        }

        val attackChain = buildAttackChain(input, parsed, findings, verdict, policyAction, finalAuth)
        val elapsedMs = max(1L, (System.nanoTime() - startNanos) / 1_000_000L)

        return ScanAnalysisResult(
            scanId = UUID.randomUUID().toString(),
            timestampMillis = System.currentTimeMillis(),
            source = input.source,
            parsed = parsed,
            riskScore = riskScore,
            confidence = avgConfidence,
            verdict = verdict,
            policyAction = policyAction,
            hardRuleTriggered = hardRule,
            incompleteAnalysis = incomplete,
            corroboratingFamilies = activeFamilies.size,
            familyScores = familyScores,
            findings = findings.sortedWith(
                compareBy<DetectorFinding> { it.status == DetectorStatus.DISABLED.name }
                    .thenByDescending { it.score * it.confidence }
            ),
            attackChain = attackChain,
            payloadSha256 = sha256,
            detectedCodeCount = input.detectedCodeCount,
            userReportedSticker = input.userReportedSticker,
            isDemo = input.isDemo,
            authenticity = finalAuth,
            calibrationMode = "none",
            attributionMethod = "linear_contributions",
            policyVersion = input.policy.policyVersion,
            analysisLatencyMs = elapsedMs,
            isPreliminary = true,
        )
    }

    private inline fun runFamilySafely(
        family: EvidenceFamily,
        input: DetectionInput,
        findings: MutableList<DetectorFinding>,
        onFailure: () -> Unit,
        block: () -> Unit,
    ) {
        try {
            if (input.injectTestFailureFamily == family) {
                throw IllegalStateException("Injected detector failure for ${family.title}")
            }
            block()
        } catch (ex: Exception) {
            onFailure()
            findings.add(
                DetectorFinding(
                    id = "${family.code}_ERR",
                    family = family.name,
                    title = "Detector Execution Error (Fail-Closed)",
                    score = 0.45,
                    confidence = 0.50,
                    severity = Severity.MEDIUM.name,
                    evidence = "${ex::class.simpleName}: ${ex.message ?: "unknown error"}",
                    explanation = "A detector in ${family.title} failed; QRShield failed closed to RISKY (INCOMPLETE_ANALYSIS).",
                    referenceIds = listOf(17),
                    status = DetectorStatus.DEGRADED.name,
                )
            )
        }
    }

    private fun emitDisabledServerDetectors(
        parsed: ParsedPayload,
        input: DetectionInput,
        findings: MutableList<DetectorFinding>,
    ) {
        if (parsed.payloadType == PayloadType.URL || parsed.host.isNotEmpty()) {
            findings.add(
                DetectorFinding(
                    id = "D1_RDAP",
                    family = EvidenceFamily.DOMAIN.name,
                    title = "RDAP / WHOIS Domain Age",
                    score = 0.0,
                    confidence = 0.0,
                    severity = Severity.INFO.name,
                    evidence = "Offline on-device mode (no RDAP server lookup)",
                    explanation = "Domain registration age and registrar telemetry require server inspection.",
                    referenceIds = listOf(18),
                    where = "SERVER",
                    status = DetectorStatus.DISABLED.name,
                )
            )
            findings.add(
                DetectorFinding(
                    id = "N1_DNS",
                    family = EvidenceFamily.DNS_NET.name,
                    title = "Passive DNS & ASN Reputation",
                    score = 0.0,
                    confidence = 0.0,
                    severity = Severity.INFO.name,
                    evidence = "Offline on-device mode (DNS/ASN disabled)",
                    explanation = "Fast-flux TTL, ASN reputation, and MX/SPF/DMARC require server DNS inspection.",
                    referenceIds = listOf(19, 20),
                    where = "SERVER",
                    status = DetectorStatus.DISABLED.name,
                )
            )
            findings.add(
                DetectorFinding(
                    id = "R5_SANDBOX",
                    family = EvidenceFamily.REDIRECT.name,
                    title = "Cloaking & Multi-Profile Redirects",
                    score = 0.0,
                    confidence = 0.0,
                    severity = Severity.INFO.name,
                    evidence = if (input.policy.privacyLocalOnly) "Local-only privacy mode" else "Checked on tap via N13 TOCTOU Gate",
                    explanation = "Dual mobile/desktop cloaking requires headless sandbox; live redirect drift is checked at open time (N13).",
                    referenceIds = listOf(22, 23),
                    where = "SERVER",
                    status = DetectorStatus.DISABLED.name,
                )
            )
            findings.add(
                DetectorFinding(
                    id = "V1_VISUAL",
                    family = EvidenceFamily.VISUAL.name,
                    title = "Screenshot Perceptual Hash & Logo Match",
                    score = 0.0,
                    confidence = 0.0,
                    severity = Severity.INFO.name,
                    evidence = "No headless browser screenshot available on-device",
                    explanation = "Visual brand similarity requires sandbox rendering.",
                    referenceIds = listOf(8, 9, 10),
                    where = "SERVER",
                    status = DetectorStatus.DISABLED.name,
                )
            )
        }
    }

    /** Ref [13], [14], [15], [16] */
    private fun runFamilyA(
        input: DetectionInput,
        parsed: ParsedPayload,
        brands: Map<String, Set<String>>,
        findings: MutableList<DetectorFinding>,
    ) {
        val fam = EvidenceFamily.QR_NATIVE.name
        when (parsed.payloadType) {
            PayloadType.DANGEROUS_SCHEME -> findings.add(
                DetectorFinding(
                    id = "Q1",
                    family = fam,
                    title = "Dangerous Executable URI Scheme",
                    score = 0.98,
                    confidence = 0.99,
                    severity = Severity.CRITICAL.name,
                    evidence = "scheme=${parsed.scheme}:",
                    explanation = "QR contains a '${parsed.scheme}:' URI capable of script execution or local file access.",
                    referenceIds = listOf(13, 14),
                )
            )
            PayloadType.ANDROID_INTENT -> findings.add(
                DetectorFinding(
                    id = "Q1",
                    family = fam,
                    title = "Android Intent URI Injection Risk",
                    score = 0.78,
                    confidence = 0.90,
                    severity = Severity.HIGH.name,
                    evidence = "intent:// payload targeting app components",
                    explanation = "intent:// URIs can trigger arbitrary exported Android components or fallback URLs.",
                    referenceIds = listOf(14, 17),
                )
            )
            else -> Unit
        }

        if (input.detectedCodeCount > 1) {
            findings.add(
                DetectorFinding(
                    id = "Q2",
                    family = fam,
                    title = "Multiple QR Symbols in Frame (QR Inception)",
                    score = 0.65,
                    confidence = 0.92,
                    severity = Severity.HIGH.name,
                    evidence = "${input.detectedCodeCount} QR codes detected simultaneously",
                    explanation = "Multiple QR symbols in one frame can indicate barcode-in-barcode masking or sticker tampering.",
                    referenceIds = listOf(16),
                )
            )
        }

        if (input.userReportedSticker) {
            findings.add(
                DetectorFinding(
                    id = "Q3",
                    family = fam,
                    title = "Physical Sticker Overlay Reported",
                    score = 0.74,
                    confidence = 0.88,
                    severity = Severity.HIGH.name,
                    evidence = "User marked physical QR sticker over existing sign/poster",
                    explanation = "Attackers frequently paste malicious QR stickers over legitimate parking, banking, or restaurant codes.",
                    referenceIds = listOf(13, 15),
                )
            )
        }

        if (input.rawPayload.length > 260) {
            findings.add(
                DetectorFinding(
                    id = "Q4",
                    family = fam,
                    title = "High-Density / Oversized QR Payload",
                    score = 0.35,
                    confidence = 0.75,
                    severity = Severity.LOW.name,
                    evidence = "length=${input.rawPayload.length} chars",
                    explanation = "Abnormally long QR payloads increase visual density and can hide encoded redirects.",
                    referenceIds = listOf(14),
                )
            )
        }

        val pctCount = Regex("%[0-9A-Fa-f]{2}").findAll(input.rawPayload).count()
        val hasZeroWidth = input.rawPayload.any { it in '\u200B'..'\u200F' || it in '\u202A'..'\u202E' }
        val hasBase64Blob = Regex("base64,[A-Za-z0-9+/=]{24,}", RegexOption.IGNORE_CASE).containsMatchIn(input.rawPayload)
        if (pctCount >= 6 || hasZeroWidth || hasBase64Blob) {
            findings.add(
                DetectorFinding(
                    id = "Q5",
                    family = fam,
                    title = "Payload Obfuscation / Hidden Characters",
                    score = if (hasZeroWidth || hasBase64Blob) 0.78 else 0.52,
                    confidence = 0.90,
                    severity = Severity.HIGH.name,
                    evidence = "percentEncoded=$pctCount, zeroWidth=$hasZeroWidth, base64=$hasBase64Blob",
                    explanation = "Payload uses heavy encoding, invisible control characters, or embedded Base64 blobs.",
                    referenceIds = listOf(12, 14),
                )
            )
        }

        if (parsed.payloadType == PayloadType.WIFI) {
            val rawUpper = input.rawPayload.uppercase(Locale.ROOT)
            val isOpen = rawUpper.contains("T:NOPASS") || !rawUpper.contains("T:")
            val isWep = rawUpper.contains("T:WEP")
            val isHidden = rawUpper.contains("H:TRUE")
            val ssid = Regex("S:([^;]+)").find(input.rawPayload)?.groupValues?.getOrNull(1) ?: ""
            val brandSsid = brands.keys.any { ssid.lowercase(Locale.ROOT).contains(it) }
            if (isOpen || isWep || isHidden || brandSsid) {
                findings.add(
                    DetectorFinding(
                        id = "Q6",
                        family = fam,
                        title = "Unsafe Wi-Fi Configuration QR",
                        score = when {
                            isOpen && brandSsid -> 0.85
                            isOpen || isWep -> 0.62
                            else -> 0.45
                        },
                        confidence = 0.92,
                        severity = if (isOpen) Severity.HIGH.name else Severity.MEDIUM.name,
                        evidence = "SSID='$ssid', open=$isOpen, wep=$isWep, hidden=$isHidden",
                        explanation = "Joining an unencrypted or lookalike Wi-Fi network enables traffic interception. QRShield never auto-joins.",
                        referenceIds = listOf(13, 14),
                    )
                )
            }
        }

        if (parsed.payloadType == PayloadType.PAYMENT_UPI || parsed.payloadType == PayloadType.PAYMENT_CRYPTO) {
            val hasPrefilledAmt = Regex("([?&](am|amount)=[0-9.]+)", RegexOption.IGNORE_CASE).containsMatchIn(input.rawPayload)
            findings.add(
                DetectorFinding(
                    id = "Q7",
                    family = fam,
                    title = "Payment URI Verification Required",
                    score = if (hasPrefilledAmt) 0.56 else 0.36,
                    confidence = 0.88,
                    severity = Severity.MEDIUM.name,
                    evidence = "type=${parsed.payloadType.label}, prefilledAmount=$hasPrefilledAmt",
                    explanation = "Payment QRs can prefill an attacker's payee address/VPA or lock a deceptive transfer amount.",
                    referenceIds = listOf(13, 15),
                )
            )
        }

        if (parsed.payloadType == PayloadType.SMS || parsed.payloadType == PayloadType.TEL) {
            val lower = input.rawPayload.lowercase(Locale.ROOT)
            val hasLure = lureKeywords.any { lower.contains(it) } || lower.contains("bank") || lower.contains("prize")
            if (hasLure || parsed.payloadType == PayloadType.SMS) {
                findings.add(
                    DetectorFinding(
                        id = "Q8",
                        family = fam,
                        title = "Premium / Phishing SMS or Call Trigger",
                        score = if (hasLure) 0.68 else 0.42,
                        confidence = 0.85,
                        severity = Severity.MEDIUM.name,
                        evidence = "payload=${parsed.defangedDisplay}",
                        explanation = "SMS/tel QR codes can trigger premium-rate messages or social-engineering hotlines.",
                        referenceIds = listOf(13, 14),
                    )
                )
            }
        }
    }

    /** Ref [1], [2], [3], [4], [11], [12], [34], [40] */
    private fun runFamilyB(
        parsed: ParsedPayload,
        input: DetectionInput,
        brands: Map<String, Set<String>>,
        findings: MutableList<DetectorFinding>,
    ) {
        val fam = EvidenceFamily.LEXICAL.name
        val host = parsed.host
        val fullLower = parsed.rawPayload.lowercase(Locale.ROOT)

        if (parsed.rawPayload.length > 90) {
            val s = if (parsed.rawPayload.length > 140) 0.55 else 0.34
            findings.add(
                DetectorFinding(
                    id = "L1",
                    family = fam,
                    title = "Abnormally Long URL",
                    score = s,
                    confidence = 0.80,
                    severity = Severity.LOW.name,
                    evidence = "${parsed.rawPayload.length} characters",
                    explanation = "Long URLs push the true domain off narrow mobile screens.",
                    referenceIds = listOf(1, 2, 34),
                )
            )
        }

        val subLabels = if (parsed.subdomain.isEmpty()) 0 else parsed.subdomain.split('.').size
        if (subLabels >= 3) {
            findings.add(
                DetectorFinding(
                    id = "L2",
                    family = fam,
                    title = "Excessive Subdomain Depth",
                    score = min(0.75, 0.30 + subLabels * 0.12),
                    confidence = 0.88,
                    severity = Severity.MEDIUM.name,
                    evidence = "subdomainDepth=$subLabels (${parsed.subdomain})",
                    explanation = "Deeply nested subdomains mimic legitimate corporate hierarchies while hiding the true registrable domain.",
                    referenceIds = listOf(2, 3),
                )
            )
        }

        if (!parsed.userInfo.isNullOrEmpty()) {
            findings.add(
                DetectorFinding(
                    id = "L3",
                    family = fam,
                    title = "'@' Authority Confusion Trick",
                    score = 0.88,
                    confidence = 0.96,
                    severity = Severity.CRITICAL.name,
                    evidence = "userinfo='${parsed.userInfo}' before '@$host'",
                    explanation = "Text before '@' is treated as credentials while the browser connects to '$host'.",
                    referenceIds = listOf(3),
                )
            )
        }

        val isIpv4 = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$").matches(host)
        val isNumericOrHex = Regex("^(0x[0-9a-f]+|\\d{7,12}|0[0-7]+(\\.0?[0-7]+){3})$", RegexOption.IGNORE_CASE).matches(host)
        if (isIpv4 || isNumericOrHex || host.contains(':')) {
            findings.add(
                DetectorFinding(
                    id = "L4",
                    family = fam,
                    title = "Raw IP / Obfuscated Numeric Host",
                    score = 0.84,
                    confidence = 0.95,
                    severity = Severity.HIGH.name,
                    evidence = "host='$host'",
                    explanation = "Legitimate consumer services rarely serve QR landing pages directly via raw IPv4, IPv6, hex, or integer hosts.",
                    referenceIds = listOf(3, 13),
                )
            )
        }

        if (parsed.port != null && parsed.port != 80 && parsed.port != 443) {
            findings.add(
                DetectorFinding(
                    id = "L5",
                    family = fam,
                    title = "Non-Standard Network Port",
                    score = 0.58,
                    confidence = 0.88,
                    severity = Severity.MEDIUM.name,
                    evidence = "port=:${parsed.port}",
                    explanation = "Services listening on non-standard ports often indicate ad-hoc phishing kits.",
                    referenceIds = listOf(1, 2),
                )
            )
        }

        val hostNoDots = host.replace(".", "")
        if (hostNoDots.isNotEmpty()) {
            val hyphens = host.count { it == '-' }
            val digits = host.count { it.isDigit() }
            if (hyphens >= 3 || (digits.toDouble() / hostNoDots.length) > 0.35) {
                findings.add(
                    DetectorFinding(
                        id = "L6",
                        family = fam,
                        title = "High Hyphen / Digit Density in Domain",
                        score = 0.50,
                        confidence = 0.82,
                        severity = Severity.MEDIUM.name,
                        evidence = "hyphens=$hyphens, digits=$digits",
                        explanation = "Combo-squatted phishing domains frequently chain multiple hyphens or digits.",
                        referenceIds = listOf(11, 34),
                    )
                )
            }
        }

        val matchedKeywords = lureKeywords.filter { kw ->
            parsed.subdomain.contains(kw) || parsed.path.lowercase(Locale.ROOT).contains(kw) ||
                (parsed.registrableDomain.contains(kw) && parsed.registrableDomain !in trancoCompactSet)
        }
        if (matchedKeywords.isNotEmpty()) {
            findings.add(
                DetectorFinding(
                    id = "L7",
                    family = fam,
                    title = "Credential / Urgency Lure Keywords",
                    score = min(0.75, 0.28 + matchedKeywords.size * 0.14),
                    confidence = 0.84,
                    severity = if (matchedKeywords.size >= 2) Severity.HIGH.name else Severity.MEDIUM.name,
                    evidence = "keywords=${matchedKeywords.take(5).joinToString(", ")}",
                    explanation = "URL embeds authentication or urgency keywords commonly seen in credential harvesting.",
                    referenceIds = listOf(2, 3, 34),
                )
            )
        }

        val tld = host.substringAfterLast('.', "")
        if (tld in highRiskTlds) {
            findings.add(
                DetectorFinding(
                    id = "L8",
                    family = fam,
                    title = "High-Abuse Top-Level Domain (.$tld)",
                    score = 0.54,
                    confidence = 0.82,
                    severity = Severity.MEDIUM.name,
                    evidence = "tld=.$tld",
                    explanation = "The '.$tld' TLD exhibits elevated phishing abuse rates in empirical domain studies.",
                    referenceIds = listOf(18, 24),
                )
            )
        }

        val sld = parsed.registrableDomain.substringBefore('.')
        if (sld.length >= 10) {
            val entropy = shannonEntropy(sld)
            if (entropy >= 3.65) {
                findings.add(
                    DetectorFinding(
                        id = "L9",
                        family = fam,
                        title = "High Domain Entropy (DGA-Like)",
                        score = min(0.72, 0.38 + (entropy - 3.6) * 0.4),
                        confidence = 0.80,
                        severity = Severity.MEDIUM.name,
                        evidence = "Shannon entropy=${"%.2f".format(entropy)} bits/char on '$sld'",
                        explanation = "Randomized character distributions suggest algorithmically generated or disposable domains.",
                        referenceIds = listOf(40),
                    )
                )
            }
        }

        // L10: Brand in SUBDOMAIN (always suspicious if not official), or in path ONLY if paired with credential path tokens (R1: no benign path false positives!)
        val subLower = parsed.subdomain.lowercase(Locale.ROOT)
        val pathLower = parsed.path.lowercase(Locale.ROOT)
        val pathHasCredToken = credentialPathTokens.any { pathLower.contains(it) }
        val spoofedBrand = brands.entries.firstOrNull { (brand, officialDomains) ->
            val notOfficial = parsed.registrableDomain !in officialDomains
            val inSubdomain = subLower.contains(brand)
            val inCredPath = pathLower.contains(brand) && pathHasCredToken
            notOfficial && (inSubdomain || inCredPath)
        }
        if (spoofedBrand != null) {
            findings.add(
                DetectorFinding(
                    id = "L10",
                    family = fam,
                    title = "Brand Impersonation in Subdomain/Credential Path",
                    score = 0.84,
                    confidence = 0.94,
                    severity = Severity.CRITICAL.name,
                    evidence = "Brand '${spoofedBrand.key}' placed outside official domains of '${parsed.registrableDomain}'",
                    explanation = "Placing a trusted brand name in a subdomain or login path deceives mobile users while routing to an unrelated domain.",
                    referenceIds = listOf(3, 4),
                )
            )
        }

        if (parsed.confusableSpans.isNotEmpty() || parsed.punycodeHost.contains("xn--")) {
            val codePoints = parsed.confusableSpans.joinToString(", ") { "${it.codePointHex} (${it.scriptName} -> '${it.lookalikeAscii}')" }
            findings.add(
                DetectorFinding(
                    id = "L11",
                    family = fam,
                    title = "IDN Homograph / Confusable Characters",
                    score = 0.90,
                    confidence = 0.96,
                    severity = Severity.CRITICAL.name,
                    evidence = if (codePoints.isNotEmpty()) codePoints else "punycode=${parsed.punycodeHost}",
                    explanation = "Domain contains non-Latin or confusable Unicode characters designed to visually impersonate a trusted domain.",
                    referenceIds = listOf(12),
                )
            )
        }

        if (sld.length >= 4 && parsed.registrableDomain !in trancoCompactSet) {
            val typoMatch = findTyposquatMatch(sld, parsed.registrableDomain, brands)
            if (typoMatch != null) {
                findings.add(
                    DetectorFinding(
                        id = "L12",
                        family = fam,
                        title = "Typosquatting / Combosquatting Lookalike",
                        score = 0.86,
                        confidence = 0.93,
                        severity = Severity.CRITICAL.name,
                        evidence = "'${parsed.registrableDomain}' mimics protected brand '${typoMatch.first}' (${typoMatch.second})",
                        explanation = "Domain closely imitates a protected brand using character edits, visual substitutions (e.g. rn->m), or deceptive suffixes.",
                        referenceIds = listOf(11),
                    )
                )
            }
        }

        val isShortener = parsed.registrableDomain in shortenerDomains
        val hasOpenRedirect = parsed.query.split('&').any { param ->
            val k = param.substringBefore('=').lowercase(Locale.ROOT)
            val v = param.substringAfter('=', "").lowercase(Locale.ROOT)
            k in openRedirectParams && (v.startsWith("http") || v.startsWith("//") || v.contains("%2f%2f"))
        }
        if (isShortener || hasOpenRedirect) {
            val score = when {
                isShortener && input.policy.blockShorteners -> 0.78
                hasOpenRedirect -> 0.72
                else -> 0.48
            }
            findings.add(
                DetectorFinding(
                    id = "L13",
                    family = fam,
                    title = if (isShortener) "Opaque URL Shortener" else "Open-Redirect Query Parameter",
                    score = score,
                    confidence = 0.92,
                    severity = if (hasOpenRedirect || input.policy.blockShorteners) Severity.HIGH.name else Severity.MEDIUM.name,
                    evidence = if (isShortener) "shortener=${parsed.registrableDomain}" else "redirect parameter in query",
                    explanation = "URL shorteners and open-redirect parameters conceal the final landing page until after the victim taps.",
                    referenceIds = listOf(13, 24),
                )
            )
        }

        if (pathLower.contains("/wp-includes/") || pathLower.contains("/owa/auth") ||
            (pathLower.endsWith(".php") && lureKeywords.any { pathLower.contains(it) })
        ) {
            findings.add(
                DetectorFinding(
                    id = "L14",
                    family = fam,
                    title = "Phishing Kit Path Mimicry",
                    score = 0.56,
                    confidence = 0.82,
                    severity = Severity.MEDIUM.name,
                    evidence = "path=${parsed.path}",
                    explanation = "Path structure resembles compromised CMS folders or static phishing kit entrypoints.",
                    referenceIds = listOf(4, 5),
                )
            )
        }

        if (parsed.path.contains("//") || host.contains("..")) {
            findings.add(
                DetectorFinding(
                    id = "L15",
                    family = fam,
                    title = "Path / Host Structural Anomaly",
                    score = 0.45,
                    confidence = 0.86,
                    severity = Severity.LOW.name,
                    evidence = "Repeated '//' or '..' in URI",
                    explanation = "Unusual delimiter repetition can indicate open-redirect tricks or parser confusion.",
                    referenceIds = listOf(1),
                )
            )
        }

        if (fullLower.any { it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069' }) {
            findings.add(
                DetectorFinding(
                    id = "L16",
                    family = fam,
                    title = "Bidirectional Text Spoofing (RLO)",
                    score = 0.92,
                    confidence = 0.98,
                    severity = Severity.CRITICAL.name,
                    evidence = "Unicode directional override character detected",
                    explanation = "Right-to-Left override characters reverse visible text order to disguise malicious domains or file extensions.",
                    referenceIds = listOf(12),
                )
            )
        }
    }

    /** Ref [18], [24], [31] */
    private fun runFamilyC(
        parsed: ParsedPayload,
        input: DetectionInput,
        findings: MutableList<DetectorFinding>,
    ) {
        val fam = EvidenceFamily.DOMAIN.name
        val reg = parsed.registrableDomain

        if (reg in abusedHostingDomains || parsed.host.endsWith(".ngrok.io") || parsed.host.endsWith(".trycloudflare.com")) {
            val hasLure = lureKeywords.any { parsed.rawPayload.lowercase(Locale.ROOT).contains(it) }
            findings.add(
                DetectorFinding(
                    id = "D4",
                    family = fam,
                    title = "Ephemeral Tunnel / Abused Free Hosting",
                    score = if (hasLure) 0.78 else 0.48,
                    confidence = 0.90,
                    severity = if (hasLure) Severity.HIGH.name else Severity.MEDIUM.name,
                    evidence = "platform=$reg",
                    explanation = "Attackers frequently host disposable phishing pages on tunneling services and free static hosts.",
                    referenceIds = listOf(24),
                )
            )
        }

        if (reg.isNotEmpty() && reg !in trancoCompactSet && parsed.payloadType == PayloadType.URL) {
            findings.add(
                DetectorFinding(
                    id = "D5",
                    family = fam,
                    title = "Not in Compact Local Tranco Subset",
                    score = 0.14,
                    confidence = 0.55,
                    severity = Severity.INFO.name,
                    evidence = "'$reg' absent from compact on-device top-domain subset",
                    explanation = "Compact on-device domain index only (DEGRADED); absence is a weak signal alone.",
                    referenceIds = listOf(31),
                    status = DetectorStatus.DEGRADED.name,
                )
            )
        }

        if (input.priorMaliciousDomainHits == 0 && reg.isNotEmpty() && reg !in trancoCompactSet && parsed.payloadType == PayloadType.URL) {
            findings.add(
                DetectorFinding(
                    id = "D8",
                    family = fam,
                    title = "First-Seen Domain on Device",
                    score = 0.12,
                    confidence = 0.60,
                    severity = Severity.INFO.name,
                    evidence = "No prior verified safe history for '$reg'",
                    explanation = "First encounter with this domain on this device.",
                    referenceIds = listOf(18),
                )
            )
        }
    }

    /** Ref [4], [5], [13], [14] */
    private fun runFamilyG(parsed: ParsedPayload, findings: MutableList<DetectorFinding>) {
        val fam = EvidenceFamily.CONTENT.name
        val pathLower = parsed.path.lowercase(Locale.ROOT)
        val rawLower = parsed.rawPayload.lowercase(Locale.ROOT)

        // Check ONLY file extensions at the end of path/URL (never substring 'download'!)
        val matchedExt = dangerousExtensions.firstOrNull { pathLower.endsWith(it) || rawLower.contains("$it?") }
        if (matchedExt != null) {
            val isApk = matchedExt == ".apk"
            findings.add(
                DetectorFinding(
                    id = "C14",
                    family = fam,
                    title = if (isApk) "Direct Android APK Sideload Link" else "Executable Archive Download ($matchedExt)",
                    score = if (isApk) 0.94 else 0.85,
                    confidence = 0.97,
                    severity = Severity.CRITICAL.name,
                    evidence = "Direct download target ending in '$matchedExt'",
                    explanation = if (isApk) {
                        "QR points directly to an Android .apk installer outside Google Play."
                    } else {
                        "QR initiates a direct executable download ($matchedExt)."
                    },
                    referenceIds = listOf(13, 14),
                )
            )
        }

        val matchedExfil = exfilEndpoints.firstOrNull { rawLower.contains(it) }
        if (matchedExfil != null) {
            findings.add(
                DetectorFinding(
                    id = "C16",
                    family = fam,
                    title = "Known Data-Exfiltration Webhook Endpoint",
                    score = 0.90,
                    confidence = 0.95,
                    severity = Severity.CRITICAL.name,
                    evidence = "endpoint=$matchedExfil",
                    explanation = "URL targets a webhook relay frequently abused to exfiltrate stolen credentials.",
                    referenceIds = listOf(5, 24),
                )
            )
        }
    }

    private fun runFamilyJ(
        input: DetectionInput,
        parsed: ParsedPayload,
        auth: AuthenticityResult,
        findings: MutableList<DetectorFinding>,
    ) {
        val fam = EvidenceFamily.CONTEXT.name
        if (input.priorMaliciousDomainHits > 0) {
            findings.add(
                DetectorFinding(
                    id = "X2",
                    family = fam,
                    title = "Prior Blocked History on Domain",
                    score = 0.72,
                    confidence = 0.90,
                    severity = Severity.HIGH.name,
                    evidence = "${input.priorMaliciousDomainHits} prior risky/malicious scan(s) for '${parsed.registrableDomain}'",
                    explanation = "This domain has previously triggered security warnings or blocks in your local audit history.",
                    referenceIds = listOf(27),
                )
            )
        }
        if (input.devicePostureRisky) {
            findings.add(
                DetectorFinding(
                    id = "X5",
                    family = fam,
                    title = "Device Posture Telemetry Advisory",
                    score = 0.22,
                    confidence = 0.85,
                    severity = Severity.LOW.name,
                    evidence = input.devicePostureReason,
                    explanation = "Contextual posture indicator only; does not block benign scans by itself.",
                    referenceIds = listOf(17),
                )
            )
        }
        // N12 Authenticity finding (A0 is neutral/0; AX adds risk depending on tamper vs offline)
        when (auth.status) {
            AuthenticityStatus.AX_INVALID.name -> {
                val isOfflineOnly = auth.reason.contains("offline", ignoreCase = true) ||
                    auth.reason.contains("network", ignoreCase = true)
                findings.add(
                    DetectorFinding(
                        id = "N12_AUTH",
                        family = fam,
                        title = if (isOfflineOnly) "QR-Auth Signature Unverifiable Offline" else "QR-Auth Signature Invalid / Tampered",
                        score = if (isOfflineOnly) 0.28 else 0.72,
                        confidence = if (isOfflineOnly) 0.70 else 0.95,
                        severity = if (isOfflineOnly) Severity.LOW.name else Severity.HIGH.name,
                        evidence = auth.reason,
                        explanation = if (isOfflineOnly) {
                            "A QR-Auth signature is present, but its issuer key could not be verified offline."
                        } else {
                            "The QR-Auth Ed25519 signature failed verification (${auth.reason})."
                        },
                        referenceIds = listOf(14),
                        status = if (isOfflineOnly) DetectorStatus.DEGRADED.name else DetectorStatus.REAL.name,
                    )
                )
            }
            AuthenticityStatus.A1_VERIFIED.name, AuthenticityStatus.A2_VERIFIED_TRUSTED.name -> {
                findings.add(
                    DetectorFinding(
                        id = "N12_AUTH",
                        family = fam,
                        title = "QR-Auth Ed25519 Verified (${auth.signingDomain})",
                        score = 0.0,
                        confidence = 0.96,
                        severity = Severity.INFO.name,
                        evidence = auth.reason,
                        explanation = "Cryptographically authorized by ${auth.signingDomain}. Authorization never overrides malicious content checks.",
                        referenceIds = listOf(14),
                        status = DetectorStatus.REAL.name,
                    )
                )
            }
        }
    }

    private fun buildAttackChain(
        input: DetectionInput,
        parsed: ParsedPayload,
        findings: List<DetectorFinding>,
        verdict: Verdict,
        policyAction: PolicyAction,
        auth: AuthenticityResult,
    ): List<AttackChainStep> {
        return listOf(
            AttackChainStep(
                stage = "1. QR Capture (${input.source.label})",
                detail = if (input.detectedCodeCount > 1) {
                    "${input.detectedCodeCount} QR symbols decoded; sticker=${input.userReportedSticker}"
                } else {
                    "Decoded ${parsed.payloadType.label} without auto-launching"
                },
                mitreTag = "T1204",
                status = if (input.detectedCodeCount > 1 || input.userReportedSticker) "SUSPICIOUS" else "OK",
            ),
            AttackChainStep(
                stage = "2. RFC 3986 / IDNA & N12 QR-Auth",
                detail = "Domain: ${parsed.registrableDomain.ifEmpty { parsed.scheme.ifEmpty { "plain" } }} · Auth: ${auth.status}",
                mitreTag = "T1566.002",
                status = if (findings.any { it.id in setOf("L11", "L12", "L3", "L10", "Q1") }) "ALERT" else "OK",
            ),
            AttackChainStep(
                stage = "3. Rule-Based Multi-Family Fusion",
                detail = "${findings.count { it.status != DetectorStatus.DISABLED.name && it.score > 0.2 }} active signal(s) (uncalibrated)",
                mitreTag = "T1566",
                status = verdict.label,
            ),
            AttackChainStep(
                stage = "4. Policy & N13 Safe-Open Gate",
                detail = "Role=${input.policy.role}, Action=${policyAction.label} (re-checks on open)",
                mitreTag = "DEFENSE",
                status = policyAction.label,
            ),
        )
    }

    private fun findTyposquatMatch(
        sld: String,
        registrableDomain: String,
        brands: Map<String, Set<String>>,
    ): Pair<String, String>? {
        val normalizedVisual = sld
            .replace("0", "o")
            .replace("1", "l")
            .replace("vv", "w")
            .replace("rn", "m")

        for ((brand, official) in brands) {
            if (registrableDomain in official) continue
            if (sld.contains(brand) && sld != brand) {
                return brand to "combosquatting"
            }
            if (normalizedVisual == brand && sld != brand) {
                return brand to "visual character substitution"
            }
            if (normalizedVisual.contains(brand) && sld != brand) {
                return brand to "visual combosquatting"
            }
            val maxDist = if (brand.length >= 6) 2 else 1
            val dist = damerauLevenshtein(sld, brand)
            if (dist in 1..maxDist) {
                return brand to "edit distance $dist"
            }
        }
        return null
    }

    fun damerauLevenshtein(a: String, b: String): Int {
        val m = a.length
        val n = b.length
        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in 0..m) dp[i][0] = i
        for (j in 0..n) dp[0][j] = j
        for (i in 1..m) {
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var best = min(min(dp[i - 1][j] + 1, dp[i][j - 1] + 1), dp[i - 1][j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    best = min(best, dp[i - 2][j - 2] + cost)
                }
                dp[i][j] = best
            }
        }
        return dp[m][n]
    }

    fun shannonEntropy(input: String): Double {
        if (input.isEmpty()) return 0.0
        val counts = mutableMapOf<Char, Int>()
        for (c in input) counts[c] = (counts[c] ?: 0) + 1
        var entropy = 0.0
        val len = input.length.toDouble()
        for (count in counts.values) {
            val p = count / len
            entropy -= p * (ln(p) / ln(2.0))
        }
        return entropy
    }

    private fun matchesAnyPattern(parsed: ParsedPayload, patterns: List<String>): String? {
        if (patterns.isEmpty()) return null
        val target = parsed.host.ifEmpty { parsed.rawPayload }.lowercase(Locale.ROOT)
        for (pattern in patterns) {
            val clean = pattern.trim().lowercase(Locale.ROOT)
            if (clean.isEmpty()) continue
            if (clean.startsWith("*.")) {
                val suffix = clean.removePrefix("*.")
                if (target == suffix || target.endsWith(".$suffix")) return pattern
            } else if (target == clean || parsed.registrableDomain == clean || parsed.rawPayload.equals(pattern, ignoreCase = true)) {
                return pattern
            }
        }
        return null
    }

    fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
