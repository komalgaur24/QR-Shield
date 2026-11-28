package com.example.detection

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.os.SystemClock
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.Result
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.multi.qrcode.QRCodeMultiReader
import com.google.zxing.qrcode.QRCodeReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class DecodeMode(val defaultBudgetMs: Long) {
    LIVE_FRAME(180L),
    STATIC_IMAGE(2200L),
}

enum class DecodePass(val id: String) {
    ORIGINAL("Original"),
    CONTRAST("Contrast-Enhanced"),
    DOWNSCALED("Downscaled"),
    UPSCALED("Upscaled 2x"),
    ROTATED_90("Rotated 90°"),
    ROTATED_25("Rotated 25°"),
    INVERTED("Inverted"),
}

data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

data class DecodedQrCode(
    val rawValue: String,
    val payloadSha256: String,
    val boundingBoxPx: Rect,
    val normalizedBox: NormalizedRect,
    val decoderUsed: String,
    val passUsed: String,
)

data class MultiPassDecodeResult(
    val codes: List<DecodedQrCode>,
    val passesRun: List<String>,
    val elapsedMs: Long,
    val timedOut: Boolean,
    val truncatedAtCap: Boolean,
    val decoderSummary: String,
    val errorMessage: String? = null,
) {
    val payloads: List<String> get() = codes.map { it.rawValue }
}

/**
 * Shared multi-pass QR decoder used by Live X-Ray Scan (Feature 1), Gallery Photo Picker,
 * and Share-to-Check (Feature 3).
 *
 * Pass pipeline (subject to per-frame budget and maxCodes = 8 cap):
 * 1. Original frame/bitmap
 * 2. Contrast-enhanced (percentile luminance stretch)
 * 3. Downscaled (for noise/high-res) or Upscaled 2x (for tiny low-res codes)
 * 4. Rotated (90°, 25° for tilted codes)
 * 5. Inverted (light-on-dark QR posters)
 *
 * Each pass attempts primary ML Kit (when in suspend/runtime mode) with ZXing
 * QRCodeMultiReader + GlobalHistogramBinarizer fallback.
 */
object MultiPassQrDecoder {

    const val MAX_CODES_PER_FRAME = 8
    const val MAX_SHARED_IMAGE_BYTES = 16L * 1024L * 1024L
    const val MAX_DECODE_DIM = 1400

    private val zxingHints = mapOf(
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.CHARACTER_SET to "UTF-8",
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
    )

    suspend fun decodeUri(
        context: Context,
        uri: Uri,
        maxBytes: Long = MAX_SHARED_IMAGE_BYTES,
        budgetMs: Long = DecodeMode.STATIC_IMAGE.defaultBudgetMs,
        maxCodes: Int = MAX_CODES_PER_FRAME,
    ): MultiPassDecodeResult = withContext(Dispatchers.IO) {
        val startMs = SystemClock.elapsedRealtime()
        val bytes = readBoundedBytes(context, uri, maxBytes)
        if (bytes == null) {
            return@withContext MultiPassDecodeResult(
                codes = emptyList(),
                passesRun = emptyList(),
                elapsedMs = SystemClock.elapsedRealtime() - startMs,
                timedOut = false,
                truncatedAtCap = false,
                decoderSummary = "None",
                errorMessage = "Could not open image or file exceeded ${maxBytes / (1024 * 1024)} MB safety limit.",
            )
        }

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) {
            return@withContext MultiPassDecodeResult(
                codes = emptyList(),
                passesRun = emptyList(),
                elapsedMs = SystemClock.elapsedRealtime() - startMs,
                timedOut = false,
                truncatedAtCap = false,
                decoderSummary = "None",
                errorMessage = "Image is corrupt or not a supported image format.",
            )
        }

