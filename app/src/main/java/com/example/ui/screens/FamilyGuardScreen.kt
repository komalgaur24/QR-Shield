package com.example.ui.screens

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Elderly
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.UserPreferences
import com.example.detection.FamilyGuardHelper
import com.example.detection.rememberReadAloudSpeaker
import com.example.ui.components.AtmosphericGridBackground
import com.example.ui.components.HelpChip
import com.example.ui.components.PlainHelpDialog
import com.example.ui.components.SecurityCrestEmblem
import com.example.ui.components.ShieldLatticeDivider
import com.example.ui.theme.QRShieldColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FamilyGuardScreen(
    preferences: UserPreferences,
    onBack: () -> Unit,
    onSavePin: (String) -> Unit,
    onSetAutoReadAloud: (Boolean) -> Unit,
    onSetVoiceLanguage: (String) -> Unit,
    onSetKioskPreset: (Boolean) -> Unit = {},
    onEnableElderMode: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = QRShieldColors.current
    val context = LocalContext.current
    var showHelp by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf(false) }
    var setupForElder by remember { mutableStateOf(true) }
    val (speaker, isSpeaking) = rememberReadAloudSpeaker()

    val isPinConfigured = !preferences.elderPinHash.isNullOrBlank() && !preferences.elderPinSalt.isNullOrBlank()

    Box(modifier = modifier.fillMaxSize()) {
        AtmosphericGridBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("family_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.action_close),
                                tint = colors.textPrimary,
                            )
                        }
                        SecurityCrestEmblem(
                            reducedMotion = preferences.reducedMotion,
                            accent = colors.safe,
                            size = 38.dp,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.family_screen_title),
                                style = MaterialTheme.typography.headlineMedium,
                                color = colors.textPrimary,
                            )
                            Text(
                                text = stringResource(R.string.family_screen_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted,
                            )
                        }
                    }
                    HelpChip(
                        onClick = { showHelp = true },
                        testTag = "family_help_chip",
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 0. Who is this phone for?
                Surface(
                    color = colors.surface,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = stringResource(R.string.family_who_for_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FilterChip(
                                selected = setupForElder,
                                onClick = { setupForElder = true },
                                label = { Text(stringResource(R.string.family_who_for_elder)) },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("family_who_elder_chip"),
                            )
                            FilterChip(
                                selected = !setupForElder,
                                onClick = { setupForElder = false },
                                label = { Text(stringResource(R.string.family_who_for_self)) },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("family_who_self_chip"),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // 1. Family PIN Card
                Surface(
                    color = colors.surface,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, tint = colors.accentPrimary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.family_pin_card_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary,
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(
                                if (isPinConfigured) R.string.family_pin_status_set else R.string.family_pin_status_unset
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isPinConfigured) colors.safe else colors.risky,
                            modifier = Modifier.testTag("family_pin_status"),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = pinInput,
                                onValueChange = { raw ->
                                    pinInput = raw.filter { it.isDigit() }.take(8)
                                    pinError = false
                                },
                                label = { Text(stringResource(R.string.family_pin_input_label)) },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                isError = pinError,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("family_pin_input"),
                            )
                            Button(
                                onClick = {
                                    if (FamilyGuardHelper.isValidPinFormat(pinInput)) {
                                        onSavePin(pinInput)
                                        pinInput = ""
                                        pinError = false
                                    } else {
                                        pinError = true
                                    }
                                },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 52.dp)
                                    .testTag("family_save_pin_btn"),
                            ) {
                                Text(stringResource(R.string.family_pin_save_btn))
                            }
                        }
                        if (pinError) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.family_pin_invalid),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.malicious,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // 2. Voice & Auto Read-Aloud Settings Card
                Surface(
                    color = colors.surface,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = stringResource(R.string.family_auto_read_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary,
                                )
                                Text(
                                    text = stringResource(R.string.family_auto_read_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textMuted,
                                )
                            }
                            Switch(
                                checked = preferences.elderAutoReadAloud,
                                onCheckedChange = onSetAutoReadAloud,
                                modifier = Modifier.testTag("family_auto_read_switch"),
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.family_voice_lang_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.textPrimary,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            val langOptions = listOf(
                                Triple("AUTO", R.string.family_voice_lang_auto, "voice_lang_auto"),
                                Triple("en", R.string.family_voice_lang_en, "voice_lang_en"),
                                Triple("hi", R.string.family_voice_lang_hi, "voice_lang_hi"),
                            )
                            langOptions.forEach { (code, labelRes, tag) ->
                                FilterChip(
                                    selected = preferences.voiceLanguageCode == code,
                                    onClick = { onSetVoiceLanguage(code) },
                                    label = { Text(stringResource(labelRes)) },
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag(tag),
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = {
                                if (isSpeaking) {
                                    speaker.stop()
                                } else {
                                    val locale = FamilyGuardHelper.resolveSpeechLocale(preferences.voiceLanguageCode)
                                    val ok = speaker.speak(
                                        FamilyGuardHelper.formatDemoPreviewSentence(locale),
                                        locale,
                                    )
                                    if (!ok) {
                                        onShowMessage(context.getString(R.string.tts_unavailable))
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("family_preview_voice_btn"),
                        ) {
                            Icon(
                                imageVector = if (isSpeaking) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = null,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                stringResource(
                                    if (isSpeaking) R.string.result_stop_reading else R.string.family_preview_voice_btn
                                )
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // 2b. Guardian Protection Presets Card
                Surface(
                    color = colors.surface,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = stringResource(R.string.family_presets_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.family_preset_strict),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.safe,
                        )
                        Text(
                            text = stringResource(R.string.family_preset_strict_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textMuted,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = stringResource(R.string.family_preset_kiosk),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.textPrimary,
                                )
                                Text(
                                    text = stringResource(R.string.family_preset_kiosk_sub),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textMuted,
                                )
                            }
                            Switch(
                                checked = preferences.policy.kioskAllowlistOnly,
                                onCheckedChange = onSetKioskPreset,
                                modifier = Modifier.testTag("family_kiosk_preset_switch"),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                ShieldLatticeDivider(accent = colors.safe)
                Spacer(modifier = Modifier.height(10.dp))

                // 3. Turn On Elder Mode Card
                Surface(
                    color = colors.safeContainer.copy(alpha = 0.45f),
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, colors.safe.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Button(
                            onClick = {
                                if (isPinConfigured) {
                                    onEnableElderMode()
                                } else {
                                    onShowMessage(context.getString(R.string.family_enable_needs_pin))
                                }
                            },
                            enabled = isPinConfigured,
                            colors = ButtonDefaults.buttonColors(containerColor = colors.safe),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 56.dp)
                                .testTag("enable_elder_mode_btn"),
                        ) {
                            Icon(Icons.Rounded.Elderly, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.family_enable_elder_btn),
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        if (!isPinConfigured) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.family_enable_needs_pin),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    if (showHelp) {
        PlainHelpDialog(
            title = stringResource(R.string.family_help_title),
            body = stringResource(R.string.family_help_body),
            onDismiss = { showHelp = false },
        )
    }
}
