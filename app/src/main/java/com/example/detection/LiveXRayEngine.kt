package com.example.detection

import android.graphics.Bitmap
import android.graphics.RectF
import com.example.R
import kotlin.math.max
import kotlin.math.min

data class LiveXRayBadge(
    val payloadSha256: String,
    val rawPayload: String,
    val verdict: Verdict,
    val riskScore: Int,
    val reasonResId: Int,
    val displayLabel: String,
    val normalizedBox: NormalizedRect,
    val framesMissed: Int,
    val lastSeenMs: Long,
)

data class LiveXRayFrameState(
    val badges: List<LiveXRayBadge> = emptyList(),
    val hasOverlapOrNested: Boolean = false,
    val truncatedAtCap: Boolean = false,
    val activeCodeCount: Int = 0,
)

data class LiveXRayTelemetry(
    val medianFrameMs: Long = 0L,
    val p95FrameMs: Long = 0L,
    val liveFps: Double = 0.0,
    val sampleCount: Int = 0,
    val lastDecodeCount: Int = 0,
    val lastPassSummary: String = "None",
)

/**
 * Thread-safe rolling telemetry window measuring actual live X-Ray frame durations and FPS.
 * R4: Never generates synthetic defaults — sampleCount == 0 reports unmeasured state.
 */
class LiveXRayMetricsTracker(private val windowSize: Int = 120) {
    private val durationsMs = ArrayDeque<Long>(windowSize)
    private val frameTimestampsMs = ArrayDeque<Long>(windowSize)
    private var lastDecodeCount: Int = 0
    private var lastPassSummary: String = "None"
    private var totalMeasured: Int = 0

    @Synchronized
    fun recordFrame(
        durationMs: Long,
        timestampMs: Long,
        decodedCount: Int,
        passSummary: String,
    ): LiveXRayTelemetry {
        if (durationsMs.size >= windowSize) durationsMs.removeFirst()
        durationsMs.addLast(durationMs.coerceAtLeast(0L))

        if (frameTimestampsMs.size >= windowSize) frameTimestampsMs.removeFirst()
        frameTimestampsMs.addLast(timestampMs)

        totalMeasured++
        lastDecodeCount = decodedCount
        if (passSummary.isNotBlank()) {
            lastPassSummary = passSummary
        }
        return snapshotLocked()
    }

    @Synchronized
    fun snapshot(): LiveXRayTelemetry = snapshotLocked()

    @Synchronized
    fun reset() {
        durationsMs.clear()
        frameTimestampsMs.clear()
        lastDecodeCount = 0
        lastPassSummary = "None"
        totalMeasured = 0
    }

    private fun snapshotLocked(): LiveXRayTelemetry {
        if (durationsMs.isEmpty()) return LiveXRayTelemetry()
        val sorted = durationsMs.sorted()
        val median = sorted[sorted.size / 2]
        val p95Idx = ((sorted.size - 1) * 0.95).toInt().coerceIn(0, sorted.lastIndex)
        val p95 = sorted[p95Idx]

        val latestTs = frameTimestampsMs.last()
        val windowStart = latestTs - 2500L
        val recent = frameTimestampsMs.filter { it >= windowStart }
        val fps = when {
            recent.size >= 2 -> {
                val spanMs = (recent.last() - recent.first()).coerceAtLeast(1L)
                ((recent.size - 1) * 1000.0 / spanMs).coerceIn(0.1, 120.0)
            }
            median > 0L -> (1000.0 / median).coerceAtMost(60.0)
            else -> 0.0
        }

        return LiveXRayTelemetry(
            medianFrameMs = median,
            p95FrameMs = p95,
            liveFps = fps,
            sampleCount = totalMeasured,
            lastDecodeCount = lastDecodeCount,
            lastPassSummary = lastPassSummary,
        )
    }
}

/**
 * Payload-hash stabilized multi-QR tracker for Live X-Ray Scan.
 * Smooths bounding boxes with EMA and holds transiently missed codes for up to [holdMs]
 * so floating badges never flicker across frames.
 */
