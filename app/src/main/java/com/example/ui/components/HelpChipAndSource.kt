package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.detection.ScanSource
import com.example.ui.theme.QRShieldColors

@Composable
fun HelpChip(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "help_chip",
) {
    val colors = QRShieldColors.current
    val cd = stringResource(R.string.help_chip_cd)
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = colors.surfaceElevated,
        border = BorderStroke(1.dp, colors.accentPrimary.copy(alpha = 0.55f)),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .semantics {
                role = Role.Button
                contentDescription = cd
            }
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                contentDescription = null,
                tint = colors.accentPrimary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = stringResource(R.string.help_chip_label),
                style = MaterialTheme.typography.labelLarge,
                color = colors.accentPrimary,
            )
        }
    }
}

@Composable
fun PlainHelpDialog(
    title: String,
    body: String,
    onDismiss: () -> Unit,
) {
    val colors = QRShieldColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        icon = {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                contentDescription = null,
                tint = colors.accentPrimary,
            )
        },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
            )
        },
        text = {
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textMuted,
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}

@Composable
fun localizedScanSourceLabel(sourceName: String): String {
    val source = runCatching { ScanSource.valueOf(sourceName) }.getOrNull()
    return when (source) {
        ScanSource.CAMERA -> stringResource(R.string.source_camera)
        ScanSource.GALLERY -> stringResource(R.string.source_gallery)
        ScanSource.SHARE_SHEET -> stringResource(R.string.source_shared)
        ScanSource.CLIPBOARD -> stringResource(R.string.source_clipboard)
        ScanSource.PASTE -> stringResource(R.string.source_manual)
        ScanSource.DEMO_LAB -> stringResource(R.string.source_demo)
        null -> sourceName
    }
}
