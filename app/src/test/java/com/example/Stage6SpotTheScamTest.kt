package com.example

import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesRepository
import com.example.data.local.UserPreferences
import com.example.detection.DetectionEngine
import com.example.detection.DetectionInput
import com.example.detection.DetectorStatus
import com.example.detection.PolicySettings
import com.example.detection.QuizDifficulty
import com.example.detection.ScanSource
import com.example.detection.ScamChoice
import com.example.detection.SpotTheScamEngine
import com.example.detection.UserRole
import com.example.detection.Verdict
import com.example.ui.screens.SpotTheScamScreen
import com.example.ui.theme.QRShieldTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Stage6SpotTheScamTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun datasetHasAtLeast60SyntheticItemsWithEnHiAndThreeDifficulties() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dataset = SpotTheScamEngine.loadDataset(context)

        assertEquals("SYNTHETIC_TRAINING_DATA", dataset.datasetLabel)
        assertTrue("Expected at least 60 items, got ${dataset.items.size}", dataset.items.size >= 60)

        val diffs = dataset.items.map { it.difficulty }.toSet()
        assertTrue(diffs.containsAll(setOf("EASY", "MEDIUM", "HARD")))

        val verdicts = dataset.items.map { it.expectedVerdict }.toSet()
        assertTrue(verdicts.contains(Verdict.SAFE.name))
        assertTrue(verdicts.contains(Verdict.RISKY.name))
        assertTrue(verdicts.contains(Verdict.HIGHLY_MALICIOUS.name))

        val hardSafe = dataset.items.count { it.isHardCase && it.expectedVerdict == Verdict.SAFE.name }
        val hardUnsafe = dataset.items.count { it.isHardCase && it.expectedVerdict != Verdict.SAFE.name }
        assertTrue("Expected odd-looking safe hard cases >= 5", hardSafe >= 5)
        assertTrue("Expected ordinary-looking scam hard cases >= 5", hardUnsafe >= 5)

        dataset.items.forEach { item ->
            assertTrue("EN story blank on ${item.id}", item.storyEn.isNotBlank())
            assertTrue("HI story blank on ${item.id}", item.storyHi.isNotBlank())
            assertTrue("Address blank on ${item.id}", item.address.isNotBlank())
        }
    }

    @Test
    fun everyDatasetItemMatchesLiveDetectionEngineVerdictAndFindingsWithZeroDivergence() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dataset = SpotTheScamEngine.loadDataset(context)

        dataset.items.forEach { item ->
            val directAnalysis = DetectionEngine.analyze(
                DetectionInput(
                    rawPayload = item.address,
                    source = ScanSource.DEMO_LAB,
                    isDemo = true,
                    policy = PolicySettings(role = UserRole.USER.name),
                )
            )
            val eval = SpotTheScamEngine.evaluateRound(item, ScamChoice.OPEN)

            assertEquals(
                "Item ${item.id} (${item.address}) expected ${item.expectedVerdict} but DetectionEngine gave ${directAnalysis.verdict.name}",
                item.expectedVerdict,
                directAnalysis.verdict.name,
            )
            assertEquals(directAnalysis.verdict, eval.engineVerdict)

            val activeIds = directAnalysis.findings
                .filter { it.status != DetectorStatus.DISABLED.name && it.score > 0.0 }
                .map { it.id }
                .toSet()

            item.expectedFindingIds.forEach { expectedId ->
                assertTrue(
                    "Item ${item.id} (${item.address}) expected finding '$expectedId' but engine reported $activeIds",
                    expectedId in activeIds,
                )
            }

            // Every reveal clue shown to the user MUST come directly from real engine findings (or CLEAN iff safe/clean)
            eval.clues.forEach { clue ->
                if (clue.findingId == "CLEAN") {
                    assertEquals(Verdict.SAFE, eval.engineVerdict)
                } else {
                    assertTrue(
                        "Reveal clue '${clue.findingId}' on ${item.id} diverged from engine active findings $activeIds",
                        clue.findingId in activeIds,
                    )
                }
                assertTrue(clue.titleEn.isNotBlank() && clue.detailEn.isNotBlank())
                assertTrue(clue.titleHi.isNotBlank() && clue.detailHi.isNotBlank())
            }
        }
    }

    @Test
    fun sessionSelectorPicks5BalancedRoundsPerDifficulty() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dataset = SpotTheScamEngine.loadDataset(context)
        QuizDifficulty.entries.forEach { diff ->
            val rounds = SpotTheScamEngine.selectSessionItems(dataset.items, diff, seed = 42L)
            assertEquals("Expected 5 rounds for $diff", 5, rounds.size)
            assertEquals("Expected 5 distinct rounds for $diff", 5, rounds.map { it.id }.toSet().size)
        }
    }

    @Test
    fun streaksAndLookalikeSpotterBadgePersistLocallyInPreferences() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsRepo = PreferencesRepository(context)

        repeat(3) { idx ->
            prefsRepo.recordScamGameRound(
                isCorrect = true,
                spottedLookalike = true,
                spottedAtTrick = (idx == 0),
                solvedHardCase = true,
                sessionCompleted = false,
            )
        }
        prefsRepo.recordScamGameRound(
            isCorrect = true,
            spottedLookalike = false,
            spottedAtTrick = false,
            solvedHardCase = false,
            sessionCompleted = false,
        )
        prefsRepo.recordScamGameRound(
            isCorrect = true,
            spottedLookalike = false,
            spottedAtTrick = false,
            solvedHardCase = false,
            sessionCompleted = true,
        )

        val prefs = prefsRepo.preferencesFlow.first()
        assertTrue(prefs.scamBestStreak >= 5)
        assertTrue(prefs.scamSessionsCompleted >= 1)
        assertTrue("lookalike_spotter" in prefs.scamUnlockedBadges)
        assertTrue("at_trick_catcher" in prefs.scamUnlockedBadges)
        assertTrue("streak_5" in prefs.scamUnlockedBadges)
        assertTrue("first_session" in prefs.scamUnlockedBadges)
        assertTrue("hard_case_pro" in prefs.scamUnlockedBadges)
    }

    @Test
    fun shareScoreCardContainsNoPersonalDataAndIncludesCertificationDisclaimer() {
        val en = SpotTheScamEngine.buildShareScoreCardText(
            sessionCorrect = 4,
            sessionTotal = 5,
            bestStreak = 6,
            unlockedBadgesCount = 2,
            isHindi = false,
        )
        assertTrue(en.contains("4 / 5"))
        assertTrue(en.contains("6"))
        assertTrue(en.contains("not an official certification"))
        assertFalse(en.contains("@"))

        val hi = SpotTheScamEngine.buildShareScoreCardText(
            sessionCorrect = 5,
            sessionTotal = 5,
            bestStreak = 5,
            unlockedBadgesCount = 3,
            isHindi = true,
        )
        assertTrue(hi.contains("5 / 5"))
        assertTrue(hi.contains("कोई व्यक्तिगत डेटा शामिल नहीं"))
    }

    @Test
    fun englishAndHindiStringsResolveForSpotTheScam() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val hiConfig = Configuration(base.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("hi"))
        }
        val hi = base.createConfigurationContext(hiConfig)
        val keys = listOf(
            R.string.scam_game_title,
            R.string.scam_game_subtitle,
            R.string.scam_help_title,
            R.string.scam_help_body,
            R.string.scam_synthetic_badge,
            R.string.scam_badges_disclaimer,
            R.string.scam_share_score,
        )
        keys.forEach { resId ->
            assertTrue(base.getString(resId).isNotBlank())
            assertTrue(hi.getString(resId).isNotBlank())
        }
    }

    @Test
    fun spotTheScamScreenPlays5RoundsShows3PanelDiagramAndSummary() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dataset = SpotTheScamEngine.loadDataset(context)
        val fiveItems = listOf(
            dataset.items.first { it.trickType == "CLEAN_SAFE" },
            dataset.items.first { it.trickType == "HOMOGRAPH" },
            dataset.items.first { it.trickType == "AT_USERINFO" },
            dataset.items.first { it.trickType == "BRAND_SUBDOMAIN" },
            dataset.items.first { it.trickType == "SHORT_LINK" },
        )
        var recordedCalls = 0
        var completedSessions = 0

        composeRule.setContent {
            QRShieldTheme(darkTheme = true) {
                SpotTheScamScreen(
                    preferences = UserPreferences(
                        scamCurrentStreak = 2,
                        scamBestStreak = 4,
                        scamUnlockedBadges = setOf("lookalike_spotter"),
                    ),
                    datasetItems = dataset.items,
                    initialSessionItems = fiveItems,
                    onBack = {},
                    onRecordRound = { _, _, _, _, sessionCompleted ->
                        recordedCalls++
                        if (sessionCompleted) completedSessions++
                    },
                )
            }
        }
        composeRule.waitForIdle()

        // Open '?' help chip
        composeRule.onNodeWithTag("scam_help_chip").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.scam_help_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.action_close)).performClick()
        composeRule.waitForIdle()

        // Play all 5 rounds
        val buttonTagsPerRound = listOf(
            "scam_choice_open",
            "scam_choice_dont_open",
            "scam_choice_dont_open",
            "scam_choice_dont_open",
            "scam_choice_careful",
        )
        buttonTagsPerRound.forEach { btnTag ->
            composeRule.onNodeWithTag(btnTag).performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("scam_reveal_panel").assertIsDisplayed()
            composeRule.onNodeWithTag("trick_3panel_diagram").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("scam_next_btn").performScrollTo().performClick()
            composeRule.waitForIdle()
        }

        assertEquals(5, recordedCalls)
        assertEquals(1, completedSessions)

        composeRule.onNodeWithTag("scam_summary_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("scam_share_score_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("scam_badge_lookalike_spotter").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.scam_badges_disclaimer)).performScrollTo().assertIsDisplayed()
    }
}