class LiveXRayTracker(
    private val holdMs: Long = 550L,
    private val maxMissedFrames: Int = 3,
    private val smoothingAlpha: Float = 0.48f,
    private val maxBadges: Int = MultiPassQrDecoder.MAX_CODES_PER_FRAME,
) {
    private data class TrackedCode(
        var badge: LiveXRayBadge,
    )

    private val tracked = LinkedHashMap<String, TrackedCode>()
    private val analysisCache = LinkedHashMap<String, ScanAnalysisResult>()
    private var lastPolicySignature: String = ""

    @Synchronized
    fun onFrameDecoded(
        decodedCodes: List<DecodedQrCode>,
        nowMs: Long,
        policy: PolicySettings,
        allowlistPatterns: List<String>,
        blocklistPatterns: List<String>,
        truncatedByDecoder: Boolean = false,
    ): LiveXRayFrameState {
        val policySig = buildPolicySignature(policy, allowlistPatterns, blocklistPatterns)
        if (policySig != lastPolicySignature) {
            analysisCache.clear()
            lastPolicySignature = policySig
        }

        val cappedCodes = decodedCodes.take(maxBadges)
        val truncated = truncatedByDecoder || decodedCodes.size > maxBadges
        val overlapFromCurrent = LiveXRayGeometry.detectOverlappingOrNestedCodes(
            cappedCodes.map { it.normalizedBox }
        )

        val seenHashes = HashSet<String>(cappedCodes.size)
        for (code in cappedCodes) {
            seenHashes += code.payloadSha256
            val cacheKey = "${code.payloadSha256}|$overlapFromCurrent"
            val analysis = analysisCache[cacheKey] ?: run {
                val parsed = PayloadParser.parse(code.rawValue)
                val auth = QrAuthVerifier.verify(parsed = parsed, offlineOnly = true)
                val res = DetectionEngine.analyze(
                    DetectionInput(
                        rawPayload = code.rawValue,
                        source = ScanSource.CAMERA,
                        detectedCodeCount = if (overlapFromCurrent) cappedCodes.size.coerceAtLeast(2) else 1,
                        userReportedSticker = overlapFromCurrent,
                        isDemo = false,
                        policy = policy,
                        allowlistPatterns = allowlistPatterns,
                        blocklistPatterns = blocklistPatterns,
                        authenticity = auth,
                    )
                )
                if (analysisCache.size > 96) {
                    analysisCache.remove(analysisCache.keys.first())
                }
                analysisCache[cacheKey] = res
                res
            }

            val existing = tracked[code.payloadSha256]
            val smoothedBox = if (existing != null) {
                lerpBox(existing.badge.normalizedBox, code.normalizedBox, smoothingAlpha)
            } else {
                code.normalizedBox
            }

            val badge = LiveXRayBadge(
                payloadSha256 = code.payloadSha256,
                rawPayload = code.rawValue,
                verdict = analysis.verdict,
                riskScore = analysis.riskScore,
                reasonResId = LiveXRayReasonMapper.threeWordReasonRes(analysis),
                displayLabel = compactHostOrLabel(analysis),
                normalizedBox = smoothedBox,
                framesMissed = 0,
                lastSeenMs = nowMs,
            )
            tracked[code.payloadSha256] = TrackedCode(badge)
        }

        // Age unseen entries gracefully without dropping on single-frame misses
        val toRemove = mutableListOf<String>()
        for ((hash, entry) in tracked) {
            if (!seenHashes.contains(hash)) {
                val nextMissed = entry.badge.framesMissed + 1
                val ageMs = nowMs - entry.badge.lastSeenMs
                if (nextMissed > maxMissedFrames || ageMs > holdMs) {
                    toRemove += hash
                } else {
                    entry.badge = entry.badge.copy(framesMissed = nextMissed)
                }
            }
        }
        for (hash in toRemove) {
            tracked.remove(hash)
        }

        // Enforce 8-code cap across held + active entries (prefer live framesSeen first)
        val ordered = tracked.values
            .map { it.badge }
            .sortedWith(compareBy<LiveXRayBadge> { it.framesMissed }.thenByDescending { it.lastSeenMs })
            .take(maxBadges)

        val anyOverlap = overlapFromCurrent ||
            LiveXRayGeometry.detectOverlappingOrNestedCodes(ordered.map { it.normalizedBox })

        return LiveXRayFrameState(
            badges = ordered,
            hasOverlapOrNested = anyOverlap,
            truncatedAtCap = truncated,
            activeCodeCount = ordered.size,
        )
    }

    @Synchronized
    fun clear() {
        tracked.clear()
        analysisCache.clear()
    }

    private fun buildPolicySignature(
        policy: PolicySettings,
        allow: List<String>,
        block: List<String>,
    ): String = "${policy.role}|${policy.strictMode}|${policy.blockNonHttps}|${policy.blockShorteners}|${policy.kioskAllowlistOnly}|${allow.joinToString(",")}|${block.joinToString(",")}"

    private fun lerpBox(prev: NormalizedRect, next: NormalizedRect, alpha: Float): NormalizedRect {
        val inv = 1f - alpha
        return NormalizedRect(
            left = (prev.left * inv + next.left * alpha).coerceIn(0f, 1f),
            top = (prev.top * inv + next.top * alpha).coerceIn(0f, 1f),
            right = (prev.right * inv + next.right * alpha).coerceIn(0f, 1f),
            bottom = (prev.bottom * inv + next.bottom * alpha).coerceIn(0f, 1f),
        )
    }

    private fun compactHostOrLabel(analysis: ScanAnalysisResult): String {
        val host = analysis.parsed.punycodeHost.ifEmpty { analysis.parsed.host }
        if (host.isNotBlank()) return host.take(26)
        return analysis.parsed.defangedDisplay.take(26)
    }
}

