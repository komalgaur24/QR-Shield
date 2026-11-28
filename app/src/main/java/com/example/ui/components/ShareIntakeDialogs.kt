package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ContentPasteSearch
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.detection.DecodedShareCandidate
import com.example.detection.ScoreDerivation
import com.example.detection.Verdict
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.QRShieldColors
import java.util.Locale

@Composable
fun ShareToCheckHubDialog(
    onPickPhotos: () -> Unit,
    onCheckClipboard: () -> Unit,
    onPasteManual: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = QRShieldColors.current
    var showHelp by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Share,
                contentDescription = null,
                tint = colors.accentSecondary,
            )
        },
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.share_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                HelpChip(
                    onClick = { showHelp = true },
                    testTag = "share_hub_help_chip",
                )
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.testTag("share_to_check_hub"),
            ) {
                Text(
                    text = stringResource(R.string.share_sheet_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                )

                Button(
                    onClick = onPickPhotos,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("share_hub_pick_photos"),
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.share_pick_photos))
                }

                OutlinedButton(
                    onClick = onCheckClipboard,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("share_hub_check_clipboard"),
                ) {
                    Icon(Icons.Rounded.ContentPasteSearch, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.action_check_clipboard))
                }

                OutlinedButton(
                    onClick = onPasteManual,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("share_hub_paste_manual"),
                ) {
                    Icon(Icons.Rounded.ContentPaste, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.share_paste_manual))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )

    if (showHelp) {
        PlainHelpDialog(
            title = stringResource(R.string.share_help_title),
            body = stringResource(R.string.share_help_body),
            onDismiss = { showHelp = false },
        )
    }
}

@Composable
fun SharedMultiQrPickerDialog(
    candidates: List<DecodedShareCandidate>,
    notices: List<String>,
    onSelectCandidate: (DecodedShareCandidate) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = QRShieldColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        icon = {
            Icon(
                imageVector = Icons.Rounded.QrCode2,
                contentDescription = null,
                tint = colors.accentPrimary,
            )
        },
        title = {
            Text(
                text = stringResource(R.string.share_multi_title, candidates.size),
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.testTag("shared_multi_picker_dialog"),
            ) {
                Text(
                    text = stringResource(R.string.share_multi_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                )
                notices.forEach { note ->
                    Surface(
                        color = colors.riskyContainer,
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Text(
                            text = note,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.risky,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.height(260.dp),
                ) {
                    items(candidates.size) { idx ->
                        val item = candidates[idx]
                        val vColor = when (item.previewAnalysis.verdict) {
                            Verdict.SAFE -> colors.safe
                            Verdict.RISKY -> colors.risky
                            Verdict.HIGHLY_MALICIOUS -> colors.malicious
                        }
                        Surface(
                            onClick = { onSelectCandidate(item) },
                            color = colors.surfaceElevated,
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(1.dp, vColor.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("shared_candidate_$idx"),
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "${item.previewAnalysis.verdict.label} · ${item.previewAnalysis.riskScore}/100",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = vColor,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = item.passUsed,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textMuted,
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = item.previewAnalysis.parsed.defangedDisplay,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}

@Composable
fun ScoreFormulaDerivationCard(
    derivation: ScoreDerivation,
    riskScore: Int,
    onHelpClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = QRShieldColors.current
    var expanded by remember { mutableStateOf(false) }

    Surface(
        color = colors.surfaceElevated,
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, colors.accentPrimary.copy(alpha = 0.32f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("score_formula_card"),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .testTag("score_formula_toggle"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Calculate,
                        contentDescription = null,
                        tint = colors.accentPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.formula_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.accentPrimary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(R.string.formula_subtitle, riskScore),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textMuted,
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HelpChip(
                        onClick = onHelpClick,
                        testTag = "formula_help_chip",
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = stringResource(
                            if (expanded) R.string.formula_toggle_hide else R.string.formula_toggle_show
                        ),
                        tint = colors.textMuted,
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "P = clamp(0.48·W + 0.52·M + B) = ${fmt3(derivation.baseFusedProb)} -> Final ${derivation.computedRiskScore}/100 (Conf ${"%.2f".format(Locale.US, derivation.confidenceScore)})",
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textPrimary,
            )

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "1) Enabled Families: ${derivation.enabledFamilyCount}/10 (server-disabled checks excluded from W=${fmt3(derivation.totalWeightUsed)}).",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                    )

                    val contributingFamilies = derivation.familyBreakdown.filter { it.terms.isNotEmpty() || it.noisyOrProbability > 0.0 }
                    if (contributingFamilies.isEmpty()) {
                        Text(
                            text = "2) Noisy-OR per family: 0 positive signals triggered -> all P(F) = 0.000.",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.safe,
                        )
                    } else {
                        Text(
                            text = "2) Noisy-OR Per Family: P(F) = 1 - Π(1 - score·conf)",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textPrimary,
                        )
                        contributingFamilies.forEach { fam ->
                            val termExpr = if (fam.terms.isEmpty()) {
                                "cached=${fmt3(fam.noisyOrProbability)}"
                            } else {
                                fam.terms.joinToString(" * ") {
                                    "(1 - ${fmt2(it.score)}*${fmt2(it.confidence)}[${it.id}])"
                                }
                            }
                            Text(
                                text = "• ${fam.familyTitle} (w=${fmt2(fam.weight)}): 1 - $termExpr = ${fmt3(fam.noisyOrProbability)}",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textMuted,
                            )
                        }
                    }

                    Text(
                        text = "3) Weighted Mean W = ${fmt3(derivation.weightedMean)} | Peak Family M = ${fmt3(derivation.maxFamilyProb)} (${derivation.maxFamilyTitle}) | Boost B = ${fmt3(derivation.corroborationBoost)} (${derivation.activeFamilyCount} active >= 0.35)",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textPrimary,
                    )

                    if (derivation.modifierSteps.isNotEmpty()) {
                        derivation.modifierSteps.forEach { mod ->
                            Text(
                                text = "4) Modifier: $mod",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.risky,
                            )
                        }
                    }

                    Text(
                        text = "Verdict Rule: ${derivation.verdictRuleExplanation}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.accentPrimary,
                    )
                }
            }
        }
    }
}

private fun fmt2(v: Double): String = "%.2f".format(Locale.US, v)
private fun fmt3(v: Double): String = "%.3f".format(Locale.US, v)
