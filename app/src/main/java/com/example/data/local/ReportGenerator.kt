package com.example.data.local

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.detection.AttackChainStep
import com.example.detection.AuthenticityResult
import com.example.detection.DetectionEngine
import com.example.detection.DetectorFinding
import com.example.detection.FamilyScore
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Serializable
data class SignedReportManifest(
    val reportFormat: String = "QRShield-Signed-Report-v2.5",
    val scanId: String,
    val generatedAtIso: String,
    val isDemo: Boolean = false,
    val verdict: String,
    val riskScore: Int,
    val confidence: Double,
    val calibrationMode: String = "none",
    val policyAction: String,
    val defangedTarget: String,
    val payloadSha256: String,
    val modelVersion: String,
    val ruleVersion: String,
    val policyVersion: String,
    val hardRuleTriggered: String?,
    val toctouStatus: String = "NOT_CHECKED",
    val authenticity: AuthenticityResult = AuthenticityResult(),
    val findings: List<DetectorFinding>,
    val familyScores: List<FamilyScore>,
    val attackChain: List<AttackChainStep>,
    val verdictHistory: List<String> = emptyList(),
)

@Serializable
data class SignedInvestigationReport(
    val manifestJson: String,
    val manifestSha256: String,
    val kid: String,
    val signatureB64: String,
    val publicKeyB64: String,
    val signatureValid: Boolean,
    val authenticityVerified: Boolean,
)

data class ExportedReportFiles(
    val signedReport: SignedInvestigationReport,
    val jsonFile: File,
    val jsonUri: Uri,
    val htmlFile: File,
)

object ReportGenerator {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    fun generateAndSign(
        context: Context,
        scan: ScanEntity,
        historyEntries: List<VerdictHistoryEntity> = emptyList(),
    ): ExportedReportFiles {
        val findings = runCatching { json.decodeFromString<List<DetectorFinding>>(scan.findingsJson) }.getOrDefault(emptyList())
        val families = runCatching { json.decodeFromString<List<FamilyScore>>(scan.familyScoresJson) }.getOrDefault(emptyList())
        val chain = runCatching { json.decodeFromString<List<AttackChainStep>>(scan.attackChainJson) }.getOrDefault(emptyList())
        val auth = runCatching { json.decodeFromString<AuthenticityResult>(scan.authenticityJson) }.getOrDefault(AuthenticityResult())

        val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        val historyLines = historyEntries.map {
            "${isoFmt.format(Date(it.timestampMillis))} · ${it.checkType}: ${it.verdict} (${it.riskScore}/100) — ${it.driftSummary}"
        }

        val manifest = SignedReportManifest(
            scanId = scan.scanId,
            generatedAtIso = isoFmt.format(Date(scan.timestampMillis)),
            isDemo = scan.isDemo,
            verdict = scan.verdict,
            riskScore = scan.riskScore,
            confidence = scan.confidence,
            calibrationMode = scan.calibrationMode,
            policyAction = scan.policyAction,
            defangedTarget = scan.defangedDisplay,
            payloadSha256 = scan.payloadSha256,
            modelVersion = scan.modelVersion,
            ruleVersion = scan.ruleVersion,
            policyVersion = scan.policyVersion,
            hardRuleTriggered = scan.hardRuleTriggered,
            toctouStatus = scan.toctouStatus,
            authenticity = auth,
            findings = findings,
            familyScores = families,
            attackChain = chain,
            verdictHistory = historyLines,
        )

        val manifestJson = json.encodeToString(SignedReportManifest.serializer(), manifest)
        val manifestSha = DetectionEngine.sha256Hex(manifestJson)
        val (sigHex, pubHex, kid) = CryptoAuditManager.signManifest(manifestJson)
        val verifyRes = CryptoAuditManager.verifyManifestWithKeyMode(
            manifestJson = manifestJson,
            signatureHex = sigHex,
            kid = kid,
            suppliedPublicKeyHex = pubHex,
            allowUnpinnedIntegrityCheck = false,
        )

        val signedReport = SignedInvestigationReport(
            manifestJson = manifestJson,
            manifestSha256 = manifestSha,
            kid = kid,
            signatureB64 = sigHex,
            publicKeyB64 = pubHex,
            signatureValid = verifyRes.isIntegrityOnlyValid,
            authenticityVerified = verifyRes.isAuthenticityValid,
        )

        val reportsDir = File(context.cacheDir, "reports").apply { mkdirs() }
        val jsonFile = File(reportsDir, "qrshield_report_${scan.scanId.take(8)}.json")
        jsonFile.writeText(json.encodeToString(SignedInvestigationReport.serializer(), signedReport))

        val htmlFile = File(reportsDir, "qrshield_report_${scan.scanId.take(8)}.html")
        htmlFile.writeText(buildHtmlReport(manifest, signedReport))

        val jsonUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            jsonFile,
        )

