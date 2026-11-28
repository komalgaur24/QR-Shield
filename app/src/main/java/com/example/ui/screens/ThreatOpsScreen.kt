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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.QRShieldRepository
import com.example.data.local.AuditEntryEntity
import com.example.data.local.AuditVerificationResult
import com.example.data.local.ScanEntity
import com.example.detection.EvidenceFamily
import com.example.detection.FamilyScore
import com.example.detection.UserRole
import com.example.detection.Verdict
import com.example.ui.components.AtmosphericGridBackground
import com.example.ui.components.FamilyRadarChart
import com.example.ui.components.ShieldLatticeCanvas
import com.example.ui.components.ShieldLatticeDivider
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.QRShieldColors

@Composable
fun ThreatOpsScreen(
    scans: List<ScanEntity>,
    auditLogs: List<AuditEntryEntity>,
    checkpointCount: Int,
    auditVerification: AuditVerificationResult?,
    repository: QRShieldRepository,
    reducedMotion: Boolean,
    role: UserRole = UserRole.USER,
    onVerifyChain: () -> Unit,
    onOpenScan: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = QRShieldColors.current
    val isAdmin = role == UserRole.ADMIN

    val total = scans.size
    val blocked = scans.count { it.verdict == Verdict.HIGHLY_MALICIOUS.name }
    val risky = scans.count { it.verdict == Verdict.RISKY.name }
    val safe = scans.count { it.verdict == Verdict.SAFE.name }

    val aggregateFamilies = remember(scans) {
        if (scans.isEmpty()) {
            EvidenceFamily.entries.map { FamilyScore(it.name, it.title, it.shortLabel, 0.0, 0) }
        } else {
            val decoded = scans.map { repository.decodeFamilyScores(it) }
            EvidenceFamily.entries.map { fam ->
                val probs = decoded.mapNotNull { list -> list.firstOrNull { it.family == fam.name }?.probability }
                val avg = if (probs.isEmpty()) 0.0 else probs.average()
                FamilyScore(fam.name, fam.title, fam.shortLabel, avg, probs.count { it >= 0.35 })
            }
        }
    }

    val topBlocked = remember(scans) {
        scans.filter { it.verdict == Verdict.HIGHLY_MALICIOUS.name }
            .sortedByDescending { it.riskScore }
            .take(4)
    }

    val postureVerdict = when {
        blocked > 0 -> Verdict.HIGHLY_MALICIOUS
        risky > 0 -> Verdict.RISKY
        scans.isNotEmpty() -> Verdict.SAFE
        else -> null
    }

    Box(modifier = modifier.fillMaxSize()) {
        AtmosphericGridBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(
                text = if (isAdmin) "Threat Ops Console" else "Protection Overview",
                style = MaterialTheme.typography.headlineLarge,
                color = colors.textPrimary,
            )
            Text(
                text = if (isAdmin) {
                    "Admin diagnostics: 10-family signal profile, signed checkpoints & audit hash-chain"
                } else {
                    "Live on-device safety posture and blocked threats"
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.textMuted,
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Hero Shield Visualization
            Surface(
                color = colors.surface,
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, colors.border),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp),
            ) {
                ShieldLatticeCanvas(
                    verdict = postureVerdict,
                    riskScore = if (scans.isEmpty()) 0 else scans.maxOf { it.riskScore },
                    familyScores = aggregateFamilies,
                    reducedMotion = reducedMotion,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Bento KPI Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                KpiCard(
                    title = "Total Scans",
                    value = "$total",
                    icon = Icons.Rounded.Shield,
                    accent = colors.accentPrimary,
                    modifier = Modifier.weight(1f),
                )
                KpiCard(
                    title = "Blocked",
                    value = "$blocked",
                    icon = Icons.Rounded.Block,
                    accent = colors.malicious,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                KpiCard(
                    title = "Warnings",
                    value = "$risky",
                    icon = Icons.Rounded.WarningAmber,
                    accent = colors.risky,
                    modifier = Modifier.weight(1f),
                )
                KpiCard(
                    title = "Safe",
                    value = "$safe",
                    icon = Icons.Rounded.CheckCircle,
                    accent = colors.safe,
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (isAdmin) {
                // Admin-Only: Aggregate 10-Family Risk Radar
                Surface(
                    color = colors.surface,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ops_admin_radar_card"),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "Admin · Aggregate 10-Family Signal Profile",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        FamilyRadarChart(
                            familyScores = aggregateFamilies,
                            accentColor = colors.accentPrimary,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
            } else {
                ShieldLatticeDivider(accent = colors.accentPrimary)
                Spacer(modifier = Modifier.height(8.dp))
            }

            // Tamper-Evident Audit Integrity Card (HMAC block chain internals visible to Admin only)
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
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Rounded.VerifiedUser,
                                contentDescription = null,
                                tint = if (auditVerification?.isValid != false) colors.safe else colors.malicious,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = if (isAdmin) {
                                        "Audit Chain & Signed Checkpoints ($checkpointCount)"
                                    } else {
                                        "Tamper-Protected History Shield"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary,
                                )
                                Text(
                                    text = if (isAdmin) {
                                        auditVerification?.message ?: "Verifying HMAC-SHA256 blocks & checkpoints..."
                                    } else if (auditVerification?.isValid != false) {
                                        "Device security history verified intact"
                                    } else {
                                        "Security history check flagged a change"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (auditVerification?.isValid != false) colors.safe else colors.malicious,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(onClick = onVerifyChain) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Verify")
                        }
                    }

                    if (isAdmin && auditLogs.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .testTag("ops_admin_audit_blocks"),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            auditLogs.take(6).forEachIndexed { idx, block ->
                                Surface(
                                    color = colors.surfaceElevated,
                                    shape = MaterialTheme.shapes.small,
                                    border = BorderStroke(1.dp, colors.border),
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(
                                            text = "BLOCK #${block.seq} · ${block.action}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.accentPrimary,
                                        )
                                        Text(
                                            text = "HMAC: ${block.entryHash.take(14)}…",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.textMuted,
                                        )
                                    }
                                }
                                if (idx < minOf(5, auditLogs.lastIndex)) {
                                    Icon(
                                        imageVector = Icons.Rounded.Link,
                                        contentDescription = null,
                                        tint = colors.accentPrimary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Top Blocked Threats
            Surface(
                color = colors.surface,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, colors.border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Recent Blocked Threats (Defanged)",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    if (topBlocked.isEmpty()) {
                        Text(
                            text = "No blocked threats recorded yet. Scan a QR code or use Demo Lab to inspect synthetic cases.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textMuted,
                        )
                    } else {
                        topBlocked.forEach { scan ->
                            Surface(
                                color = colors.maliciousContainer,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .clickable { onOpenScan(scan.scanId) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "${scan.riskScore}",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = colors.malicious,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = scan.defangedDisplay,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (scan.isDemo) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "DEMO",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.risky,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun KpiCard(
    title: String,
    value: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val colors = QRShieldColors.current
    Surface(
        color = colors.surface,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, colors.border),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                color = accent.copy(alpha = 0.14f),
                shape = MaterialTheme.shapes.small,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier
                        .padding(8.dp)
                        .size(20.dp),
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.textPrimary,
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                )
            }
        }
    }
}
