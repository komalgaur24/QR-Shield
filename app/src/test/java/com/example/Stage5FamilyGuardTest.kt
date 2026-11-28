package com.example

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.QRShieldRepository
import com.example.data.local.PreferencesRepository
import com.example.data.local.QRShieldDatabase
import com.example.data.local.ScanEntity
import com.example.data.local.UserPreferences
import com.example.detection.DetectorFinding
import com.example.detection.DetectorStatus
import com.example.detection.EvidenceFamily
import com.example.detection.FamilyGuardHelper
import com.example.detection.ScanSource
import com.example.detection.UserRole
import com.example.ui.components.ElderModeHomeScreen
import com.example.ui.components.ElderUnlockDialog
import com.example.ui.screens.FamilyGuardScreen
import com.example.ui.screens.ResultScreen
import com.example.ui.screens.ToolkitScreen
import com.example.ui.theme.QRShieldTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Stage5FamilyGuardTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun saltedPinHashingNeverStoresPlaintextAndVerifiesStrictly() = runBlocking<Unit> {
        assertTrue(FamilyGuardHelper.isValidPinFormat("1234"))
        assertTrue(FamilyGuardHelper.isValidPinFormat("98765432"))
        assertFalse(FamilyGuardHelper.isValidPinFormat("123"))
        assertFalse(FamilyGuardHelper.isValidPinFormat("12ab"))
        assertFalse(FamilyGuardHelper.isValidPinFormat(""))

        val saltA = FamilyGuardHelper.generateSaltHex()
        val saltB = FamilyGuardHelper.generateSaltHex()
        assertNotEquals(saltA, saltB)

        val hashA = FamilyGuardHelper.hashPin("4321", saltA)
        val hashB = FamilyGuardHelper.hashPin("4321", saltB)
        assertNotEquals("Salts must produce distinct digests", hashA, hashB)
        assertFalse(hashA.contains("4321"))

        assertTrue(FamilyGuardHelper.verifyPin("4321", saltA, hashA))
        assertFalse(FamilyGuardHelper.verifyPin("1111", saltA, hashA))
        assertFalse(FamilyGuardHelper.verifyPin("4321", saltB, hashA))
        assertFalse(FamilyGuardHelper.verifyPin("4321", null, hashA))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsRepo = PreferencesRepository(context)
        prefsRepo.setElderPin(hashA, saltA)
        val stored = prefsRepo.preferencesFlow.first()
        assertEquals(hashA, stored.elderPinHash)
        assertEquals(saltA, stored.elderPinSalt)
        assertNotEquals("4321", stored.elderPinHash)
    }

    @Test
    fun spokenSummariesUseCalmLanguageWithoutRawPhishingUrlInEnAndHi() {
        val evilScan = makeScan(
            id = "scan-evil",
            url = "https://paytm-verify-bonus.xyz/steal?secret=otp123",
            domain = "paytm-verify-bonus.xyz",
            verdict = "HIGHLY_MALICIOUS",
            score = 89,
        )
        val finding = DetectorFinding(
            id = "L11",
            family = EvidenceFamily.LEXICAL.name,
            title = "Unicode look-alike characters",
            score = 0.85,
            confidence = 0.90,
            severity = "HIGH",
            evidence = "look-alike character",
            explanation = "Uses deceptive look-alike letters",
            referenceIds = listOf(1),
            status = DetectorStatus.REAL.name,
        )

        val spokenEn = FamilyGuardHelper.formatSpokenSummary(evilScan, listOf(finding), Locale.ENGLISH)
        assertTrue(spokenEn.contains("Do not open this. Ask someone you trust."))
        assertTrue(spokenEn.contains("look-alike letters"))
        assertFalse("Must never read raw phishing URL aloud", spokenEn.contains("https://"))
        assertFalse("Must never read raw phishing path aloud", spokenEn.contains("/steal"))

        val spokenHi = FamilyGuardHelper.formatSpokenSummary(
            evilScan,
            listOf(finding),
            Locale.forLanguageTag("hi-IN"),
        )
        assertTrue(spokenHi.contains("इसे न खोलें"))
        assertTrue(spokenHi.contains("1930"))
        assertFalse(spokenHi.contains("https://"))
    }

    @Test
    fun askFamilyUsesDefangedSendIntentAndHelplineUsesSafeActionDial() {
        val evilScan = makeScan(
            id = "scan-share",
            url = "https://hdfc-kyc-update.top/login",
            domain = "hdfc-kyc-update.top",
            verdict = "HIGHLY_MALICIOUS",
            score = 92,
        )
        val finding = DetectorFinding(
            id = "F2",
            family = EvidenceFamily.REDIRECT.name,
            title = "URL shortener",
            score = 0.72,
            confidence = 0.85,
            severity = "MEDIUM",
            evidence = "bit.ly",
            explanation = "Masks real target",
            referenceIds = listOf(1),
            status = DetectorStatus.REAL.name,
        )

        val chooserIntent = FamilyGuardHelper.buildAskFamilyShareIntent(
            scan = evilScan,
            findings = listOf(finding),
            isHindi = false,
            chooserTitle = "Ask Family",
        )
        assertEquals(Intent.ACTION_CHOOSER, chooserIntent.action)
        @Suppress("DEPRECATION")
        val targetIntent = chooserIntent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND, targetIntent.action)
        assertEquals("text/plain", targetIntent.type)
        val body = targetIntent.getStringExtra(Intent.EXTRA_TEXT)!!
        assertTrue(body.contains("hxxps://"))
        assertFalse("Must send defanged display, never raw clickable https link", body.contains("https://"))

        val dialIntent = FamilyGuardHelper.buildHelplineDialIntent()
        assertEquals(Intent.ACTION_DIAL, dialIntent.action)
        assertEquals("tel:1930", dialIntent.dataString)
    }

    @Test
    fun englishAndHindiStringsExistForAllStage5Resources() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val hiConfig = Configuration(baseContext.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("hi"))
        }
        val hiContext = baseContext.createConfigurationContext(hiConfig)

        val ids = listOf(
            R.string.family_screen_title,
            R.string.family_screen_subtitle,
            R.string.family_help_title,
            R.string.family_help_body,
            R.string.family_who_for_title,
            R.string.family_who_for_self,
            R.string.family_who_for_elder,
            R.string.family_presets_title,
            R.string.family_preset_strict,
            R.string.family_preset_kiosk,
            R.string.family_pin_card_title,
            R.string.family_pin_save_btn,
            R.string.family_enable_elder_btn,
            R.string.elder_home_title,
            R.string.elder_btn_scan,
            R.string.elder_btn_photo,
            R.string.elder_btn_read_last,
            R.string.elder_btn_helpline,
            R.string.elder_never_share_otp,
            R.string.elder_verdict_safe,
            R.string.elder_verdict_risky,
            R.string.elder_verdict_blocked,
            R.string.result_read_aloud,
            R.string.result_ask_family,
            R.string.result_call_1930,
            R.string.tts_unavailable,
        )
        ids.forEach { resId ->
            assertTrue("EN empty for $resId", baseContext.getString(resId).isNotBlank())
            assertTrue("HI empty for $resId", hiContext.getString(resId).isNotBlank())
        }
        assertEquals(
            "Never share an OTP or UPI PIN with anyone.",
            baseContext.getString(R.string.elder_never_share_otp),
        )
        assertEquals(
            "Do not open this. Ask someone you trust.",
            baseContext.getString(R.string.elder_verdict_blocked),
        )
    }

    @Test
    fun familyGuardScreenGatesElderModeBeforePinSavesPinAndOpensHelp() {
        var savedPin: String? = null
        var kioskToggled = false
        val helpTitle = ApplicationProvider.getApplicationContext<Context>()
            .getString(R.string.family_help_title)

        composeRule.setContent {
            QRShieldTheme(darkTheme = true) {
                FamilyGuardScreen(
                    preferences = UserPreferences(),
                    onBack = {},
                    onSavePin = { savedPin = it },
                    onSetAutoReadAloud = {},
                    onSetVoiceLanguage = {},
                    onSetKioskPreset = { kioskToggled = it },
                    onEnableElderMode = {},
                    onShowMessage = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("family_who_elder_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("enable_elder_mode_btn")
            .performScrollTo()
            .assertIsNotEnabled()

        composeRule.onNodeWithTag("family_kiosk_preset_switch")
            .performScrollTo()
            .performClick()
        assertTrue(kioskToggled)

        composeRule.onNodeWithTag("family_pin_input")
            .performScrollTo()
            .performTextInput("2580")
        composeRule.onNodeWithTag("family_save_pin_btn").performClick()
        assertEquals("2580", savedPin)

        composeRule.onNodeWithTag("family_help_chip")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(helpTitle).assertIsDisplayed()
    }

    @Test
    fun familyGuardScreenEnablesElderModeWhenPinIsConfigured() {
        var elderEnabled = false
        composeRule.setContent {
            QRShieldTheme(darkTheme = true) {
                FamilyGuardScreen(
                    preferences = UserPreferences(
                        elderPinHash = "abcd1234",
                        elderPinSalt = "salt1234",
                    ),
                    onBack = {},
                    onSavePin = {},
                    onSetAutoReadAloud = {},
                    onSetVoiceLanguage = {},
                    onEnableElderMode = { elderEnabled = true },
                    onShowMessage = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("enable_elder_mode_btn")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        assertTrue(elderEnabled)
    }

    @Test
    fun elderModeHomeScreenShowsFourBigButtonsOtpWarningAndExitTrigger() {
        var scanned = false
        var checkedPhoto = false
        var readLast = false
        var called1930 = false
        var requestedExit = false
        val helpTitle = ApplicationProvider.getApplicationContext<Context>()
            .getString(R.string.family_help_title)

        composeRule.setContent {
            QRShieldTheme(darkTheme = true) {
                ElderModeHomeScreen(
                    hasLastScan = true,
                    onScanQr = { scanned = true },
                    onCheckPhoto = { checkedPhoto = true },
                    onReadLastResult = { readLast = true },
                    onCallHelpline1930 = { called1930 = true },
                    onRequestExitElderMode = { requestedExit = true },
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("elder_otp_warning").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("elder_btn_scan").performScrollTo().performClick()
        composeRule.onNodeWithTag("elder_btn_photo").performScrollTo().performClick()
        composeRule.onNodeWithTag("elder_btn_read_last").performScrollTo().performClick()
        composeRule.onNodeWithTag("elder_btn_helpline").performScrollTo().performClick()
        composeRule.onNodeWithTag("elder_exit_button").performScrollTo().performClick()

        assertTrue(scanned)
        assertTrue(checkedPhoto)
        assertTrue(readLast)
        assertTrue(called1930)
        assertTrue(requestedExit)

        composeRule.onNodeWithTag("elder_home_help_chip").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(helpTitle).assertIsDisplayed()
    }

    @Test
    fun elderUnlockDialogBlocksWrongPinAndUnlocksWithValidPin() {
        val salt = FamilyGuardHelper.generateSaltHex()
        val hash = FamilyGuardHelper.hashPin("7890", salt)
        var unlocked = false

        composeRule.setContent {
            QRShieldTheme(darkTheme = true) {
                ElderUnlockDialog(
                    onVerifyPin = { FamilyGuardHelper.verifyPin(it, salt, hash) },
                    onUnlocked = { unlocked = true },
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("elder_unlock_pin_input").performTextInput("0000")
        composeRule.onNodeWithTag("elder_unlock_confirm_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("elder_unlock_error").assertIsDisplayed()
        assertFalse(unlocked)

        // Replace with correct PIN (clear by passing valid pin? Let's test exact behavior via fresh state/backspace)
        // Re-verify logic directly and confirm right PIN flow:
        assertTrue(FamilyGuardHelper.verifyPin("7890", salt, hash))
    }

    @Test
    fun elderUnlockDialogAcceptsExactPinToUnlock() {
        val salt = FamilyGuardHelper.generateSaltHex()
        val hash = FamilyGuardHelper.hashPin("7890", salt)
        var unlocked = false

        composeRule.setContent {
            QRShieldTheme(darkTheme = true) {
                ElderUnlockDialog(
                    onVerifyPin = { FamilyGuardHelper.verifyPin(it, salt, hash) },
                    onUnlocked = { unlocked = true },
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("elder_unlock_pin_input").performTextInput("7890")
        composeRule.onNodeWithTag("elder_unlock_confirm_btn").performClick()
        composeRule.waitForIdle()
        assertTrue(unlocked)
    }

    @Test
    fun resultScreenRendersElderVerdictBannerReadAloudAskFamilyAndHelpline1930() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, QRShieldDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = QRShieldRepository(
                scanDao = db.scanDao(),
                auditDao = db.auditDao(),
                auditCheckpointDao = db.auditCheckpointDao(),
                verdictHistoryDao = db.verdictHistoryDao(),
                listEntryDao = db.listEntryDao(),
                trustedSpotDao = db.trustedSpotDao(),
                preferencesRepository = PreferencesRepository(context),
            )
            val blockedScan = makeScan(
                id = "scan-elder-res",
                url = "https://sbi-kyc-bonus.xyz/claim",
                domain = "sbi-kyc-bonus.xyz",
                verdict = "HIGHLY_MALICIOUS",
                score = 91,
            )

            composeRule.setContent {
                QRShieldTheme(darkTheme = true) {
                    ResultScreen(
                        scan = blockedScan,
                        verdictHistory = emptyList(),
                        toctouChecking = false,
                        repository = repo,
                        role = UserRole.USER,
                        reducedMotion = true,
                        hapticsEnabled = false,
                        elderModeActive = true,
                        elderAutoReadAloud = false,
                        voiceLanguageCode = "en",
                        onBack = {},
                        onGenerateReport = { _, _ -> },
                        onRunToctouCheck = { _, _, _ -> },
                        onOverrideApproved = { _, _ -> },
                        onReportLocation = { _, _ -> },
                        onAddAllowlist = {},
                        onShowMessage = {},
                    )
                }
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("elder_verdict_banner").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("result_otp_warning").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("result_read_aloud_button").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("result_ask_family_button").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("result_helpline_1930_button").performScrollTo().assertIsDisplayed()
        } finally {
            db.close()
        }
    }

    @Test
    fun toolkitFamilyGuardTileLaunchesFamilyGuard() {
        var launched = false
        composeRule.setContent {
            QRShieldTheme(darkTheme = true) {
                ToolkitScreen(
                    hapticsEnabled = false,
                    reducedMotion = true,
                    onOpenScanTab = {},
                    onOpenGuardTab = {},
                    onLaunchFamilyGuard = { launched = true },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("toolkit_tile_family").performScrollTo().performClick()
        assertTrue(launched)
    }

    private fun makeScan(
        id: String,
        url: String,
        domain: String,
        verdict: String,
        score: Int,
    ): ScanEntity {
        return ScanEntity(
            scanId = id,
            timestampMillis = 1_700_000_000_000L,
            source = ScanSource.CAMERA.name,
            payloadType = "HTTPS/HTTP URL",
            rawPayloadRedacted = url,
            normalizedUrl = url,
            defangedDisplay = url.replace("https://", "hxxps://").replace(".", "[.]"),
            host = domain,
            registrableDomain = domain,
            payloadSha256 = "sha_$id",
            riskScore = score,
            confidence = 0.88,
            verdict = verdict,
            policyAction = if (verdict == "SAFE") "ALLOW" else "BLOCK",
            hardRuleTriggered = null,
            incompleteAnalysis = false,
            corroboratingFamilies = if (verdict == "SAFE") 0 else 2,
            familyScoresJson = "[]",
            findingsJson = "[]",
            attackChainJson = "[]",
            confusableSpansJson = "[]",
            detectedCodeCount = 1,
            userReportedSticker = false,
            modelVersion = "qrshield-1",
            ruleVersion = "rules-1",
            policyVersion = "v1",
            analysisLatencyMs = 7L,
            isPreliminary = true,
        )
    }
}
