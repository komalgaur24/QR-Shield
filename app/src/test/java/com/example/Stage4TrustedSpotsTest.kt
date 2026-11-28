package com.example

import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.QRShieldRepository
import com.example.data.local.PreferencesRepository
import com.example.data.local.QRShieldDatabase
import com.example.data.local.ScanEntity
import com.example.data.local.TrustedSpotEntity
import com.example.detection.ScanSource
import com.example.detection.SpotCheckStatus
import com.example.detection.SpotComparisonResult
import com.example.detection.SpotMatchReason
import com.example.detection.TrustedSpotMatcher
import com.example.ui.components.SaveTrustedSpotDialog
import com.example.ui.components.SpotMatchBannerCard
import com.example.ui.components.SwapAlarmFullScreenOverlay
import com.example.ui.screens.ToolkitScreen
import com.example.ui.screens.TrustedSpotsScreen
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
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Stage4TrustedSpotsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun coarseRoundingQuantizesTo100MetersAndMatchesNearbySpotOnlyWithin200Meters() {
        assertEquals(28.614, TrustedSpotMatcher.roundTo100Meters(28.61394), 0.0001)
        assertEquals(77.209, TrustedSpotMatcher.roundTo100Meters(77.20912), 0.0001)

        val canteenSpot = TrustedSpotEntity(
            spotId = "spot-1",
            name = "College canteen menu",
            registrableDomain = "college.edu",
            addressFingerprint = "abc123",
            expectedDisplay = "hxxps://canteen[.]college[.]edu/menu",
            coarseLat = TrustedSpotMatcher.roundTo100Meters(28.6139),
            coarseLon = TrustedSpotMatcher.roundTo100Meters(77.2090),
            createdAtMillis = 1000L,
        )
        val noLocationSpot = TrustedSpotEntity(
            spotId = "spot-2",
            name = "Bookshop Counter",
            registrableDomain = "books.org",
            addressFingerprint = "def456",
            expectedDisplay = "hxxps://books[.]org/pay",
            coarseLat = null,
            coarseLon = null,
            createdAtMillis = 900L,
        )

        // Nearby measurement (~35 m away) finds canteenSpot
        val nearMatch = TrustedSpotMatcher.findNearestSpot(
            spots = listOf(canteenSpot, noLocationSpot),
            coarseLat = 28.6141,
            coarseLon = 77.2092,
        )
        assertNotNull(nearMatch)
        assertEquals("spot-1", nearMatch!!.first.spotId)

        // Far away measurement (~1.6 km away) returns null
        val farMatch = TrustedSpotMatcher.findNearestSpot(
            spots = listOf(canteenSpot, noLocationSpot),
            coarseLat = 28.628,
            coarseLon = 77.222,
        )
        assertNull(farMatch)
    }

    @Test
    fun spotComparisonDetectsMatchingDomainVsSwappedSticker() {
        val originalScan = makeScan(
            id = "scan-orig",
            url = "https://canteen.college.edu/menu",
            domain = "college.edu",
            verdict = "SAFE",
            score = 4,
        )
        val spot = TrustedSpotEntity(
            spotId = "spot-canteen",
            name = "College canteen menu",
            registrableDomain = TrustedSpotMatcher.extractDomainKey(originalScan),
            addressFingerprint = TrustedSpotMatcher.computeAddressFingerprint(originalScan),
            expectedDisplay = originalScan.defangedDisplay,
            coarseLat = 28.614,
            coarseLon = 77.209,
            createdAtMillis = 1000L,
        )

        // Exact match -> MATCHES_SPOT + exactAddressMatch
        val sameRes = TrustedSpotMatcher.compareScanAgainstSpot(
            scan = originalScan,
            spot = spot,
            matchReason = SpotMatchReason.USER_SELECTED,
        )
        assertEquals(SpotCheckStatus.MATCHES_SPOT, sameRes.status)
        assertTrue(sameRes.exactAddressMatch)

        // Same domain, changed path -> MATCHES_SPOT with exactAddressMatch = false
        val sameDomainNewPath = makeScan(
            id = "scan-menu2",
            url = "https://canteen.college.edu/menu?day=fri",
            domain = "college.edu",
            verdict = "SAFE",
            score = 5,
        )
        val pathChangedRes = TrustedSpotMatcher.compareScanAgainstSpot(
            scan = sameDomainNewPath,
            spot = spot,
            matchReason = SpotMatchReason.USER_SELECTED,
        )
        assertEquals(SpotCheckStatus.MATCHES_SPOT, pathChangedRes.status)
        assertFalse(pathChangedRes.exactAddressMatch)

        // Different domain (sticker pasted on top) -> SWAPPED_STICKER
        val attackerScan = makeScan(
            id = "scan-swap",
            url = "https://canteen-bonus-claim.xyz/verify",
            domain = "canteen-bonus-claim.xyz",
            verdict = "HIGHLY_MALICIOUS",
            score = 84,
        )
        val swapRes = TrustedSpotMatcher.compareScanAgainstSpot(
            scan = attackerScan,
            spot = spot,
            matchReason = SpotMatchReason.NEARBY_COARSE_LOCATION,
            distanceMeters = 45.0,
        )
        assertEquals(SpotCheckStatus.SWAPPED_STICKER, swapRes.status)
        assertEquals("college.edu", swapRes.expectedDomain)
        assertEquals("canteen-bonus-claim.xyz", swapRes.foundDomain)
    }

    @Test
    fun repositorySavesDeletesAndPurgesTrustedSpotsWithValidAuditChain() = runBlocking<Unit> {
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
            val savedScan = repo.scanAndPersist(
                rawPayload = "https://developer.android.com/menu",
                source = ScanSource.CAMERA,
            )
            val spot = repo.saveTrustedSpot(
                scan = savedScan,
                name = "Metro Gate 3",
                coarseLat = 28.61394,
                coarseLon = 77.20912,
            )
            assertEquals("android.com", spot.registrableDomain)
            assertEquals(28.614, spot.coarseLat!!, 0.0001)
            assertEquals(1, repo.getAllTrustedSpots().size)

            repo.deleteTrustedSpot(spot.spotId, spot.name)
            assertEquals(0, repo.getAllTrustedSpots().size)
            assertTrue(repo.verifyAuditChain().isValid)

            repo.saveTrustedSpot(savedScan, "Keep Before Purge", null, null)
            assertEquals(1, repo.getAllTrustedSpots().size)
            repo.deleteAllUserData()
            assertEquals(0, repo.getAllTrustedSpots().size)
            assertTrue(repo.verifyAuditChain().isValid)
        } finally {
            db.close()
        }
    }

    @Test
    fun englishAndHindiStringsExistForStage4TrustedSpots() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val hiConfig = Configuration(baseContext.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("hi"))
        }
        val hiContext = baseContext.createConfigurationContext(hiConfig)

        val ids = listOf(
            R.string.spots_screen_title,
            R.string.spots_screen_subtitle,
            R.string.spots_help_title,
            R.string.spots_help_body,
            R.string.spots_empty_title,
            R.string.spots_save_button,
            R.string.spots_save_title,
            R.string.spots_matches_badge,
            R.string.spots_swap_alert_title,
            R.string.spots_swap_expected,
            R.string.spots_swap_found,
            R.string.spots_swap_report_btn,
            R.string.spots_swap_do_not_open,
        )
        ids.forEach { resId ->
            assertTrue("EN empty for $resId", baseContext.getString(resId).isNotBlank())
            assertTrue("HI empty for $resId", hiContext.getString(resId).isNotBlank())
        }
        assertFalse(
            baseContext.getString(R.string.spots_swap_alert_title) ==
                hiContext.getString(R.string.spots_swap_alert_title)
        )
    }

    @Test
    fun trustedSpotsScreenDisplaysListHelpCheckNowAndDelete() {
        val spot = TrustedSpotEntity(
            spotId = "s-1",
            name = "College canteen menu",
            registrableDomain = "college.edu",
            addressFingerprint = "deadbeef0123456789",
            expectedDisplay = "hxxps://canteen[.]college[.]edu/menu",
            coarseLat = 28.614,
            coarseLon = 77.209,
            createdAtMillis = 1000L,
        )
        var checkedSpot: TrustedSpotEntity? = null
        var deletedSpot: TrustedSpotEntity? = null

        composeRule.setContent {
            QRShieldTheme(darkTheme = true) {
                TrustedSpotsScreen(
                    spots = listOf(spot),
                    onBack = {},
                    onCheckSpotWithScanner = { checkedSpot = it },
                    onDeleteSpot = { deletedSpot = it },
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("trusted_spot_card_0").assertIsDisplayed()
        composeRule.onNodeWithText("College canteen menu").assertIsDisplayed()
        composeRule.onNodeWithTag("check_spot_btn_0").performClick()
        assertEquals("s-1", checkedSpot?.spotId)

        composeRule.onNodeWithTag("delete_spot_btn_0").performClick()
        assertEquals("s-1", deletedSpot?.spotId)

        composeRule.onNodeWithTag("spots_help_chip").performClick()
        composeRule.waitForIdle()
        val helpTitle = ApplicationProvider.getApplicationContext<Context>().getString(R.string.spots_help_title)
        composeRule.onNodeWithText(helpTitle).assertIsDisplayed()
    }

    @Test
    fun saveSpotDialogSavesWithNameAndOptionalLocation() {
        val safeScan = makeScan(
            id = "scan-1",
            url = "https://canteen.college.edu/menu",
            domain = "college.edu",
            verdict = "SAFE",
            score = 3,
        )
        var savedName: String? = null

        composeRule.setContent {
            QRShieldTheme(darkTheme = true) {
                SaveTrustedSpotDialog(
                    scan = safeScan,
                    onSave = { name, _, _ -> savedName = name },
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()

        // Name required, location optional
        composeRule.onNodeWithTag("confirm_save_spot_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("save_spot_name_input").performTextInput("College canteen menu")
        composeRule.onNodeWithTag("confirm_save_spot_button").assertIsEnabled().performClick()
        assertEquals("College canteen menu", savedName)
    }

    @Test
    fun spotMatchBannerAndSwapOverlayHandleReportAndDoNotOpen() {
        val safeScan = makeScan(
            id = "scan-1b",
            url = "https://canteen.college.edu/menu",
            domain = "college.edu",
            verdict = "SAFE",
            score = 3,
        )
        val swapScan = makeScan(
            id = "scan-2",
            url = "https://evil-pay.xyz/steal",
            domain = "evil-pay.xyz",
            verdict = "HIGHLY_MALICIOUS",
            score = 88,
        )
        val savedSpot = TrustedSpotEntity(
            spotId = "s-canteen",
            name = "College canteen menu",
            registrableDomain = "college.edu",
            addressFingerprint = TrustedSpotMatcher.computeAddressFingerprint(safeScan),
            expectedDisplay = safeScan.defangedDisplay,
            coarseLat = null,
            coarseLon = null,
            createdAtMillis = 1000L,
        )
        val swapComp = TrustedSpotMatcher.compareScanAgainstSpot(
            scan = swapScan,
            spot = savedSpot,
            matchReason = SpotMatchReason.USER_SELECTED,
        )

        var reportedClicked = false
        var doNotOpenClicked = false

        composeRule.setContent {
            QRShieldTheme(darkTheme = true) {
                SpotMatchBannerCard(
                    comparison = SpotComparisonResult(
                        spot = savedSpot,
                        status = SpotCheckStatus.MATCHES_SPOT,
                        matchReason = SpotMatchReason.USER_SELECTED,
                        expectedDomain = "college.edu",
                        foundDomain = "college.edu",
                        expectedFingerprint = savedSpot.addressFingerprint,
                        foundFingerprint = savedSpot.addressFingerprint,
                        exactAddressMatch = true,
                        distanceMeters = null,
                    ),
                    hasSavedSpots = true,
                    onPickSpotToCompare = {},
                    onOpenSwapAlert = {},
                )
                SwapAlarmFullScreenOverlay(
                    comparison = swapComp,
                    scan = swapScan,
                    alreadyReported = false,
                    onReportSpot = { reportedClicked = true },
                    onDoNotOpen = { doNotOpenClicked = true },
                    onInspectDetails = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("swap_alarm_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("swap_alarm_expected_card").assertIsDisplayed()
        composeRule.onNodeWithTag("swap_alarm_found_card").assertIsDisplayed()
        composeRule.onNodeWithTag("swap_alarm_report_btn").performClick()
        assertTrue(reportedClicked)
        composeRule.onNodeWithTag("swap_alarm_do_not_open_btn").performClick()
        assertTrue(doNotOpenClicked)
    }

    @Test
    fun toolkitTrustedSpotsTileLaunchesTrustedSpots() {
        var spotsLaunched = false
        composeRule.setContent {
            QRShieldTheme(darkTheme = true) {
                ToolkitScreen(
                    hapticsEnabled = false,
                    reducedMotion = true,
                    onOpenScanTab = {},
                    onOpenGuardTab = {},
                    onLaunchTrustedSpots = { spotsLaunched = true },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("toolkit_tile_spots").performClick()
        assertTrue(spotsLaunched)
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
            confidence = 0.85,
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
            analysisLatencyMs = 8L,
            isPreliminary = true,
        )
    }
}