        return ExportedReportFiles(
            signedReport = signedReport,
            jsonFile = jsonFile,
            jsonUri = jsonUri,
            htmlFile = htmlFile,
        )
    }

    fun verifyReport(report: SignedInvestigationReport, allowUnpinnedIntegrityCheck: Boolean = false): ReportVerifyResult {
        val recomputedSha = DetectionEngine.sha256Hex(report.manifestJson)
        if (recomputedSha != report.manifestSha256) {
            return ReportVerifyResult(
                isAuthenticityValid = false,
                isIntegrityOnlyValid = false,
                kid = report.kid,
                message = "Manifest SHA-256 mismatch (tampered JSON)",
            )
        }
        return CryptoAuditManager.verifyManifestWithKeyMode(
            manifestJson = report.manifestJson,
            signatureHex = report.signatureB64,
            kid = report.kid,
            suppliedPublicKeyHex = report.publicKeyB64,
            allowUnpinnedIntegrityCheck = allowUnpinnedIntegrityCheck,
        )
    }

    private fun escapeHtml(input: String): String = input
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")

    private fun buildHtmlReport(m: SignedReportManifest, r: SignedInvestigationReport): String {
        val findingsRows = m.findings.joinToString("\n") { f ->
            "<tr><td>${escapeHtml(f.id)}</td><td>${escapeHtml(f.status)}</td><td>${escapeHtml(f.family)}</td><td>${escapeHtml(f.title)}</td><td>${"%.2f".format(f.score)}</td><td>${escapeHtml(f.evidence)}</td></tr>"
        }
        val historyItems = if (m.verdictHistory.isEmpty()) {
            "<li>No open-time re-checks recorded yet</li>"
        } else {
            m.verdictHistory.joinToString("") { "<li>${escapeHtml(it)}</li>" }
        }
        return """
            <!DOCTYPE html>
            <html lang="en">
            <head><meta charset="utf-8"><title>QRShield Report ${escapeHtml(m.scanId.take(8))}</title>
            <style>body{font-family:system-ui,sans-serif;background:#070A12;color:#E8EDF7;padding:24px;}
            .card{background:#0D121F;border:1px solid #1E293B;border-radius:12px;padding:16px;margin-bottom:16px;}
            code{font-family:monospace;color:#22D3EE;} table{width:100%;border-collapse:collapse;}
            th,td{border:1px solid #1E293B;padding:8px;text-align:left;font-size:13px;}</style></head>
            <body>
            <h1>QRShield Signed Investigation Report</h1>
            <div class="card">
              <p><strong>Verdict:</strong> ${escapeHtml(m.verdict)} (Risk ${m.riskScore}/100, Calibration: ${escapeHtml(m.calibrationMode)}, Action: ${escapeHtml(m.policyAction)})</p>
              <p><strong>Demo Fixture:</strong> ${m.isDemo} · <strong>N13 TOCTOU Status:</strong> ${escapeHtml(m.toctouStatus)}</p>
              <p><strong>N12 Authenticity:</strong> ${escapeHtml(m.authenticity.status)} — ${escapeHtml(m.authenticity.reason)}</p>
              <p><strong>Defanged Target (Non-Clickable):</strong> <code>${escapeHtml(m.defangedTarget)}</code></p>
              <p><strong>Payload SHA-256:</strong> <code>${escapeHtml(m.payloadSha256)}</code></p>
              <p><strong>Signature Status (kid=${escapeHtml(r.kid)}):</strong> ${if (r.authenticityVerified) "AUTHENTICITY VERIFIED (PINNED)" else "INVALID"}</p>
            </div>
            <div class="card">
              <h2>Detectors (REAL / DEGRADED / DISABLED)</h2>
              <table><tr><th>ID</th><th>Status</th><th>Family</th><th>Finding</th><th>Score</th><th>Evidence</th></tr>$findingsRows</table>
            </div>
            <div class="card">
              <h2>Verdict & Open-Time History (N13)</h2>
              <ul>$historyItems</ul>
            </div>
            <div class="card">
              <h2>Cryptographic Integrity</h2>
              <p><strong>Manifest SHA-256:</strong> <code>${escapeHtml(r.manifestSha256)}</code></p>
              <p><strong>Signature:</strong> <code>${escapeHtml(r.signatureB64.take(64))}...</code></p>
            </div>
            </body></html>
        """.trimIndent()
    }
}
