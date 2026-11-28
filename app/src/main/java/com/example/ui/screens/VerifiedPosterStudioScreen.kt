package com.example.ui.screens

import android.content.Intent
import android.provider.CalendarContract
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.UserPreferences
import com.example.detection.DomainKeySummary
import com.example.detection.PosterExportResult
import com.example.detection.PosterExporter
import com.example.detection.PosterKeyStoreManager
import com.example.detection.QrBitmapHelper
import com.example.detection.SiteVerificationOutcome
import com.example.ui.components.AtmosphericGridBackground
import com.example.ui.components.HelpChip
import com.example.ui.components.PlainHelpDialog
import com.example.ui.components.SecurityCrestEmblem
import com.example.ui.components.ShieldLatticeDivider
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.QRShieldColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VerifiedPosterStudioScreen(
    preferences: UserPreferences,
    keyManager: PosterKeyStoreManager,
    onVerifySite: suspend (domain: String) -> SiteVerificationOutcome,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onBack() }

    val colors = QRShieldColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var currentStep by remember { mutableIntStateOf(1) }
    var showHelp by remember { mutableStateOf(false) }

    var urlInput by remember { mutableStateOf("https://") }
    var posterTitle by remember { mutableStateOf("") }
    var validDays by remember { mutableLongStateOf(365L) }
    var passphrase by remember { mutableStateOf("") }
    var summaryTick by remember { mutableIntStateOf(0) }
    var verifyingSite by remember { mutableStateOf(false) }
    var verifyOutcome by remember { mutableStateOf<SiteVerificationOutcome?>(null) }
    var exportResult by remember { mutableStateOf<PosterExportResult?>(null) }
    var backupCreatedNotice by remember { mutableStateOf<String?>(null) }

    val (normalizedDomain, domainError) = remember(urlInput) {
        keyManager.normalizeDomainInput(urlInput)
    }
    val domainSummary: DomainKeySummary? = remember(normalizedDomain, summaryTick) {
        if (normalizedDomain.isNotBlank()) keyManager.getDomainSummary(normalizedDomain) else null
    }
    val publicJwkJson = remember(normalizedDomain, summaryTick) {
        if (normalizedDomain.isNotBlank()) keyManager.buildPublicJwkSetJson(normalizedDomain) else ""
    }

    Box(modifier = modifier.fillMaxSize()) {
        AtmosphericGridBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("poster_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = colors.textPrimary,
                            )
                        }
                        SecurityCrestEmblem(
                            reducedMotion = preferences.reducedMotion,
                            accent = colors.accentPrimary,
                            size = 38.dp,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.poster_title),
                                style = MaterialTheme.typography.titleLarge,
                                color = colors.textPrimary,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = stringResource(R.string.poster_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted,
                            )
                        }
                    }
                    HelpChip(onClick = { showHelp = true }, testTag = "poster_help_chip")
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 5-Step Progress Chips
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val stepLabels = listOf(
                        1 to stringResource(R.string.poster_step_1),
                        2 to stringResource(R.string.poster_step_2),
                        3 to stringResource(R.string.poster_step_3),
                        4 to stringResource(R.string.poster_step_4),
                        5 to stringResource(R.string.poster_step_5),
                    )
                    stepLabels.forEach { (stepNum, label) ->
                        FilterChip(
                            selected = currentStep == stepNum,
                            onClick = { currentStep = stepNum },
                            label = { Text(label) },
                            modifier = Modifier.testTag("poster_step_chip_$stepNum"),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                when (currentStep) {
                    1 -> {
                        StudioStepCard(title = "Step 1 · Enter your website address") {
                            OutlinedTextField(
                                value = urlInput,
                                onValueChange = {
                                    urlInput = it
                                    verifyOutcome = null
                                    exportResult = null
                                },
                                label = { Text("Destination HTTPS link for your QR") },
                                placeholder = { Text("https://canteen.college.example/menu") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("poster_url_input"),
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = posterTitle,
                                onValueChange = { posterTitle = it },
                                label = { Text("Poster title (shown on printout)") },
                                placeholder = { Text("College Canteen Menu") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("poster_title_input"),
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Poster validity:",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textMuted,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(30L to "30 days", 90L to "90 days", 365L to "1 year").forEach { (days, label) ->
                                    FilterChip(
                                        selected = validDays == days,
                                        onClick = { validDays = days },
                                        label = { Text(label) },
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            if (domainError != null && urlInput != "https://") {
                                Text(text = domainError, style = MaterialTheme.typography.bodySmall, color = colors.malicious)
                            } else if (normalizedDomain.isNotBlank()) {
                                Text(
                                    text = "Signing domain: $normalizedDomain",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.safe,
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(
                                onClick = { currentStep = 2 },
                                enabled = normalizedDomain.isNotBlank() && domainError == null,
                                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                            ) {
                                Text("Continue to Step 2 · Key Pair")
                            }
                        }
                    }

                    2 -> {
                        StudioStepCard(title = "Step 2 · Generate encrypted key & optional backup") {
                            Text(
                                text = "Your signing key is stored encrypted inside this phone's Keystore vault and never displayed on screen.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted,
                            )
                            Spacer(modifier = Modifier.height(8.dp))

                            val active = domainSummary?.activeKey
                            if (active != null) {
                                Surface(
                                    color = colors.safeContainer,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth().testTag("poster_active_key_info"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = colors.safe, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column {
                                            Text(
                                                text = "Active Key ID: ${active.kid}",
                                                fontFamily = JetBrainsMonoFontFamily,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = colors.safe,
                                                fontWeight = FontWeight.Bold,
                                            )
                                            Text(
                                                text = "Private key sealed on-device · Revoked keys: ${domainSummary?.revokedCount ?: 0}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.textMuted,
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                            }

                            Button(
                                onClick = {
                                    if (normalizedDomain.isNotBlank()) {
                                        keyManager.generateKeyForDomain(normalizedDomain, validDays)
                                        summaryTick++
                                        verifyOutcome = null
                                        exportResult = null
                                        onShowMessage("Encrypted Ed25519 key pair created for $normalizedDomain.")
                                    }
                                },
                                enabled = normalizedDomain.isNotBlank(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("poster_generate_key_btn"),
                            ) {
                                Icon(Icons.Rounded.Key, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (active == null) "Generate Key Pair" else "Generate New Active Key")
                            }

                            if (active != null) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = {
                                            keyManager.rotateKeyForDomain(normalizedDomain, validDays)
                                            summaryTick++
                                            verifyOutcome = null
                                            exportResult = null
                                            onShowMessage("Key rotated; previous key marked revoked. Update your site file.")
                                        },
                                        modifier = Modifier.weight(1f).testTag("poster_rotate_key_btn"),
                                    ) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Rotate Key")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            keyManager.revokeActiveKey(normalizedDomain)
                                            summaryTick++
                                            verifyOutcome = null
                                            exportResult = null
                                            onShowMessage("Key revoked. Upload updated JSON to withdraw trust.")
                                        },
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.malicious),
                                        modifier = Modifier.weight(1f).testTag("poster_revoke_key_btn"),
                                    ) {
                                        Icon(Icons.Rounded.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Revoke Key")
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "Optional encrypted backup (AES-256-GCM + passphrase, min 8 chars):",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textPrimary,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                OutlinedTextField(
                                    value = passphrase,
                                    onValueChange = { passphrase = it },
                                    label = { Text("Backup passphrase") },
                                    visualTransformation = PasswordVisualTransformation(),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("poster_passphrase_input"),
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                OutlinedButton(
                                    onClick = {
                                        val encryptedBackup = keyManager.exportPassphraseBackup(normalizedDomain, passphrase)
                                        clipboard.setText(AnnotatedString(encryptedBackup))
                                        backupCreatedNotice = "Encrypted backup created & copied safely (never plaintext)."
                                        onShowMessage("Passphrase-protected backup copied.")
                                    },
                                    enabled = passphrase.length >= 8,
                                    modifier = Modifier.fillMaxWidth().testTag("poster_backup_btn"),
                                ) {
                                    Text("Create Passphrase-Protected Backup")
                                }
                                backupCreatedNotice?.let { msg ->
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(text = msg, style = MaterialTheme.typography.labelSmall, color = colors.safe)
                                }

                                Spacer(modifier = Modifier.height(10.dp))
                                Button(
                                    onClick = { currentStep = 3 },
                                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                                ) {
                                    Text("Continue to Step 3 · Public Key File")
                                }
                            }
                        }
                    }

                    3 -> {
                        StudioStepCard(title = "Step 3 · Host /.well-known/qrshield-keys.json") {
                            Text(
                                text = "Upload this public key file to https://$normalizedDomain/.well-known/qrshield-keys.json (works on GitHub Pages, Cloudflare Pages, Netlify, or any HTTPS server). Contains ONLY your public key.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Surface(
                                color = colors.surfaceElevated,
                                shape = MaterialTheme.shapes.small,
                                border = BorderStroke(1.dp, colors.border),
                                modifier = Modifier.fillMaxWidth().testTag("poster_public_jwk_box"),
                            ) {
                                Text(
                                    text = if (domainSummary?.activeKey == null && (domainSummary?.revokedCount ?: 0) == 0) {
                                        "Generate a key pair in Step 2 first."
                                    } else {
                                        publicJwkJson
                                    },
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textPrimary,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(publicJwkJson))
                                        onShowMessage("Copied /.well-known/qrshield-keys.json content.")
                                    },
                                    enabled = publicJwkJson.isNotBlank(),
                                    modifier = Modifier.weight(1f).testTag("poster_copy_jwk_btn"),
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Copy Key File")
                                }
                                Button(
                                    onClick = { currentStep = 4 },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Next: Test Site")
                                }
                            }
                        }
                    }

                    4 -> {
                        StudioStepCard(title = "Step 4 · Confirm your site is live") {
                            Text(
                                text = "QRShield signs addresses ONLY after confirming https://$normalizedDomain/.well-known/qrshield-keys.json holds your active public key.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(
                                onClick = {
                                    if (!verifyingSite && normalizedDomain.isNotBlank()) {
                                        verifyingSite = true
                                        scope.launch {
                                            val outcome = withContext(Dispatchers.IO) { onVerifySite(normalizedDomain) }
                                            verifyingSite = false
                                            verifyOutcome = outcome
                                            summaryTick++
                                        }
                                    }
                                },
                                enabled = !verifyingSite && domainSummary?.activeKey != null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("poster_test_site_btn"),
                            ) {
                                if (verifyingSite) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = colors.background,
                                    )
                                } else {
                                    Icon(Icons.Rounded.Public, contentDescription = null)
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Test my site")
                            }

                            val outcome = verifyOutcome
                            if (outcome != null) {
                                Spacer(modifier = Modifier.height(10.dp))
                                val okColor = if (outcome.verified) colors.safe else colors.malicious
                                Surface(
                                    color = if (outcome.verified) colors.safeContainer else colors.maliciousContainer,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth().testTag("poster_verify_status"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = if (outcome.verified) Icons.Rounded.CheckCircle else Icons.Rounded.Block,
                                            contentDescription = null,
                                            tint = okColor,
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(text = outcome.message, style = MaterialTheme.typography.bodySmall, color = okColor)
                                    }
                                }
                                if (outcome.verified) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Button(
                                        onClick = { currentStep = 5 },
                                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                                    ) {
                                        Text("Continue to Step 5 · Create Poster")
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        val isVerified = domainSummary?.isSiteVerifiedForActiveKey == true
                        StudioStepCard(title = "Step 5 · Create printable Verified Poster") {
                            if (!isVerified) {
                                Surface(
                                    color = colors.riskyContainer,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth().testTag("poster_unverified_warning"),
                                ) {
                                    Text(
                                        text = stringResource(R.string.poster_site_unverified),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.risky,
                                        modifier = Modifier.padding(10.dp),
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedButton(
                                    onClick = { currentStep = 4 },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Go to Step 4 · Test my site")
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))
                            val tagline = stringResource(R.string.poster_tagline)
                            Button(
                                onClick = {
                                    runCatching {
                                        val signed = keyManager.signUrlForVerifiedDomain(urlInput)
                                        PosterExporter.exportPosterBundle(
                                            context = context,
                                            signed = signed,
                                            posterTitle = posterTitle.ifBlank { signed.domain },
                                            tagline = tagline,
                                        )
                                    }.onSuccess { res ->
                                        exportResult = res
                                        onShowMessage("Verified poster ready (A4 PDF, PNG & SVG).")
                                    }.onFailure { err ->
                                        onShowMessage(err.message ?: "Could not create poster.")
                                    }
                                },
                                enabled = isVerified,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("poster_create_btn"),
                            ) {
                                Icon(Icons.Rounded.QrCode2, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Create Verified Poster")
                            }

                            val exported = exportResult
                            if (exported != null) {
                                val qrPreview = remember(exported.signed.signedUrl) {
                                    QrBitmapHelper.generateQrBitmap(exported.signed.signedUrl, 380)
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                                Surface(
                                    color = Color.White,
                                    shape = MaterialTheme.shapes.medium,
                                    border = BorderStroke(2.dp, colors.safe),
                                    modifier = Modifier.fillMaxWidth().testTag("poster_preview_card"),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Text(
                                            text = exported.posterTitle,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = Color(0xFF0B1424),
                                            fontWeight = FontWeight.Bold,
                                        )
                                        if (qrPreview != null) {
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Image(
                                                bitmap = qrPreview.asImageBitmap(),
                                                contentDescription = "Signed poster QR code",
                                                modifier = Modifier.size(164.dp),
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = stringResource(R.string.poster_tagline),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = Color(0xFF0B1424),
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "Domain: ${exported.signed.domain} · Key: ${exported.signed.kid} · Exp: ${exported.signed.expiryIso}",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFF415064),
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            val share = Intent(Intent.ACTION_SEND).apply {
                                                type = "application/pdf"
                                                putExtra(Intent.EXTRA_STREAM, exported.pdfUri)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(Intent.createChooser(share, "Share A4 PDF Poster"))
                                        },
                                        modifier = Modifier.weight(1f).testTag("poster_share_pdf_btn"),
                                    ) {
                                        Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("PDF")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val share = Intent(Intent.ACTION_SEND).apply {
                                                type = "image/png"
                                                putExtra(Intent.EXTRA_STREAM, exported.pngUri)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(Intent.createChooser(share, "Share PNG Poster"))
                                        },
                                        modifier = Modifier.weight(1f).testTag("poster_share_png_btn"),
                                    ) {
                                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("PNG")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val share = Intent(Intent.ACTION_SEND).apply {
                                                type = "image/svg+xml"
                                                putExtra(Intent.EXTRA_STREAM, exported.svgUri)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(Intent.createChooser(share, "Share SVG Poster"))
                                        },
                                        modifier = Modifier.weight(1f).testTag("poster_share_svg_btn"),
                                    ) {
                                        Text("SVG")
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedButton(
                                    onClick = {
                                        val activeExpSec = domainSummary?.activeKey?.notAfter
                                            ?: ((System.currentTimeMillis() / 1000L) + 365L * 86400L)
                                        val remindAtMs = ((activeExpSec - 7L * 86400L) * 1000L)
                                            .coerceAtLeast(System.currentTimeMillis() + 86_400_000L)
                                        val calIntent = Intent(Intent.ACTION_INSERT).apply {
                                            data = CalendarContract.Events.CONTENT_URI
                                            putExtra(
                                                CalendarContract.Events.TITLE,
                                                "Rotate QRShield Poster Key (${exported.signed.domain})",
                                            )
                                            putExtra(
                                                CalendarContract.Events.DESCRIPTION,
                                                "Key ${exported.signed.kid} expires on ${exported.signed.expiryIso}. Open QRShield Verified Poster Studio to rotate before expiry.",
                                            )
                                            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, remindAtMs)
                                            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, remindAtMs + 1_800_000L)
                                        }
                                        runCatching { context.startActivity(calIntent) }.onFailure {
                                            onShowMessage(context.getString(R.string.poster_no_calendar))
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("poster_expiry_reminder_btn"),
                                ) {
                                    Text(stringResource(R.string.poster_expiry_reminder))
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = colors.surfaceElevated,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier.fillMaxWidth().testTag("poster_disclaimer_banner"),
                ) {
                    Text(
                        text = stringResource(R.string.poster_honest_disclaimer),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                        modifier = Modifier.padding(10.dp),
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                ShieldLatticeDivider(accent = colors.accentPrimary)
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    if (showHelp) {
        PlainHelpDialog(
            title = stringResource(R.string.poster_help_title),
            body = stringResource(R.string.poster_help_body),
            onDismiss = { showHelp = false },
        )
    }
}

@Composable
private fun StudioStepCard(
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
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(8.dp))
            content()
        }
    }
}
