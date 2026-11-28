package com.example.detection

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock

data class DecodedShareCandidate(
    val rawPayload: String,
    val source: ScanSource,
    val detectedCountInSource: Int,
    val passUsed: String,
    val previewAnalysis: ScanAnalysisResult,
)

data class ShareIntakeOutcome(
    val candidates: List<DecodedShareCandidate>,
    val notices: List<String> = emptyList(),
    val errorMessage: String? = null,
)

/**
 * Safe, offline-first Share-to-Check intake pipeline for:
 * - ACTION_SEND (text or image MIME types)
 * - ACTION_SEND_MULTIPLE (images up to 8 per share)
 * - Gallery Photo Picker (1 or multiple images)
 * - Explicit user-triggered Clipboard read (never read in background)
 *
 * Enforces strict size (16 MB/image), count (8 images/codes), MIME, and time limits.
 */
object ShareIntakeHandler {

    const val MAX_TEXT_LENGTH = 4096
    const val MAX_BATCH_IMAGES = 8
    const val MAX_BATCH_TIME_MS = 8500L

    fun sanitizeSharedText(rawText: String?): String? {
        if (rawText.isNullOrBlank()) return null
        // Strip non-printable ASCII control chars except whitespace/tabs/newlines and cap length
        val cleaned = rawText
            .take(MAX_TEXT_LENGTH)
            .filter { ch -> ch == '\n' || ch == '\r' || ch == '\t' || ch.code >= 0x20 }
            .trim()
        return cleaned.ifEmpty { null }
    }

