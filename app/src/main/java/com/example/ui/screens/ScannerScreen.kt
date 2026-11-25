package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Rect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.CameraController.COORDINATE_SYSTEM_VIEW_REFERENCED
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ContentPaste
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.DemoPayloadCase
import com.example.detection.ScanSource
import com.example.ui.AnalysisProgressState
import com.example.ui.components.AtmosphericGridBackground
import com.example.ui.components.PastePayloadSheet
import com.example.ui.components.QrViewfinderOverlay
import com.example.ui.components.ShieldLatticeCanvas
import com.example.ui.components.TestQrLabSheet
import com.example.ui.theme.QRShieldColors
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode

@Composable
fun ScannerScreen(
    isObsidianDark: Boolean,
    reducedMotion: Boolean,
    chainValid: Boolean,
    analysisProgress: AnalysisProgressState,
    openPasteImmediately: Boolean,
    onToggleTheme: () -> Unit,
    onPayloadDecoded: (payload: String, source: ScanSource, count: Int, sticker: Boolean) -> Unit,
    onImagePicked: (uri: android.net.Uri, sticker: Boolean) -> Unit,
    onDemoSelected: (DemoPayloadCase) -> Unit,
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
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onImagePicked(uri, false)
        }
    }

    var torchEnabled by remember { mutableStateOf(false) }
    var linearZoom by remember { mutableFloatStateOf(0f) }
    var stickerFlag by remember { mutableStateOf(false) }
    var showPasteSheet by remember { mutableStateOf(openPasteImmediately) }
    var showDemoLab by remember { mutableStateOf(false) }
    var detectedBoxes by remember { mutableStateOf<List<Rect>>(emptyList()) }
    var tapFocusPoint by remember { mutableStateOf<Offset?>(null) }
    var lastScanTime by remember { mutableLongStateOf(0L) }
    var cameraAvailableError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(openPasteImmediately) {
        if (openPasteImmediately) showPasteSheet = true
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
                    Surface(
                        color = colors.accentPrimary.copy(alpha = 0.14f),
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, colors.accentPrimary.copy(alpha = 0.4f)),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = colors.accentPrimary,
                            modifier = Modifier
                                .padding(8.dp)
                                .size(22.dp),
                        )
                    }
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
                                text = if (chainValid) "OFFLINE ENGINE · CHAIN VERIFIED" else "AUDIT ALERT",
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

            // Hero Tagline + Quick Context Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.tagline),
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = stringResource(R.string.subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                    )
                }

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

                        QrViewfinderOverlay(
                            detectedBoxes = detectedBoxes,
                            reducedMotion = reducedMotion,
                            tapFocusPoint = tapFocusPoint,
                        )

                        // Camera HUD Controls (Torch & Zoom)
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Surface(
                                color = Color.Black.copy(alpha = 0.55f),
                                shape = CircleShape,
                                modifier = Modifier.clickable {
                                    linearZoom = if (linearZoom < 0.25f) 0.45f else 0f
                                },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ZoomIn,
                                        contentDescription = "Toggle zoom",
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
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.55f)),
                            ) {
                                Icon(
                                    imageVector = if (torchEnabled) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                                    contentDescription = "Toggle flashlight",
                                    tint = if (torchEnabled) colors.risky else Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        if (detectedBoxes.size > 1) {
                            Surface(
                                color = colors.riskyContainer,
                                shape = MaterialTheme.shapes.small,
                                border = BorderStroke(1.dp, colors.risky),
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 14.dp, start = 16.dp, end = 16.dp),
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

            // Easy-Access Input Action Dock: Gallery / Paste URL / Demo Lab
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                    icon = Icons.Rounded.ContentPaste,
                    label = "Paste URL",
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
        modifier = modifier.height(56.dp),
        shape = MaterialTheme.shapes.medium,
        color = colors.surfaceElevated,
        border = BorderStroke(1.dp, colors.border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = colors.textPrimary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun CameraQrPreview(
    lifecycleOwner: androidx.lifecycle.LifecycleOwner,
    torchEnabled: Boolean,
    linearZoom: Float,
    onBoxesDetected: (List<Rect>) -> Unit,
    onQrDecoded: (List<String>) -> Unit,
    onTapFocus: (Offset) -> Unit,
    onCameraError: (String) -> Unit,
) {
    val context = LocalContext.current
    val cameraController = remember { LifecycleCameraController(context) }
    val barcodeScanner = remember {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build()
        )
    }

    LaunchedEffect(torchEnabled) {
        runCatching { cameraController.enableTorch(torchEnabled) }
    }

    LaunchedEffect(linearZoom) {
        runCatching { cameraController.setLinearZoom(linearZoom) }
    }

    DisposableEffect(lifecycleOwner) {
        val mainExecutor = ContextCompat.getMainExecutor(context)
        runCatching {
            cameraController.setImageAnalysisAnalyzer(
                mainExecutor,
                MlKitAnalyzer(
                    listOf(barcodeScanner),
                    COORDINATE_SYSTEM_VIEW_REFERENCED,
                    mainExecutor,
                ) { result ->
                    val barcodes = result?.getValue(barcodeScanner) ?: emptyList()
                    val boxes = barcodes.mapNotNull { it.boundingBox }
                    onBoxesDetected(boxes)
                    val values = barcodes.mapNotNull { it.rawValue?.takeIf { s -> s.isNotBlank() } }.distinct()
                    if (values.isNotEmpty()) {
                        onQrDecoded(values)
                    }
                },
            )
            cameraController.bindToLifecycle(lifecycleOwner)
        }.onFailure { err ->
            onCameraError("Camera initialization failed: ${err.localizedMessage ?: "No camera device"}")
        }

        onDispose {
            runCatching {
                cameraController.clearImageAnalysisAnalyzer()
                cameraController.unbind()
                barcodeScanner.close()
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
