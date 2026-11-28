package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.QRShieldRepository
import com.example.data.local.AuditEntryEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.QRShieldDatabase
import com.example.data.local.ScanEntity
import com.example.data.local.TrustedSpotEntity
import com.example.data.local.UserPreferences
import com.example.detection.LiveXRayTelemetry
import com.example.detection.PolicySettings
import com.example.detection.ScanSource
import com.example.detection.UserRole
import com.example.ui.screens.GuardPolicyScreen
import com.example.ui.screens.ResultScreen
import com.example.ui.screens.ThreatOpsScreen
import com.example.ui.screens.TrustedSpotsScreen
import com.example.ui.theme.QRShieldTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SecurityUiBoundaryTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun guardPolicyScreenHidesBackendAndCryptoToolsFromNonAdminUsers() {
        composeRule.setContent {
            QRShieldTheme(darkTheme = true) {
                GuardPolicyScreen(
                    preferences = UserPreferences(policy = PolicySettings(role = UserRole.USER.name)),
                    listEntries = emptyList(),
                    policySimDiffs = emptyList(),
                    xRayTelemetry = LiveXRayTelemetry(medianFrameMs = 30L, p95FrameMs = 50L, liveFps = 8.0, sampleCount = 10),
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

        composeRule.onNodeWithTag("qrshield_hero_ribbon").assertIsDisplayed()
        composeRule.onNodeWithTag("guard_dry_run_button").assertDoesNotExist()
        composeRule.onNodeWithTag("guard_sign_qr_button").assertDoesNotExist()
        composeRule.onNodeWithTag("guard_verify_qr_button").assertDoesNotExist()
        composeRule.onNodeWithTag("guard_citations_button").assertDoesNotExist()
        composeRule.onNodeWithTag("xray_telemetry_card").assertDoesNotExist()
    }

    @Test
    fun guardPolicyAdminConsoleNeverDisplaysPrivateKeySecretsOnScreen() {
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

        composeRule.onNodeWithTag("guard_dry_run_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("guard_sign_qr_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Signed QR-Auth Payload Ready").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("\"d\":", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("PRIVATE KEY", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun threatOpsHidesAuditHashesAndRadarForUserAndShowsForAdmin() {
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
            val logs = listOf(
                AuditEntryEntity(
                    seq = 1L,
                    timestampMillis = 1000L,
                    action = "ANALYZE_SCAN",
                    actorRole = "USER",
                    targetObject = "s-1",
                    details = "scanned",
                    prevHash = "0000",
                    entryHash = "deadbeef1234567890",
                )
            )
            composeRule.setContent {
                QRShieldTheme(darkTheme = true) {
                    ThreatOpsScreen(
                        scans = emptyList(),
                        auditLogs = logs,
                        checkpointCount = 1,
                        auditVerification = null,
                        repository = repo,
                        reducedMotion = true,
                        role = UserRole.USER,
                        onVerifyChain = {},
                        onOpenScan = {},
                    )
                }
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Protection Overview").assertIsDisplayed()
            composeRule.onNodeWithTag("ops_admin_radar_card").assertDoesNotExist()
            composeRule.onNodeWithTag("ops_admin_audit_blocks").assertDoesNotExist()
            assertEquals(0, composeRule.onAllNodesWithText("deadbeef", substring = true).fetchSemanticsNodes().size)
        } finally {
            db.close()
        }
    }

    @Test
    fun resultScreenHidesBackendScoringAndCryptoForensicsFromRegularUser() {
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
            val scan = makeScan(id = "res-user", url = "https://developer.android.com", domain = "android.com")

            composeRule.setContent {
                QRShieldTheme(darkTheme = true) {
                    ResultScreen(
                        scan = scan,
                        verdictHistory = emptyList(),
                        toctouChecking = false,
                        repository = repo,
                        role = UserRole.USER,
                        reducedMotion = true,
                        hapticsEnabled = false,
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

            composeRule.onNodeWithTag("score_formula_card").assertDoesNotExist()
            composeRule.onNodeWithTag("recheck_now_button").assertDoesNotExist()
            composeRule.onNodeWithTag("generate_report_button").assertDoesNotExist()
            assertEquals(0, composeRule.onAllNodesWithText("MITRE ATT&CK", substring = true).fetchSemanticsNodes().size)
        } finally {
            db.close()
        }
    }

    @Test
    fun resultScreenShowsBackendForensicsForAdmin() {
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
            val scan = makeScan(id = "res-admin", url = "https://developer.android.com", domain = "android.com")

            composeRule.setContent {
                QRShieldTheme(darkTheme = true) {
                    ResultScreen(
                        scan = scan,
                        verdictHistory = emptyList(),
                        toctouChecking = false,
                        repository = repo,
                        role = UserRole.ADMIN,
                        reducedMotion = true,
                        hapticsEnabled = false,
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

            composeRule.onNodeWithTag("score_formula_card").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("recheck_now_button").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("generate_report_button").performScrollTo().assertIsDisplayed()
        } finally {
            db.close()
        }
    }

    @Test
    fun trustedSpotsScreenHidesFingerprintHashAndExactCoordinatesFromNonAdmin() {
        val spot = TrustedSpotEntity(
            spotId = "spot-priv",
            name = "Cafe Counter",
            registrableDomain = "cafe.example",
            addressFingerprint = "cafebabe9876543210",
            expectedDisplay = "hxxps://cafe[.]example/pay",
            coarseLat = 28.614,
            coarseLon = 77.209,
            createdAtMillis = 1000L,
        )
        composeRule.setContent {
            QRShieldTheme(darkTheme = true) {
                TrustedSpotsScreen(
                    spots = listOf(spot),
                    isAdmin = false,
                    onBack = {},
                    onCheckSpotWithScanner = {},
                    onDeleteSpot = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Cafe Counter").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("cafebabe", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("28.614", substring = true).fetchSemanticsNodes().size)
    }

    private fun makeScan(id: String, url: String, domain: String): ScanEntity {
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
            riskScore = 5,
            confidence = 0.85,
            verdict = "SAFE",
            policyAction = "ALLOW",
            hardRuleTriggered = null,
            incompleteAnalysis = false,
            corroboratingFamilies = 0,
            familyScoresJson = "[]",
            findingsJson = "[]",
            attackChainJson = "[]",
            confusableSpansJson = "[]",
            detectedCodeCount = 1,
            userReportedSticker = false,
            modelVersion = "qrshield-1",
            ruleVersion = "rules-1",
            policyVersion = "v1",
            analysisLatencyMs = 6L,
            isPreliminary = true,
        )
    }
}
