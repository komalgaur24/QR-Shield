package com.example

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.detection.DecodeMode
import com.example.detection.MultiPassQrDecoder
import com.example.detection.QrBitmapHelper
import com.example.detection.ScanSource
import com.example.ui.components.localizedScanSourceLabel
import com.example.ui.screens.ToolkitScreen
import com.example.ui.theme.QRShieldTheme
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Stage1ToolkitAndDecoderTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun scanSourceContainsAllStage1Sources() {
        val names = ScanSource.entries.map { it.name }.toSet()
        assertTrue(names.contains("CAMERA"))
        assertTrue(names.contains("GALLERY"))
        assertTrue(names.contains("SHARE_SHEET"))
        assertTrue(names.contains("CLIPBOARD"))
        assertTrue(names.contains("PASTE"))
        assertTrue(names.contains("DEMO_LAB"))
        assertEquals("Clipboard", ScanSource.CLIPBOARD.label)
        assertEquals("Shared", ScanSource.SHARE_SHEET.label)
    }

    @Test
    fun multiPassDecoderHandlesCleanInvertedRotatedLowContrastTinyAndMultiCodes() {
        // 1. Clean QR
        val cleanPayload = "https://developer.android.com/privacy"
        val cleanBmp = QrBitmapHelper.generateQrBitmap(cleanPayload, sizePx = 320)!!
        val cleanRes = MultiPassQrDecoder.decodeBitmapSync(cleanBmp, DecodeMode.STATIC_IMAGE)
        assertEquals(listOf(cleanPayload), cleanRes.payloads)
        assertEquals("Original", cleanRes.codes.first().passUsed)

        // 2. Inverted QR (white modules on dark slate background)
        val invPayload = "https://example.org/inverted-poster"
        val invBmp = QrBitmapHelper.generateQrBitmap(
            content = invPayload,
            sizePx = 320,
            foregroundColor = Color.WHITE,
            backgroundColor = Color.rgb(18, 22, 30),
        )!!
        val invRes = MultiPassQrDecoder.decodeBitmapSync(invBmp, DecodeMode.STATIC_IMAGE)
        assertTrue("Expected inverted QR to decode", invRes.payloads.contains(invPayload))

        // 3. Tilted 25° QR
        val tiltPayload = "https://example.org/rotated-code"
        val upright = QrBitmapHelper.generateQrBitmap(tiltPayload, sizePx = 300)!!
        val canvasBmp = rotateBitmapForTest(upright, degrees = 25f)
        val tiltRes = MultiPassQrDecoder.decodeBitmapSync(canvasBmp, DecodeMode.STATIC_IMAGE)
        assertTrue("Expected tilted QR to decode, passes=${tiltRes.passesRun}", tiltRes.payloads.contains(tiltPayload))

        // 4. Low-contrast washed-out QR (dark gray on light gray)
        val contrastPayload = "https://example.org/low-contrast"
        val lowContrastBmp = QrBitmapHelper.generateQrBitmap(
            content = contrastPayload,
            sizePx = 320,
            foregroundColor = Color.rgb(150, 150, 150),
            backgroundColor = Color.rgb(182, 182, 182),
        )!!
        val contrastRes = MultiPassQrDecoder.decodeBitmapSync(lowContrastBmp, DecodeMode.STATIC_IMAGE)
        assertTrue("Expected low-contrast QR to decode", contrastRes.payloads.contains(contrastPayload))

        // 5. Tiny low-res QR (140x140)
        val tinyPayload = "https://example.org/tiny"
        val big = QrBitmapHelper.generateQrBitmap(tinyPayload, sizePx = 280)!!
        val tiny = Bitmap.createScaledBitmap(big, 140, 140, false)
        val tinyRes = MultiPassQrDecoder.decodeBitmapSync(tiny, DecodeMode.STATIC_IMAGE)
        assertTrue("Expected tiny 140px QR to decode", tinyRes.payloads.contains(tinyPayload))

        // 6. Multi-QR collage (3 codes)
        val collage3 = buildQrGridCollage(
            payloads = listOf(
                "https://docs.example.com/safe",
                "https://bit.ly/risky-menu",
                "https://paypa1-login.xyz/auth",
            ),
            cols = 3,
            cellPx = 280,
        )
        val multiRes = MultiPassQrDecoder.decodeBitmapSync(collage3, DecodeMode.STATIC_IMAGE)
        assertEquals(3, multiRes.codes.size)
        multiRes.codes.forEach { code ->
            assertTrue(code.boundingBoxPx.width() > 0 && code.boundingBoxPx.height() > 0)
            assertTrue(code.normalizedBox.right <= 1f && code.normalizedBox.bottom <= 1f)
        }

        // 7. Cap enforcement on 10 QR collage -> capped at 8
        val tenPayloads = (1..10).map { "https://example.org/item/$it" }
        val collage10 = buildQrGridCollage(tenPayloads, cols = 5, cellPx = 240)
        val cappedRes = MultiPassQrDecoder.decodeBitmapSync(collage10, DecodeMode.STATIC_IMAGE)
        assertEquals(MultiPassQrDecoder.MAX_CODES_PER_FRAME, cappedRes.codes.size)
        assertTrue(cappedRes.truncatedAtCap)
    }

    @Test
    fun multiPassDecoderHonorsBudgetAndHandlesBadUriGracefully() = runTest {
        // Inverted QR will not decode on Pass 1 (Original); budgetMs = 0L must stop immediately after Pass 1
        val invBmp = QrBitmapHelper.generateQrBitmap(
            content = "https://example.org/budget-check",
            sizePx = 280,
            foregroundColor = Color.WHITE,
            backgroundColor = Color.BLACK,
        )!!
        val budgeted = MultiPassQrDecoder.decodeBitmapSync(
            bitmap = invBmp,
            mode = DecodeMode.LIVE_FRAME,
            budgetMs = 0L,
        )
        assertTrue(budgeted.timedOut)
        assertEquals(1, budgeted.passesRun.size)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val missing = MultiPassQrDecoder.decodeUri(context, Uri.parse("content://nonexistent.authority/missing.png"))
        assertTrue(missing.codes.isEmpty())
        assertNotNull(missing.errorMessage)
    }

    @Test
    fun englishAndHindiStringsResolveForStage1ToolkitAndSources() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val hiConfig = Configuration(baseContext.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("hi"))
        }
        val hiContext = baseContext.createConfigurationContext(hiConfig)

        val requiredIds = listOf(
            R.string.nav_toolkit,
            R.string.toolkit_title,
            R.string.toolkit_subtitle,
            R.string.toolkit_help_title,
            R.string.toolkit_help_body,
            R.string.tile_xray_title,
            R.string.tile_spots_title,
            R.string.tile_share_title,
            R.string.tile_scam_game_title,
            R.string.tile_family_title,
            R.string.tile_poster_title,
            R.string.source_camera,
            R.string.source_gallery,
            R.string.source_shared,
            R.string.source_clipboard,
            R.string.source_manual,
            R.string.source_demo,
            R.string.help_chip_label,
        )

        for (resId in requiredIds) {
            val en = baseContext.getString(resId)
            val hi = hiContext.getString(resId)
            assertTrue("EN string empty for $resId", en.isNotBlank())
            assertTrue("HI string empty for $resId", hi.isNotBlank())
        }

        assertEquals("Toolkit", baseContext.getString(R.string.nav_toolkit))
        assertFalse(
            "Hindi toolkit title should be localized",
            baseContext.getString(R.string.toolkit_title) == hiContext.getString(R.string.toolkit_title),
        )
    }

    @Test
    fun toolkitScreenRendersSixTilesAndHelpChipDialogOpens() {
        composeRule.setContent {
            QRShieldTheme(darkTheme = true) {
                ToolkitScreen(
                    hapticsEnabled = false,
                    reducedMotion = true,
                    onOpenScanTab = {},
                    onOpenGuardTab = {},
                )
            }
        }
        composeRule.waitForIdle()

        val tileTags = listOf(
            "toolkit_tile_xray",
            "toolkit_tile_spots",
            "toolkit_tile_share",
            "toolkit_tile_scam_game",
            "toolkit_tile_family",
            "toolkit_tile_poster",
        )
        tileTags.forEach { tag ->
            composeRule.onNodeWithTag(tag).performScrollTo().assertIsDisplayed()
        }
        composeRule.onNodeWithTag("shared_decoder_status_card").performScrollTo().assertIsDisplayed()

        // Open '?' plain-words help dialog
        composeRule.onNodeWithTag("toolkit_help_chip").performScrollTo().performClick()
        composeRule.waitForIdle()
        val helpTitle = ApplicationProvider.getApplicationContext<Context>().getString(R.string.toolkit_help_title)
        composeRule.onNodeWithText(helpTitle).assertIsDisplayed()
    }

    @Test
    fun localizedScanSourceLabelCoversAllSources() {
        var clipboardText = ""
        var sharedText = ""
        composeRule.setContent {
            QRShieldTheme(darkTheme = true) {
                clipboardText = localizedScanSourceLabel(ScanSource.CLIPBOARD.name)
                sharedText = localizedScanSourceLabel(ScanSource.SHARE_SHEET.name)
            }
        }
        composeRule.waitForIdle()
        assertEquals("Clipboard", clipboardText)
        assertEquals("Shared", sharedText)
    }

    private fun rotateBitmapForTest(src: Bitmap, degrees: Float): Bitmap {
        val rad = Math.toRadians(degrees.toDouble())
        val cos = kotlin.math.cos(rad)
        val sin = kotlin.math.sin(rad)
        val size = 480
        val out = IntArray(size * size) { Color.WHITE }
        val sw = src.width
        val sh = src.height
        val srcPx = IntArray(sw * sh)
        src.getPixels(srcPx, 0, sw, 0, 0, sw, sh)
        val cxDst = size / 2.0
        val cyDst = size / 2.0
        val cxSrc = sw / 2.0
        val cySrc = sh / 2.0
        for (dy in 0 until size) {
            val ry = dy - cyDst
            for (dx in 0 until size) {
                val rx = dx - cxDst
                val sx = kotlin.math.round(rx * cos + ry * sin + cxSrc).toInt()
                val sy = kotlin.math.round(-rx * sin + ry * cos + cySrc).toInt()
                if (sx in 0 until sw && sy in 0 until sh) {
                    out[dy * size + dx] = srcPx[sy * sw + sx]
                }
            }
        }
        return Bitmap.createBitmap(out, size, size, Bitmap.Config.ARGB_8888)
    }

    private fun buildQrGridCollage(payloads: List<String>, cols: Int, cellPx: Int): Bitmap {
        val rows = (payloads.size + cols - 1) / cols
        val w = cols * cellPx
        val h = rows * cellPx
        val outPx = IntArray(w * h) { Color.WHITE }
        val qrSize = (cellPx * 0.78f).toInt()
        val pad = (cellPx - qrSize) / 2
        payloads.forEachIndexed { idx, payload ->
            val col = idx % cols
            val row = idx / cols
            val qr = QrBitmapHelper.generateQrBitmap(payload, sizePx = qrSize)!!
            val qW = qr.width
            val qH = qr.height
            val qPx = IntArray(qW * qH)
            qr.getPixels(qPx, 0, qW, 0, 0, qW, qH)
            val dstX0 = col * cellPx + pad
            val dstY0 = row * cellPx + pad
            for (y in 0 until qH) {
                System.arraycopy(qPx, y * qW, outPx, (dstY0 + y) * w + dstX0, qW)
            }
        }
        return Bitmap.createBitmap(outPx, w, h, Bitmap.Config.ARGB_8888)
    }
}
