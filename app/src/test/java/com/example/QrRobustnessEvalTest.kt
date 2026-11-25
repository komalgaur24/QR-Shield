package com.example

import android.graphics.Bitmap
import android.graphics.Color
import com.example.detection.DetectionEngine
import com.example.detection.DetectionInput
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
        var scaledDecoded = 0
        var noisyDecoded = 0
        var correctVerdicts = 0
        var benignFalsePositives = 0
        val latenciesMs = mutableListOf<Long>()

        for ((_, payload, expected) in dataset) {
            val cleanBmp = QrBitmapHelper.generateQrBitmap(payload, sizePx = 320)!!
            val scaledBmp = Bitmap.createScaledBitmap(cleanBmp, 160, 160, false)
            val noisyBmp = addMildSaltPepperNoise(cleanBmp, fraction = 0.015, seed = payload.hashCode())

            if (QrBitmapHelper.decodeWithZxing(cleanBmp).firstOrNull() == payload) cleanDecoded++
            if (QrBitmapHelper.decodeWithZxing(scaledBmp).firstOrNull() == payload) scaledDecoded++
            if (QrBitmapHelper.decodeWithZxing(noisyBmp).firstOrNull() == payload) noisyDecoded++

            val auth = QrAuthVerifier.verify(com.example.detection.PayloadParser.parse(payload), offlineOnly = true)
            val res = DetectionEngine.analyze(
                DetectionInput(rawPayload = payload, source = ScanSource.GALLERY, authenticity = auth)
            )
            latenciesMs.add(res.analysisLatencyMs)

            if (res.verdict == expected) {
                correctVerdicts++
            }
            if (expected == Verdict.SAFE && res.verdict != Verdict.SAFE) {
                benignFalsePositives++
            }
        }

        val sortedLat = latenciesMs.sorted()
        val p50 = sortedLat[sortedLat.size / 2]
        val p95 = sortedLat[(sortedLat.size * 95 / 100).coerceAtMost(sortedLat.lastIndex)]

        val jsonOut = """
            {
              "total_cases": ${dataset.size},
              "clean_qr_decoded": $cleanDecoded,
              "scaled_160px_decoded": $scaledDecoded,
              "noisy_1_5pct_decoded": $noisyDecoded,
              "expected_verdict_matches": $correctVerdicts,
              "benign_false_positives": $benignFalsePositives,
              "latency_ms_p50": $p50,
              "latency_ms_p95": $p95,
              "calibration_mode": "none"
            }
        """.trimIndent()

        // Write measured results artifact inside workspace results/ directory
        val resultsDir = File("results").let { if (it.parentFile?.name == "app") File("../results") else it }
        resultsDir.mkdirs()
        File(resultsDir, "android_eval.json").writeText(jsonOut)

        assertEquals(dataset.size, cleanDecoded)
        assertEquals(0, benignFalsePositives)
        assertTrue("Expected >= 9 verdict matches, got $correctVerdicts", correctVerdicts >= 9)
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
