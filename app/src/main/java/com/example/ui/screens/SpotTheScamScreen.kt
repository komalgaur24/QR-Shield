package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.UserPreferences
import com.example.detection.QuizDifficulty
import com.example.detection.ScamChoice
import com.example.detection.ScamQuizItem
import com.example.detection.ScamRoundEvaluation
import com.example.detection.SpotTheScamEngine
import com.example.detection.Verdict
import com.example.ui.components.AtmosphericGridBackground
import com.example.ui.components.HelpChip
import com.example.ui.components.PlainHelpDialog
import com.example.ui.components.SecurityCrestEmblem
import com.example.ui.components.ShieldLatticeDivider
import com.example.ui.components.TrickVisualExplainer
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.QRShieldColors
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpotTheScamScreen(
    preferences: UserPreferences,
    datasetItems: List<ScamQuizItem>,
    onBack: () -> Unit,
    onRecordRound: (
        isCorrect: Boolean,
        spottedLookalike: Boolean,
        spottedAtTrick: Boolean,
        solvedHardCase: Boolean,
        sessionCompleted: Boolean,
    ) -> Unit,
    initialSessionItems: List<ScamQuizItem>? = null,
    modifier: Modifier = Modifier,
) {
    BackHandler { onBack() }

    val colors = QRShieldColors.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current

    var showHelp by remember { mutableStateOf(false) }
    var difficulty by remember { mutableStateOf(QuizDifficulty.ALL) }
    var isHindi by remember {
        mutableStateOf(Locale.getDefault().language.equals("hi", ignoreCase = true))
    }
    var sessionSeed by remember { mutableIntStateOf(1) }
    var sessionItems by remember(datasetItems, difficulty, sessionSeed, initialSessionItems) {
        mutableStateOf(
            if (initialSessionItems != null && sessionSeed == 1 && difficulty == QuizDifficulty.ALL) {
                initialSessionItems.take(SpotTheScamEngine.ROUNDS_PER_SESSION)
            } else {
                SpotTheScamEngine.selectSessionItems(datasetItems, difficulty, seed = sessionSeed.toLong() * 7919L)
            }
        )
    }
    var roundIndex by remember { mutableIntStateOf(0) }
    var sessionCorrect by remember { mutableIntStateOf(0) }
    var sessionFinished by remember { mutableStateOf(false) }
    var currentEvaluation by remember { mutableStateOf<ScamRoundEvaluation?>(null) }

    LaunchedEffect(difficulty, sessionSeed) {
        roundIndex = 0
        sessionCorrect = 0
        sessionFinished = false
        currentEvaluation = null
    }

    Box(modifier = modifier.fillMaxSize()) {
        AtmosphericGridBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth(),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("scam_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = if (isHindi) "वापस" else "Back",
                                tint = colors.textPrimary,
                            )
                        }
                        SecurityCrestEmblem(
                            reducedMotion = preferences.reducedMotion,
                            accent = colors.risky,
                            size = 38.dp,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = if (isHindi) "स्कैम पहचानें" else stringResource(R.string.scam_game_title),
                                style = MaterialTheme.typography.titleLarge,
                                color = colors.textPrimary,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = if (isHindi) {
                                    "QRShield की असली जांच के साथ 5-सवालों का अभ्यास"
                                } else {
                                    stringResource(R.string.scam_game_subtitle)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted,
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(
                            selected = isHindi,
                            onClick = { isHindi = !isHindi },
                            label = { Text(if (isHindi) "HI" else "EN") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Translate,
                                    contentDescription = if (isHindi) "Switch to English" else "हिन्दी में बदलें",
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            modifier = Modifier.testTag("scam_lang_toggle"),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        HelpChip(
                            onClick = { showHelp = true },
                            testTag = "scam_help_chip",
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Synthetic Data + Difficulty Bar
                Surface(
                    color = colors.surface,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                color = colors.accentPrimary.copy(alpha = 0.14f),
                                shape = MaterialTheme.shapes.extraSmall,
                                border = BorderStroke(1.dp, colors.accentPrimary.copy(alpha = 0.35f)),
                            ) {
                                Text(
                                    text = if (isHindi) "सिंथेटिक प्रशिक्षण डेटा" else stringResource(R.string.scam_synthetic_badge),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.accentPrimary,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                            Text(
                                text = "${datasetItems.size} " + if (isHindi) "अभ्यास उदाहरण" else "scenarios",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textMuted,
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            val diffs = listOf(
                                QuizDifficulty.ALL to (if (isHindi) "मिश्रित" else "Mixed"),
                                QuizDifficulty.EASY to (if (isHindi) "आसान" else "Easy"),
                                QuizDifficulty.MEDIUM to (if (isHindi) "मध्यम" else "Medium"),
                                QuizDifficulty.HARD to (if (isHindi) "कठिन" else "Hard"),
                            )
                            diffs.forEach { (diffKey, label) ->
                                FilterChip(
                                    selected = difficulty == diffKey,
                                    onClick = { difficulty = diffKey },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("scam_diff_${diffKey.name}"),
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Active Session or Summary
                if (sessionFinished || sessionItems.isEmpty()) {
                    SessionSummaryCard(
                        sessionCorrect = sessionCorrect,
                        totalRounds = sessionItems.size.coerceAtLeast(SpotTheScamEngine.ROUNDS_PER_SESSION),
                        preferences = preferences,
                        isHindi = isHindi,
                        onShareScore = {
                            val text = SpotTheScamEngine.buildShareScoreCardText(
                                sessionCorrect = sessionCorrect,
                                sessionTotal = sessionItems.size.coerceAtLeast(SpotTheScamEngine.ROUNDS_PER_SESSION),
                                bestStreak = preferences.scamBestStreak,
                                unlockedBadgesCount = preferences.scamUnlockedBadges.size,
                                isHindi = isHindi,
                            )
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, text)
                            }
                            context.startActivity(Intent.createChooser(send, null))
                        },
                        onPlayAgain = {
                            sessionSeed++
                        },
                    )
                } else {
                    val activeItem = sessionItems[roundIndex.coerceIn(0, sessionItems.lastIndex)]
                    val eval = currentEvaluation

                    // Round progress + dots
                    Surface(
                        color = colors.surface,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, colors.accentPrimary.copy(alpha = 0.28f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("scam_round_card"),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (isHindi) {
                                        "दौर ${roundIndex + 1} / ${sessionItems.size}"
                                    } else {
                                        stringResource(R.string.scam_round_progress, roundIndex + 1, sessionItems.size)
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.accentPrimary,
                                    fontWeight = FontWeight.Bold,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (activeItem.isHardCase) {
                                        Surface(
                                            color = colors.riskyContainer,
                                            shape = MaterialTheme.shapes.extraSmall,
                                        ) {
                                            Text(
                                                text = if (isHindi) "कठिन मामला" else "HARD CASE",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.risky,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    Surface(
                                        color = colors.surfaceElevated,
                                        shape = MaterialTheme.shapes.extraSmall,
                                    ) {
                                        Text(
                                            text = activeItem.difficulty,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.textMuted,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            // Story
                            Text(
                                text = if (isHindi) activeItem.storyHi else activeItem.storyEn,
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.textPrimary,
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            // Non-clickable Safe Address Display Box
                            val addressCd = if (isHindi) {
                                "पता दिखाया गया है: ${activeItem.address}"
                            } else {
                                "QR address shown for inspection: ${activeItem.address}"
                            }
                            Surface(
                                color = colors.surfaceElevated,
                                shape = MaterialTheme.shapes.small,
                                border = BorderStroke(1.dp, colors.border),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics { contentDescription = addressCd }
                                    .testTag("scam_address_box"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.QrCode2,
                                        contentDescription = null,
                                        tint = colors.accentPrimary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = activeItem.address,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.textPrimary,
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            // Choice Buttons (before reveal)
                            if (eval == null) {
                                Text(
                                    text = if (isHindi) "आप इस QR कोड के साथ क्या करेंगे?" else "What would you do?",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.textMuted,
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ChoiceActionButton(
                                        label = if (isHindi) "खोलें (Open)" else stringResource(R.string.scam_choice_open),
                                        accent = colors.safe,
                                        icon = Icons.Rounded.CheckCircle,
                                        testTag = "scam_choice_open",
                                        onClick = {
                                            if (preferences.hapticsEnabled) {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                            val result = SpotTheScamEngine.evaluateRound(activeItem, ScamChoice.OPEN)
                                            currentEvaluation = result
                                            if (result.isCorrect) sessionCorrect++
                                            val isLast = roundIndex == sessionItems.lastIndex
                                            onRecordRound(
                                                result.isCorrect,
                                                result.spottedLookalike,
                                                result.spottedAtTrick,
                                                activeItem.isHardCase,
                                                isLast,
                                            )
                                        },
                                    )
                                    ChoiceActionButton(
                                        label = if (isHindi) "सावधान रहें (Be careful)" else stringResource(R.string.scam_choice_careful),
                                        accent = colors.risky,
                                        icon = Icons.Rounded.WarningAmber,
                                        testTag = "scam_choice_careful",
                                        onClick = {
                                            if (preferences.hapticsEnabled) {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                            val result = SpotTheScamEngine.evaluateRound(activeItem, ScamChoice.BE_CAREFUL)
                                            currentEvaluation = result
                                            if (result.isCorrect) sessionCorrect++
                                            val isLast = roundIndex == sessionItems.lastIndex
                                            onRecordRound(
                                                result.isCorrect,
                                                result.spottedLookalike,
                                                result.spottedAtTrick,
                                                activeItem.isHardCase,
                                                isLast,
                                            )
                                        },
                                    )
                                    ChoiceActionButton(
                                        label = if (isHindi) "न खोलें (Don't open)" else stringResource(R.string.scam_choice_dont_open),
                                        accent = colors.malicious,
                                        icon = Icons.Rounded.Block,
                                        testTag = "scam_choice_dont_open",
                                        onClick = {
                                            if (preferences.hapticsEnabled) {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            }
                                            val result = SpotTheScamEngine.evaluateRound(activeItem, ScamChoice.DONT_OPEN)
                                            currentEvaluation = result
                                            if (result.isCorrect) sessionCorrect++
                                            val isLast = roundIndex == sessionItems.lastIndex
                                            onRecordRound(
                                                result.isCorrect,
                                                result.spottedLookalike,
                                                result.spottedAtTrick,
                                                activeItem.isHardCase,
                                                isLast,
                                            )
                                        },
                                    )
                                }
                            }

                            // Reveal Panel (powered live by DetectionEngine)
                            AnimatedVisibility(visible = eval != null) {
                                if (eval != null) {
                                    val verdictColor = when (eval.engineVerdict) {
                                        Verdict.SAFE -> colors.safe
                                        Verdict.RISKY -> colors.risky
                                        Verdict.HIGHLY_MALICIOUS -> colors.malicious
                                    }
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 6.dp)
                                            .testTag("scam_reveal_panel"),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Surface(
                                            color = (if (eval.isCorrect) colors.safe else colors.risky).copy(alpha = 0.14f),
                                            shape = MaterialTheme.shapes.small,
                                            border = BorderStroke(1.dp, (if (eval.isCorrect) colors.safe else colors.risky).copy(alpha = 0.45f)),
                                        ) {
                                            Column(modifier = Modifier.padding(12.dp)) {
                                                Text(
                                                    text = if (eval.isCorrect) {
                                                        if (isHindi) "बिल्कुल सही! आपका फैसला QRShield से मेल खाता है।" else stringResource(R.string.scam_reveal_match)
                                                    } else {
                                                        if (isHindi) "चालाक चाल! देखें QRShield ने क्या पकड़ा।" else stringResource(R.string.scam_reveal_mismatch)
                                                    },
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = if (eval.isCorrect) colors.safe else colors.risky,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                                Spacer(modifier = Modifier.height(6.dp))
                                                Text(
                                                    text = if (isHindi) {
                                                        "आपका चुनाव: ${choiceLabel(eval.userChoice, true)}  •  QRShield निर्णय: ${verdictLabel(eval.engineVerdict, true)}"
                                                    } else {
                                                        "Your call: ${choiceLabel(eval.userChoice, false)}  •  QRShield verdict: ${verdictLabel(eval.engineVerdict, false)}"
                                                    },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = verdictColor,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                            }
                                        }

                                        // Plain-words Clues from actual detector findings
                                        Surface(
                                            color = colors.surfaceElevated,
                                            shape = MaterialTheme.shapes.small,
                                            border = BorderStroke(1.dp, colors.border),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Text(
                                                    text = if (isHindi) "QRShield ने क्या देखा" else "What QRShield checked",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = colors.textPrimary,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                                eval.clues.forEach { clue ->
                                                    Column {
                                                        Text(
                                                            text = "• " + if (isHindi) clue.titleHi else clue.titleEn,
                                                            style = MaterialTheme.typography.labelMedium,
                                                            color = verdictColor,
                                                            fontWeight = FontWeight.Bold,
                                                        )
                                                        Text(
                                                            text = if (isHindi) clue.detailHi else clue.detailEn,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = colors.textMuted,
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        // 3-panel drawn-shape diagram
                                        TrickVisualExplainer(
                                            kind = eval.diagramKind,
                                            isHindi = isHindi,
                                        )

                                        Button(
                                            onClick = {
                                                if (roundIndex < sessionItems.lastIndex) {
                                                    roundIndex++
                                                    currentEvaluation = null
                                                } else {
                                                    sessionFinished = true
                                                }
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = 48.dp)
                                                .testTag("scam_next_btn"),
                                        ) {
                                            Text(
                                                text = if (roundIndex < sessionItems.lastIndex) {
                                                    if (isHindi) "अगला दौर" else stringResource(R.string.scam_next_round)
                                                } else {
                                                    if (isHindi) "सत्र सारांश देखें" else stringResource(R.string.scam_finish_session)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                ShieldLatticeDivider(accent = colors.accentPrimary)
                Spacer(modifier = Modifier.height(10.dp))

                // Streaks & Badges Card
                StreaksAndBadgesCard(
                    preferences = preferences,
                    isHindi = isHindi,
                )

                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    if (showHelp) {
        PlainHelpDialog(
            title = if (isHindi) "स्कैम पहचानें कैसे काम करता है" else stringResource(R.string.scam_help_title),
            body = if (isHindi) stringResource(R.string.scam_help_body) else stringResource(R.string.scam_help_body),
            onDismiss = { showHelp = false },
        )
    }
}

@Composable
private fun ChoiceActionButton(
    label: String,
    accent: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    testTag: String,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        border = BorderStroke(1.2.dp, accent.copy(alpha = 0.65f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = accent),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .testTag(testTag),
    ) {
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SessionSummaryCard(
    sessionCorrect: Int,
    totalRounds: Int,
    preferences: UserPreferences,
    isHindi: Boolean,
    onShareScore: () -> Unit,
    onPlayAgain: () -> Unit,
) {
    val colors = QRShieldColors.current
    Surface(
        color = colors.surface,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.5.dp, colors.safe.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("scam_summary_card"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.EmojiEvents,
                    contentDescription = null,
                    tint = colors.safe,
                    modifier = Modifier.size(28.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = if (isHindi) "सत्र पूरा हुआ" else stringResource(R.string.scam_summary_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.textPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (isHindi) {
                            "आपने $totalRounds में से $sessionCorrect सही पहचाने।"
                        } else {
                            "You scored $sessionCorrect out of $totalRounds."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.safe,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Text(
                text = if (isHindi) {
                    "लगातार सही: ${preferences.scamCurrentStreak} • सर्वश्रेष्ठ: ${preferences.scamBestStreak} • बैज: ${preferences.scamUnlockedBadges.size}/${SpotTheScamEngine.badges.size}"
                } else {
                    "Current streak: ${preferences.scamCurrentStreak} • Best streak: ${preferences.scamBestStreak} • Badges: ${preferences.scamUnlockedBadges.size}/${SpotTheScamEngine.badges.size}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.textMuted,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onShareScore,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("scam_share_score_btn"),
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isHindi) "स्कोर साझा करें" else stringResource(R.string.scam_share_score))
                }
                Button(
                    onClick = onPlayAgain,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("scam_play_again_btn"),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isHindi) "फिर से खेलें" else stringResource(R.string.scam_play_again))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StreaksAndBadgesCard(
    preferences: UserPreferences,
    isHindi: Boolean,
) {
    val colors = QRShieldColors.current
    Surface(
        color = colors.surface,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, colors.border),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("scam_streak_card"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.LocalFireDepartment,
                        contentDescription = null,
                        tint = colors.risky,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isHindi) "लगातार सही व सीखने के बैज" else stringResource(R.string.scam_badges_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    text = if (isHindi) {
                        "सर्वश्रेष्ठ: ${preferences.scamBestStreak}"
                    } else {
                        "Best: ${preferences.scamBestStreak}"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.accentPrimary,
                    fontWeight = FontWeight.Bold,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SpotTheScamEngine.badges.forEach { badge ->
                    val unlocked = badge.id in preferences.scamUnlockedBadges
                    val badgeColor = if (unlocked) colors.safe else colors.textMuted
                    Surface(
                        color = if (unlocked) colors.safeContainer else colors.surfaceElevated,
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, badgeColor.copy(alpha = if (unlocked) 0.55f else 0.25f)),
                        modifier = Modifier.testTag("scam_badge_${badge.id}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = badgeColor,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isHindi) badge.titleHi else badge.titleEn,
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeColor,
                                fontWeight = if (unlocked) FontWeight.Bold else FontWeight.Medium,
                            )
                        }
                    }
                }
            }

            Text(
                text = if (isHindi) stringResource(R.string.scam_badges_disclaimer) else stringResource(R.string.scam_badges_disclaimer),
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted,
            )
        }
    }
}

private fun choiceLabel(choice: ScamChoice, isHindi: Boolean): String = when (choice) {
    ScamChoice.OPEN -> if (isHindi) "खोलें" else "Open"
    ScamChoice.BE_CAREFUL -> if (isHindi) "सावधान रहें" else "Be careful"
    ScamChoice.DONT_OPEN -> if (isHindi) "न खोलें" else "Don't open"
}

private fun verdictLabel(verdict: Verdict, isHindi: Boolean): String = when (verdict) {
    Verdict.SAFE -> if (isHindi) "सुरक्षित (Open)" else "Safe (Open)"
    Verdict.RISKY -> if (isHindi) "संदिग्ध (Be careful)" else "Risky (Be careful)"
    Verdict.HIGHLY_MALICIOUS -> if (isHindi) "खतरनाक / ब्लॉक (Don't open)" else "Blocked (Don't open)"
}
