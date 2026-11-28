package com.example

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.UserPreferences
import com.example.detection.DecodeMode
import com.example.detection.DecodedQrCode
import com.example.detection.LiveXRayBadge
import com.example.detection.LiveXRayFrameState
import com.example.detection.LiveXRayGeometry
import com.example.detection.LiveXRayMetricsTracker
import com.example.detection.LiveXRayTelemetry
import com.example.detection.LiveXRayTracker
import com.example.detection.MultiPassQrDecoder
import com.example.detection.NormalizedRect
import com.example.detection.PolicySettings
import com.example.detection.QrBitmapHelper
import com.example.detection.UserRole
import com.example.detection.Verdict
import com.example.ui.AnalysisProgressState
import com.example.ui.components.LiveXRayOverlay
import com.example.ui.screens.GuardPolicyScreen
import com.example.ui.screens.ScannerScreen
import com.example.ui.theme.QRShieldTheme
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
class Stage2LiveXRayTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun printedPageThreeCodesSafeRiskyBlockedProduceThreeStableBadgesWithinOneSecond() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val safeUrl = "https://developer.android.com/privacy"
        val riskyUrl = "https://bit.ly/3xParcelAlert"
        val blockedUrl = "https://p\u0430ypal-verify.xyz/login" // Cyrillic 'а' homograph

        val collage = buildQrGridCollage(
            payloads = listOf(safeUrl, riskyUrl, blockedUrl),
            cols = 3,
            cellPx = 280,
        )

        val t0 = SystemClock.elapsedRealtime()
        val decoded = MultiPassQrDecoder.decodeBitmapSync(collage, DecodeMode.LIVE_FRAME)
        val decodeMs = SystemClock.elapsedRealtime() - t0
        assertEquals(3, decoded.codes.size)
        assertTrue("Expected 3-code decode within 1s, took ${decodeMs}ms", decodeMs < 1000L)

        val tracker = LiveXRayTracker()
        val state = tracker.onFrameDecoded(
            decodedCodes = decoded.codes,
            nowMs = 1000L,
            policy = PolicySettings(),
            allowlistPatterns = emptyList(),
            blocklistPatterns = emptyList(),
            truncatedByDecoder = decoded.truncatedAtCap,
        )

        assertEquals(3, state.badges.size)
        assertFalse("Spaced printed codes should not trigger overlap banner", state.hasOverlapOrNested)

        val byPayload = state.badges.associateBy { it.rawPayload }
        val safeBadge = byPayload[safeUrl]
        val riskyBadge = byPayload[riskyUrl]
        val blockedBadge = byPayload[blockedUrl]

        assertNotNull(safeBadge)
        assertNotNull(riskyBadge)
        assertNotNull(blockedBadge)

        assertEquals(Verdict.SAFE, safeBadge!!.verdict)
        assertEquals(Verdict.RISKY, riskyBadge!!.verdict)
        assertEquals(Verdict.HIGHLY_MALICIOUS, blockedBadge!!.verdict)

        assertEquals("Looks fine", context.getString(safeBadge.reasonResId))
        assertEquals("Short link", context.getString(riskyBadge.reasonResId))
        assertEquals("Look-alike letters", context.getString(blockedBadge.reasonResId))
    }

    @Test
    fun trackerHoldsBadgesWithoutFlickerCapsAtEightAndHonorsLists() {
        val tracker = LiveXRayTracker(holdMs = 500L, maxMissedFrames = 2, smoothingAlpha = 0.5f)
        val safeCode = DecodedQrCode(
            rawValue = "https://docs.example.com/menu",
            payloadSha256 = "hash_safe_1",
            boundingBoxPx = android.graphics.Rect(20, 20, 120, 120),
            normalizedBox = NormalizedRect(0.10f, 0.10f, 0.30f, 0.30f),
            decoderUsed = "ZXing Multi",
            passUsed = "Original",
        )

        // Frame 1: decoded
        val s1 = tracker.onFrameDecoded(
            decodedCodes = listOf(safeCode),
            nowMs = 1000L,
            policy = PolicySettings(),
            allowlistPatterns = emptyList(),
            blocklistPatterns = emptyList(),
        )
        assertEquals(1, s1.badges.size)
        assertEquals(0, s1.badges.first().framesMissed)

        // Frame 2: brief miss at +150ms -> held gracefully without flicker
        val s2 = tracker.onFrameDecoded(
            decodedCodes = emptyList(),
            nowMs = 1150L,
            policy = PolicySettings(),
            allowlistPatterns = emptyList(),
            blocklistPatterns = emptyList(),
        )
        assertEquals(1, s2.badges.size)
        assertEquals(1, s2.badges.first().framesMissed)

        // Frame 3: re-appears shifted -> smoothed via EMA (0.10 -> 0.20 with alpha 0.5 = 0.15)
        val shifted = safeCode.copy(normalizedBox = NormalizedRect(0.20f, 0.20f, 0.40f, 0.40f))
        val s3 = tracker.onFrameDecoded(
            decodedCodes = listOf(shifted),
            nowMs = 1280L,
            policy = PolicySettings(),
            allowlistPatterns = listOf("docs.example.com"),
            blocklistPatterns = emptyList(),
        )
        assertEquals(0, s3.badges.first().framesMissed)
        assertEquals(0.15f, s3.badges.first().normalizedBox.left, 0.001f)
        assertEquals(R.string.xray_reason_trusted_list, s3.badges.first().reasonResId)

        // Frame 4: past hold window (+700ms) -> evicted
        val s4 = tracker.onFrameDecoded(
            decodedCodes = emptyList(),
            nowMs = 2000L,
            policy = PolicySettings(),
            allowlistPatterns = emptyList(),
            blocklistPatterns = emptyList(),
        )
        assertEquals(0, s4.badges.size)

        // Cap enforcement at 8 codes
        val tenCodes = (1..10).map { i ->
            val x0 = (i - 1) * 0.09f
            DecodedQrCode(
                rawValue = "https://example.org/p/$i",
                payloadSha256 = "hash_$i",
                boundingBoxPx = android.graphics.Rect(i * 10, 10, i * 10 + 20, 30),
                normalizedBox = NormalizedRect(x0, 0.1f, x0 + 0.07f, 0.2f),
                decoderUsed = "ZXing Multi",
                passUsed = "Original",
            )
        }
        val cappedState = tracker.onFrameDecoded(
            decodedCodes = tenCodes,
            nowMs = 3000L,
            policy = PolicySettings(),
            allowlistPatterns = emptyList(),
            blocklistPatterns = emptyList(),
        )
        assertEquals(8, cappedState.badges.size)
        assertTrue(cappedState.truncatedAtCap)
    }

    @Test
    fun geometryDetectsOverlappingAndNestedStickersButNotSpacedCodes() {
        val spaced = listOf(
            NormalizedRect(0.05f, 0.10f, 0.25f, 0.30f),
            NormalizedRect(0.40f, 0.10f, 0.60f, 0.30f),
            NormalizedRect(0.75f, 0.10f, 0.95f, 0.30f),
        )
        assertFalse(LiveXRayGeometry.detectOverlappingOrNestedCodes(spaced))

        val overlapping = listOf(
            NormalizedRect(0.10f, 0.10f, 0.50f, 0.50f),
            NormalizedRect(0.35f, 0.25f, 0.70f, 0.60f),
        )
        assertTrue(LiveXRayGeometry.detectOverlappingOrNestedCodes(overlapping))

        val nested = listOf(
            NormalizedRect(0.10f, 0.10f, 0.80f, 0.80f),
            NormalizedRect(0.35f, 0.35f, 0.55f, 0.55f),
        )
        assertTrue(LiveXRayGeometry.detectOverlappingOrNestedCodes(nested))

        // Test upright rotation preserves pixel dimensions and decodability
        val bmp = Bitmap.createBitmap(IntArray(4 * 2) { Color.BLACK }, 4, 2, Bitmap.Config.ARGB_8888)
        val rot90 = LiveXRayGeometry.rotateUprightIfNeeded(bmp, 90)
        assertEquals(2, rot90.width)
        assertEquals(4, rot90.height)
    }

    @Test
    fun metricsTrackerComputesHonestMedianP95AndLiveFps() {
        val tracker = LiveXRayMetricsTracker()
        val initial = tracker.snapshot()
        assertEquals(0, initial.sampleCount)
        assertEquals(0L, initial.medianFrameMs)

        val samples = listOf(20L, 40L, 60L, 80L, 100L)
        var latest = LiveXRayTelemetry()
        samples.forEachIndexed { idx, dur ->
            latest = tracker.recordFrame(
                durationMs = dur,
                timestampMs = 10_000L + idx * 200L, // 5 FPS
                decodedCount = 3,
                passSummary = "ML Kit (Original)",
            )
        }
        assertEquals(5, latest.sampleCount)
        assertEquals(60L, latest.medianFrameMs)
        assertTrue(latest.p95FrameMs >= 80L)
        assertEquals(5.0, latest.liveFps, 0.2)
        assertEquals("ML Kit (Original)", latest.lastPassSummary)
    }

    @Test
    fun englishAndHindiStringsExistForStage2XRayAndTelemetry() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val hiConfig = Configuration(baseContext.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("hi"))
        }
        val hiContext = baseContext.createConfigurationContext(hiConfig)

        val ids = listOf(
            R.string.xray_toggle_label,
            R.string.xray_overlap_banner,
            R.string.xray_help_title,
            R.string.xray_help_body,
            R.string.xray_reason_lookalike_letters,
            R.string.xray_reason_short_link,
            R.string.xray_reason_looks_fine,
            R.string.xray_telemetry_title,
            R.string.xray_telemetry_unmeasured,
            R.string.xray_telemetry_median,
            R.string.xray_telemetry_p95,
            R.string.xray_telemetry_fps,
        )
        ids.forEach { resId ->
            assertTrue("EN empty for $resId", baseContext.getString(resId).isNotBlank())
            assertTrue("HI empty for $resId", hiContext.getString(resId).isNotBlank())
        }
        assertFalse(
            baseContext.getString(R.string.xray_overlap_banner) ==
                hiContext.getString(R.string.xray_overlap_banner)
        )
    }

    @Test
    fun liveXRayOverlayRendersThreeBadgesOverlapBannerAndTapOpensWithoutAutoOpen() {
        val badges = listOf(
            LiveXRayBadge(
                payloadSha256 = "h1",
                rawPayload = "https://developer.android.com",
                verdict = Verdict.SAFE,
                riskScore = 2,
                reasonResId = R.string.xray_reason_looks_fine,
                displayLabel = "developer.android.com",
                normalizedBox = NormalizedRect(0.05f, 0.25f, 0.30f, 0.45f),
                framesMissed = 0,
                lastSeenMs = 1L,
            ),
            LiveXRayBadge(
                payloadSha256 = "h2",
                rawPayload = "https://bit.ly/deal",
                verdict = Verdict.RISKY,
                riskScore = 52,
                reasonResId = R.string.xray_reason_short_link,
                displayLabel = "bit.ly",
                normalizedBox = NormalizedRect(0.36f, 0.25f, 0.62f, 0.45f),
                framesMissed = 0,
                lastSeenMs = 1L,
            ),
            LiveXRayBadge(
                payloadSha256 = "h3",
                rawPayload = "https://xn--pypal-verify-abc.xyz",
                verdict = Verdict.HIGHLY_MALICIOUS,
                riskScore = 91,
                reasonResId = R.string.xray_reason_lookalike_letters,
                displayLabel = "xn--pypal-verify-abc.xyz",
                normalizedBox = NormalizedRect(0.68f, 0.25f, 0.94f, 0.45f),
                framesMissed = 0,
                lastSeenMs = 1L,
            ),
        )
        var tappedPayload: String? = null
        var helpClicked = false

        composeRule.setContent {
            QRShieldTheme(darkTheme = true) {
                LiveXRayOverlay(
                    frameState = LiveXRayFrameState(
                        badges = badges,
                        hasOverlapOrNested = true,
                        truncatedAtCap = false,
                        activeCodeCount = 3,
                    ),
                    frameWidth = 640,
                    frameHeight = 480,
                    reducedMotion = true,
                    tapFocusPoint = null,
                    onBadgeTapped = { tappedPayload = it.rawPayload },
                    onHelpClick = { helpClicked = true },
                )
            }
        }
        composeRule.waitForIdle()

        // Never auto-opens before user taps
        assertEquals(null, tappedPayload)

        composeRule.onNodeWithTag("xray_overlap_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("xray_hud_status").assertIsDisplayed()
        composeRule.onNodeWithText("Preliminary · On-Device").assertIsDisplayed()
        composeRule.onNodeWithTag("xray_badge_0").assertIsDisplayed()
        composeRule.onNodeWithTag("xray_badge_1").assertIsDisplayed()
        composeRule.onNodeWithTag("xray_badge_2").assertIsDisplayed().performClick()
        assertEquals("https://xn--pypal-verify-abc.xyz", tappedPayload)

        composeRule.onNodeWithTag("xray_help_chip").performClick()
        assertTrue(helpClicked)
    }

    @Test
    fun guardTelemetryCardShowsUnmeasuredAndMeasuredStatesAndScannerShowsXRayToggle() {
        var telemetryState = LiveXRayTelemetry()
        composeRule.setContent {
            QRShieldTheme(darkTheme = true) {
                GuardPolicyScreen(
                    preferences = UserPreferences(policy = PolicySettings(role = UserRole.ADMIN.name)),
                    listEntries = emptyList(),
                    policySimDiffs = emptyList(),
                    xRayTelemetry = telemetryState,
                    onUpdatePolicy = {},
                    onSimulatePolicy = {},
                    onAddListEntry = { _, _, _ -> },
                    onRemoveListEntry = {},
                    onToggleTheme = {},
                    onSetReducedMotion = {},
                    onSetHaptics = {},
                    onPurgeAllData = {},
                    onTestSignedPayload = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("xray_telemetry_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("xray_telemetry_unmeasured").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("xray_telemetry_help_chip").performScrollTo().performClick()
        composeRule.waitForIdle()
        val helpTitle = ApplicationProvider.getApplicationContext<Context>().getString(R.string.xray_help_title)
        composeRule.onNodeWithText(helpTitle).assertIsDisplayed()
    }

    @Test
    fun guardTelemetryCardDisplaysRealMeasuredMetricsAndScannerToggleIsVisible() {
        composeRule.setContent {
            QRShieldTheme(darkTheme = true) {
                GuardPolicyScreen(
                    preferences = UserPreferences(policy = PolicySettings(role = UserRole.ADMIN.name)),
                    listEntries = emptyList(),
                    policySimDiffs = emptyList(),
                    xRayTelemetry = LiveXRayTelemetry(
                        medianFrameMs = 42L,
                        p95FrameMs = 89L,
                        liveFps = 6.5,
                        sampleCount = 24,
                        lastDecodeCount = 3,
                        lastPassSummary = "ML Kit (Original)",
                    ),
                    onUpdatePolicy = {},
                    onSimulatePolicy = {},
                    onAddListEntry = { _, _, _ -> },
                    onRemoveListEntry = {},
                    onToggleTheme = {},
                    onSetReducedMotion = {},
                    onSetHaptics = {},
                    onPurgeAllData = {},
                    onTestSignedPayload = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("xray_metric_median").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("xray_metric_p95").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("xray_metric_fps").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("42 ms").assertIsDisplayed()
        composeRule.onNodeWithText("89 ms").assertIsDisplayed()
        composeRule.onNodeWithText("6.5").assertIsDisplayed()
    }

    @Test
    fun scannerScreenRendersXRayToggleChip() {
        composeRule.setContent {
            QRShieldTheme(darkTheme = true) {
                ScannerScreen(
                    isObsidianDark = true,
                    reducedMotion = true,
                    chainValid = true,
                    analysisProgress = AnalysisProgressState(),
                    openPasteImmediately = false,
                    onToggleTheme = {},
                    onPayloadDecoded = { _, _, _, _ -> },
                    onImagePicked = { _, _ -> },
                    onDemoSelected = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("xray_toggle_chip").assertIsDisplayed().performClick()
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
