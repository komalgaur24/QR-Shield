package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.PolicySimDiff
import com.example.data.local.ListEntryEntity
import com.example.data.local.UserPreferences
import com.example.detection.LiveXRayTelemetry
import com.example.detection.PayloadParser
import com.example.detection.PolicySettings
import com.example.detection.QrAuthVerifier
import com.example.detection.QrBitmapHelper
import com.example.detection.QrShieldJwkSet
import com.example.detection.ReferenceCatalog
import com.example.detection.UserRole
import com.example.ui.components.AtmosphericGridBackground
import com.example.ui.components.HelpChip
import com.example.ui.components.PlainHelpDialog
import com.example.ui.components.QRShieldHeroRibbon
import com.example.ui.components.ShieldLatticeDivider
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.QRShieldColors
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale

@Composable
fun GuardPolicyScreen(
    preferences: UserPreferences,
    listEntries: List<ListEntryEntity>,
    policySimDiffs: List<PolicySimDiff>,
    xRayTelemetry: LiveXRayTelemetry = LiveXRayTelemetry(),
    scanCount: Int = 0,
    spotCount: Int = 0,
    onUpdatePolicy: (PolicySettings) -> Unit,
    onSimulatePolicy: (PolicySettings) -> Unit,
    onAddListEntry: (listType: String, pattern: String, note: String) -> Unit,
    onRemoveListEntry: (ListEntryEntity) -> Unit,
    onToggleTheme: () -> Unit,
    onSetReducedMotion: (Boolean) -> Unit,
    onSetHaptics: (Boolean) -> Unit,
    onPurgeAllData: () -> Unit,
    onExportAllData: (() -> Unit)? = null,
    onTestSignedPayload: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = QRShieldColors.current
    val clipboard = LocalClipboardManager.current
    val policy = preferences.policy
    val isAdmin = policy.role == UserRole.ADMIN.name
    var newPattern by remember { mutableStateOf("") }
    var newListType by remember { mutableStateOf("ALLOW") }
    var showSimResults by remember { mutableStateOf(false) }
    var showLiteratureDialog by remember { mutableStateOf(false) }
    var showPurgeConfirm by remember { mutableStateOf(false) }
    var showXRayHelpDialog by remember { mutableStateOf(false) }

    // N12 Issuer Signer / Tester state (Admin only — public key verification only, never exposes private key)
    var signUrlInput by remember { mutableStateOf("https://developer.android.com/privacy-and-security") }
    var signerKid by remember { mutableStateOf("issuer-key-2026") }
    var generatedSignedUrl by remember { mutableStateOf<String?>(null) }
    var generatedJwkJson by remember { mutableStateOf<String?>(null) }
    var verifySummary by remember { mutableStateOf<String?>(null) }
    var verifyIsGood by remember { mutableStateOf(true) }
    var showSignerDialog by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        AtmosphericGridBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            QRShieldHeroRibbon(
                title = if (isAdmin) "Guard & Backend Console" else "Guard & Safety Rules",
                subtitle = if (isAdmin) {
                    "Admin Mode: policy simulation, N12 Ed25519 keys & X-Ray telemetry active"
                } else {
                    "Customize protection rules, trusted sites, and appearance"
                },
                reducedMotion = preferences.reducedMotion,
                badgeLabel = policy.role,
                accent = if (isAdmin) colors.risky else colors.accentPrimary,
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Role Switcher (RBAC)
            CardGroup(title = "Active Security Role") {
                Text(
                    text = if (isAdmin) {
                        "Admin unlocks backend diagnostics, N12 issuer tools, policy dry-run, and X-Ray frame timing."
                    } else {
                        "User & Analyst views stay clean and focused. Switch to Admin for backend diagnostics."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    UserRole.entries.forEach { role ->
                        FilterChip(
                            selected = policy.role == role.name,
                            onClick = { onUpdatePolicy(policy.copy(role = role.name)) },
                            label = { Text(role.label) },
                            modifier = Modifier.testTag("guard_role_chip_${role.name}"),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Clean Protection Switches (Dry-Run & Local-Only N12 rule hidden for Admin)
            CardGroup(title = "Protection Rules") {
                PolicyToggleRow(
                    title = "Strict Mode (Block Risky)",
                    subtitle = "Automatically block medium-risk QR links",
                    checked = policy.strictMode,
                    onCheckedChange = { onUpdatePolicy(policy.copy(strictMode = it)) },
                )
                PolicyToggleRow(
                    title = "Block Unencrypted HTTP",
                    subtitle = "Flag websites without a secure HTTPS lock",
                    checked = policy.blockNonHttps,
                    onCheckedChange = { onUpdatePolicy(policy.copy(blockNonHttps = it)) },
                )
                PolicyToggleRow(
                    title = "Block URL Shorteners",
                    subtitle = "Flag hidden short links such as bit.ly or tinyurl.com",
                    checked = policy.blockShorteners,
                    onCheckedChange = { onUpdatePolicy(policy.copy(blockShorteners = it)) },
                )
                PolicyToggleRow(
                    title = "Kiosk Allowlist-Only Mode",
                    subtitle = "Block every website not on your trusted allowlist",
                    checked = policy.kioskAllowlistOnly,
                    onCheckedChange = { onUpdatePolicy(policy.copy(kioskAllowlistOnly = it)) },
                )
                if (isAdmin) {
                    PolicyToggleRow(
                        title = "Local-Only Offline Mode",
                        subtitle = "Skip /.well-known N12 issuer key fetches & background scan snapshots",
                        checked = policy.privacyLocalOnly,
                        onCheckedChange = { onUpdatePolicy(policy.copy(privacyLocalOnly = it)) },
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            onSimulatePolicy(policy)
                            showSimResults = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("guard_dry_run_button"),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Dry-Run Simulate Policy Across History")
                    }

                    if (showSimResults) {
                        Spacer(modifier = Modifier.height(8.dp))
                        if (policySimDiffs.isEmpty()) {
                            Text(
                                text = "Simulation complete: 0 verdict changes across saved scans.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.safe,
                            )
                        } else {
                            Text(
                                text = "${policySimDiffs.size} scan(s) would change under current policy:",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.risky,
                            )
                            policySimDiffs.take(5).forEach { diff ->
                                Text(
                                    text = "• ${diff.defangedDisplay.take(36)}: ${diff.oldAction} -> ${diff.newAction}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textMuted,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (isAdmin) {
                // Admin-Only: N12 Issuer QR-Auth Signer & Verifier Console
                CardGroup(title = "Admin · N12 Issuer QR-Auth Console (Ed25519)") {
                    Text(
                        text = "Sign or verify URLs with ephemeral Ed25519 keys. Only public verification JWKs are shown; private signing keys never appear on screen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = signUrlInput,
                        onValueChange = { signUrlInput = it },
                        label = { Text("Destination HTTPS URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                val parsed = PayloadParser.parse(signUrlInput.trim())
                                val host = parsed.punycodeHost.ifEmpty { parsed.host }
                                if (host.isNotEmpty()) {
                                    val (priv, jwk) = QrAuthVerifier.generateIssuerKeyPair(signerKid)
                                    val signed = QrAuthVerifier.signUrl(signUrlInput.trim(), signerKid, priv)
                                    val keySet = QrShieldJwkSet(issuer = host, keys = listOf(jwk))
                                    QrAuthVerifier.cacheIssuerKeys(host, keySet)
                                    generatedSignedUrl = signed
                                    generatedJwkJson = Json { prettyPrint = true }.encodeToString(keySet)
                                    signUrlInput = signed
                                    verifySummary = null
                                    showSignerDialog = true
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("guard_sign_qr_button"),
                        ) {
                            Icon(Icons.Rounded.Key, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sign QR URL")
                        }

                        OutlinedButton(
                            onClick = {
                                val target = signUrlInput.trim()
                                val parsed = PayloadParser.parse(target)
                                val auth = QrAuthVerifier.verify(
                                    parsed = parsed,
                                    offlineOnly = policy.privacyLocalOnly,
                                )
                                verifyIsGood = auth.status == com.example.detection.AuthenticityStatus.A1_VERIFIED.name ||
                                    auth.status == com.example.detection.AuthenticityStatus.A2_VERIFIED_TRUSTED.name
                                verifySummary = "${auth.status}: ${auth.reason}"
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("guard_verify_qr_button"),
                        ) {
                            Text(stringResource(R.string.guard_verify_qr))
                        }
                    }
                    val vSummary = verifySummary
                    if (vSummary != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            color = if (verifyIsGood) colors.safeContainer else colors.maliciousContainer,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("guard_verify_result"),
                        ) {
                            Text(
                                text = vSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (verifyIsGood) colors.safe else colors.malicious,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
            }

            // Allowlist & Blocklist Wildcard Manager
            CardGroup(title = "Allowlist & Blocklist (Wildcards Supported)") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = newListType == "ALLOW",
                        onClick = { newListType = "ALLOW" },
                        label = { Text("Allowlist") },
                    )
                    FilterChip(
                        selected = newListType == "BLOCK",
                        onClick = { newListType = "BLOCK" },
                        label = { Text("Blocklist") },
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = newPattern,
                        onValueChange = { newPattern = it },
                        placeholder = { Text("*.trusted-domain.com") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (newPattern.isNotBlank()) {
                                onAddListEntry(newListType, newPattern.trim(), "User rule")
                                newPattern = ""
                            }
                        },
                        enabled = newPattern.isNotBlank(),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Add rule")
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                if (listEntries.isEmpty()) {
                    Text(
                        text = "No custom allow/block rules configured yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                    )
                } else {
                    listEntries.forEach { entry ->
                        val isAllow = entry.listType == "ALLOW"
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                color = if (isAllow) colors.safeContainer else colors.maliciousContainer,
                                shape = MaterialTheme.shapes.extraSmall,
                            ) {
                                Text(
                                    text = entry.listType,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isAllow) colors.safe else colors.malicious,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = entry.pattern,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { onRemoveListEntry(entry) },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = "Delete ${entry.pattern}",
                                    tint = colors.textMuted,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Appearance, Accessibility & Research
            CardGroup(title = "Theme, Motion & Privacy") {
                PolicyToggleRow(
                    title = "Obsidian Dark Theme",
                    subtitle = if (preferences.isObsidianDark) "Obsidian Security-Ops Active" else "Daylight Clinical-Lab Active",
                    checked = preferences.isObsidianDark,
                    onCheckedChange = { onToggleTheme() },
                )
                PolicyToggleRow(
                    title = "Reduced Motion / Lite Mode",
                    subtitle = "Disables continuous 3D orbit & laser beam animations",
                    checked = preferences.reducedMotion,
                    onCheckedChange = onSetReducedMotion,
                )
                PolicyToggleRow(
                    title = "Verdict Haptic Feedback",
                    subtitle = "Distinct tactile patterns for Safe, Risky & Blocked",
                    checked = preferences.hapticsEnabled,
                    onCheckedChange = onSetHaptics,
                )

                Spacer(modifier = Modifier.height(10.dp))
                if (isAdmin) {
                    OutlinedButton(
                        onClick = { showLiteratureDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("guard_citations_button"),
                    ) {
                        Icon(Icons.Rounded.MenuBook, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Citations [1–40]")
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Unifying Privacy Center (Stage 8)
            Surface(
                color = colors.surface,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, colors.border),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("privacy_center_card"),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = stringResource(R.string.privacy_center_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.privacy_center_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.safe,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(
                            R.string.privacy_breakdown,
                            scanCount,
                            spotCount,
                            listEntries.size,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (onExportAllData != null) {
                            OutlinedButton(
                                onClick = onExportAllData,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("privacy_export_btn"),
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.privacy_export_btn))
                            }
                        }
                        OutlinedButton(
                            onClick = { showPurgeConfirm = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.malicious),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("privacy_delete_btn"),
                        ) {
                            Icon(Icons.Rounded.DeleteForever, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.privacy_delete_btn))
                        }
                    }
                }
            }

            if (isAdmin) {
                Spacer(modifier = Modifier.height(12.dp))
                ShieldLatticeDivider(accent = colors.risky)
                Spacer(modifier = Modifier.height(8.dp))
                // Admin-Only: Live X-Ray Frame Timing Telemetry (R4: Measured on this phone only)
                LiveXRayTelemetryCard(
                    telemetry = xRayTelemetry,
                    onHelpClick = { showXRayHelpDialog = true },
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    val signedUrl = generatedSignedUrl
    val jwkStr = generatedJwkJson
    if (showSignerDialog && signedUrl != null && jwkStr != null) {
        val qrBmp = remember(signedUrl) { QrBitmapHelper.generateQrBitmap(signedUrl, 400) }
        AlertDialog(
            onDismissRequest = { showSignerDialog = false },
            containerColor = colors.surface,
            icon = { Icon(Icons.Rounded.QrCode2, contentDescription = null, tint = colors.safe) },
            title = { Text("Signed QR-Auth Payload Ready", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (qrBmp != null) {
                        Surface(color = androidx.compose.ui.graphics.Color.White, shape = MaterialTheme.shapes.small) {
                            Image(
                                bitmap = qrBmp.asImageBitmap(),
                                contentDescription = "Signed QR code",
                                modifier = Modifier.size(160.dp).padding(8.dp),
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    Text(
                        text = "Public verification key only — private key stays sealed in memory. Signed payload verified for ${signUrlInput.substringBefore("#").take(42)}…",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.accentPrimary,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Publish public JWK under /.well-known/qrshield-keys.json:",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    TextButton(onClick = { clipboard.setText(AnnotatedString(jwkStr)) }) {
                        Text("Copy .well-known Public JWK")
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    showSignerDialog = false
                    onTestSignedPayload(signedUrl)
                }) {
                    Text("Scan Signed URL")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignerDialog = false }) { Text("Close") }
            },
        )
    }

    if (showLiteratureDialog) {
        val refs = ReferenceCatalog.references.values.toList()
        AlertDialog(
            onDismissRequest = { showLiteratureDialog = false },
            containerColor = colors.surface,
            title = { Text("Research Foundation", style = MaterialTheme.typography.headlineMedium) },
            text = {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.height(360.dp),
                ) {
                    items(refs.size) { idx ->
                        val ref = refs[idx]
                        Column {
                            Text(
                                text = "[${ref.id}] ${ref.focus}",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.accentPrimary,
                            )
                            Text(
                                text = ref.citation,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLiteratureDialog = false }) { Text("Close") }
            },
        )
    }

    if (showPurgeConfirm) {
        AlertDialog(
            onDismissRequest = { showPurgeConfirm = false },
            containerColor = colors.surface,
            title = { Text("Purge All Local Scan Data?") },
            text = {
                Text("This permanently clears local scan history, checkpoints, and resets the audit log genesis chain.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPurgeConfirm = false
                        onPurgeAllData()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.malicious),
                ) {
                    Text("Purge Now")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPurgeConfirm = false }) { Text("Cancel") }
            },
        )
    }

    if (showXRayHelpDialog) {
        PlainHelpDialog(
            title = stringResource(R.string.xray_help_title),
            body = stringResource(R.string.xray_help_body),
            onDismiss = { showXRayHelpDialog = false },
        )
    }
}

@Composable
private fun LiveXRayTelemetryCard(
    telemetry: LiveXRayTelemetry,
    onHelpClick: () -> Unit,
) {
    val colors = QRShieldColors.current
    Surface(
        color = colors.surface,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, colors.border),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("xray_telemetry_card"),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = stringResource(R.string.xray_telemetry_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = stringResource(R.string.xray_telemetry_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                    )
                }
                HelpChip(
                    onClick = onHelpClick,
                    testTag = "xray_telemetry_help_chip",
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            if (telemetry.sampleCount <= 0) {
                Text(
                    text = stringResource(R.string.xray_telemetry_unmeasured),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                    modifier = Modifier.testTag("xray_telemetry_unmeasured"),
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TelemetryMetricTile(
                        label = stringResource(R.string.xray_telemetry_median),
                        value = "${telemetry.medianFrameMs} ms",
                        accent = colors.accentPrimary,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("xray_metric_median"),
                    )
                    TelemetryMetricTile(
                        label = stringResource(R.string.xray_telemetry_p95),
                        value = "${telemetry.p95FrameMs} ms",
                        accent = colors.accentSecondary,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("xray_metric_p95"),
                    )
                    TelemetryMetricTile(
                        label = stringResource(R.string.xray_telemetry_fps),
                        value = String.format(Locale.US, "%.1f", telemetry.liveFps),
                        accent = colors.safe,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("xray_metric_fps"),
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(
                        R.string.xray_telemetry_samples,
                        telemetry.sampleCount,
                        telemetry.lastPassSummary,
                    ),
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                    modifier = Modifier.testTag("xray_telemetry_samples"),
                )
            }
        }
    }
}

@Composable
private fun TelemetryMetricTile(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    val colors = QRShieldColors.current
    Surface(
        color = colors.surfaceElevated,
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted,
                maxLines = 1,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.titleMedium,
                color = accent,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun CardGroup(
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
            Spacer(modifier = Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun PolicyToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = QRShieldColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
