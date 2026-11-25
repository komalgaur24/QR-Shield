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
import com.example.data.PolicySimDiff
import com.example.data.local.ListEntryEntity
import com.example.data.local.UserPreferences
import com.example.detection.PayloadParser
import com.example.detection.PolicySettings
import com.example.detection.QrAuthVerifier
import com.example.detection.QrBitmapHelper
import com.example.detection.QrShieldJwkSet
import com.example.detection.ReferenceCatalog
import com.example.detection.UserRole
import com.example.ui.components.AtmosphericGridBackground
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.QRShieldColors
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Composable
fun GuardPolicyScreen(
    preferences: UserPreferences,
    listEntries: List<ListEntryEntity>,
    policySimDiffs: List<PolicySimDiff>,
    onUpdatePolicy: (PolicySettings) -> Unit,
    onSimulatePolicy: (PolicySettings) -> Unit,
    onAddListEntry: (listType: String, pattern: String, note: String) -> Unit,
    onRemoveListEntry: (ListEntryEntity) -> Unit,
    onToggleTheme: () -> Unit,
    onSetReducedMotion: (Boolean) -> Unit,
    onSetHaptics: (Boolean) -> Unit,
    onPurgeAllData: () -> Unit,
    onTestSignedPayload: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = QRShieldColors.current
    val clipboard = LocalClipboardManager.current
    val policy = preferences.policy
    var newPattern by remember { mutableStateOf("") }
    var newListType by remember { mutableStateOf("ALLOW") }
    var showSimResults by remember { mutableStateOf(false) }
    var showLiteratureDialog by remember { mutableStateOf(false) }
    var showPurgeConfirm by remember { mutableStateOf(false) }

    // N12 Issuer Signer / Tester state
    var signUrlInput by remember { mutableStateOf("https://developer.android.com/privacy-and-security") }
    var signerKid by remember { mutableStateOf("issuer-key-2026") }
    var generatedSignedUrl by remember { mutableStateOf<String?>(null) }
    var generatedJwkJson by remember { mutableStateOf<String?>(null) }
    var showSignerDialog by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        AtmosphericGridBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(
                text = "Guard & Policy Engine",
                style = MaterialTheme.typography.headlineLarge,
                color = colors.textPrimary,
            )
            Text(
                text = "RBAC / ABAC Policy-as-Code, Allow/Blocklists, N12 Issuer Console & Privacy",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textMuted,
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Role Switcher (RBAC)
            CardGroup(title = "Active Security Role (RBAC)") {
                Text(
                    text = "Users cannot override BLOCK verdicts. Analysts & Admins can justify time-limited (15m) overrides with biometric re-auth.",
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
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Policy Switches + Dry-Run Simulator
            CardGroup(title = "Policy Rules (${policy.policyVersion})") {
                PolicyToggleRow(
                    title = "Strict Mode (Block RISKY)",
                    subtitle = "Automatically escalates RISKY scans to BLOCK",
                    checked = policy.strictMode,
                    onCheckedChange = { onUpdatePolicy(policy.copy(strictMode = it)) },
                )
                PolicyToggleRow(
                    title = "Block Cleartext HTTP",
                    subtitle = "Penalize non-HTTPS destinations (T4)",
                    checked = policy.blockNonHttps,
                    onCheckedChange = { onUpdatePolicy(policy.copy(blockNonHttps = it)) },
                )
                PolicyToggleRow(
                    title = "Block URL Shorteners",
                    subtitle = "Flag bit.ly / tinyurl.com opaque redirects (L13)",
                    checked = policy.blockShorteners,
                    onCheckedChange = { onUpdatePolicy(policy.copy(blockShorteners = it)) },
                )
                PolicyToggleRow(
                    title = "Kiosk Allowlist-Only Mode",
                    subtitle = "Block every domain not explicitly allowlisted",
                    checked = policy.kioskAllowlistOnly,
                    onCheckedChange = { onUpdatePolicy(policy.copy(kioskAllowlistOnly = it)) },
                )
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
                    modifier = Modifier.fillMaxWidth(),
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

            Spacer(modifier = Modifier.height(12.dp))

            // N12 Issuer QR-Auth Signer & Verifier Console
            CardGroup(title = "N12 Issuer QR-Auth Console (Ed25519)") {
                Text(
                    text = "Generate an RFC 8032 Ed25519 keypair, sign a QR URL (#qrs=v1...), and inspect verification or tampering.",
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
                                showSignerDialog = true
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.Key, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sign QR URL")
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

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
            CardGroup(title = "Theme, Motion & Data") {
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = { showLiteratureDialog = true },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.MenuBook, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Citations [1–40]")
                    }
                    OutlinedButton(
                        onClick = { showPurgeConfirm = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.malicious),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Purge Data")
                    }
                }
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
                        text = signedUrl,
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.accentPrimary,
                        maxLines = 4,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Publish under /.well-known/qrshield-keys.json (already cached locally for test scanning):",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    TextButton(onClick = { clipboard.setText(AnnotatedString(jwkStr)) }) {
                        Text("Copy .well-known JSON")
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
