package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageAnalysis
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.CameraController.COORDINATE_SYSTEM_VIEW_REFERENCED
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ContentPasteSearch
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.DemoPayloadCase
import com.example.data.local.TrustedSpotEntity
import com.example.detection.DecodeMode
import com.example.detection.LiveXRayFrameState
import com.example.detection.LiveXRayGeometry
import com.example.detection.LiveXRayTracker
import com.example.detection.MultiPassQrDecoder
import com.example.detection.PolicySettings
import com.example.detection.ScanSource
import com.example.detection.ShareIntakeHandler
import com.example.detection.UserRole
import com.example.ui.AnalysisProgressState
import com.example.ui.components.AtmosphericGridBackground
import com.example.ui.components.LiveXRayOverlay
import com.example.ui.components.PastePayloadSheet
import com.example.ui.components.PlainHelpDialog
import com.example.ui.components.QrViewfinderOverlay
import com.example.ui.components.SecurityCrestEmblem
import com.example.ui.components.ShieldLatticeCanvas
import com.example.ui.components.TestQrLabSheet
import com.example.ui.theme.QRShieldColors
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import kotlinx.coroutines.runBlocking
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

@Composable
fun ScannerScreen(
    isObsidianDark: Boolean,
    reducedMotion: Boolean,
    chainValid: Boolean,
    analysisProgress: AnalysisProgressState,
    openPasteImmediately: Boolean,
    userRole: UserRole = UserRole.USER,
    policy: PolicySettings = PolicySettings(),
    allowlistPatterns: List<String> = emptyList(),
    blocklistPatterns: List<String> = emptyList(),
    xRayActivationTick: Int = 0,
    activeSpot: TrustedSpotEntity? = null,
    onClearActiveSpot: () -> Unit = {},
    onToggleTheme: () -> Unit,
    onPayloadDecoded: (payload: String, source: ScanSource, count: Int, sticker: Boolean) -> Unit,
    onImagePicked: (uri: android.net.Uri, sticker: Boolean) -> Unit,
    onImagesPicked: (uris: List<android.net.Uri>, sticker: Boolean) -> Unit = { uris, sticker ->
        uris.firstOrNull()?.let { onImagePicked(it, sticker) }
    },
    onCheckClipboard: () -> Unit = {},
    onDemoSelected: (DemoPayloadCase) -> Unit,
    onXRayFrameMeasured: (durationMs: Long, timestampMs: Long, decodedCount: Int, passSummary: String) -> Unit = { _, _, _, _ -> },
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = QRShieldColors.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(ShareIntakeHandler.MAX_BATCH_IMAGES)
    ) { uris ->
        if (uris.isNotEmpty()) {
            onImagesPicked(uris, false)
        }
    }

    var torchEnabled by remember { mutableStateOf(false) }
    var linearZoom by remember { mutableFloatStateOf(0f) }
    var stickerFlag by remember { mutableStateOf(false) }
    var liveXRayEnabled by remember { mutableStateOf(true) }
    var showXRayHelp by remember { mutableStateOf(false) }
    var showPasteSheet by remember { mutableStateOf(openPasteImmediately) }
    var showDemoLab by remember { mutableStateOf(false) }
    var detectedBoxes by remember { mutableStateOf<List<Rect>>(emptyList()) }
    var xRayFrameState by remember { mutableStateOf(LiveXRayFrameState()) }
    var analyzedFrameSize by remember { mutableStateOf(IntSize.Zero) }
    var tapFocusPoint by remember { mutableStateOf<Offset?>(null) }
    var lastScanTime by remember { mutableLongStateOf(0L) }
    var cameraAvailableError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(openPasteImmediately) {
        if (openPasteImmediately) showPasteSheet = true
    }

    LaunchedEffect(xRayActivationTick) {
        if (xRayActivationTick > 0) {
            liveXRayEnabled = true
        }
    }

    LaunchedEffect(liveXRayEnabled) {
        if (liveXRayEnabled) {
            detectedBoxes = emptyList()
        } else {
            xRayFrameState = LiveXRayFrameState()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AtmosphericGridBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            // Top Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SecurityCrestEmblem(
                        reducedMotion = reducedMotion,
                        accent = colors.accentPrimary,
                        size = 40.dp,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineMedium,
                            color = colors.textPrimary,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.VerifiedUser,
                                contentDescription = null,
                                tint = if (chainValid) colors.safe else colors.malicious,
                                modifier = Modifier.size(12.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = when {
                                    userRole == UserRole.ADMIN -> if (chainValid) "OFFLINE ENGINE · CHAIN VERIFIED" else "AUDIT ALERT"
                                    chainValid -> "Private On-Device Shield"
                                    else -> "Integrity Check Alert"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (chainValid) colors.safe else colors.malicious,
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onToggleTheme,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceElevated)
                        .testTag("theme_toggle_button"),
                ) {
                    Icon(
                        imageVector = if (isObsidianDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                        contentDescription = if (isObsidianDark) "Switch to Daylight theme" else "Switch to Obsidian dark theme",
                        tint = colors.accentPrimary,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (activeSpot != null) {
                Surface(
                    onClick = onClearActiveSpot,
                    color = colors.safeContainer,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, colors.safe.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .testTag("scanner_active_spot_chip"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${stringResource(R.string.spots_active_chip, activeSpot.name)} (${activeSpot.registrableDomain})",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.safe,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "✕",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.safe,
                        )
                    }
                }
            }

            // Hero Tagline + X-Ray & Sticker Context Toggles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = stringResource(R.string.tagline),
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val xrayCd = stringResource(R.string.xray_toggle_cd)
                    FilterChip(
                        selected = liveXRayEnabled,
                        onClick = { liveXRayEnabled = !liveXRayEnabled },
                        label = {
                            Text(
                                text = stringResource(R.string.xray_toggle_label),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.CenterFocusStrong,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.accentPrimary.copy(alpha = 0.18f),
                            selectedLabelColor = colors.accentPrimary,
                            selectedLeadingIconColor = colors.accentPrimary,
                        ),
                        modifier = Modifier
                            .semantics { contentDescription = xrayCd }
                            .testTag("xray_toggle_chip"),
                    )

                    FilterChip(
                        selected = stickerFlag,
                        onClick = { stickerFlag = !stickerFlag },
                        label = { Text("Sticker?", style = MaterialTheme.typography.labelSmall) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Layers,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.riskyContainer,
                            selectedLabelColor = colors.risky,
                            selectedLeadingIconColor = colors.risky,
                        ),
                        modifier = Modifier.testTag("sticker_toggle_chip"),
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Central Scanner Stage
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                shape = MaterialTheme.shapes.large,
                color = colors.surface,
                border = BorderStroke(
                    1.5.dp,
                    Brush.linearGradient(listOf(colors.accentPrimary.copy(alpha = 0.6f), colors.accentSecondary.copy(alpha = 0.5f))),
                ),
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (hasCameraPermission && cameraAvailableError == null) {
                        CameraQrPreview(
                            lifecycleOwner = lifecycleOwner,
                            torchEnabled = torchEnabled,
                            linearZoom = linearZoom,
                            liveXRayEnabled = liveXRayEnabled,
                            policy = policy,
                            allowlistPatterns = allowlistPatterns,
                            blocklistPatterns = blocklistPatterns,
                            onXRayStateUpdated = { state, frameSize ->
                                xRayFrameState = state
                                analyzedFrameSize = frameSize
                            },
                            onXRayFrameMeasured = onXRayFrameMeasured,
                            onBoxesDetected = { boxes -> detectedBoxes = boxes },
                            onQrDecoded = { payloads ->
                                val now = System.currentTimeMillis()
                                if (payloads.isNotEmpty() && !analysisProgress.active && (now - lastScanTime) > 1800L) {
                                    lastScanTime = now
                                    onPayloadDecoded(
                                        payloads.first(),
                                        ScanSource.CAMERA,
                                        payloads.size,
                                        stickerFlag,
                                    )
                                }
                            },
                            onTapFocus = { pt -> tapFocusPoint = pt },
                            onCameraError = { err -> cameraAvailableError = err },
                        )

                        if (liveXRayEnabled) {
                            LiveXRayOverlay(
                                frameState = xRayFrameState,
                                frameWidth = analyzedFrameSize.width,
                                frameHeight = analyzedFrameSize.height,
                                reducedMotion = reducedMotion,
                                tapFocusPoint = tapFocusPoint,
                                onBadgeTapped = { badge ->
                                    if (!analysisProgress.active) {
                                        onPayloadDecoded(
                                            badge.rawPayload,
                                            ScanSource.CAMERA,
                                            if (xRayFrameState.hasOverlapOrNested) {
                                                xRayFrameState.activeCodeCount.coerceAtLeast(2)
                                            } else {
                                                1
                                            },
                                            stickerFlag || xRayFrameState.hasOverlapOrNested,
                                        )
                                    }
                                },
                                onHelpClick = { showXRayHelp = true },
                            )
                        } else {
                            QrViewfinderOverlay(
                                detectedBoxes = detectedBoxes,
                                reducedMotion = reducedMotion,
                                tapFocusPoint = tapFocusPoint,
                            )
                        }

                        // Camera HUD Controls (Torch & Zoom) with 48dp accessible touch targets
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                onClick = {
                                    linearZoom = if (linearZoom < 0.25f) 0.45f else 0f
                                },
                                color = Color.Black.copy(alpha = 0.58f),
                                shape = CircleShape,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .semantics {
                                        role = Role.Button
                                        contentDescription = "Toggle zoom"
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ZoomIn,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (linearZoom > 0.2f) "2.0x" else "1.0x",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                    )
                                }
                            }

                            IconButton(
                                onClick = { torchEnabled = !torchEnabled },
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.58f)),
                            ) {
                                Icon(
                                    imageVector = if (torchEnabled) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                                    contentDescription = "Toggle flashlight",
                                    tint = if (torchEnabled) colors.risky else Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        if (!liveXRayEnabled) {
                            if (detectedBoxes.size > 1) {
                                Surface(
                                    color = colors.riskyContainer,
                                    shape = MaterialTheme.shapes.small,
                                    border = BorderStroke(1.dp, colors.risky),
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(top = 14.dp, start = 16.dp, end = 132.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.WarningAmber,
                                            contentDescription = null,
                                            tint = colors.risky,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "${detectedBoxes.size} QR codes in frame: possible inception [16]",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.risky,
                                        )
                                    }
                                }
                            }

                            Surface(
                                color = Color.Black.copy(alpha = 0.52f),
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 12.dp),
                            ) {
                                Text(
                                    text = "Point at any QR · Never auto-opens",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    } else {
                        // Permission rationale OR fallback Shield & Lattice stage with instant options
                        Box(modifier = Modifier.fillMaxSize()) {
                            ShieldLatticeCanvas(
                                verdict = null,
                                riskScore = 0,
                                familyScores = emptyList(),
                                reducedMotion = reducedMotion,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Column(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(24.dp)
                                    .clip(MaterialTheme.shapes.medium)
                                    .background(colors.surface.copy(alpha = 0.88f))
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.QrCodeScanner,
                                    contentDescription = null,
                                    tint = colors.accentPrimary,
                                    modifier = Modifier.size(36.dp),
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = if (cameraAvailableError != null) {
                                        "Camera Preview Unavailable"
                                    } else {
                                        "Camera Permission Needed for Live Scan"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = cameraAvailableError
                                        ?: "QRShield uses your camera locally to decode QR codes before any link opens. You can also scan from Photos, Paste URL, or try Demo Lab below.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textMuted,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                if (cameraAvailableError == null) {
                                    Button(
                                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                                        modifier = Modifier.testTag("enable_camera_button"),
                                    ) {
                                        Icon(Icons.Rounded.CameraAlt, contentDescription = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Enable Live Camera")
                                    }
                                } else {
                                    OutlinedButton(onClick = { showDemoLab = true }) {
                                        Icon(Icons.Rounded.Science, contentDescription = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Open Test QR Lab")
                                    }
                                }
                            }
                        }
                    }

                    // Staged Analysis Overlay
                    androidx.compose.animation.AnimatedVisibility(
                        visible = analysisProgress.active,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(colors.background.copy(alpha = 0.90f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                CircularProgressIndicator(color = colors.accentPrimary)
                                Spacer(modifier = Modifier.height(16.dp))
                                Text(
                                    text = "INSPECTING PAYLOAD SAFELY",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.accentPrimary,
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = analysisProgress.stepLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textPrimary,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                LinearProgressIndicator(
                                    progress = { (analysisProgress.stepIndex / 4f).coerceIn(0.1f, 1f) },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = colors.accentPrimary,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Easy-Access Input Action Dock: Photos / Clipboard / Paste / Demo Lab
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QuickInputTile(
                    icon = Icons.Rounded.PhotoLibrary,
                    label = "Photos",
                    accent = colors.accentPrimary,
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("gallery_scan_button"),
                )
                QuickInputTile(
                    icon = Icons.Rounded.ContentPasteSearch,
                    label = "Clipboard",
                    accent = colors.accentPrimary,
                    onClick = onCheckClipboard,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("check_clipboard_button"),
                )
                QuickInputTile(
                    icon = Icons.Rounded.ContentPaste,
                    label = "Paste",
                    accent = colors.accentSecondary,
                    onClick = { showPasteSheet = true },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("paste_url_button"),
                )
                QuickInputTile(
                    icon = Icons.Rounded.AutoAwesome,
                    label = "Demo Lab",
                    accent = colors.safe,
                    onClick = { showDemoLab = true },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("demo_lab_button"),
                )
            }
        }
    }

    if (showPasteSheet) {
        PastePayloadSheet(
            initialStickerFlag = stickerFlag,
            onDismiss = { showPasteSheet = false },
            onAnalyzePayload = { payload, sticker ->
                showPasteSheet = false
                onPayloadDecoded(payload, ScanSource.PASTE, 1, sticker)
            },
        )
    }

    if (showDemoLab) {
        TestQrLabSheet(
            onDismiss = { showDemoLab = false },
            onSelectDemoCase = { item ->
                showDemoLab = false
                onDemoSelected(item)
            },
        )
    }

    if (showXRayHelp) {
        PlainHelpDialog(
            title = stringResource(R.string.xray_help_title),
            body = stringResource(R.string.xray_help_body),
            onDismiss = { showXRayHelp = false },
        )
    }
}

@Composable
private fun QuickInputTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = QRShieldColors.current
    Surface(
        onClick = onClick,
        modifier = modifier.height(62.dp),
        shape = MaterialTheme.shapes.medium,
        color = colors.surfaceElevated,
        border = BorderStroke(1.dp, colors.border),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CameraQrPreview(
    lifecycleOwner: androidx.lifecycle.LifecycleOwner,
    torchEnabled: Boolean,
    linearZoom: Float,
    liveXRayEnabled: Boolean,
    policy: PolicySettings,
    allowlistPatterns: List<String>,
    blocklistPatterns: List<String>,
    onXRayStateUpdated: (LiveXRayFrameState, IntSize) -> Unit,
    onXRayFrameMeasured: (durationMs: Long, timestampMs: Long, decodedCount: Int, passSummary: String) -> Unit,
    onBoxesDetected: (List<Rect>) -> Unit,
    onQrDecoded: (List<String>) -> Unit,
    onTapFocus: (Offset) -> Unit,
    onCameraError: (String) -> Unit,
) {
    val context = LocalContext.current
    val cameraController = remember { LifecycleCameraController(context) }
    val xRayTracker = remember { LiveXRayTracker() }

    val latestPolicy by rememberUpdatedState(policy)
    val latestAllow by rememberUpdatedState(allowlistPatterns)
    val latestBlock by rememberUpdatedState(blocklistPatterns)
    val latestOnXRayState by rememberUpdatedState(onXRayStateUpdated)
    val latestOnFrameMeasured by rememberUpdatedState(onXRayFrameMeasured)

    LaunchedEffect(torchEnabled) {
        runCatching { cameraController.enableTorch(torchEnabled) }
    }

    LaunchedEffect(linearZoom) {
        runCatching { cameraController.setLinearZoom(linearZoom) }
    }

    DisposableEffect(lifecycleOwner, liveXRayEnabled) {
        val mainExecutor = ContextCompat.getMainExecutor(context)
        val disposed = AtomicBoolean(false)
        val isDecoding = AtomicBoolean(false)
        val lastAttemptMs = AtomicLong(0L)
        val analyzerExecutor = if (liveXRayEnabled) Executors.newSingleThreadExecutor() else null
        val classicBarcodeScanner = if (!liveXRayEnabled) {
            BarcodeScanning.getClient(
                BarcodeScannerOptions.Builder()
                    .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                    .build()
            )
        } else {
            null
        }

        runCatching {
            cameraController.setImageAnalysisBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            if (liveXRayEnabled && analyzerExecutor != null) {
                cameraController.setImageAnalysisAnalyzer(
                    analyzerExecutor,
                    ImageAnalysis.Analyzer { imageProxy ->
                        val now = SystemClock.elapsedRealtime()
                        if (disposed.get() || (now - lastAttemptMs.get() < 130L) || !isDecoding.compareAndSet(false, true)) {
                            imageProxy.close()
                            return@Analyzer
                        }
                        lastAttemptMs.set(now)
                        try {
                            val (rawBmp, rotationDeg) = try {
                                imageProxy.toBitmap() to imageProxy.imageInfo.rotationDegrees
                            } finally {
                                imageProxy.close()
                            }
                            if (disposed.get()) {
                                rawBmp.recycle()
                                return@Analyzer
                            }
                            val uprightBmp = LiveXRayGeometry.rotateUprightIfNeeded(rawBmp, rotationDeg)
                            if (uprightBmp !== rawBmp) {
                                rawBmp.recycle()
                            }
                            try {
                                val frameW = uprightBmp.width
                                val frameH = uprightBmp.height
                                val startMs = SystemClock.elapsedRealtime()
                                val decoded = runBlocking {
                                    MultiPassQrDecoder.decodeBitmap(
                                        bitmap = uprightBmp,
                                        mode = DecodeMode.LIVE_FRAME,
                                        budgetMs = DecodeMode.LIVE_FRAME.defaultBudgetMs,
                                        maxCodes = MultiPassQrDecoder.MAX_CODES_PER_FRAME,
                                    )
                                }
                                val doneAt = SystemClock.elapsedRealtime()
                                val elapsed = (doneAt - startMs).coerceAtLeast(1L)
                                if (!disposed.get()) {
                                    mainExecutor.execute {
                                        if (!disposed.get()) {
                                            latestOnFrameMeasured(
                                                elapsed,
                                                doneAt,
                                                decoded.codes.size,
                                                decoded.decoderSummary,
                                            )
                                            val state = xRayTracker.onFrameDecoded(
                                                decodedCodes = decoded.codes,
                                                nowMs = doneAt,
                                                policy = latestPolicy,
                                                allowlistPatterns = latestAllow,
                                                blocklistPatterns = latestBlock,
                                                truncatedByDecoder = decoded.truncatedAtCap,
                                            )
                                            latestOnXRayState(state, IntSize(frameW, frameH))
                                        }
                                    }
                                }
                            } finally {
                                uprightBmp.recycle()
                            }
                        } catch (_: Throwable) {
                            // Never crash camera pipeline on corrupt/disposed frame
                        } finally {
                            isDecoding.set(false)
                        }
                    },
                )
            } else if (classicBarcodeScanner != null) {
                cameraController.setImageAnalysisAnalyzer(
                    mainExecutor,
                    MlKitAnalyzer(
                        listOf(classicBarcodeScanner),
                        COORDINATE_SYSTEM_VIEW_REFERENCED,
                        mainExecutor,
                    ) { result ->
                        val barcodes = result?.getValue(classicBarcodeScanner) ?: emptyList()
                        val boxes = barcodes.mapNotNull { it.boundingBox }
                        onBoxesDetected(boxes)
                        val values = barcodes.mapNotNull { it.rawValue?.takeIf { s -> s.isNotBlank() } }.distinct()
                        if (values.isNotEmpty()) {
                            onQrDecoded(values)
                        }
                    },
                )
            }
            cameraController.bindToLifecycle(lifecycleOwner)
        }.onFailure { err ->
            onCameraError("Camera initialization failed: ${err.localizedMessage ?: "No camera device"}")
        }

        onDispose {
            disposed.set(true)
            runCatching {
                cameraController.clearImageAnalysisAnalyzer()
                cameraController.unbind()
                classicBarcodeScanner?.close()
                analyzerExecutor?.shutdown()
                xRayTracker.clear()
            }
        }
    }

    AndroidView(
        factory = { ctx ->
            PreviewView(ctx).apply {
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FILL_CENTER
                controller = cameraController
                setOnTouchListener { v, event ->
                    if (event.action == android.view.MotionEvent.ACTION_UP) {
                        onTapFocus(Offset(event.x, event.y))
                        v.performClick()
                    }
                    false
                }
            }
        },
        modifier = Modifier.fillMaxSize(),
    )
}