object LiveXRayGeometry {

    /**
     * Returns true if two or more normalized QR bounding boxes overlap meaningfully
     * or one sits inside another (possible QR-over-QR sticker tampering).
     */
    fun detectOverlappingOrNestedCodes(boxes: List<NormalizedRect>): Boolean {
        if (boxes.size < 2) return false
        for (i in 0 until boxes.size) {
            val a = boxes[i]
            val areaA = ((a.right - a.left).coerceAtLeast(0f)) * ((a.bottom - a.top).coerceAtLeast(0f))
            if (areaA <= 0f) continue
            val cxA = (a.left + a.right) * 0.5f
            val cyA = (a.top + a.bottom) * 0.5f

            for (j in i + 1 until boxes.size) {
                val b = boxes[j]
                val areaB = ((b.right - b.left).coerceAtLeast(0f)) * ((b.bottom - b.top).coerceAtLeast(0f))
                if (areaB <= 0f) continue
                val cxB = (b.left + b.right) * 0.5f
                val cyB = (b.top + b.bottom) * 0.5f

                // Nested center check (one box sits inside another)
                val centerAInsideB = cxA in b.left..b.right && cyA in b.top..b.bottom
                val centerBInsideA = cxB in a.left..a.right && cyB in a.top..a.bottom
                if (centerAInsideB || centerBInsideA) return true

                val ixLeft = max(a.left, b.left)
                val iyTop = max(a.top, b.top)
                val ixRight = min(a.right, b.right)
                val iyBottom = min(a.bottom, b.bottom)
                val iw = (ixRight - ixLeft).coerceAtLeast(0f)
                val ih = (iyBottom - iyTop).coerceAtLeast(0f)
                val inter = iw * ih
                if (inter > 0f) {
                    val minArea = min(areaA, areaB)
                    val unionArea = (areaA + areaB - inter).coerceAtLeast(1e-6f)
                    if (inter / minArea >= 0.10f || inter / unionArea >= 0.04f) {
                        return true
                    }
                }
            }
        }
        return false
    }

    /**
     * Maps normalized [0..1] coordinates from an upright analyzed frame (frameW x frameH)
     * into PreviewView coordinates using PreviewView.ScaleType.FILL_CENTER geometry.
     */
    fun mapNormalizedFrameBoxToView(
        box: NormalizedRect,
        frameW: Int,
        frameH: Int,
        viewW: Float,
        viewH: Float,
    ): RectF {
        if (frameW <= 0 || frameH <= 0 || viewW <= 0f || viewH <= 0f) {
            return RectF(
                box.left * viewW,
                box.top * viewH,
                box.right * viewW,
                box.bottom * viewH,
            )
        }
        val scale = max(viewW / frameW.toFloat(), viewH / frameH.toFloat())
        val scaledW = frameW * scale
        val scaledH = frameH * scale
        val dx = (viewW - scaledW) * 0.5f
        val dy = (viewH - scaledH) * 0.5f

        val left = (box.left * scaledW + dx).coerceIn(0f, viewW)
        val top = (box.top * scaledH + dy).coerceIn(0f, viewH)
        val right = (box.right * scaledW + dx).coerceIn(left, viewW)
        val bottom = (box.bottom * scaledH + dy).coerceIn(top, viewH)
        return RectF(left, top, right, bottom)
    }

