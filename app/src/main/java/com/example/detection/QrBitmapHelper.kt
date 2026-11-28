package com.example.detection

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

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
        val w = matrix.width
        val h = matrix.height
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            val rowOffset = y * w
            for (x in 0 until w) {
                pixels[rowOffset + x] = if (matrix[x, y]) foregroundColor else backgroundColor
            }
        }
        Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }.getOrNull()

    suspend fun decodeFromUri(context: Context, uri: Uri): DecodedQrResult {
        val res = MultiPassQrDecoder.decodeUri(context, uri)
        return DecodedQrResult(
            payloads = res.payloads,
            decoderUsed = res.decoderSummary,
        )
    }

    suspend fun decodeFromBitmap(bitmap: Bitmap): DecodedQrResult {
        val res = MultiPassQrDecoder.decodeBitmap(bitmap, mode = DecodeMode.STATIC_IMAGE)
        return DecodedQrResult(
            payloads = res.payloads,
            decoderUsed = res.decoderSummary,
        )
    }

    fun decodeWithZxing(bitmap: Bitmap): List<String> =
        MultiPassQrDecoder.decodeBitmapSync(bitmap, mode = DecodeMode.STATIC_IMAGE).payloads
}
