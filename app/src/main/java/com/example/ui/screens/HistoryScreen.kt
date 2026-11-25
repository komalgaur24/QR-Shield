package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.ScanEntity
import com.example.detection.Verdict
import com.example.ui.components.AtmosphericGridBackground
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.QRShieldColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class HistoryFilter(val label: String) {
    ALL("All"),
    BLOCKED("Blocked"),
    RISKY("Risky"),
    SAFE("Safe"),
    STICKER("Stickers"),
    DEMO("Demo"),
}

@Composable
fun HistoryScreen(
    scans: List<ScanEntity>,
    onOpenScan: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = QRShieldColors.current
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(HistoryFilter.ALL) }
    val timeFmt = remember { SimpleDateFormat("MMM d · HH:mm", Locale.getDefault()) }

    val filtered = remember(scans, query, filter) {
        scans.filter { scan ->
            val matchesFilter = when (filter) {
                HistoryFilter.ALL -> true
                HistoryFilter.BLOCKED -> scan.verdict == Verdict.HIGHLY_MALICIOUS.name
                HistoryFilter.RISKY -> scan.verdict == Verdict.RISKY.name
                HistoryFilter.SAFE -> scan.verdict == Verdict.SAFE.name
                HistoryFilter.STICKER -> scan.userReportedSticker
                HistoryFilter.DEMO -> scan.isDemo
            }
            val q = query.trim().lowercase(Locale.ROOT)
            val matchesQuery = q.isEmpty() ||
                scan.defangedDisplay.lowercase(Locale.ROOT).contains(q) ||
                scan.registrableDomain.lowercase(Locale.ROOT).contains(q) ||
                scan.payloadType.lowercase(Locale.ROOT).contains(q)
            matchesFilter && matchesQuery
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AtmosphericGridBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(
                text = "Scan History",
                style = MaterialTheme.typography.headlineLarge,
                color = colors.textPrimary,
            )
            Text(
                text = "All scanned QR codes are stored defanged on-device (live & demo separated)",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textMuted,
            )

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                placeholder = { Text("Search domain, URL, or payload type...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HistoryFilter.entries.forEach { item ->
                    FilterChip(
                        selected = filter == item,
                        onClick = { filter = item },
                        label = { Text(item.label) },
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = colors.accentPrimary,
                            modifier = Modifier.size(48.dp),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (scans.isEmpty()) "No QR Scans Yet" else "No Matching Scans",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Use the Scan tab or Demo Lab to inspect a QR code safely.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textMuted,
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    items(filtered, key = { it.scanId }) { scan ->
                        val verdict = runCatching { Verdict.valueOf(scan.verdict) }.getOrDefault(Verdict.RISKY)
                        val vColor = when (verdict) {
                            Verdict.SAFE -> colors.safe
                            Verdict.RISKY -> colors.risky
                            Verdict.HIGHLY_MALICIOUS -> colors.malicious
                        }
                        val vIcon = when (verdict) {
                            Verdict.SAFE -> Icons.Rounded.CheckCircle
                            Verdict.RISKY -> Icons.Rounded.WarningAmber
                            Verdict.HIGHLY_MALICIOUS -> Icons.Rounded.Block
                        }

                        Surface(
                            color = colors.surface,
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(1.dp, colors.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenScan(scan.scanId) },
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    color = vColor.copy(alpha = 0.15f),
                                    shape = MaterialTheme.shapes.small,
                                ) {
                                    Icon(
                                        imageVector = vIcon,
                                        contentDescription = verdict.label,
                                        tint = vColor,
                                        modifier = Modifier
                                            .padding(10.dp)
                                            .size(22.dp),
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = "${verdict.label} · ${scan.riskScore}/100",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = vColor,
                                                fontWeight = FontWeight.Bold,
                                            )
                                            if (scan.isDemo) {
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Surface(
                                                    color = colors.riskyContainer,
                                                    shape = MaterialTheme.shapes.extraSmall,
                                                ) {
                                                    Text(
                                                        text = "DEMO DATA",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = colors.risky,
                                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = timeFmt.format(Date(scan.timestampMillis)),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.textMuted,
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = scan.defangedDisplay,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textPrimary,
                                        maxLines = 2,
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "${scan.payloadType} · ${scan.source}" +
                                            (if (scan.toctouStatus != "NOT_CHECKED") " · N13:${scan.toctouStatus}" else "") +
                                            (if (scan.userReportedSticker) " · Sticker Flagged" else ""),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textMuted,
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
