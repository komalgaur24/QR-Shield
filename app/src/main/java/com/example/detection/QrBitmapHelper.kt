package com.example.detection

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.multi.qrcode.QRCodeMultiReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

data class DecodedQrResult(
    val payloads: List<String>,
    val decoderUsed: String,
)

object QrBitmapHelper {

    fun generateQrBitmap(
        content: String,
        sizePx: Int = 512,
        foregroundColor: Int = Color.BLACK,
        backgroundColor: Int = Color.WHITE,
    ): Bitmap? = runCatching {
        val hints = mapOf(
            EncodeHintType.MARGIN to 2,
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.CHARACTER_SET to "UTF-8",
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val bmp = Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
        for (x in 0 until matrix.width) {
            for (y in 0 until matrix.height) {
                bmp.setPixel(x, y, if (matrix[x, y]) foregroundColor else backgroundColor)
            }
        }
        bmp
    }.getOrNull()

    suspend fun decodeFromUri(context: Context, uri: Uri): DecodedQrResult = withContext(Dispatchers.IO) {
        val bitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
            val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
            BitmapFactory.decodeStream(stream, null, opts)
        } ?: return@withContext DecodedQrResult(emptyList(), "None")

        val scaled = scaleDownIfNeeded(bitmap, maxDim = 1600)
        decodeFromBitmap(scaled)
    }

    suspend fun decodeFromBitmap(bitmap: Bitmap): DecodedQrResult {
        // 1. Primary: Bundled ML Kit Barcode Scanner
        val mlKitPayloads = runCatching { decodeWithMlKit(bitmap) }.getOrDefault(emptyList())
        if (mlKitPayloads.isNotEmpty()) {
            return DecodedQrResult(mlKitPayloads, "ML Kit")
        }
        // 2. Fallback: ZXing QRCodeMultiReader (supports multi-QR & tricky contrast)
        val zxingPayloads = withContext(Dispatchers.Default) {
            decodeWithZxing(bitmap)
        }
        return if (zxingPayloads.isNotEmpty()) {
            DecodedQrResult(zxingPayloads, "ZXing Fallback")
        } else {
            DecodedQrResult(emptyList(), "None")
        }
    }

    private suspend fun decodeWithMlKit(bitmap: Bitmap): List<String> = suspendCancellableCoroutine { cont ->
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        val scanner = BarcodeScanning.getClient(options)
        val image = InputImage.fromBitmap(bitmap, 0)
        scanner.process(image)
            .addOnSuccessListener { barcodes ->
                val list = barcodes.mapNotNull { it.rawValue?.takeIf { s -> s.isNotBlank() } }.distinct()
                scanner.close()
                if (cont.isActive) cont.resume(list)
            }
            .addOnFailureListener {
                scanner.close()
                if (cont.isActive) cont.resume(emptyList())
            }
    }

    fun decodeWithZxing(bitmap: Bitmap): List<String> = runCatching {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val source = RGBLuminanceSource(width, height, pixels)
        val binaryBitmap = BinaryBitmap(HybridBinarizer(source))
        val hints = mapOf(
            DecodeHintType.TRY_HARDER to true,
            DecodeHintType.CHARACTER_SET to "UTF-8",
        )
        val reader = QRCodeMultiReader()
        val results = reader.decodeMultiple(binaryBitmap, hints)
        results.mapNotNull { it.text?.takeIf { s -> s.isNotBlank() } }.distinct()
    }.getOrDefault(emptyList())

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val maxSide = maxOf(bitmap.width, bitmap.height)
        if (maxSide <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / maxSide.toFloat()
        val newW = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val newH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
    }
}