    /**
     * Rotates a software ARGB_8888 Bitmap upright in pure IntArray arithmetic (0/90/180/270),
     * avoiding ShadowLegacyBitmap matrix bugs on Robolectric while keeping live camera fast.
     */
    fun rotateUprightIfNeeded(src: Bitmap, rotationDegrees: Int): Bitmap {
        val deg = ((rotationDegrees % 360) + 360) % 360
        if (deg == 0) return src
        val w = src.width
        val h = src.height
        if (w <= 0 || h <= 0) return src
        val srcPx = IntArray(w * h)
        src.getPixels(srcPx, 0, w, 0, 0, w, h)
        return when (deg) {
            90 -> {
                val dstPx = IntArray(w * h)
                for (y in 0 until h) {
                    val dstCol = h - 1 - y
                    val srcRow = y * w
                    for (x in 0 until w) {
                        dstPx[x * h + dstCol] = srcPx[srcRow + x]
                    }
                }
                Bitmap.createBitmap(dstPx, h, w, Bitmap.Config.ARGB_8888)
            }
            180 -> {
                val dstPx = IntArray(w * h)
                val last = w * h - 1
                for (i in srcPx.indices) {
                    dstPx[last - i] = srcPx[i]
                }
                Bitmap.createBitmap(dstPx, w, h, Bitmap.Config.ARGB_8888)
            }
            270 -> {
                val dstPx = IntArray(w * h)
                for (y in 0 until h) {
                    val srcRow = y * w
                    for (x in 0 until w) {
                        val dstRow = w - 1 - x
                        dstPx[dstRow * h + y] = srcPx[srcRow + x]
                    }
                }
                Bitmap.createBitmap(dstPx, h, w, Bitmap.Config.ARGB_8888)
            }
            else -> src
        }
    }
}

object LiveXRayReasonMapper {

    fun threeWordReasonRes(analysis: ScanAnalysisResult): Int {
        val hasBlock = analysis.findings.any {
            it.id == "I5_BLOCK" && it.status != DetectorStatus.DISABLED.name
        }
        if (hasBlock) return R.string.xray_reason_blocked_rule

        if (analysis.verdict == Verdict.SAFE) {
            val hasAllow = analysis.findings.any {
                it.id == "I5_ALLOW" && it.status != DetectorStatus.DISABLED.name
            }
            if (hasAllow) return R.string.xray_reason_trusted_list

            val authStatus = analysis.authenticity.status
            if (authStatus == AuthenticityStatus.A1_VERIFIED.name ||
                authStatus == AuthenticityStatus.A2_VERIFIED_TRUSTED.name
            ) {
                return R.string.xray_reason_signed_qr
            }
            return R.string.xray_reason_looks_fine
        }

        val active = analysis.findings
            .filter { it.status != DetectorStatus.DISABLED.name && it.score > 0.0 }
            .sortedByDescending { it.score * it.confidence }

        val top = active.firstOrNull { it.id !in setOf("D5", "D8", "X5") }
            ?: active.firstOrNull()

        if (top != null) {
            return when (top.id) {
                "I5_BLOCK" -> R.string.xray_reason_blocked_rule
                "Q2", "Q3" -> R.string.xray_reason_multiple_codes
                "Q1", "Q8", "L3", "L4" -> R.string.xray_reason_dangerous_link
                "Q4", "Q5", "L1", "L2", "L5", "L7", "L15" -> R.string.xray_reason_check_carefully
                "Q6" -> R.string.xray_reason_open_wifi
                "Q7" -> R.string.xray_reason_payment_qr
                "C14" -> R.string.xray_reason_app_download
                "C16" -> R.string.xray_reason_secret_leak
                "L6", "L11", "L12", "L16" -> R.string.xray_reason_lookalike_letters
                "L10" -> R.string.xray_reason_brand_spoof
                "L13" -> R.string.xray_reason_short_link
                "L8", "L9", "L14", "D4" -> R.string.xray_reason_high_risk
                "T4" -> R.string.xray_reason_unencrypted
                "N12_AUTH" -> R.string.xray_reason_dangerous_link
                else -> when (analysis.verdict) {
                    Verdict.SAFE -> R.string.xray_reason_looks_fine
                    Verdict.RISKY -> R.string.xray_reason_check_carefully
                    Verdict.HIGHLY_MALICIOUS -> R.string.xray_reason_high_risk
                }
            }
        }

        return when (analysis.verdict) {
            Verdict.SAFE -> R.string.xray_reason_looks_fine
            Verdict.RISKY -> R.string.xray_reason_check_carefully
            Verdict.HIGHLY_MALICIOUS -> R.string.xray_reason_high_risk
        }
    }
}
