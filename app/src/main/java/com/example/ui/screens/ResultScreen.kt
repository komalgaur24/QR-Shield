package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.view.WindowManager
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.PlaylistAddCheck
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.FamilyRestroom
import androidx.compose.material.icons.rounded.Stop
import com.example.R
import com.example.data.OpenGateOutcome
import com.example.data.QRShieldRepository
import com.example.data.local.ExportedReportFiles
import com.example.data.local.ReportGenerator
import com.example.data.local.ScanEntity
import com.example.data.local.TrustedSpotEntity
import com.example.data.local.VerdictHistoryEntity
import com.example.detection.AuthenticityStatus
import com.example.detection.DetectorFinding
import com.example.detection.DetectorStatus
import com.example.detection.DriftDiff
import com.example.detection.EvidenceFamily
import com.example.detection.FamilyGuardHelper
import com.example.detection.PolicyAction
import com.example.detection.ReferenceCatalog
import com.example.detection.ReferenceCitation
import com.example.detection.ScoreDerivationBuilder
import com.example.detection.SpotCheckStatus
import com.example.detection.SpotComparisonResult
import com.example.detection.UserRole
import com.example.detection.Verdict
import com.example.detection.rememberReadAloudSpeaker
import com.example.ui.components.AnalystOverrideDialog
import com.example.ui.components.AtmosphericGridBackground
import com.example.ui.components.DefangedUrlCard
import com.example.ui.components.FamilyRadarChart
import com.example.ui.components.PickSpotCompareDialog
import com.example.ui.components.PlainHelpDialog
import com.example.ui.components.ReportQrLocationDialog
import com.example.ui.components.RiskGauge
import com.example.ui.components.RiskyWarningInterstitialDialog
import com.example.ui.components.SaveTrustedSpotDialog
import com.example.ui.components.ScoreFormulaDerivationCard
import com.example.ui.components.ShieldLatticeCanvas
import com.example.ui.components.ShieldLatticeDivider
import com.example.ui.components.SpotMatchBannerCard
import com.example.ui.components.SwapAlarmFullScreenOverlay
import com.example.ui.components.localizedScanSourceLabel
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.QRShieldColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ResultScreen(
    scan: ScanEntity,
    verdictHistory: List<VerdictHistoryEntity>,
    toctouChecking: Boolean,
    repository: QRShieldRepository,
    role: UserRole,
    reducedMotion: Boolean,
    hapticsEnabled: Boolean,
    elderModeActive: Boolean = false,
    elderAutoReadAloud: Boolean = true,
    voiceLanguageCode: String = "AUTO",
    trustedSpots: List<TrustedSpotEntity> = emptyList(),
    spotComparison: SpotComparisonResult? = null,
    onBack: () -> Unit,
    onGenerateReport: (ScanEntity, (ExportedReportFiles) -> Unit) -> Unit,
    onRunToctouCheck: (ScanEntity, String, (OpenGateOutcome) -> Unit) -> Unit,
    onOverrideApproved: (scanId: String, justification: String) -> Unit,
    onReportLocation: (scanId: String, locationNote: String) -> Unit,
    onAddAllowlist: (pattern: String) -> Unit,
    onSaveTrustedSpot: (scan: ScanEntity, name: String, coarseLat: Double?, coarseLon: Double?) -> Unit = { _, _, _, _ -> },
    onCompareWithSpot: (scan: ScanEntity, spot: TrustedSpotEntity) -> Unit = { _, _ -> },
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val haptics = LocalHapticFeedback.current
    val colors = QRShieldColors.current

    // MASVS FLAG_SECURE protection on evidence/report screen
    DisposableEffect(Unit) {
        val activity = context as? android.app.Activity
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    val verdict = runCatching { Verdict.valueOf(scan.verdict) }.getOrDefault(Verdict.RISKY)
    val isAdmin = role == UserRole.ADMIN
    val rawPolicyAction = runCatching { PolicyAction.valueOf(scan.policyAction) }.getOrDefault(PolicyAction.WARN)
    val (speaker, isSpeaking) = rememberReadAloudSpeaker()
    val speechLocale = remember(voiceLanguageCode) {
        FamilyGuardHelper.resolveSpeechLocale(voiceLanguageCode)
    }
    val overrideActive = remember(scan.overriddenByRole, scan.overrideExpiresAtMillis) {
        repository.isOverrideCurrentlyValid(scan)
    }
    val effectivePolicyAction = if (rawPolicyAction == PolicyAction.ALLOW && !scan.overriddenByRole.isNullOrBlank() && !overrideActive) {
        PolicyAction.BLOCK
    } else {
        rawPolicyAction
    }

    val findings = remember(scan.findingsJson) { repository.decodeFindings(scan) }
    val familyScores = remember(scan.familyScoresJson) { repository.decodeFamilyScores(scan) }
    val attackChain = remember(scan.attackChainJson) { repository.decodeAttackChain(scan) }
    val confusables = remember(scan.confusableSpansJson) { repository.decodeConfusables(scan) }
    val authResult = remember(scan.authenticityJson) { repository.decodeAuthenticity(scan) }
    val scoreDerivation = remember(scan.scanId, findings, familyScores, authResult) {
        ScoreDerivationBuilder.derive(
            findings = findings,
            familyScores = familyScores,
            hardRuleTriggered = scan.hardRuleTriggered,
            authenticityStatus = authResult.status,
            incompleteAnalysis = scan.incompleteAnalysis,
            recordedRiskScore = scan.riskScore,
            recordedVerdict = scan.verdict,
        )
    }

    // Per-verdict haptic feedback & optional Elder Mode auto-read-aloud
    LaunchedEffect(scan.scanId) {
        if (hapticsEnabled) {
            when (verdict) {
                Verdict.SAFE -> haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                Verdict.RISKY -> haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                Verdict.HIGHLY_MALICIOUS -> {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    kotlinx.coroutines.delay(140L)
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                }
            }
        }
        if (elderModeActive && elderAutoReadAloud && spotComparison?.status != SpotCheckStatus.SWAPPED_STICKER) {
            val spoken = FamilyGuardHelper.formatSpokenSummary(scan, findings, speechLocale)
            speaker.speak(spoken, speechLocale)
        }
    }

    var selectedFamilyFilter by remember { mutableStateOf<EvidenceFamily?>(null) }
    var showWarningInterstitial by remember { mutableStateOf(false) }
    var showOverrideDialog by remember { mutableStateOf(false) }
    var showLocationDialog by remember { mutableStateOf(false) }
    var showFormulaHelp by remember { mutableStateOf(false) }
    var showSaveSpotDialog by remember { mutableStateOf(false) }
    var showPickSpotDialog by remember { mutableStateOf(false) }
    var showSwapOverlay by remember(scan.scanId, spotComparison) {
        mutableStateOf(spotComparison?.status == SpotCheckStatus.SWAPPED_STICKER)
    }
    var swapSpotReported by remember(scan.scanId) {
        mutableStateOf(!scan.reportedLocationNote.isNullOrBlank())
    }
    var activeCitation by remember { mutableStateOf<ReferenceCitation?>(null) }
    var exportedReport by remember { mutableStateOf<ExportedReportFiles?>(null) }
    var pendingDriftDialog by remember { mutableStateOf<DriftDiff?>(null) }

    val verdictColor = when (verdict) {
        Verdict.SAFE -> colors.safe
        Verdict.RISKY -> colors.risky
        Verdict.HIGHLY_MALICIOUS -> colors.malicious
    }

    val launchExternalBrowser: () -> Unit = {
        val url = scan.normalizedUrl
        if (url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)) {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }.onFailure {
                onShowMessage("No browser available to open link.")
            }
        } else {
            onShowMessage("Non-HTTP scheme (${scan.payloadType}) cannot be opened directly for your safety.")
        }
    }

    // N13 TOCTOU Safe-Open Gate wrapper before launching browser
    val triggerSafeOpenGate: () -> Unit = {
        val url = scan.normalizedUrl
        if (url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)) {
            onRunToctouCheck(scan, "OPEN_TIME_N13") { outcome ->
                if (outcome.allowedToOpen) {
                    launchExternalBrowser()
                } else {
                    pendingDriftDialog = outcome.diff
                }
            }
        } else {
            onShowMessage("Non-HTTP scheme (${scan.payloadType}) cannot be opened directly for your safety.")
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AtmosphericGridBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            // Top bar with honest status pills (R6, R3)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to scanner",
                        tint = colors.textPrimary,
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (scan.isDemo) {
                        Surface(
                            color = colors.riskyContainer,
                            shape = MaterialTheme.shapes.extraSmall,
                            border = BorderStroke(1.dp, colors.risky),
                        ) {
                            Text(
                                text = stringResource(R.string.demo_data_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.risky,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }

                    Surface(
                        color = colors.surfaceElevated,
                        shape = MaterialTheme.shapes.extraSmall,
                        border = BorderStroke(1.dp, colors.border),
                    ) {
                        Text(
                            text = when {
                                scan.incompleteAnalysis -> stringResource(R.string.incomplete_badge)
                                scan.toctouStatus != "NOT_CHECKED" -> stringResource(R.string.live_checked_badge)
                                else -> stringResource(R.string.preliminary_badge)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (scan.incompleteAnalysis) colors.risky else colors.accentPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }

                    if (isAdmin) {
                        Surface(
                            color = colors.surfaceElevated,
                            shape = MaterialTheme.shapes.extraSmall,
                            border = BorderStroke(1.dp, colors.border),
                        ) {
                            Text(
                                text = stringResource(R.string.uncalibrated_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textMuted,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }

                    val sourceLabel = localizedScanSourceLabel(scan.source)
                    Surface(
                        color = colors.surfaceElevated,
                        shape = MaterialTheme.shapes.extraSmall,
                        border = BorderStroke(1.dp, colors.accentSecondary.copy(alpha = 0.45f)),
                        modifier = Modifier.testTag("scan_source_badge"),
                    ) {
                        Text(
                            text = stringResource(R.string.source_badge_prefix, sourceLabel),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.accentSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            // 3D-Projected Shield & Lattice Hero Stage
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(235.dp),
                contentAlignment = Alignment.Center,
            ) {
                ShieldLatticeCanvas(
                    verdict = verdict,
                    riskScore = scan.riskScore,
                    familyScores = familyScores,
                    reducedMotion = reducedMotion,
                    onFamilySelected = { fam ->
                        selectedFamilyFilter = if (selectedFamilyFilter == fam) null else fam
                        onShowMessage("Filtered evidence: ${fam.title}")
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // Risk Gauge + Verdict Pill
            RiskGauge(
                riskScore = scan.riskScore,
                confidence = scan.confidence,
                verdict = verdict,
                reducedMotion = reducedMotion,
            )

            if (elderModeActive) {
                Spacer(modifier = Modifier.height(12.dp))
                val calmMessageRes = when (verdict) {
                    Verdict.SAFE -> R.string.elder_verdict_safe
                    Verdict.RISKY -> R.string.elder_verdict_risky
                    Verdict.HIGHLY_MALICIOUS -> R.string.elder_verdict_blocked
                }
                Surface(
                    color = verdictColor.copy(alpha = 0.16f),
                    shape = MaterialTheme.shapes.large,
                    border = BorderStroke(2.dp, verdictColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("elder_verdict_banner"),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(calmMessageRes),
                            style = MaterialTheme.typography.headlineSmall,
                            color = colors.textPrimary,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = stringResource(R.string.elder_never_share_otp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.risky,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.testTag("result_otp_warning"),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Defanged Non-Clickable URL Inspector
            DefangedUrlCard(
                defangedDisplay = scan.defangedDisplay,
                registrableDomain = scan.registrableDomain,
                payloadTypeLabel = scan.payloadType,
                confusables = confusables,
                onCopyDefanged = {
                    clipboard.setText(AnnotatedString(scan.defangedDisplay))
                    onShowMessage("Copied defanged URL safely.")
                },
            )

            Spacer(modifier = Modifier.height(12.dp))

            // N12 Authenticity Panel
            QrAuthPanel(authResult = authResult, isAdmin = isAdmin)

            Spacer(modifier = Modifier.height(12.dp))

            // Policy Action Card + N13 Re-Check Indicator
            Surface(
                color = verdictColor.copy(alpha = 0.08f),
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, verdictColor.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = when (effectivePolicyAction) {
                                PolicyAction.ALLOW -> Icons.Rounded.CheckCircle
                                PolicyAction.WARN -> Icons.Rounded.WarningAmber
                                PolicyAction.BLOCK -> Icons.Rounded.Block
                            },
                            contentDescription = null,
                            tint = verdictColor,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = when (effectivePolicyAction) {
                                PolicyAction.ALLOW -> "Policy Decision: ALLOW (${scan.policyVersion})"
                                PolicyAction.WARN -> "Policy Decision: WARN Interstitial Required"
                                PolicyAction.BLOCK -> "Policy Decision: BLOCKED (Do Not Open)"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = verdictColor,
                        )
                    }

                    if (scan.hardRuleTriggered != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Hard Rule Fired: ${scan.hardRuleTriggered}",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.malicious,
                        )
                    }
                    if (!scan.overriddenByRole.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (overrideActive) {
                                "Active Override by ${scan.overriddenByRole} (15m TTL): ${scan.overrideJustification}"
                            } else {
                                "Override by ${scan.overriddenByRole} EXPIRED — BLOCKED policy restored."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (overrideActive) colors.risky else colors.malicious,
                        )
                    }

                    if (toctouChecking) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = colors.accentPrimary,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.rechecking_open_gate),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.accentPrimary,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.feed_lag_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Action Buttons by Role & Policy
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        when (effectivePolicyAction) {
                            PolicyAction.ALLOW -> {
                                Button(
                                    onClick = triggerSafeOpenGate,
                                    enabled = !toctouChecking,
                                    colors = ButtonDefaults.buttonColors(containerColor = colors.safe),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("open_safely_button"),
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Open Safely")
                                }
                                if (scan.registrableDomain.isNotEmpty()) {
                                    OutlinedButton(
                                        onClick = { onAddAllowlist(scan.registrableDomain) },
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(Icons.Rounded.PlaylistAddCheck, contentDescription = null)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Trust Domain")
                                    }
                                }
                            }
                            PolicyAction.WARN -> {
                                Button(
                                    onClick = { showWarningInterstitial = true },
                                    enabled = !toctouChecking,
                                    colors = ButtonDefaults.buttonColors(containerColor = colors.risky),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("proceed_caution_button"),
                                ) {
                                    Icon(Icons.Rounded.GppMaybe, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Proceed with Caution")
                                }
                            }
                            PolicyAction.BLOCK -> {
                                // Users CANNOT override BLOCK
                                if (role == UserRole.ANALYST || role == UserRole.ADMIN) {
                                    OutlinedButton(
                                        onClick = { showOverrideDialog = true },
                                        border = BorderStroke(1.dp, colors.risky),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("analyst_override_button"),
                                    ) {
                                        Text("Analyst Override", color = colors.risky)
                                    }
                                }
                                OutlinedButton(
                                    onClick = { showLocationDialog = true },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Rounded.Place, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Report QR")
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    SpotMatchBannerCard(
                        comparison = spotComparison,
                        hasSavedSpots = trustedSpots.isNotEmpty(),
                        onPickSpotToCompare = { showPickSpotDialog = true },
                        onOpenSwapAlert = { showSwapOverlay = true },
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (isSpeaking) {
                                    speaker.stop()
                                } else {
                                    val spoken = FamilyGuardHelper.formatSpokenSummary(scan, findings, speechLocale)
                                    val ok = speaker.speak(spoken, speechLocale)
                                    if (!ok) {
                                        onShowMessage(context.getString(R.string.tts_unavailable))
                                    }
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("result_read_aloud_button"),
                        ) {
                            Icon(
                                imageVector = if (isSpeaking) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = null,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                stringResource(
                                    if (isSpeaking) R.string.result_stop_reading else R.string.result_read_aloud
                                )
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                val isHi = speechLocale.language.equals("hi", ignoreCase = true)
                                val chooser = FamilyGuardHelper.buildAskFamilyShareIntent(
                                    scan = scan,
                                    findings = findings,
                                    isHindi = isHi,
                                    chooserTitle = context.getString(R.string.result_ask_family),
                                )
                                runCatching { context.startActivity(chooser) }
                                    .onFailure { onShowMessage("No sharing app available.") }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("result_ask_family_button"),
                        ) {
                            Icon(Icons.Rounded.FamilyRestroom, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.result_ask_family))
                        }
                    }

                    if (verdict == Verdict.HIGHLY_MALICIOUS || elderModeActive) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(FamilyGuardHelper.buildHelplineDialIntent())
                                }.onFailure {
                                    onShowMessage(context.getString(R.string.result_no_dialer))
                                }
                            },
                            border = BorderStroke(1.dp, colors.malicious),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("result_helpline_1930_button"),
                        ) {
                            Icon(Icons.Rounded.Call, contentDescription = null, tint = colors.malicious)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.result_call_1930), color = colors.malicious)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { showSaveSpotDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("save_this_spot_button"),
                    ) {
                        Icon(Icons.Rounded.AddLocationAlt, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.spots_save_button))
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Clean Plain-Words Explanation Card (Backend radar, Noisy-OR formula, MITRE & crypto hashes hidden for Admin)
            val displayedFindings = if (selectedFamilyFilter == null) {
                findings
            } else {
                findings.filter { it.family == selectedFamilyFilter?.name }
            }
            val visibleFindingsForUser = remember(displayedFindings, isAdmin) {
                if (isAdmin) displayedFindings
                else displayedFindings.filter { it.status != DetectorStatus.DISABLED.name && it.score > 0.0 }
            }

            if (isAdmin) {
                // Admin-Only: 10-Family Radar + Exact Backend Noisy-OR Derivation
                SectionCard(title = "Admin · 10-Family Fusion & Scoring Formula") {
                    Text(
                        text = "${scan.corroboratingFamilies} corroborating risk families · ${scan.analysisLatencyMs} ms on-device · Calibration: ${scan.calibrationMode}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    FamilyRadarChart(
                        familyScores = familyScores,
                        accentColor = verdictColor,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    ScoreFormulaDerivationCard(
                        derivation = scoreDerivation,
                        riskScore = scan.riskScore,
                        onHelpClick = { showFormulaHelp = true },
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Admin-Only: N13 Verdict History Timeline & Manual Re-Check
                if (scan.normalizedUrl.startsWith("http", ignoreCase = true) || verdictHistory.isNotEmpty()) {
                    SectionCard(title = "Admin · Verdict History & Live Re-Check (N13)") {
                        val tsFmt = remember { SimpleDateFormat("MMM d · HH:mm:ss", Locale.getDefault()) }
                        if (verdictHistory.isEmpty()) {
                            Text(
                                text = "No open-time or manual re-checks logged yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted,
                            )
                        } else {
                            verdictHistory.take(6).forEach { item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.History,
                                        contentDescription = null,
                                        tint = colors.accentPrimary,
                                        modifier = Modifier.size(16.dp).padding(top = 2.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${item.checkType} · ${item.verdict} (${item.riskScore}/100) · ${tsFmt.format(Date(item.timestampMillis))}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.textPrimary,
                                            fontFamily = JetBrainsMonoFontFamily,
                                        )
                                        Text(
                                            text = item.driftSummary,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.textMuted,
                                        )
                                    }
                                }
                            }
                        }
                        if (scan.normalizedUrl.startsWith("https://", true) || scan.normalizedUrl.startsWith("http://", true)) {
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = {
                                    onRunToctouCheck(scan, "MANUAL_RECHECK") { outcome ->
                                        if (outcome.diff.hasDrift || outcome.diff.timedOutOrFailed) {
                                            pendingDriftDialog = outcome.diff
                                        } else {
                                            onShowMessage(outcome.diff.summary)
                                        }
                                    }
                                },
                                enabled = !toctouChecking,
                                modifier = Modifier.fillMaxWidth().testTag("recheck_now_button"),
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (toctouChecking) "Re-checking..." else "Re-check Now (N13 Live Check)")
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                }

                // Admin-Only: Attack-Chain Pipeline (MITRE ATT&CK)
                SectionCard(title = "Admin · Attack-Chain Timeline (MITRE ATT&CK)") {
                    attackChain.forEachIndexed { idx, step ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 5.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Surface(
                                color = colors.accentPrimary.copy(alpha = 0.14f),
                                shape = MaterialTheme.shapes.extraSmall,
                            ) {
                                Text(
                                    text = step.mitreTag,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.accentPrimary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = step.stage,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary,
                                )
                                Text(
                                    text = step.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textMuted,
                                )
                            }
                        }
                        if (idx < attackChain.lastIndex) {
                            Spacer(modifier = Modifier.height(2.dp))
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
            } else {
                ShieldLatticeDivider(accent = verdictColor)
                Spacer(modifier = Modifier.height(8.dp))
            }

            // Findings Summary (clean plain-words for User/Analyst; full telemetry ledger for Admin)
            SectionCard(
                title = if (!isAdmin) {
                    "Why This Verdict (${visibleFindingsForUser.size})"
                } else if (selectedFamilyFilter == null) {
                    "Admin · Evidence & Detectors (${findings.size})"
                } else {
                    "Filtered: ${selectedFamilyFilter?.title} (${displayedFindings.size})"
                },
            ) {
                if (isAdmin && selectedFamilyFilter != null) {
                    TextButton(onClick = { selectedFamilyFilter = null }) {
                        Text("Clear family filter")
                    }
                }
                if (visibleFindingsForUser.isEmpty()) {
                    Text(
                        text = "No suspicious warning signs were triggered. Still double-check the domain and physical sign before trusting.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                    )
                } else {
                    visibleFindingsForUser.forEach { finding ->
                        FindingAccordionItem(
                            finding = finding,
                            isAdmin = isAdmin,
                            onReferenceClick = { refId ->
                                activeCitation = ReferenceCatalog.references[refId]
                            },
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
            }

            if (isAdmin) {
                Spacer(modifier = Modifier.height(12.dp))

                // Admin-Only: Signed Proof Report Generation & Verification
                SectionCard(title = "Admin · Cryptographically Signed Report") {
                    val tsFmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()) }
                    Text(
                        text = "Scan SHA-256: ${scan.payloadSha256.take(24)}…\nCaptured: ${tsFmt.format(Date(scan.timestampMillis))}",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted,
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = {
                                onGenerateReport(scan) { files ->
                                    exportedReport = files
                                    val verifyRes = ReportGenerator.verifyReport(files.signedReport)
                                    onShowMessage(verifyRes.message)
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("generate_report_button"),
                        ) {
                            Icon(Icons.Rounded.Verified, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sign & Verify")
                        }

                        if (exportedReport != null) {
                            OutlinedButton(
                                onClick = {
                                    val files = exportedReport ?: return@OutlinedButton
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/json"
                                        putExtra(Intent.EXTRA_STREAM, files.jsonUri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Share Signed QRShield Report"))
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Share JSON")
                            }
                        }
                    }

                    val report = exportedReport?.signedReport
                    if (report != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            color = if (report.authenticityVerified) colors.safeContainer else colors.maliciousContainer,
                            shape = MaterialTheme.shapes.small,
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = if (report.authenticityVerified) {
                                        "PINNED AUTHENTICITY VERIFIED · kid=${report.kid}"
                                    } else {
                                        "UNPINNED OR SIGNATURE INVALID"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (report.authenticityVerified) colors.safe else colors.malicious,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Manifest SHA-256: ${report.manifestSha256.take(32)}…\nSig: ${report.signatureB64.take(32)}…",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textPrimary,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showWarningInterstitial) {
        RiskyWarningInterstitialDialog(
            defangedDestination = scan.defangedDisplay,
            topFindings = findings.filter { it.status != DetectorStatus.DISABLED.name && it.score > 0.0 },
            onDismiss = { showWarningInterstitial = false },
            onConfirmOpen = {
                showWarningInterstitial = false
                triggerSafeOpenGate()
            },
        )
    }

    // N13 Drift / Fail-Closed Timeout Dialog
    val drift = pendingDriftDialog
    if (drift != null) {
        AlertDialog(
            onDismissRequest = { pendingDriftDialog = null },
            containerColor = colors.surface,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = if (drift.hasDrift) colors.malicious else colors.risky,
                )
            },
            title = {
                Text(
                    text = if (drift.hasDrift) "Page Changed Since Scan (N13)" else "Open-Time Re-Check Incomplete (N13)",
                    color = if (drift.hasDrift) colors.malicious else colors.risky,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(drift.summary, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
                    if (drift.changes.isNotEmpty()) {
                        Surface(
                            color = colors.surfaceElevated,
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(1.dp, colors.border),
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                drift.changes.forEach { ch ->
                                    Text(
                                        text = "• $ch",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textPrimary,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { pendingDriftDialog = null },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.malicious),
                ) {
                    Text("Stay Safe (Block Open)")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingDriftDialog = null
                    launchExternalBrowser()
                }) {
                    Text("Open Anyway (Warned)", color = colors.risky)
                }
            },
        )
    }

    if (showSaveSpotDialog) {
        SaveTrustedSpotDialog(
            scan = scan,
            onSave = { name, lat, lon ->
                showSaveSpotDialog = false
                onSaveTrustedSpot(scan, name, lat, lon)
            },
            onDismiss = { showSaveSpotDialog = false },
        )
    }

    if (showPickSpotDialog && trustedSpots.isNotEmpty()) {
        PickSpotCompareDialog(
            spots = trustedSpots,
            onPickSpot = { spot ->
                showPickSpotDialog = false
                onCompareWithSpot(scan, spot)
            },
            onDismiss = { showPickSpotDialog = false },
        )
    }

    val swapComp = spotComparison
    if (showSwapOverlay && swapComp != null && swapComp.status == SpotCheckStatus.SWAPPED_STICKER) {
        SwapAlarmFullScreenOverlay(
            comparison = swapComp,
            scan = scan,
            alreadyReported = swapSpotReported,
            onReportSpot = {
                swapSpotReported = true
                onReportLocation(
                    scan.scanId,
                    "Swapped sticker at spot '${swapComp.spot.name}': expected ${swapComp.expectedDomain}, found ${swapComp.foundDomain}",
                )
            },
            onDoNotOpen = {
                showSwapOverlay = false
                onBack()
            },
            onInspectDetails = {
                showSwapOverlay = false
            },
        )
    }

    if (showOverrideDialog) {
        AnalystOverrideDialog(
            roleLabel = role.label,
            onDismiss = { showOverrideDialog = false },
            onRequestBiometricAndOverride = { justification ->
                showOverrideDialog = false
                authenticateBiometricOrConfirm(
                    context = context,
                    onSuccess = {
                        onOverrideApproved(scan.scanId, justification)
                    },
                    onError = { msg -> onShowMessage(msg) },
                )
            },
        )
    }

    if (showLocationDialog) {
        ReportQrLocationDialog(
            onDismiss = { showLocationDialog = false },
            onSubmitLocation = { note ->
                showLocationDialog = false
                onReportLocation(scan.scanId, note)
            },
        )
    }

    val citation = activeCitation
    if (citation != null) {
        AlertDialog(
            onDismissRequest = { activeCitation = null },
            containerColor = colors.surface,
            icon = { Icon(Icons.Rounded.Info, contentDescription = null, tint = colors.accentPrimary) },
            title = { Text("Reference [${citation.id}]", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column {
                    Text(citation.focus, style = MaterialTheme.typography.labelLarge, color = colors.accentPrimary)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(citation.citation, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
                }
            },
            confirmButton = {
                TextButton(onClick = { activeCitation = null }) { Text("Close") }
            },
        )
    }

    if (showFormulaHelp) {
        PlainHelpDialog(
            title = stringResource(R.string.formula_help_title),
            body = stringResource(R.string.formula_help_body),
            onDismiss = { showFormulaHelp = false },
        )
    }
}

@Composable
private fun QrAuthPanel(
    authResult: com.example.detection.AuthenticityResult,
    isAdmin: Boolean,
) {
    val colors = QRShieldColors.current
    val statusEnum = runCatching { AuthenticityStatus.valueOf(authResult.status) }
        .getOrDefault(AuthenticityStatus.A0_UNSIGNED)
    val (tint, icon, heading) = when (statusEnum) {
        AuthenticityStatus.A2_VERIFIED_TRUSTED,
        AuthenticityStatus.A1_VERIFIED,
        -> Triple(
            colors.safe,
            Icons.Rounded.VerifiedUser,
            if (isAdmin) "QR-Auth (${statusEnum.code}): ${statusEnum.label}" else "Verified Trusted Issuer",
        )
        AuthenticityStatus.AX_INVALID -> Triple(
            colors.malicious,
            Icons.Rounded.GppBad,
            if (isAdmin) "QR-Auth (${statusEnum.code}): ${statusEnum.label}" else "Signature Check Warning",
        )
        AuthenticityStatus.A0_UNSIGNED -> Triple(
            colors.textMuted,
            Icons.Rounded.Info,
            if (isAdmin) "QR-Auth (${statusEnum.code}): Unsigned" else "Standard On-Device Inspection",
        )
    }

    Surface(
        color = colors.surface,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, tint.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth().testTag("qr_auth_panel"),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(heading, style = MaterialTheme.typography.labelLarge, color = tint)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (isAdmin || statusEnum != AuthenticityStatus.A0_UNSIGNED) {
                        authResult.reason
                    } else {
                        "Checked offline using QRShield's safety checks."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textPrimary,
                )
                if (isAdmin && authResult.kid.isNotEmpty()) {
                    Text(
                        text = "kid=${authResult.kid} · domain=${authResult.signingDomain} · cache=${authResult.keyCacheHit}",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    val colors = QRShieldColors.current
    Surface(
        color = colors.surface,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, colors.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
            )
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FindingAccordionItem(
    finding: DetectorFinding,
    isAdmin: Boolean,
    onReferenceClick: (Int) -> Unit,
) {
    val colors = QRShieldColors.current
    val isDisabled = finding.status == DetectorStatus.DISABLED.name
    var expanded by remember { mutableStateOf(finding.score >= 0.7 && !isDisabled) }
    val sevColor = when {
        isDisabled -> colors.textMuted
        finding.score >= 0.75 -> colors.malicious
        finding.score >= 0.40 -> colors.risky
        finding.score > 0.0 -> colors.accentPrimary
        else -> colors.safe
    }

    Surface(
        color = colors.surfaceElevated,
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, sevColor.copy(alpha = 0.3f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded },
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    if (isAdmin) {
                        Surface(
                            color = sevColor.copy(alpha = 0.16f),
                            shape = MaterialTheme.shapes.extraSmall,
                        ) {
                            Text(
                                text = finding.id,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = sevColor,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            color = colors.surface,
                            shape = MaterialTheme.shapes.extraSmall,
                            border = BorderStroke(1.dp, colors.border),
                        ) {
                            Text(
                                text = finding.status,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isDisabled) colors.textMuted else colors.accentPrimary,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = finding.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (isDisabled) colors.textMuted else colors.textPrimary,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = "Toggle details",
                    tint = colors.textMuted,
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { if (isDisabled) 0f else finding.score.toFloat().coerceIn(0.05f, 1f) },
                color = sevColor,
                trackColor = colors.border,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp),
            )

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 8.dp)) {
                    Text(
                        text = finding.explanation,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textPrimary,
                    )
                    if (isAdmin) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Proof (${finding.where}): ${finding.evidence}",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.accentPrimary,
                        )
                        if (finding.referenceIds.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                finding.referenceIds.forEach { refId ->
                                    Surface(
                                        color = colors.surface,
                                        shape = MaterialTheme.shapes.extraSmall,
                                        border = BorderStroke(1.dp, colors.border),
                                        modifier = Modifier.clickable { onReferenceClick(refId) },
                                    ) {
                                        Text(
                                            text = "Ref [$refId]",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.accentSecondary,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun authenticateBiometricOrConfirm(
    context: android.content.Context,
    onSuccess: () -> Unit,
    onError: (String) -> Unit,
) {
    val activity = context as? FragmentActivity
    if (activity == null) {
        onSuccess()
        return
    }
    val bm = BiometricManager.from(context)
    val authenticators = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
    if (bm.canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
        onSuccess()
        return
    }
    val executor = ContextCompat.getMainExecutor(context)
    val prompt = BiometricPrompt(
        activity,
        executor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                onError("Re-authentication cancelled: $errString")
            }
        },
    )
    val promptInfo = BiometricPrompt.PromptInfo.Builder()
        .setTitle("QRShield Policy Override")
        .setSubtitle("Verify identity to override BLOCKED verdict (15m TTL)")
        .setAllowedAuthenticators(authenticators)
        .build()
    prompt.authenticate(promptInfo)
}
