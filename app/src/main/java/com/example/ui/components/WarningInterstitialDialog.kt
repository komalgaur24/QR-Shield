package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.detection.DetectorFinding
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.QRShieldColors
import kotlinx.coroutines.delay

/**
 * Specific, high-friction warning interstitial per [17], [25], [26]:
 * displays real destination, top findings, 3-second countdown, and typed confirmation.
 */
@Composable
fun RiskyWarningInterstitialDialog(
    defangedDestination: String,
    topFindings: List<DetectorFinding>,
    onDismiss: () -> Unit,
    onConfirmOpen: () -> Unit,
) {
    val colors = QRShieldColors.current
    var secondsLeft by remember { mutableIntStateOf(3) }
    var typedConfirm by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        while (secondsLeft > 0) {
            delay(1000L)
            secondsLeft--
        }
    }

    val canProceed = secondsLeft == 0 && typedConfirm.trim().equals("OPEN", ignoreCase = true)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        icon = {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = colors.risky,
                modifier = Modifier.size(34.dp),
            )
        },
        title = {
            Text(
                text = "Caution: Risky Destination",
                style = MaterialTheme.typography.headlineMedium,
                color = colors.risky,
            )
        },
        text = {
            Column {
                Text(
                    text = "This QR code triggered security warnings. Never enter passwords, OTPs, or banking PINs unless you verified the owner independently.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textPrimary,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = colors.surfaceElevated,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, colors.risky.copy(alpha = 0.45f)),
                ) {
                    Text(
                        text = defangedDestination,
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(10.dp),
                    )
                }
                if (topFindings.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    topFindings.take(3).forEach { f ->
                        Text(
                            text = "• [${f.id}] ${f.title}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textMuted,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = typedConfirm,
                    onValueChange = { typedConfirm = it },
                    label = { Text("Type OPEN to continue") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmOpen,
                enabled = canProceed,
                colors = ButtonDefaults.buttonColors(containerColor = colors.risky),
            ) {
                Text(if (secondsLeft > 0) "Wait ${secondsLeft}s" else "Open in Browser")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Stay Safe")
            }
        },
    )
}

@Composable
fun AnalystOverrideDialog(
    roleLabel: String,
    onDismiss: () -> Unit,
    onRequestBiometricAndOverride: (String) -> Unit,
) {
    val colors = QRShieldColors.current
    var justification by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        icon = {
            Icon(
                imageVector = Icons.Rounded.AdminPanelSettings,
                contentDescription = null,
                tint = colors.accentPrimary,
                modifier = Modifier.size(32.dp),
            )
        },
        title = {
            Text(
                text = "Override Blocked Policy ($roleLabel)",
                style = MaterialTheme.typography.headlineMedium,
            )
        },
        text = {
            Column {
                Text(
                    text = "Overriding a BLOCK verdict requires written justification and biometric/device re-authentication. This action is permanently recorded in the hash-chained audit log.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textMuted,
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = justification,
                    onValueChange = { justification = it },
                    label = { Text("Justification (min 10 chars)") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onRequestBiometricAndOverride(justification.trim()) },
                enabled = justification.trim().length >= 10,
            ) {
                Text("Verify & Override")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
fun ReportQrLocationDialog(
    onDismiss: () -> Unit,
    onSubmitLocation: (String) -> Unit,
) {
    val colors = QRShieldColors.current
    var locationNote by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Place,
                contentDescription = null,
                tint = colors.malicious,
                modifier = Modifier.size(32.dp),
            )
        },
        title = {
            Text("Report Physical QR Location", style = MaterialTheme.typography.headlineMedium)
        },
        text = {
            Column {
                Text(
                    text = "Describe where this suspicious or tampered sticker QR was found (e.g., 'Parking meter #14, Main St'). Saved locally to the tamper-evident audit chain.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textMuted,
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = locationNote,
                    onValueChange = { locationNote = it },
                    label = { Text("Location / Poster description") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmitLocation(locationNote.trim()) },
                enabled = locationNote.trim().isNotEmpty(),
            ) {
                Text("Record Report")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
