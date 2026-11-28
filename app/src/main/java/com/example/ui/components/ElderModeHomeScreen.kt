package com.example.ui.components

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.example.R
import com.example.ui.theme.QRShieldColors

@Composable
fun ElderModeHomeScreen(
    hasLastScan: Boolean,
    onScanQr: () -> Unit,
    onCheckPhoto: () -> Unit,
    onReadLastResult: () -> Unit,
    onCallHelpline1930: () -> Unit,
    onRequestExitElderMode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = QRShieldColors.current
    var showHelp by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("elder_mode_home"),
    ) {
        AtmosphericGridBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        SecurityCrestEmblem(
                            reducedMotion = true,
                            accent = colors.safe,
                            size = 36.dp,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.elder_home_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.textPrimary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        HelpChip(
                            onClick = { showHelp = true },
                            testTag = "elder_home_help_chip",
                        )
                        OutlinedButton(
                            onClick = onRequestExitElderMode,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("elder_exit_button"),
                        ) {
                            Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.elder_exit_btn))
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.elder_home_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textMuted,
                )

                Spacer(modifier = Modifier.height(18.dp))

                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    ElderBigActionCard(
                        title = stringResource(R.string.elder_btn_scan),
                        subtitle = stringResource(R.string.elder_btn_scan_sub),
                        icon = Icons.Rounded.QrCodeScanner,
                        accent = colors.safe,
                        testTag = "elder_btn_scan",
                        onClick = onScanQr,
                    )

                    ElderBigActionCard(
                        title = stringResource(R.string.elder_btn_photo),
                        subtitle = stringResource(R.string.elder_btn_photo_sub),
                        icon = Icons.Rounded.PhotoLibrary,
                        accent = colors.accentPrimary,
                        testTag = "elder_btn_photo",
                        onClick = onCheckPhoto,
                    )

                    ElderBigActionCard(
                        title = stringResource(R.string.elder_btn_read_last),
                        subtitle = if (hasLastScan) {
                            stringResource(R.string.elder_btn_read_last_sub)
                        } else {
                            stringResource(R.string.elder_btn_no_scan)
                        },
                        icon = Icons.AutoMirrored.Rounded.VolumeUp,
                        accent = colors.accentSecondary,
                        testTag = "elder_btn_read_last",
                        onClick = onReadLastResult,
                    )

                    ElderBigActionCard(
                        title = stringResource(R.string.elder_btn_helpline),
                        subtitle = stringResource(R.string.elder_btn_helpline_sub),
                        icon = Icons.Rounded.Call,
                        accent = colors.malicious,
                        testTag = "elder_btn_helpline",
                        onClick = onCallHelpline1930,
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                Surface(
                    color = colors.riskyContainer.copy(alpha = 0.72f),
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, colors.risky),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("elder_otp_warning"),
                ) {
                    Text(
                        text = stringResource(R.string.elder_never_share_otp),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(14.dp),
                    )
                }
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

@Composable
private fun ElderBigActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    testTag: String,
    onClick: () -> Unit,
) {
    val colors = QRShieldColors.current
    Surface(
        onClick = onClick,
        color = colors.surface,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(2.dp, accent.copy(alpha = 0.65f)),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 96.dp)
            .semantics {
                role = Role.Button
                contentDescription = "$title. $subtitle"
            }
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                color = accent.copy(alpha = 0.16f),
                shape = MaterialTheme.shapes.medium,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier
                        .padding(14.dp)
                        .size(34.dp),
                )
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textMuted,
                )
            }
        }
    }
}

@Composable
fun ElderUnlockDialog(
    onVerifyPin: (String) -> Boolean,
    onUnlocked: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = QRShieldColors.current
    val context = LocalContext.current
    var pin by remember { mutableStateOf("") }
    var wrongPin by remember { mutableStateOf(false) }

    val biometricAvailable = remember(context) {
        val act = context as? FragmentActivity
        val mgr = BiometricManager.from(context)
        act != null && mgr.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
            BiometricManager.BIOMETRIC_SUCCESS
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        icon = {
            Icon(Icons.Rounded.LockOpen, contentDescription = null, tint = colors.accentPrimary)
        },
        title = {
            Text(
                text = stringResource(R.string.elder_unlock_title),
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.testTag("elder_unlock_dialog"),
            ) {
                Text(
                    text = stringResource(R.string.elder_unlock_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { raw ->
                        pin = raw.filter { it.isDigit() }.take(8)
                        wrongPin = false
                    },
                    label = { Text(stringResource(R.string.elder_unlock_pin_label)) },
                    singleLine = true,
                    isError = wrongPin,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("elder_unlock_pin_input"),
                )
                if (wrongPin) {
                    Text(
                        text = stringResource(R.string.elder_unlock_wrong_pin),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.malicious,
                        modifier = Modifier.testTag("elder_unlock_error"),
                    )
                }
                if (biometricAvailable) {
                    OutlinedButton(
                        onClick = {
                            val act = context as? FragmentActivity ?: return@OutlinedButton
                            val executor = ContextCompat.getMainExecutor(act)
                            val prompt = BiometricPrompt(
                                act,
                                executor,
                                object : BiometricPrompt.AuthenticationCallback() {
                                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                                        onUnlocked()
                                    }
                                },
                            )
                            val info = BiometricPrompt.PromptInfo.Builder()
                                .setTitle(context.getString(R.string.elder_unlock_title))
                                .setSubtitle(context.getString(R.string.elder_unlock_body))
                                .setNegativeButtonText(context.getString(R.string.action_close))
                                .build()
                            prompt.authenticate(info)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("elder_unlock_biometric_btn"),
                    ) {
                        Icon(Icons.Rounded.Fingerprint, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.elder_unlock_biometric))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (onVerifyPin(pin)) {
                        onUnlocked()
                    } else {
                        wrongPin = true
                    }
                },
                modifier = Modifier.testTag("elder_unlock_confirm_btn"),
            ) {
                Text(stringResource(R.string.elder_unlock_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}
