package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.os.SystemClock
import com.example.detection.DecodeMode
import com.example.detection.DetectionEngine
import com.example.detection.DetectionInput
import com.example.detection.MultiPassQrDecoder
import com.example.detection.PayloadParser
import com.example.detection.QrAuthVerifier
import com.example.detection.QrBitmapHelper
import com.example.detection.QrShieldJwkSet
import com.example.detection.ScanSource
import com.example.detection.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class QrRobustnessEvalTest {

    @Test
    fun measureRealQrDecodeRobustnessAndEngineMetrics() {
        val (priv, jwk) = QrAuthVerifier.generateIssuerKeyPair("eval-2026")
        val signedBenign = QrAuthVerifier.signUrl("https://developer.android.com/security", "eval-2026", priv)
        QrAuthVerifier.cacheIssuerKeys("developer.android.com", QrShieldJwkSet("developer.android.com", listOf(jwk)))

        val dataset = listOf(
            Triple("benign_wiki", "https://en.wikipedia.org/wiki/QR_code", Verdict.SAFE),
            Triple("benign_download_word", "https://github.com/android/docs/download-guide", Verdict.SAFE),
            Triple("benign_signed_n12", signedBenign, Verdict.SAFE),
            Triple("risky_wifi", "WIFI:T:nopass;S:Airport_Free_WiFi;;", Verdict.RISKY),
            Triple("risky_shortener", "https://bit.ly/3xParcelAlert", Verdict.RISKY),
            Triple("mal_homograph", "https://p\u0430ypal-verify.xyz/login", Verdict.HIGHLY_MALICIOUS),
            Triple("mal_apk", "http://198.51.100.42:8080/update/App.apk", Verdict.HIGHLY_MALICIOUS),
            Triple("mal_userinfo", "https://paypal.com@evil-login.top/auth", Verdict.HIGHLY_MALICIOUS),
            Triple("mal_js", "javascript:alert(1)", Verdict.HIGHLY_MALICIOUS),
            Triple("mal_typosquat", "https://paypa1-secure.tk/confirm", Verdict.HIGHLY_MALICIOUS),
        )

        var cleanDecoded = 0
        var scaled160Decoded = 0
        var invertedDecoded = 0
        var lowContrastDecoded = 0
        var rotated90Decoded = 0
        var noisyDecoded = 0
        var correctVerdicts = 0
        var benignFalsePositives = 0
        val decodeLatenciesMs = mutableListOf<Long>()
        val engineLatenciesMs = mutableListOf<Long>()

        for ((_, payload, expected) in dataset) {
            val cleanBmp = QrBitmapHelper.generateQrBitmap(payload, sizePx = 320)!!
            val scaledBmp = Bitmap.createScaledBitmap(cleanBmp, 160, 160, false)
            val invertedBmp = invertBitmap(cleanBmp)
            val lowContrastBmp = compressContrast(cleanBmp)
            val rot90Bmp = rotateBitmap90(cleanBmp)
            val noisyBmp = addMildSaltPepperNoise(cleanBmp, fraction = 0.015, seed = payload.hashCode())

            val t0Ns = System.nanoTime()
            val cleanRes = MultiPassQrDecoder.decodeBitmapSync(cleanBmp, DecodeMode.STATIC_IMAGE)
            decodeLatenciesMs.add(((System.nanoTime() - t0Ns) / 1_000_000L).coerceAtLeast(1L))
            if (cleanRes.payloads.contains(payload)) cleanDecoded++

            if (MultiPassQrDecoder.decodeBitmapSync(scaledBmp, DecodeMode.STATIC_IMAGE).payloads.contains(payload)) {
                scaled160Decoded++
            }
            if (MultiPassQrDecoder.decodeBitmapSync(invertedBmp, DecodeMode.STATIC_IMAGE).payloads.contains(payload)) {
                invertedDecoded++
            }
            if (MultiPassQrDecoder.decodeBitmapSync(lowContrastBmp, DecodeMode.STATIC_IMAGE).payloads.contains(payload)) {
                lowContrastDecoded++
            }
            if (MultiPassQrDecoder.decodeBitmapSync(rot90Bmp, DecodeMode.STATIC_IMAGE).payloads.contains(payload)) {
                rotated90Decoded++
            }
            if (MultiPassQrDecoder.decodeBitmapSync(noisyBmp, DecodeMode.STATIC_IMAGE).payloads.contains(payload)) {
                noisyDecoded++
            }

            val auth = QrAuthVerifier.verify(PayloadParser.parse(payload), offlineOnly = true)
            val res = DetectionEngine.analyze(
                DetectionInput(rawPayload = payload, source = ScanSource.GALLERY, authenticity = auth)
            )
            engineLatenciesMs.add(res.analysisLatencyMs)

            if (res.verdict == expected) correctVerdicts++
            if (expected == Verdict.SAFE && res.verdict != Verdict.SAFE) benignFalsePositives++
        }

        // Also benchmark a 3-code multi-QR page (Safe + Risky + Malicious)
        val pSafe = "https://en.wikipedia.org/wiki/QR_code"
        val pRisky = "https://bit.ly/3xParcelAlert"
        val pMal = "http://198.51.100.42:8080/update/App.apk"
        val multiSheet = Bitmap.createBitmap(960, 340, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
            val c = Canvas(this)
            c.drawBitmap(QrBitmapHelper.generateQrBitmap(pSafe, 280)!!, 20f, 30f, null)
            c.drawBitmap(QrBitmapHelper.generateQrBitmap(pRisky, 280)!!, 340f, 30f, null)
            c.drawBitmap(QrBitmapHelper.generateQrBitmap(pMal, 280)!!, 660f, 30f, null)
        }
        val mStartNs = System.nanoTime()
        val multiRes = MultiPassQrDecoder.decodeBitmapSync(multiSheet, DecodeMode.LIVE_FRAME)
        val multiDecodeMs = ((System.nanoTime() - mStartNs) / 1_000_000L).coerceAtLeast(1L)

        val sortedDecode = decodeLatenciesMs.sorted()
        val decP50 = sortedDecode[sortedDecode.size / 2]
        val decP95 = sortedDecode[(sortedDecode.size * 95 / 100).coerceAtMost(sortedDecode.lastIndex)]

        val sortedEng = engineLatenciesMs.sorted()
        val engP50 = sortedEng[sortedEng.size / 2]
        val engP95 = sortedEng[(sortedEng.size * 95 / 100).coerceAtMost(sortedEng.lastIndex)]

        val jsonOut = """
            {
              "total_cases": ${dataset.size},
              "clean_qr_decoded": $cleanDecoded,
              "scaled_160px_decoded": $scaled160Decoded,
              "inverted_decoded": $invertedDecoded,
              "low_contrast_decoded": $lowContrastDecoded,
              "rotated_90_decoded": $rotated90Decoded,
              "noisy_1_5pct_decoded": $noisyDecoded,
              "multi_code_3qr_decoded": ${multiRes.codes.size},
              "multi_code_3qr_decode_ms": $multiDecodeMs,
              "expected_verdict_matches": $correctVerdicts,
              "benign_false_positives": $benignFalsePositives,
              "decode_ms_p50": $decP50,
              "decode_ms_p95": $decP95,
              "latency_ms_p50": $engP50,
              "latency_ms_p95": $engP95,
              "measurement_environment": "Robolectric JVM unit test (live CameraX hardware FPS requires a physical phone)"
            }
        """.trimIndent()

        val resultsDir = File("results").let { if (it.parentFile?.name == "app") File("../results") else it }
        resultsDir.mkdirs()
        File(resultsDir, "android_eval.json").writeText(jsonOut)

        assertEquals(dataset.size, cleanDecoded)
        assertEquals(dataset.size, invertedDecoded)
        assertEquals(dataset.size, lowContrastDecoded)
        assertEquals(3, multiRes.codes.size)
        assertEquals(0, benignFalsePositives)
        assertTrue("Expected >= 9 verdict matches, got $correctVerdicts", correctVerdicts >= 9)
    }

    private fun invertBitmap(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) px[i] = px[i] xor 0x00FFFFFF
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun compressContrast(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) {
            val lum = ((px[i] ushr 16) and 0xFF)
            val v = if (lum < 128) 95 else 175
            px[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun rotateBitmap90(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val srcPx = IntArray(w * h)
        src.getPixels(srcPx, 0, w, 0, 0, w, h)
        val dstPx = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                dstPx[x * h + (h - 1 - y)] = srcPx[y * w + x]
            }
        }
        return Bitmap.createBitmap(dstPx, h, w, Bitmap.Config.ARGB_8888)
    }

    private fun addMildSaltPepperNoise(src: Bitmap, fraction: Double, seed: Int): Bitmap {
        val copy = src.copy(Bitmap.Config.ARGB_8888, true)
        val rng = Random(seed)
        val w = copy.width
        val h = copy.height
        val count = (w * h * fraction).toInt()
        repeat(count) {
            val x = rng.nextInt(w)
            val y = rng.nextInt(h)
            copy.setPixel(x, y, if (rng.nextBoolean()) Color.BLACK else Color.WHITE)
        }
        return copy
    }
}