        val sampleSize = computeInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, MAX_DECODE_DIM)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = runCatching {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
        }.getOrNull() ?: return@withContext MultiPassDecodeResult(
            codes = emptyList(),
            passesRun = emptyList(),
            elapsedMs = SystemClock.elapsedRealtime() - startMs,
            timedOut = false,
            truncatedAtCap = false,
            decoderSummary = "None",
            errorMessage = "Unable to decode bitmap safely within memory limits.",
        )

        val remainingBudget = (budgetMs - (SystemClock.elapsedRealtime() - startMs)).coerceAtLeast(300L)
        try {
            decodeBitmap(
                bitmap = bitmap,
                mode = DecodeMode.STATIC_IMAGE,
                budgetMs = remainingBudget,
                maxCodes = maxCodes,
            )
        } finally {
            bitmap.recycle()
        }
    }

    suspend fun decodeBitmap(
        bitmap: Bitmap,
        mode: DecodeMode = DecodeMode.STATIC_IMAGE,
        budgetMs: Long = mode.defaultBudgetMs,
        maxCodes: Int = MAX_CODES_PER_FRAME,
        enableMlKit: Boolean = true,
    ): MultiPassDecodeResult = withContext(Dispatchers.Default) {
        val (safeBitmap, copied) = ensureSoftwareArgb8888(bitmap)
        try {
            runPasses(
                bitmap = safeBitmap,
                mode = mode,
                budgetMs = budgetMs,
                maxCodes = maxCodes,
                decodePassFn = { passBitmap ->
                    val mlKitHits = if (enableMlKit) {
                        runCatching { decodeWithMlKit(passBitmap) }.getOrDefault(emptyList())
                    } else {
                        emptyList()
                    }
                    if (mlKitHits.isNotEmpty()) {
                        mlKitHits
                    } else {
                        decodeWithZxingHits(passBitmap)
                    }
                },
            )
        } finally {
            if (copied) safeBitmap.recycle()
        }
    }

    /**
     * Synchronous multi-pass decoder (uses ZXing multi-reader + fallback binarizer).
     * Ideal for Robolectric JVM tests and camera analyzer worker threads.
     */
    fun decodeBitmapSync(
        bitmap: Bitmap,
        mode: DecodeMode = DecodeMode.STATIC_IMAGE,
        budgetMs: Long = mode.defaultBudgetMs,
        maxCodes: Int = MAX_CODES_PER_FRAME,
    ): MultiPassDecodeResult {
        val startMs = SystemClock.elapsedRealtime()
        val (safeBitmap, copied) = ensureSoftwareArgb8888(bitmap)
        try {
            val cap = maxCodes.coerceIn(1, MAX_CODES_PER_FRAME)
            val found = LinkedHashMap<String, DecodedQrCode>()
            val passesRun = mutableListOf<String>()
            var timedOut = false
            var truncatedAtCap = false

            val passSpecs = buildPassSpecs(safeBitmap, mode)
            for (spec in passSpecs) {
                if (found.size >= cap) {
                    truncatedAtCap = true
                    break
                }
                if (passesRun.isNotEmpty() && (SystemClock.elapsedRealtime() - startMs) >= budgetMs) {
                    timedOut = true
                    break
                }
                val prepared = spec.createBitmap() ?: continue
                try {
                    passesRun += spec.pass.id
                    val hits = decodeWithZxingHits(prepared.bitmap)
                    for (hit in hits) {
                        val sha = sha256Hex(hit.rawValue)
                        if (!found.containsKey(sha)) {
                            if (found.size >= cap) {
                                truncatedAtCap = true
                                break
                            }
                            val mappedRect = mapRectToOriginal(
                                rect = hit.boundingBox,
                                inverseMatrix = prepared.inverseToOriginal,
                                origW = safeBitmap.width,
                                origH = safeBitmap.height,
                            )
                            found[sha] = DecodedQrCode(
                                rawValue = hit.rawValue,
                                payloadSha256 = sha,
                                boundingBoxPx = mappedRect,
                                normalizedBox = toNormalizedRect(mappedRect, safeBitmap.width, safeBitmap.height),
                                decoderUsed = hit.decoderUsed,
                                passUsed = spec.pass.id,
                            )
                        }
                    }
                } finally {
                    if (prepared.shouldRecycle) prepared.bitmap.recycle()
                }

                if (mode == DecodeMode.LIVE_FRAME && found.isNotEmpty()) {
                    break
                }
            }

            val elapsed = SystemClock.elapsedRealtime() - startMs
            val list = found.values.toList()
            val summary = if (list.isEmpty()) {
                "None"
            } else {
                list.map { "${it.decoderUsed} (${it.passUsed})" }.distinct().joinToString(" + ")
            }
            return MultiPassDecodeResult(
                codes = list,
                passesRun = passesRun,
                elapsedMs = elapsed,
                timedOut = timedOut,
                truncatedAtCap = truncatedAtCap,
                decoderSummary = summary,
            )
        } finally {
            if (copied) safeBitmap.recycle()
        }
    }

    private fun ensureSoftwareArgb8888(bitmap: Bitmap): Pair<Bitmap, Boolean> {
        if (bitmap.config == Bitmap.Config.ARGB_8888) return bitmap to false
        val copy = bitmap.copy(Bitmap.Config.ARGB_8888, false)
        return if (copy != null) copy to true else bitmap to false
    }

    private suspend fun runPasses(
        bitmap: Bitmap,
        mode: DecodeMode,
        budgetMs: Long,
        maxCodes: Int,
        decodePassFn: suspend (Bitmap) -> List<RawDecodeHit>,
    ): MultiPassDecodeResult {
        val startMs = SystemClock.elapsedRealtime()
        val cap = maxCodes.coerceIn(1, MAX_CODES_PER_FRAME)
        val found = LinkedHashMap<String, DecodedQrCode>()
        val passesRun = mutableListOf<String>()
        var timedOut = false
        var truncatedAtCap = false

        val passSpecs = buildPassSpecs(bitmap, mode)
        for (spec in passSpecs) {
            if (found.size >= cap) {
                truncatedAtCap = true
                break
            }
            if (passesRun.isNotEmpty() && (SystemClock.elapsedRealtime() - startMs) >= budgetMs) {
                timedOut = true
                break
            }
            val prepared = spec.createBitmap() ?: continue
            try {
                passesRun += spec.pass.id
                val hits = decodePassFn(prepared.bitmap)
                for (hit in hits) {
                    val sha = sha256Hex(hit.rawValue)
                    if (!found.containsKey(sha)) {
                        if (found.size >= cap) {
                            truncatedAtCap = true
                            break
                        }
                        val mappedRect = mapRectToOriginal(
                            rect = hit.boundingBox,
                            inverseMatrix = prepared.inverseToOriginal,
                            origW = bitmap.width,
                            origH = bitmap.height,
                        )
                        found[sha] = DecodedQrCode(
                            rawValue = hit.rawValue,
                            payloadSha256 = sha,
                            boundingBoxPx = mappedRect,
                            normalizedBox = toNormalizedRect(mappedRect, bitmap.width, bitmap.height),
                            decoderUsed = hit.decoderUsed,
                            passUsed = spec.pass.id,
                        )
                    }
                }
            } finally {
                if (prepared.shouldRecycle) prepared.bitmap.recycle()
            }

            if (mode == DecodeMode.LIVE_FRAME && found.isNotEmpty()) {
                break
            }
        }

        val elapsed = SystemClock.elapsedRealtime() - startMs
        val list = found.values.toList()
        val summary = if (list.isEmpty()) {
            "None"
        } else {
            list.map { "${it.decoderUsed} (${it.passUsed})" }.distinct().joinToString(" + ")
        }
        return MultiPassDecodeResult(
            codes = list,
            passesRun = passesRun,
            elapsedMs = elapsed,
            timedOut = timedOut,
            truncatedAtCap = truncatedAtCap,
            decoderSummary = summary,
        )
    }

    private data class RawDecodeHit(
        val rawValue: String,
        val boundingBox: Rect,
        val decoderUsed: String,
    )

    private data class PreparedBitmap(
        val bitmap: Bitmap,
        val inverseToOriginal: Matrix,
        val shouldRecycle: Boolean,
    )

    private data class PassSpec(
        val pass: DecodePass,
        val createBitmap: () -> PreparedBitmap?,
    )

    private fun buildPassSpecs(original: Bitmap, mode: DecodeMode): List<PassSpec> {
        val origW = original.width
        val origH = original.height
        val maxSide = max(origW, origH)
        if (origW <= 0 || origH <= 0) return emptyList()

        val specs = mutableListOf<PassSpec>()

        // 1. Original
        specs += PassSpec(DecodePass.ORIGINAL) {
            val base = if (maxSide > MAX_DECODE_DIM) {
                val ratio = MAX_DECODE_DIM.toFloat() / maxSide.toFloat()
                val scaled = Bitmap.createScaledBitmap(
                    original,
                    (origW * ratio).roundToInt().coerceAtLeast(1),
                    (origH * ratio).roundToInt().coerceAtLeast(1),
                    true,
                )
                val inv = Matrix().apply {
                    postScale(origW.toFloat() / scaled.width, origH.toFloat() / scaled.height)
                }
                PreparedBitmap(scaled, inv, shouldRecycle = true)
            } else {
                PreparedBitmap(original, Matrix(), shouldRecycle = false)
            }
            base
        }

        // 2. Contrast-enhanced (recovers washed-out / blurred / low-contrast frames)
        specs += PassSpec(DecodePass.CONTRAST) {
            val stretched = enhanceContrastAndSharpen(original) ?: return@PassSpec null
            PreparedBitmap(stretched, Matrix(), shouldRecycle = true)
        }

        // 3. Downscaled (suppresses noise & speeds up dense/large frames) or Upscaled 2x for tiny QRs
        if (maxSide >= 420) {
            specs += PassSpec(DecodePass.DOWNSCALED) {
                val targetMax = min(640, (maxSide * 0.6f).roundToInt()).coerceAtLeast(240)
                val ratio = targetMax.toFloat() / maxSide.toFloat()
                val scaled = Bitmap.createScaledBitmap(
                    original,
                    (origW * ratio).roundToInt().coerceAtLeast(1),
                    (origH * ratio).roundToInt().coerceAtLeast(1),
                    true,
                )
                val inv = Matrix().apply {
                    postScale(origW.toFloat() / scaled.width, origH.toFloat() / scaled.height)
                }
                PreparedBitmap(scaled, inv, shouldRecycle = true)
            }
        } else if (maxSide < 220) {
            specs += PassSpec(DecodePass.UPSCALED) {
                val scaled = Bitmap.createScaledBitmap(
                    original,
                    (origW * 2).coerceAtLeast(1),
                    (origH * 2).coerceAtLeast(1),
                    false,
                )
                val inv = Matrix().apply {
                    postScale(0.5f, 0.5f)
                }
                PreparedBitmap(scaled, inv, shouldRecycle = true)
            }
        }

        // 4. Rotated passes (90° and 25° tilted)
        specs += PassSpec(DecodePass.ROTATED_90) {
            rotateBitmapWithInverse(original, 90f)
        }
        if (mode == DecodeMode.STATIC_IMAGE) {
            specs += PassSpec(DecodePass.ROTATED_25) {
                rotateBitmapWithInverse(original, 25f)
            }
        }

        // 5. Inverted luminance (dark-mode / white-on-black QR codes)
        specs += PassSpec(DecodePass.INVERTED) {
            val invBmp = invertLuminance(original)
            PreparedBitmap(invBmp, Matrix(), shouldRecycle = true)
        }

        return specs
    }

    private suspend fun decodeWithMlKit(bitmap: Bitmap): List<RawDecodeHit> = suspendCancellableCoroutine { cont ->
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        val scanner = BarcodeScanning.getClient(options)
        val image = InputImage.fromBitmap(bitmap, 0)
        scanner.process(image)
            .addOnSuccessListener { barcodes ->
                val hits = barcodes.mapNotNull { bc ->
                    val raw = bc.rawValue?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val box = bc.boundingBox ?: Rect(0, 0, bitmap.width, bitmap.height)
                    RawDecodeHit(raw, box, "ML Kit")
                }
                runCatching { scanner.close() }
                if (cont.isActive) cont.resume(hits)
            }
            .addOnFailureListener {
                runCatching { scanner.close() }
                if (cont.isActive) cont.resume(emptyList())
            }
    }

    private fun decodeWithZxingHits(bitmap: Bitmap): List<RawDecodeHit> {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) return emptyList()
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val source = RGBLuminanceSource(width, height, pixels)

        val multiHits = runCatching {
            val binaryBitmap = BinaryBitmap(HybridBinarizer(source))
            QRCodeMultiReader().decodeMultiple(binaryBitmap, zxingHints)
                .mapNotNull { toZxingHit(it, width, height, "ZXing Multi") }
        }.getOrDefault(emptyList())
        if (multiHits.isNotEmpty()) return multiHits

        // Fallback binarizer (GlobalHistogramBinarizer handles uneven lighting & blur)
        val globalMultiHits = runCatching {
            val binaryBitmap = BinaryBitmap(GlobalHistogramBinarizer(source))
            QRCodeMultiReader().decodeMultiple(binaryBitmap, zxingHints)
                .mapNotNull { toZxingHit(it, width, height, "ZXing Global") }
        }.getOrDefault(emptyList())
        if (globalMultiHits.isNotEmpty()) return globalMultiHits

        // Single-reader fallback with HybridBinarizer
        val singleHit = runCatching {
            val binaryBitmap = BinaryBitmap(HybridBinarizer(source))
            val res = QRCodeReader().decode(binaryBitmap, zxingHints)
            listOfNotNull(toZxingHit(res, width, height, "ZXing Fallback"))
        }.getOrDefault(emptyList())
        return singleHit
    }

    private fun toZxingHit(result: Result, imgW: Int, imgH: Int, decoderLabel: String): RawDecodeHit? {
        val text = result.text?.takeIf { it.isNotBlank() } ?: return null
        val rect = boundingRectFromPoints(result.resultPoints, imgW, imgH)
        return RawDecodeHit(text, rect, decoderLabel)
    }

    private fun boundingRectFromPoints(points: Array<out com.google.zxing.ResultPoint>?, imgW: Int, imgH: Int): Rect {
        if (points.isNullOrEmpty()) return Rect(0, 0, imgW, imgH)
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = Float.MIN_VALUE
        var maxY = Float.MIN_VALUE
        var anyValid = false
        for (pt in points) {
            if (pt == null) continue
            anyValid = true
            if (pt.x < minX) minX = pt.x
            if (pt.y < minY) minY = pt.y
            if (pt.x > maxX) maxX = pt.x
            if (pt.y > maxY) maxY = pt.y
        }
        if (!anyValid) return Rect(0, 0, imgW, imgH)
        val padX = ((maxX - minX) * 0.12f).coerceAtLeast(6f)
        val padY = ((maxY - minY) * 0.12f).coerceAtLeast(6f)
        return Rect(
            (minX - padX).roundToInt().coerceIn(0, imgW),
            (minY - padY).roundToInt().coerceIn(0, imgH),
            (maxX + padX).roundToInt().coerceIn(0, imgW),
            (maxY + padY).roundToInt().coerceIn(0, imgH),
        )
    }

    /**
     * Percentile histogram contrast stretch (5th to 95th percentile -> 0..255)
     * in pure IntArray arithmetic (fast on both Android & Robolectric JVM).
     */
    private fun enhanceContrastAndSharpen(src: Bitmap): Bitmap? {
        val w = src.width
        val h = src.height
        if (w <= 0 || h <= 0) return null
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        val hist = IntArray(256)
        val step = if (pixels.size > 120_000) 2 else 1
        var sampled = 0
        var i = 0
        while (i < pixels.size) {
            val c = pixels[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            val lum = ((r * 77 + g * 150 + b * 29) ushr 8).coerceIn(0, 255)
            hist[lum]++
            sampled++
            i += step
        }
        if (sampled == 0) return null

        val lowTarget = (sampled * 0.04f).roundToInt()
        val highTarget = (sampled * 0.96f).roundToInt()
        var acc = 0
        var low = 0
        var high = 255
        for (v in 0..255) {
            acc += hist[v]
            if (acc >= lowTarget) {
                low = v
                break
            }
        }
        acc = 0
        for (v in 0..255) {
            acc += hist[v]
            if (acc >= highTarget) {
                high = v
                break
            }
        }

        // Expand range gently even on moderate contrast
        val span = (high - low).coerceAtLeast(1)
        if (low <= 5 && high >= 250) {
            // Already full-range; apply gentle S-curve binarization bias to clean up blur
            for (idx in pixels.indices) {
                val c = pixels[idx]
                val lum = (((c ushr 16) and 0xFF) * 77 + ((c ushr 8) and 0xFF) * 150 + (c and 0xFF) * 29) ushr 8
                val pushed = if (lum < 115) (lum * 0.6f).roundToInt() else (140 + (lum - 115) * 0.85f).roundToInt().coerceAtMost(255)
                pixels[idx] = (0xFF shl 24) or (pushed shl 16) or (pushed shl 8) or pushed
            }
        } else {
            val scale = 255f / span.toFloat()
            for (idx in pixels.indices) {
                val c = pixels[idx]
                val lum = (((c ushr 16) and 0xFF) * 77 + ((c ushr 8) and 0xFF) * 150 + (c and 0xFF) * 29) ushr 8
                val stretched = ((lum - low) * scale).roundToInt().coerceIn(0, 255)
                pixels[idx] = (0xFF shl 24) or (stretched shl 16) or (stretched shl 8) or stretched
            }
        }

        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun invertLuminance(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        for (idx in pixels.indices) {
            pixels[idx] = pixels[idx] xor 0x00FFFFFF
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun rotateBitmapWithInverse(src: Bitmap, degrees: Float): PreparedBitmap {
        val w = src.width
        val h = src.height
        val matrix = Matrix().apply { postRotate(degrees) }
        val rectBounds = RectF(0f, 0f, w.toFloat(), h.toFloat())
        matrix.mapRect(rectBounds)
        val forward = Matrix(matrix).apply {
            postTranslate(-rectBounds.left, -rectBounds.top)
        }
        val inverse = Matrix()
        forward.invert(inverse)

        val dstW = kotlin.math.ceil(rectBounds.width().toDouble()).toInt().coerceAtLeast(1)
        val dstH = kotlin.math.ceil(rectBounds.height().toDouble()).toInt().coerceAtLeast(1)
        val srcPixels = IntArray(w * h)
        src.getPixels(srcPixels, 0, w, 0, 0, w, h)

        val inv = FloatArray(9)
        inverse.getValues(inv)
        val a = inv[Matrix.MSCALE_X]
        val b = inv[Matrix.MSKEW_X]
        val tx = inv[Matrix.MTRANS_X]
        val c = inv[Matrix.MSKEW_Y]
        val d = inv[Matrix.MSCALE_Y]
        val ty = inv[Matrix.MTRANS_Y]

        val dstPixels = IntArray(dstW * dstH) { android.graphics.Color.WHITE }
        for (dy in 0 until dstH) {
            val rowOffset = dy * dstW
            val baseSx = b * dy + tx
            val baseSy = d * dy + ty
            for (dx in 0 until dstW) {
                val sx = (a * dx + baseSx).roundToInt()
                val sy = (c * dx + baseSy).roundToInt()
                if (sx in 0 until w && sy in 0 until h) {
                    dstPixels[rowOffset + dx] = srcPixels[sy * w + sx]
                }
            }
        }
        val rotated = Bitmap.createBitmap(dstPixels, dstW, dstH, Bitmap.Config.ARGB_8888)
        return PreparedBitmap(rotated, inverse, shouldRecycle = true)
    }

    private fun mapRectToOriginal(rect: Rect, inverseMatrix: Matrix, origW: Int, origH: Int): Rect {
        val rf = RectF(rect)
        inverseMatrix.mapRect(rf)
        return Rect(
            rf.left.roundToInt().coerceIn(0, origW),
            rf.top.roundToInt().coerceIn(0, origH),
            rf.right.roundToInt().coerceIn(0, origW),
            rf.bottom.roundToInt().coerceIn(0, origH),
        )
    }

    private fun toNormalizedRect(rect: Rect, origW: Int, origH: Int): NormalizedRect {
        if (origW <= 0 || origH <= 0) return NormalizedRect(0f, 0f, 1f, 1f)
        return NormalizedRect(
            left = (rect.left.toFloat() / origW).coerceIn(0f, 1f),
            top = (rect.top.toFloat() / origH).coerceIn(0f, 1f),
            right = (rect.right.toFloat() / origW).coerceIn(0f, 1f),
            bottom = (rect.bottom.toFloat() / origH).coerceIn(0f, 1f),
        )
    }

    private fun readBoundedBytes(context: Context, uri: Uri, maxBytes: Long): ByteArray? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val read = stream.read(buf)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    return@runCatching null
                }
                out.write(buf, 0, read)
            }
            out.toByteArray()
        }
    }.getOrNull()

    private fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        var maxCurrent = max(width, height)
        while (maxCurrent / inSampleSize > maxDim) {
            inSampleSize *= 2
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
