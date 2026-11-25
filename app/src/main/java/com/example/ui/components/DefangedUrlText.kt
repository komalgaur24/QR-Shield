package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.detection.ConfusableSpan
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.QRShieldColors

/**
 * Displays any scanned payload in defanged, non-clickable JetBrains Mono,
 * highlighting the registrable domain and underlining UTS #39 confusable characters.
 */
@Composable
fun DefangedUrlCard(
    defangedDisplay: String,
    registrableDomain: String,
    payloadTypeLabel: String,
    confusables: List<ConfusableSpan>,
    onCopyDefanged: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = QRShieldColors.current
    val defangedDomain = registrableDomain.replace(".", "[.]")

    val annotated = buildAnnotatedString {
        val idx = if (defangedDomain.isNotEmpty()) defangedDisplay.indexOf(defangedDomain, ignoreCase = true) else -1
        if (idx >= 0) {
            withStyle(SpanStyle(color = colors.textMuted)) {
                append(defangedDisplay.substring(0, idx))
            }
            val domainPart = defangedDisplay.substring(idx, idx + defangedDomain.length)
            domainPart.forEach { ch ->
                val isConfusable = confusables.any { it.char == ch.toString() }
                if (isConfusable) {
                    withStyle(
                        SpanStyle(
                            color = colors.malicious,
                            fontWeight = FontWeight.Bold,
                            textDecoration = TextDecoration.Underline,
                        )
                    ) {
                        append(ch)
                    }
                } else {
                    withStyle(
                        SpanStyle(
                            color = colors.accentPrimary,
                            fontWeight = FontWeight.Bold,
                        )
                    ) {
                        append(ch)
                    }
                }
            }
            withStyle(SpanStyle(color = colors.textMuted)) {
                append(defangedDisplay.substring(idx + defangedDomain.length))
            }
        } else {
            withStyle(SpanStyle(color = colors.textPrimary)) {
                append(defangedDisplay)
            }
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = colors.surfaceElevated,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, colors.border),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.LinkOff,
                        contentDescription = null,
                        tint = colors.accentPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "$payloadTypeLabel · DEFANGED (NON-CLICKABLE)",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted,
                    )
                }
                IconButton(
                    onClick = onCopyDefanged,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Copy defanged payload",
                        tint = colors.accentPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = annotated,
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.bodyMedium,
            )

            if (confusables.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = colors.maliciousContainer,
                    shape = MaterialTheme.shapes.extraSmall,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = colors.malicious,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Homograph alert: " + confusables.joinToString(", ") {
                                "'${it.char}' is ${it.scriptName} ${it.codePointHex} (mimics '${it.lookalikeAscii}')"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.malicious,
                        )
                    }
                }
            }
        }
    }
}