    fun extractStreamUris(intent: Intent): List<Uri> {
        val out = mutableListOf<Uri>()
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                if (uri != null) out += uri
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val list: ArrayList<Uri>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                if (!list.isNullOrEmpty()) out.addAll(list)
            }
        }
        if (out.isEmpty() && intent.clipData != null) {
            val clip = intent.clipData!!
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i).uri?.let { out += it }
            }
        }
        return out.distinct()
    }

    /**
     * Explicit, foreground-only clipboard read triggered strictly by user tap.
     */
    fun readClipboardOnUserTap(context: Context): Pair<String?, String?> {
        return try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return null to "Clipboard service unavailable."
            if (!cm.hasPrimaryClip()) {
                return null to null
            }
            val clip = cm.primaryClip ?: return null to null
            if (clip.itemCount <= 0) return null to null
            val raw = clip.getItemAt(0).coerceToText(context)?.toString()
            sanitizeSharedText(raw) to null
        } catch (ex: SecurityException) {
            null to (ex.message ?: "Clipboard access denied by OS")
        } catch (ex: Exception) {
            null to (ex.message ?: "Could not read clipboard")
        }
    }

    suspend fun handleIncomingShareIntent(
        context: Context,
        intent: Intent,
        policy: PolicySettings = PolicySettings(),
        allowlistPatterns: List<String> = emptyList(),
        blocklistPatterns: List<String> = emptyList(),
    ): ShareIntakeOutcome {
        val action = intent.action ?: return ShareIntakeOutcome(
            candidates = emptyList(),
            errorMessage = "Missing share action.",
        )
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) {
            return ShareIntakeOutcome(
                candidates = emptyList(),
                errorMessage = "Unsupported action: $action",
            )
        }

        val mime = intent.type.orEmpty().lowercase()
        val isWildcardMime = mime.length == 3 && mime[0] == '*' && mime[1] == '/' && mime[2] == '*'
        val uris = extractStreamUris(intent)
        val sharedText = sanitizeSharedText(intent.getStringExtra(Intent.EXTRA_TEXT))

        if (uris.isNotEmpty() && (mime.isEmpty() || mime.startsWith("image/") || isWildcardMime)) {
            return decodeImageBatch(
                context = context,
                uris = uris,
                source = ScanSource.SHARE_SHEET,
                policy = policy,
                allowlistPatterns = allowlistPatterns,
                blocklistPatterns = blocklistPatterns,
            )
        }

        if (sharedText != null && (mime.isEmpty() || mime.startsWith("text/") || isWildcardMime)) {
            val analysis = analyzeOfflinePreview(
                payload = sharedText,
                source = ScanSource.SHARE_SHEET,
                detectedCodeCount = 1,
                policy = policy,
                allowlistPatterns = allowlistPatterns,
                blocklistPatterns = blocklistPatterns,
            )
            return ShareIntakeOutcome(
                candidates = listOf(
                    DecodedShareCandidate(
                        rawPayload = sharedText,
                        source = ScanSource.SHARE_SHEET,
                        detectedCountInSource = 1,
                        passUsed = "Text",
                        previewAnalysis = analysis,
                    )
                )
            )
        }

        val badMimeMsg = if (mime.isNotEmpty() && !mime.startsWith("text/") && !mime.startsWith("image/")) {
            "Unsupported shared type ($mime). Share an image, screenshot, link, or text."
        } else {
            "Nothing usable was found in the shared item."
        }
        return ShareIntakeOutcome(candidates = emptyList(), errorMessage = badMimeMsg)
    }

    suspend fun decodeImageBatch(
        context: Context,
        uris: List<Uri>,
        source: ScanSource,
        policy: PolicySettings = PolicySettings(),
        allowlistPatterns: List<String> = emptyList(),
        blocklistPatterns: List<String> = emptyList(),
    ): ShareIntakeOutcome {
        if (uris.isEmpty()) {
            return ShareIntakeOutcome(emptyList(), errorMessage = "No image provided.")
        }

        val startMs = SystemClock.elapsedRealtime()
        val cappedUris = uris.take(MAX_BATCH_IMAGES)
        val notices = mutableListOf<String>()
        if (uris.size > MAX_BATCH_IMAGES) {
            notices += "Checked first $MAX_BATCH_IMAGES of ${uris.size} shared images."
        }

        val seenPayloads = LinkedHashSet<String>()
        val candidates = mutableListOf<DecodedShareCandidate>()
        var lastError: String? = null

        for (uri in cappedUris) {
            val elapsed = SystemClock.elapsedRealtime() - startMs
            if (elapsed >= MAX_BATCH_TIME_MS) {
                notices += "Stopped batch after ${elapsed} ms safety time budget."
                break
            }
            val remaining = (MAX_BATCH_TIME_MS - elapsed).coerceAtMost(DecodeMode.STATIC_IMAGE.defaultBudgetMs)
            val decoded = MultiPassQrDecoder.decodeUri(
                context = context,
                uri = uri,
                maxBytes = MultiPassQrDecoder.MAX_SHARED_IMAGE_BYTES,
                budgetMs = remaining,
                maxCodes = MultiPassQrDecoder.MAX_CODES_PER_FRAME,
            )
            if (decoded.errorMessage != null) {
                lastError = decoded.errorMessage
            }
            if (decoded.truncatedAtCap) {
                notices += "Image had more than ${MultiPassQrDecoder.MAX_CODES_PER_FRAME} QR codes; showing first ${MultiPassQrDecoder.MAX_CODES_PER_FRAME}."
            }
            for (code in decoded.codes) {
                if (seenPayloads.add(code.rawValue)) {
                    val preview = analyzeOfflinePreview(
                        payload = code.rawValue,
                        source = source,
                        detectedCodeCount = decoded.codes.size,
                        policy = policy,
                        allowlistPatterns = allowlistPatterns,
                        blocklistPatterns = blocklistPatterns,
                    )
                    candidates += DecodedShareCandidate(
                        rawPayload = code.rawValue,
                        source = source,
                        detectedCountInSource = decoded.codes.size,
                        passUsed = "${code.decoderUsed} (${code.passUsed})",
                        previewAnalysis = preview,
                    )
                }
            }
        }

        val cappedCandidates = candidates.take(MultiPassQrDecoder.MAX_CODES_PER_FRAME)
        if (candidates.size > MultiPassQrDecoder.MAX_CODES_PER_FRAME) {
            notices += "Showing first ${MultiPassQrDecoder.MAX_CODES_PER_FRAME} unique QR codes across shared images."
        }

        val error = if (cappedCandidates.isEmpty()) {
            lastError ?: "No QR code could be decoded from the shared image(s)."
        } else {
            null
        }
        return ShareIntakeOutcome(
            candidates = cappedCandidates,
            notices = notices.distinct(),
            errorMessage = error,
        )
    }

    private fun analyzeOfflinePreview(
        payload: String,
        source: ScanSource,
        detectedCodeCount: Int,
        policy: PolicySettings,
        allowlistPatterns: List<String>,
        blocklistPatterns: List<String>,
    ): ScanAnalysisResult {
        val parsed = PayloadParser.parse(payload)
        val auth = QrAuthVerifier.verify(parsed = parsed, offlineOnly = true)
        return DetectionEngine.analyze(
            DetectionInput(
                rawPayload = payload,
                source = source,
                detectedCodeCount = detectedCodeCount,
                policy = policy,
                allowlistPatterns = allowlistPatterns,
                blocklistPatterns = blocklistPatterns,
                authenticity = auth,
            )
        )
    }
}
