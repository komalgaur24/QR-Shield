package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import com.example.data.DemoPayloadCase
import com.example.data.DemoPayloads
import com.example.detection.PayloadParser
import com.example.detection.QrBitmapHelper
import com.example.detection.Verdict
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.QRShieldColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TestQrLabSheet(
    onDismiss: () -> Unit,
    onSelectDemoCase: (DemoPayloadCase) -> Unit,
) {
    val colors = QRShieldColors.current
    var zoomedCase by remember { mutableStateOf<DemoPayloadCase?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.QrCode2,
                    contentDescription = null,
                    tint = colors.accentPrimary,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Defensive QR Test Lab",
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.textPrimary,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Tap any synthetic case to inspect it through QRShield's 10-family engine, or tap its QR thumbnail to enlarge and scan.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textMuted,
            )
            Spacer(modifier = Modifier.height(14.dp))

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.height(440.dp),
            ) {
                items(DemoPayloads.cases, key = { it.id }) { item ->
                    val tierColor = when (item.expectedTier) {
                        Verdict.SAFE -> colors.safe
                        Verdict.RISKY -> colors.risky
                        Verdict.HIGHLY_MALICIOUS -> colors.malicious
                    }
                    val qrBitmap by produceState<Bitmap?>(initialValue = null, item.payload) {
                        value = withContext(Dispatchers.Default) {
                            QrBitmapHelper.generateQrBitmap(item.payload, sizePx = 180)
                        }
                    }

                    Surface(
                        color = colors.surfaceElevated,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, colors.border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectDemoCase(item) },
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                color = androidx.compose.ui.graphics.Color.White,
                                shape = MaterialTheme.shapes.extraSmall,
                                modifier = Modifier
                                    .size(56.dp)
                                    .clickable { zoomedCase = item },
                            ) {
                                val bmp = qrBitmap
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "QR code preview for ${item.title}",
                                        modifier = Modifier.padding(4.dp),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = colors.textPrimary,
                                    )
                                    Surface(
                                        color = tierColor.copy(alpha = 0.15f),
                                        shape = MaterialTheme.shapes.extraSmall,
                                    ) {
                                        Text(
                                            text = item.expectedTier.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = tierColor,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = item.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textMuted,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = PayloadParser.defangText(item.payload).take(54),
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.accentPrimary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val activeZoom = zoomedCase
    if (activeZoom != null) {
        val largeQr by produceState<Bitmap?>(initialValue = null, activeZoom.payload) {
            value = withContext(Dispatchers.Default) {
                QrBitmapHelper.generateQrBitmap(activeZoom.payload, sizePx = 520)
            }
        }
        AlertDialog(
            onDismissRequest = { zoomedCase = null },
            containerColor = colors.surface,
            title = { Text(activeZoom.title, style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        color = androidx.compose.ui.graphics.Color.White,
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        val bmp = largeQr
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Scannable QR for ${activeZoom.title}",
                                modifier = Modifier
                                    .size(220.dp)
                                    .padding(12.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = PayloadParser.defangText(activeZoom.payload),
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val chosen = activeZoom
                    zoomedCase = null
                    onSelectDemoCase(chosen)
                }) {
                    Text("Analyze Now")
                }
            },
            dismissButton = {
                TextButton(onClick = { zoomedCase = null }) {
                    Text("Close")
                }
            },
        )
    }
}
