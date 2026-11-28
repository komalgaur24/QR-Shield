package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.UserPreferences
import com.example.detection.AuthenticityStatus
import com.example.detection.DecodedShareCandidate
import com.example.detection.DetectionEngine
import com.example.detection.DetectionInput
import com.example.detection.EvidenceFamily
import com.example.detection.LiveXRayTelemetry
import com.example.detection.PayloadParser
import com.example.detection.PolicySettings
import com.example.detection.QrAuthVerifier
import com.example.detection.QrBitmapHelper
import com.example.detection.QrShieldJwkSet
import com.example.detection.ScanSource
import com.example.detection.ScoreDerivationBuilder
import com.example.detection.ShareIntakeHandler
import com.example.detection.UserRole
import com.example.detection.Verdict
import com.example.ui.AnalysisProgressState
import com.example.ui.components.ScoreFormulaDerivationCard
import com.example.ui.components.ShareToCheckHubDialog
import com.example.ui.components.SharedMultiQrPickerDialog
import com.example.ui.screens.GuardPolicyScreen
import com.example.ui.screens.ScannerScreen
import com.example.ui.theme.QRShieldTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Stage3ShareAndScoringTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun shareTextSanitizesCapsLengthAndRejectsEmptyOrUnsupportedMime() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // Valid ACTION_SEND text with control characters + padding past 4096
        val dirtyLong = "\u0001\u0007https://example.org/promo?tag=" + "a".repeat(5000)
        val textIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, dirtyLong)
        }
        val textOutcome = ShareIntakeHandler.handleIncomingShareIntent(context, textIntent)
        assertNull(textOutcome.errorMessage)
        assertEquals(1, textOutcome.candidates.size)
        val cand = textOutcome.candidates.first()
        assertEquals(ScanSource.SHARE_SHEET, cand.source)
        assertTrue(cand.rawPayload.startsWith("https://example.org/promo"))
        assertTrue(cand.rawPayload.length <= ShareIntakeHandler.MAX_TEXT_LENGTH)
        assertFalse(cand.rawPayload.contains('\u0001'))

        // Empty shared text -> friendly error
        val emptyIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "   \u0000\u0002  ")
        }
        val emptyOutcome = ShareIntakeHandler.handleIncomingShareIntent(context, emptyIntent)
        assertTrue(emptyOutcome.candidates.isEmpty())
        assertNotNull(emptyOutcome.errorMessage)

        // Unsupported MIME without image URI -> friendly error
        val badMimeIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
        }
        val badMimeOutcome = ShareIntakeHandler.handleIncomingShareIntent(context, badMimeIntent)
        assertTrue(badMimeOutcome.candidates.isEmpty())
        assertTrue(badMimeOutcome.errorMessage!!.contains("Unsupported shared type"))
    }

    @Test
    fun shareSingleAndMultipleImagesDecodesMultipleQrsCapsAtEightAndHandlesOversizedFile() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cacheDir = File(context.cacheDir, "stage3_share_test").apply { mkdirs() }

        // 1) Collage image with 2 QR codes shared via ACTION_SEND
        val twoQrBmp = buildQrCollage(
            listOf("https://developer.android.com/jetpack", "https://bit.ly/share-test-1"),
            cellPx = 280,
        )
        val collageFile = File(cacheDir, "two_qrs.png")
        FileOutputStream(collageFile).use { out ->
            twoQrBmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        val singleImageIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, Uri.fromFile(collageFile))
        }
        val twoCodeOutcome = ShareIntakeHandler.handleIncomingShareIntent(context, singleImageIntent)
        assertNull(twoCodeOutcome.errorMessage)
        assertEquals(2, twoCodeOutcome.candidates.size)
        assertEquals(
            setOf("https://developer.android.com/jetpack", "https://bit.ly/share-test-1"),
            twoCodeOutcome.candidates.map { it.rawPayload }.toSet(),
        )
        assertTrue(twoCodeOutcome.candidates.all { it.source == ScanSource.SHARE_SHEET })

        // 2) ACTION_SEND_MULTIPLE with 10 images -> capped cleanly at 8
        val tenUris = ArrayList<Uri>(10)
        for (i in 1..10) {
            val bmp = QrBitmapHelper.generateQrBitmap("https://example.org/batch/$i", 260)!!
            val f = File(cacheDir, "batch_$i.png")
            FileOutputStream(f).use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out) }
            tenUris.add(Uri.fromFile(f))
        }
        val multiIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, tenUris)
        }
        val multiOutcome = ShareIntakeHandler.handleIncomingShareIntent(context, multiIntent)
        assertNull(multiOutcome.errorMessage)
        assertEquals(8, multiOutcome.candidates.size)
        assertTrue(multiOutcome.notices.any { it.contains("first 8 of 10") })

        // 3) Oversized (>16 MB) image fails safely with size error message
        val hugeFile = File(cacheDir, "oversized.png")
        RandomAccessFile(hugeFile, "rw").use { raf ->
            raf.setLength(17L * 1024L * 1024L)
        }
        val hugeOutcome = ShareIntakeHandler.decodeImageBatch(
            context = context,
            uris = listOf(Uri.fromFile(hugeFile)),
            source = ScanSource.GALLERY,
        )
        assertTrue(hugeOutcome.candidates.isEmpty())
        assertTrue(
            "Unexpected error: ${hugeOutcome.errorMessage}",
            hugeOutcome.errorMessage!!.contains("16 MB safety limit"),
        )

        cacheDir.deleteRecursively()
    }

    @Test
    fun explicitClipboardCheckReadsForegroundClipAndHandlesEmptyState() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

        cm.clearPrimaryClip()
        val (emptyText, emptyErr) = ShareIntakeHandler.readClipboardOnUserTap(context)
        assertNull(emptyText)
        assertNull(emptyErr)

        cm.setPrimaryClip(ClipData.newPlainText("url", "https://bit.ly/clip-verify"))
        val (readText, readErr) = ShareIntakeHandler.readClipboardOnUserTap(context)
        assertEquals("https://bit.ly/clip-verify", readText)
        assertNull(readErr)
    }

    @Test
    fun scoreDerivationMatchesDetectionEngineExactlyAcrossAllVerdictTiersAndModifiers() {
        // Test 1-5: clean HTTPS, allowlisted, shortener risky, homograph blocked, APK hard-rule
        val allowHost = "portal.example.edu"
        val (priv, jwk) = QrAuthVerifier.generateIssuerKeyPair("k-stage3")
        val signedRaw = QrAuthVerifier.signUrl("https://verify.example.com/menu?id=7", "k-stage3", priv)
        QrAuthVerifier.cacheIssuerKeys("verify.example.com", QrShieldJwkSet("verify.example.com", listOf(jwk)))

        val inputs = listOf(
            DetectionInput(
                rawPayload = "https://developer.android.com/guide",
                source = ScanSource.CAMERA,
            ),
            DetectionInput(
                rawPayload = "https://portal.example.edu/student/login",
                source = ScanSource.SHARE_SHEET,
                allowlistPatterns = listOf(allowHost),
            ),
            DetectionInput(
                rawPayload = "https://bit.ly/3xTrackParcel",
                source = ScanSource.CLIPBOARD,
            ),
            DetectionInput(
                rawPayload = "https://p\u0430ypal-verify.xyz/signin",
                source = ScanSource.CAMERA,
            ),
            DetectionInput(
                rawPayload = "https://cdn-update.top/installer.apk",
                source = ScanSource.GALLERY,
            ),
            DetectionInput(
                rawPayload = signedRaw,
                source = ScanSource.CAMERA,
                authenticity = QrAuthVerifier.verify(PayloadParser.parse(signedRaw), offlineOnly = true),
            ),
        )

        inputs.forEach { input ->
            val analysis = DetectionEngine.analyze(input)
            val derived = ScoreDerivationBuilder.derive(
                findings = analysis.findings,
                familyScores = analysis.familyScores,
                hardRuleTriggered = analysis.hardRuleTriggered,
                authenticityStatus = analysis.authenticity.status,
                incompleteAnalysis = analysis.incompleteAnalysis,
                recordedRiskScore = analysis.riskScore,
                recordedVerdict = analysis.verdict.name,
            )

            assertEquals(
                "RiskScore mismatch for ${input.rawPayload}",
                analysis.riskScore,
                derived.computedRiskScore,
            )
            assertEquals(
                "Confidence mismatch for ${input.rawPayload}",
                analysis.confidence,
                derived.confidenceScore,
                0.0001,
            )
            assertEquals(EvidenceFamily.entries.size, derived.familyBreakdown.size)
            assertTrue(derived.verdictRuleExplanation.isNotBlank())
        }

        // Explicitly confirm N12 -0.08 modifier appeared on verified signed payload
        val signedAnalysis = DetectionEngine.analyze(inputs.last())
        assertTrue(
            signedAnalysis.authenticity.status == AuthenticityStatus.A1_VERIFIED.name ||
                signedAnalysis.authenticity.status == AuthenticityStatus.A2_VERIFIED_TRUSTED.name
        )
        val signedDerived = ScoreDerivationBuilder.derive(
            findings = signedAnalysis.findings,
            familyScores = signedAnalysis.familyScores,
            hardRuleTriggered = signedAnalysis.hardRuleTriggered,
            authenticityStatus = signedAnalysis.authenticity.status,
            incompleteAnalysis = signedAnalysis.incompleteAnalysis,
            recordedRiskScore = signedAnalysis.riskScore,
            recordedVerdict = signedAnalysis.verdict.name,
        )
        assertTrue(signedDerived.modifierSteps.any { it.contains("N12 QR-Auth verified") })
    }

    @Test
    fun englishAndHindiStringsExistForStage3AndScoreFormula() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val hiConfig = Configuration(baseContext.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("hi"))
        }
        val hiContext = baseContext.createConfigurationContext(hiConfig)

        val ids = listOf(
            R.string.action_check_clipboard,
            R.string.clipboard_empty_toast,
            R.string.share_sheet_title,
            R.string.share_sheet_subtitle,
            R.string.share_pick_photos,
            R.string.share_paste_manual,
            R.string.share_multi_title,
            R.string.share_multi_subtitle,
            R.string.share_help_title,
            R.string.share_help_body,
            R.string.formula_title,
            R.string.formula_help_title,
            R.string.formula_help_body,
            R.string.guard_verify_qr,
        )
        ids.forEach { resId ->
            assertTrue("EN empty for $resId", baseContext.getString(resId).isNotBlank())
            assertTrue("HI empty for $resId", hiContext.getString(resId).isNotBlank())
        }
        assertFalse(
            baseContext.getString(R.string.formula_title) ==
                hiContext.getString(R.string.formula_title)
        )
    }

    @Test
    fun scoreFormulaDerivationCardExpandsNoisyOrStepsAndTriggersHelp() {
        val analysis = DetectionEngine.analyze(
            DetectionInput(
                rawPayload = "https://bit.ly/3xTestClaim",
                source = ScanSource.SHARE_SHEET,
            )
        )
        val derivation = ScoreDerivationBuilder.derive(
            findings = analysis.findings,
            familyScores = analysis.familyScores,
            hardRuleTriggered = analysis.hardRuleTriggered,
            authenticityStatus = analysis.authenticity.status,
            incompleteAnalysis = analysis.incompleteAnalysis,
            recordedRiskScore = analysis.riskScore,
            recordedVerdict = analysis.verdict.name,
        )
        var helpClicked = false

        composeRule.setContent {
            QRShieldTheme(darkTheme = true) {
                ScoreFormulaDerivationCard(
                    derivation = derivation,
                    riskScore = analysis.riskScore,
                    onHelpClick = { helpClicked = true },
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("score_formula_card").assertIsDisplayed()
        composeRule.onNodeWithTag("score_formula_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("2) Noisy-OR Per Family: P(F) = 1 - Π(1 - score·conf)")
            .assertIsDisplayed()

        composeRule.onNodeWithTag("formula_help_chip").performClick()
        assertTrue(helpClicked)
    }

    @Test
    fun shareToCheckHubAndMultiQrPickerDialogsWork() {
        val a1 = DetectionEngine.analyze(DetectionInput("https://example.org", ScanSource.GALLERY))
        val a2 = DetectionEngine.analyze(DetectionInput("https://bit.ly/demo", ScanSource.GALLERY))
        val c1 = DecodedShareCandidate("https://example.org", ScanSource.GALLERY, 2, "Original", a1)
        val c2 = DecodedShareCandidate("https://bit.ly/demo", ScanSource.GALLERY, 2, "Contrast", a2)

        var pickedCandidate: DecodedShareCandidate? = null
        var pickPhotosClicked = false
        var checkClipboardClicked = false

        composeRule.setContent {
            QRShieldTheme(darkTheme = true) {
                ShareToCheckHubDialog(
                    onPickPhotos = { pickPhotosClicked = true },
                    onCheckClipboard = { checkClipboardClicked = true },
                    onPasteManual = {},
                    onDismiss = {},
                )
                SharedMultiQrPickerDialog(
                    candidates = listOf(c1, c2),
                    notices = listOf("Checked first 8 of 10 shared images."),
                    onSelectCandidate = { pickedCandidate = it },
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("share_to_check_hub").assertIsDisplayed()
        composeRule.onNodeWithTag("share_hub_pick_photos").performClick()
        composeRule.onNodeWithTag("share_hub_check_clipboard").performClick()
        assertTrue(pickPhotosClicked)
        assertTrue(checkClipboardClicked)

        composeRule.onNodeWithTag("shared_multi_picker_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("shared_candidate_1").performClick()
        assertEquals("https://bit.ly/demo", pickedCandidate?.rawPayload)
    }

    @Test
    fun guardSignAndVerifyQrRoundTripWorksAndScannerShowsClipboardTile() {
        composeRule.setContent {
            QRShieldTheme(darkTheme = true) {
                GuardPolicyScreen(
                    preferences = UserPreferences(policy = PolicySettings(role = UserRole.ADMIN.name)),
                    listEntries = emptyList(),
                    policySimDiffs = emptyList(),
                    xRayTelemetry = LiveXRayTelemetry(),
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

        composeRule.onNodeWithTag("guard_sign_qr_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Signed QR-Auth Payload Ready").assertIsDisplayed()
        composeRule.onNodeWithText("Close").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("guard_verify_qr_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guard_verify_result").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun scannerScreenDisplaysClipboardQuickTile() {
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
        composeRule.onNodeWithTag("check_clipboard_button").assertIsDisplayed()
    }

    private fun buildQrCollage(payloads: List<String>, cellPx: Int): Bitmap {
        val cols = payloads.size
        val w = cols * cellPx
        val h = cellPx
        val outPx = IntArray(w * h) { Color.WHITE }
        val qrSize = (cellPx * 0.78f).toInt()
        val pad = (cellPx - qrSize) / 2
        payloads.forEachIndexed { idx, payload ->
            val qr = QrBitmapHelper.generateQrBitmap(payload, sizePx = qrSize)!!
            val qW = qr.width
            val qH = qr.height
            val qPx = IntArray(qW * qH)
            qr.getPixels(qPx, 0, qW, 0, 0, qW, qH)
            val dstX0 = idx * cellPx + pad
            val dstY0 = pad
            for (y in 0 until qH) {
                System.arraycopy(qPx, y * qW, outPx, (dstY0 + y) * w + dstX0, qW)
            }
        }
        return Bitmap.createBitmap(outPx, w, h, Bitmap.Config.ARGB_8888)
    }
}
