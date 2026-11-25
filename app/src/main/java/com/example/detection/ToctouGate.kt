package com.example.detection

import com.example.network.HttpFetchConfig
import com.example.network.SsrfSafeHttpClient
import java.util.Locale

/**
 * N13: TOCTOU Safe-Open Gate.
 * Re-fetches the destination within a 3-second budget via SsrfSafeHttpClient, extracts live
 * structural signals (final domain, TLS cert SHA-256, form actions, password fields, DOM tag hash),
 * and compares against the scan-time snapshot to catch late-weaponized or cloaked pages.
 */
object ToctouGate {

    private val formActionRegex = Regex("<form\\b[^>]*\\baction\\s*=\\s*['\"]?([^'\"\\s>]+)", RegexOption.IGNORE_CASE)
    private val passwordInputRegex = Regex("<input\\b[^>]*\\btype\\s*=\\s*['\"]?password['\"]?", RegexOption.IGNORE_CASE)
    private val tagRegex = Regex("</?([a-zA-Z0-9]+)\\b[^>]*>")

    fun captureSnapshot(
        url: String,
        config: HttpFetchConfig = HttpFetchConfig(timeoutMs = 3000),
    ): PageSnapshot {
        val resp = SsrfSafeHttpClient.fetch(url, config)
        val parsedFinal = PayloadParser.parse(resp.finalUrl)
        val actions = formActionRegex.findAll(resp.bodyText)
            .map { it.groupValues[1].trim() }
            .distinct()
            .toList()
        val hasPassword = passwordInputRegex.containsMatchIn(resp.bodyText)
        val domSkeleton = tagRegex.findAll(resp.bodyText)
            .take(500)
            .joinToString(">") { it.groupValues[1].lowercase(Locale.ROOT) }
        val domHash = DetectionEngine.sha256Hex(domSkeleton)

        return PageSnapshot(
            finalUrl = resp.finalUrl,
            finalRegistrableDomain = parsedFinal.registrableDomain.ifEmpty { parsedFinal.host },
            tlsCertSha256 = resp.tlsCertSha256,
            formActions = actions,
            hasPasswordField = hasPassword,
            domStructuralHash = domHash,
            redirectChain = resp.redirectChain,
            capturedAtMillis = System.currentTimeMillis(),
        )
    }

    fun evaluateOpenTimeGate(
        scanTimeUrl: String,
        scanTimeSnapshot: PageSnapshot?,
        config: HttpFetchConfig = HttpFetchConfig(timeoutMs = 3000),
    ): DriftDiff {
        val liveResult = runCatching { captureSnapshot(scanTimeUrl, config) }
        if (liveResult.isFailure) {
            val reason = liveResult.exceptionOrNull()?.message ?: "Timeout / network failure"
            return DriftDiff(
                hasDrift = false,
                timedOutOrFailed = true,
                summary = "Open-time re-check could not finish within budget ($reason). Fail-closed to WARN.",
                changes = listOf("Re-check error: $reason"),
                beforeSnapshot = scanTimeSnapshot,
                afterSnapshot = null,
            )
        }

        val after = liveResult.getOrThrow()
        val parsedScanUrl = PayloadParser.parse(scanTimeUrl)
        val baseline = scanTimeSnapshot ?: PageSnapshot(
            finalUrl = scanTimeUrl,
            finalRegistrableDomain = parsedScanUrl.registrableDomain.ifEmpty { parsedScanUrl.host },
            tlsCertSha256 = null,
            formActions = emptyList(),
            hasPasswordField = false,
            domStructuralHash = "",
            redirectChain = listOf(scanTimeUrl),
        )

        val changes = mutableListOf<String>()
        if (baseline.finalRegistrableDomain.isNotEmpty() &&
            after.finalRegistrableDomain.isNotEmpty() &&
            !baseline.finalRegistrableDomain.equals(after.finalRegistrableDomain, ignoreCase = true)
        ) {
            changes.add("Final domain drifted: ${baseline.finalRegistrableDomain} -> ${after.finalRegistrableDomain}")
        }

        if (baseline.tlsCertSha256 != null &&
            after.tlsCertSha256 != null &&
            baseline.tlsCertSha256 != after.tlsCertSha256
        ) {
            changes.add("TLS certificate changed: ${baseline.tlsCertSha256.take(12)} -> ${after.tlsCertSha256.take(12)}")
        }

        if (!baseline.hasPasswordField && after.hasPasswordField) {
            changes.add("Credential input (<input type=password>) appeared after scan")
        }

        val newCrossOriginActions = after.formActions.filter { act ->
            act !in baseline.formActions &&
                (act.startsWith("http://", true) || act.startsWith("https://", true)) &&
                !PayloadParser.parse(act).registrableDomain.equals(after.finalRegistrableDomain, ignoreCase = true)
        }
        if (newCrossOriginActions.isNotEmpty()) {
            changes.add("Cross-origin form action appeared: ${newCrossOriginActions.joinToString(", ")}")
        }

        if (scanTimeSnapshot != null &&
            baseline.domStructuralHash.isNotEmpty() &&
            after.domStructuralHash.isNotEmpty() &&
            baseline.domStructuralHash != after.domStructuralHash
        ) {
            changes.add("DOM structure hash changed (${baseline.domStructuralHash.take(10)} -> ${after.domStructuralHash.take(10)})")
        }

        if (after.redirectChain.size > baseline.redirectChain.size + 1) {
            changes.add("Redirect chain expanded (${baseline.redirectChain.size} -> ${after.redirectChain.size} hops)")
        }

        return DriftDiff(
            hasDrift = changes.isNotEmpty(),
            timedOutOrFailed = false,
            summary = if (changes.isNotEmpty()) {
                "This page changed since you scanned it (${changes.size} drift signal(s))."
            } else {
                "Open-time re-check passed: no significant drift detected."
            },
            changes = changes,
            beforeSnapshot = scanTimeSnapshot,
            afterSnapshot = after,
        )
    }
}
