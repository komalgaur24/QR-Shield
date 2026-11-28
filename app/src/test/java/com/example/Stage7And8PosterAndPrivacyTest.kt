package com.example

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AuditEntryEntity
import com.example.data.local.ListEntryEntity
import com.example.data.local.PrivacyExportHelper
import com.example.data.local.ScanEntity
import com.example.data.local.TrustedSpotEntity
import com.example.data.local.UserPreferences
import com.example.detection.AuthenticityStatus
import com.example.detection.PayloadParser
import com.example.detection.PolicySettings
import com.example.detection.PosterExporter
import com.example.detection.PosterKeyStoreManager
import com.example.detection.QrAuthVerifier
import com.example.detection.UserRole
import com.example.network.DnsResolver
import com.example.network.HttpFetchConfig
import com.example.ui.screens.GuardPolicyScreen
import com.example.ui.screens.VerifiedPosterStudioScreen
import com.example.ui.theme.QRShieldTheme
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Stage7And8PosterAndPrivacyTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun verifiedPosterStudio_refusesSigningBeforeStep4Verification() {
        val manager = PosterKeyStoreManager(context).apply { clearAllVault() }
        manager.generateKeyForDomain("canteen.example.org")

        try {
            manager.signUrlForVerifiedDomain("https://canteen.example.org/menu")
            fail("Expected SecurityException when signing before /.well-known verification")
        } catch (expected: SecurityException) {
            assertTrue(expected.message.orEmpty().contains("Step 4"))
        }
    }

    @Test
    fun verifiedPosterStudio_localServerEndToEnd_a1ThenTamperAx_andExportsPdfPngSvg() {
        val testDomain = "shop.qrshield.test"
        val manager = PosterKeyStoreManager(context).apply { clearAllVault() }
        manager.generateKeyForDomain(testDomain, validDays = 180L)

        // Ensure raw private key bytes are never written in plaintext on disk
        val vaultFile = File(context.filesDir, "qrshield_poster_vault.enc")
        assertTrue(vaultFile.exists())
        val rawVaultText = vaultFile.readText()
        assertFalse("Vault must be AES-GCM encrypted, not plaintext JSON", rawVaultText.contains(testDomain))

        // Passphrase backup round-trip check
        val backupJson = manager.exportPassphraseBackup(testDomain, "correct-horse-99")
        assertTrue(backupJson.contains("PBKDF2WithHmacSHA256"))
        val decryptedBackupKey = manager.decryptPassphraseBackupForCheck(backupJson, "correct-horse-99")
        assertEquals(32, decryptedBackupKey.size)

        // Spin up real local TCP HTTP test server serving /.well-known/qrshield-keys.json
        val wellKnownJsonRef = AtomicReference(manager.buildPublicJwkSetJson(testDomain))
        val serverSocket = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val executor = Executors.newSingleThreadExecutor()
        val running = AtomicBoolean(true)
        executor.submit {
            while (running.get()) {
                runCatching {
                    val sock = serverSocket.accept()
                    sock.use { s ->
                        val reader = s.getInputStream().bufferedReader()
                        val requestLine = reader.readLine() ?: ""
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                        }
                        val body = if (requestLine.contains("/.well-known/qrshield-keys.json")) {
                            wellKnownJsonRef.get()
                        } else {
                            "{}"
                        }
                        val status = if (requestLine.contains("/.well-known/qrshield-keys.json")) {
                            "200 OK"
                        } else {
                            "404 Not Found"
                        }
                        val bytes = body.toByteArray(Charsets.UTF_8)
                        val resp = "HTTP/1.1 $status\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                        s.getOutputStream().write(resp.toByteArray(Charsets.UTF_8))
                        s.getOutputStream().write(bytes)
                        s.getOutputStream().flush()
                    }
                }
            }
        }

        try {
            val testFetchConfig = HttpFetchConfig(
                timeoutMs = 2000,
                httpsOnly = false,
                productionMode = false,
                fixtureHosts = setOf(testDomain),
                dnsResolver = DnsResolver { listOf(InetAddress.getByName("127.0.0.1")) },
                testPortOverride = serverSocket.localPort,
            )

            // Step 4: verify site against local test server
            val outcome = manager.verifySiteWellKnown(testDomain, fetchConfig = testFetchConfig)
            assertTrue("Expected site verification to succeed: ${outcome.message}", outcome.verified)

            // Step 5: sign URL & generate PDF + PNG + SVG posters
            val signed = manager.signUrlForVerifiedDomain("https://$testDomain/menu?table=4")
            val exported = PosterExporter.exportPosterBundle(
                context = context,
                signed = signed,
                posterTitle = "Campus Canteen",
            )
            assertTrue(exported.pdfFile.readText(Charsets.ISO_8859_1).startsWith("%PDF"))
            val decodedPng = BitmapFactory.decodeFile(exported.pngFile.absolutePath)
            assertNotNull(decodedPng)
            assertTrue(exported.svgText.contains("<svg"))
            assertTrue(exported.svgText.contains("Scan with QRShield to verify this code"))
            assertTrue(exported.svgText.contains(testDomain))

            // Acceptance part A: Scanning the signed URL verifies as A1_VERIFIED (or A2)
            val parsedValid = PayloadParser.parse(signed.signedUrl)
            val authValid = QrAuthVerifier.verify(parsed = parsedValid, offlineOnly = true)
            assertTrue(
                "Expected A1 or A2 for intact signed poster URL, got ${authValid.status}: ${authValid.reason}",
                authValid.status == AuthenticityStatus.A1_VERIFIED.name ||
                    authValid.status == AuthenticityStatus.A2_VERIFIED_TRUSTED.name
            )

            // Acceptance part B: Change one character of the signed address -> AX_TAMPERED
            val tamperedUrl = signed.signedUrl.replace("table=4", "table=5")
            val parsedTampered = PayloadParser.parse(tamperedUrl)
            val authTampered = QrAuthVerifier.verify(parsed = parsedTampered, offlineOnly = true)
            assertEquals(
                "One-character modification must produce AX_INVALID",
                AuthenticityStatus.AX_INVALID.name,
                authTampered.status,
            )

            // Rotate key -> old verification cleared until site updates; Revoke -> all keys revoked
            val rotated = manager.rotateKeyForDomain(testDomain)
            assertFalse(rotated.isSiteVerifiedForActiveKey)
            assertEquals(1, rotated.revokedCount)
            val revoked = manager.revokeActiveKey(testDomain)
            assertEquals(null, revoked.activeKey)
        } finally {
            running.set(false)
            runCatching { serverSocket.close() }
            executor.shutdownNow()
        }
    }

    @Test
    fun privacyExportHelper_excludesPinSecretsAndPrivateKeys() {
        val prefs = UserPreferences(
            policy = PolicySettings(role = UserRole.USER.name),
            elderModeEnabled = true,
            elderPinHash = "super_secret_hash_999",
            elderPinSalt = "super_secret_salt_888",
            scamBestStreak = 4,
            scamTotalCorrect = 12,
            scamUnlockedBadges = setOf("LOOKALIKE_SPOTTER"),
        )
        val dummyScan = ScanEntity(
            scanId = "scan-1",
            timestampMillis = 1_700_000_000_000L,
            source = "GALLERY",
            payloadType = "URL",
            rawPayloadRedacted = "hxxps://example[.]org",
            normalizedUrl = "https://example.org",
            defangedDisplay = "hxxps://example[.]org",
            host = "example.org",
            registrableDomain = "example.org",
            payloadSha256 = "deadbeef1234",
            riskScore = 0,
            confidence = 0.0,
            verdict = "SAFE",
            policyAction = "ALLOW",
            hardRuleTriggered = null,
            incompleteAnalysis = false,
            corroboratingFamilies = 0,
            familyScoresJson = "{}",
            findingsJson = "[]",
            attackChainJson = "[]",
            confusableSpansJson = "[]",
            detectedCodeCount = 1,
            userReportedSticker = false,
            isDemo = false,
            modelVersion = "2.5.0",
            ruleVersion = "2.5.0",
            policyVersion = "1.0",
            analysisLatencyMs = 4L,
            isPreliminary = true,
        )
        val dummySpot = TrustedSpotEntity(
            spotId = "spot-1",
            name = "Front desk",
            registrableDomain = "example.org",
            addressFingerprint = "abcd1234",
            expectedDisplay = "hxxps://example[.]org",
            coarseLat = 28.613,
            coarseLon = 77.209,
            createdAtMillis = 1_700_000_000_000L,
        )
        val (file, uri) = PrivacyExportHelper.exportAllUserData(
            context = context,
            preferences = prefs,
            scans = listOf(dummyScan),
            spots = listOf(dummySpot),
            lists = listOf(ListEntryEntity(1L, "ALLOW", "example.org", "Trusted", 1L)),
            auditEntries = emptyList<AuditEntryEntity>(),
        )

        assertTrue(file.exists())
        assertTrue(uri.scheme == "content" || uri.scheme == "file")
        val exportedText = file.readText()
        assertFalse("Export must NEVER leak elder PIN hash", exportedText.contains("super_secret_hash_999"))
        assertFalse("Export must NEVER leak elder PIN salt", exportedText.contains("super_secret_salt_888"))
        assertFalse("Export must NEVER contain private key fields", exportedText.contains("encryptedPrivKeyB64"))
        val parsedObj = Json.parseToJsonElement(exportedText).jsonObject
        assertTrue(parsedObj.containsKey("scans"))
        assertTrue(parsedObj.containsKey("trustedSpots"))
    }

    @Test
    fun verifiedPosterStudioScreen_andPrivacyCenterUi_renderCleanly() {
        val manager = PosterKeyStoreManager(context).apply { clearAllVault() }
        composeRule.setContent {
            QRShieldTheme(darkTheme = true) {
                VerifiedPosterStudioScreen(
                    preferences = UserPreferences(),
                    keyManager = manager,
                    onVerifySite = { domain ->
                        com.example.detection.SiteVerificationOutcome(false, "https://$domain", null, "stub")
                    },
                    onBack = {},
                    onShowMessage = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_help_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("poster_url_input").assertIsDisplayed()
        composeRule.onNodeWithTag("poster_disclaimer_banner").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun guardPolicyScreen_showsPrivacyCenterExportAndDeleteButtons() {
        composeRule.setContent {
            QRShieldTheme(darkTheme = true) {
                GuardPolicyScreen(
                    preferences = UserPreferences(policy = PolicySettings(role = UserRole.USER.name)),
                    listEntries = emptyList(),
                    policySimDiffs = emptyList(),
                    scanCount = 3,
                    spotCount = 1,
                    onUpdatePolicy = {},
                    onSimulatePolicy = {},
                    onAddListEntry = { _, _, _ -> },
                    onRemoveListEntry = {},
                    onToggleTheme = {},
                    onSetReducedMotion = {},
                    onSetHaptics = {},
                    onPurgeAllData = {},
                    onExportAllData = {},
                    onTestSignedPayload = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("privacy_center_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("privacy_export_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("privacy_delete_btn").performScrollTo().assertIsDisplayed()
    }
}
