package com.example.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.R
import com.example.detection.ScanSource
import com.example.detection.ShareIntakeHandler
import com.example.detection.UserRole
import com.example.ui.components.ShareToCheckHubDialog
import com.example.ui.components.SharedMultiQrPickerDialog
import com.example.ui.screens.GuardPolicyScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.ResultScreen
import androidx.activity.compose.BackHandler
import com.example.detection.FamilyGuardHelper
import com.example.detection.rememberReadAloudSpeaker
import com.example.ui.components.ElderModeHomeScreen
import com.example.ui.components.ElderUnlockDialog
import android.content.Intent
import com.example.ui.screens.FamilyGuardScreen
import com.example.ui.screens.ScannerScreen
import com.example.ui.screens.SpotTheScamScreen
import com.example.ui.screens.ThreatOpsScreen
import com.example.ui.screens.ToolkitScreen
import com.example.ui.screens.TrustedSpotsScreen
import com.example.ui.screens.VerifiedPosterStudioScreen
import com.example.ui.theme.QRShieldColors
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable object ScanRoute
@Serializable object ThreatOpsRoute
@Serializable object HistoryRoute
@Serializable object ToolkitRoute
@Serializable object GuardRoute
@Serializable object TrustedSpotsRoute
@Serializable object FamilyGuardRoute
@Serializable object SpotTheScamRoute
@Serializable object VerifiedPosterStudioRoute
@Serializable data class ResultRoute(val scanId: String)

@Composable
fun QRShieldNavGraph(
    viewModel: QRShieldViewModel,
    openPasteImmediately: Boolean,
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val colors = QRShieldColors.current

    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val scans by viewModel.scans.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()
    val checkpointCount by viewModel.checkpointCount.collectAsStateWithLifecycle()
    val listEntries by viewModel.listEntries.collectAsStateWithLifecycle()
    val analysisProgress by viewModel.analysisProgress.collectAsStateWithLifecycle()
    val toctouChecking by viewModel.toctouChecking.collectAsStateWithLifecycle()
    val auditVerification by viewModel.auditVerification.collectAsStateWithLifecycle()
    val policySimDiffs by viewModel.policySimDiffs.collectAsStateWithLifecycle()
    val xRayTelemetry by viewModel.xRayTelemetry.collectAsStateWithLifecycle()
    val pendingShareBatch by viewModel.pendingShareBatch.collectAsStateWithLifecycle()
    val trustedSpots by viewModel.trustedSpots.collectAsStateWithLifecycle()
    val activeSpotForScan by viewModel.activeSpotForScan.collectAsStateWithLifecycle()
    val scanSpotComparisons by viewModel.scanSpotComparisons.collectAsStateWithLifecycle()
    var xRayActivationTick by remember { mutableIntStateOf(0) }
    var pasteTriggerTick by remember { mutableStateOf(openPasteImmediately) }
    var showShareToCheckHub by remember { mutableStateOf(false) }
    var elderScannerOpen by remember { mutableStateOf(false) }
    var showElderUnlockDialog by remember { mutableStateOf(false) }
    val (elderSpeaker, _) = rememberReadAloudSpeaker()

    val hubPhotoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(ShareIntakeHandler.MAX_BATCH_IMAGES)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.analyzePickedImageUris(context, uris, userReportedSticker = false)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.navigateToScanId.collect { scanId ->
            navController.navigate(ResultRoute(scanId)) {
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.toastMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = navBackStackEntry?.destination
    val activeRole = remember(prefs.policy.role) {
        runCatching { UserRole.valueOf(prefs.policy.role) }.getOrDefault(UserRole.USER)
    }
    val isAdmin = activeRole == UserRole.ADMIN
    val isInResultRoute = currentDest?.hasRoute<ResultRoute>() == true
    val isLockedInElderHome = prefs.elderModeEnabled && !elderScannerOpen && !isInResultRoute
    val showBottomBar = !prefs.elderModeEnabled &&
        !isInResultRoute &&
        currentDest?.hasRoute<TrustedSpotsRoute>() != true &&
        currentDest?.hasRoute<FamilyGuardRoute>() != true &&
        currentDest?.hasRoute<SpotTheScamRoute>() != true &&
        currentDest?.hasRoute<VerifiedPosterStudioRoute>() != true

    BackHandler(enabled = prefs.elderModeEnabled && elderScannerOpen && !isInResultRoute) {
        elderScannerOpen = false
    }

    val navItems = listOf(
        Triple(ScanRoute, R.string.nav_scan, Icons.Rounded.QrCodeScanner),
        Triple(ThreatOpsRoute, R.string.nav_ops, Icons.Rounded.Shield),
        Triple(HistoryRoute, R.string.nav_history, Icons.Rounded.History),
        Triple(ToolkitRoute, R.string.nav_toolkit, Icons.Rounded.GridView),
        Triple(GuardRoute, R.string.nav_guard, Icons.Rounded.Tune),
    )

    Scaffold(
        containerColor = colors.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    containerColor = colors.surface,
                    contentColor = colors.textPrimary,
                ) {
                    navItems.forEach { (route, labelRes, icon) ->
                        val selected = currentDest?.hasRoute(route::class) == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(route) {
                                    popUpTo(ScanRoute) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(icon, contentDescription = stringResource(labelRes)) },
                            label = {
                                Text(
                                    text = stringResource(labelRes),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            modifier = Modifier.testTag("nav_tab_${route::class.simpleName}"),
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = colors.accentPrimary,
                                selectedTextColor = colors.accentPrimary,
                                indicatorColor = colors.accentPrimary.copy(alpha = 0.14f),
                                unselectedIconColor = colors.textMuted,
                                unselectedTextColor = colors.textMuted,
                            ),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (isLockedInElderHome) {
                ElderModeHomeScreen(
                    hasLastScan = scans.isNotEmpty(),
                    onScanQr = {
                        elderScannerOpen = true
                        navController.navigate(ScanRoute) {
                            popUpTo(ScanRoute) { saveState = true }
                            launchSingleTop = true
                        }
                    },
                    onCheckPhoto = {
                        hubPhotoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onReadLastResult = {
                        val last = scans.firstOrNull()
                        if (last == null) {
                            scope.launch {
                                snackbarHostState.showSnackbar(context.getString(R.string.elder_btn_no_scan))
                            }
                        } else {
                            val findings = viewModel.repository.decodeFindings(last)
                            val loc = FamilyGuardHelper.resolveSpeechLocale(prefs.voiceLanguageCode)
                            val spoken = FamilyGuardHelper.formatSpokenSummary(last, findings, loc)
                            if (!elderSpeaker.speak(spoken, loc)) {
                                scope.launch {
                                    snackbarHostState.showSnackbar(context.getString(R.string.tts_unavailable))
                                }
                            }
                        }
                    },
                    onCallHelpline1930 = {
                        runCatching {
                            context.startActivity(FamilyGuardHelper.buildHelplineDialIntent())
                        }.onFailure {
                            scope.launch {
                                snackbarHostState.showSnackbar(context.getString(R.string.result_no_dialer))
                            }
                        }
                    },
                    onRequestExitElderMode = {
                        showElderUnlockDialog = true
                    },
                )
            } else {
                NavHost(
                    navController = navController,
                    startDestination = ScanRoute,
                ) {
                composable<ScanRoute> {
                    val allowPatterns = remember(listEntries) {
                        listEntries.filter { it.listType == "ALLOW" }.map { it.pattern }
                    }
                    val blockPatterns = remember(listEntries) {
                        listEntries.filter { it.listType == "BLOCK" }.map { it.pattern }
                    }
                    ScannerScreen(
                        isObsidianDark = prefs.isObsidianDark,
                        reducedMotion = prefs.reducedMotion,
                        chainValid = auditVerification?.isValid != false,
                        analysisProgress = analysisProgress,
                        openPasteImmediately = pasteTriggerTick,
                        userRole = activeRole,
                        policy = prefs.policy,
                        allowlistPatterns = allowPatterns,
                        blocklistPatterns = blockPatterns,
                        xRayActivationTick = xRayActivationTick,
                        activeSpot = activeSpotForScan,
                        onClearActiveSpot = { viewModel.selectActiveSpotForScan(null) },
                        onToggleTheme = { viewModel.toggleTheme() },
                        onPayloadDecoded = { payload, source, count, sticker ->
                            viewModel.analyzePayload(payload, source, count, sticker)
                        },
                        onImagePicked = { uri, sticker ->
                            viewModel.analyzePickedImageUri(context, uri, sticker)
                        },
                        onImagesPicked = { uris, sticker ->
                            viewModel.analyzePickedImageUris(context, uris, sticker)
                        },
                        onCheckClipboard = {
                            viewModel.inspectClipboardOnUserTap(context)
                        },
                        onDemoSelected = { demo ->
                            viewModel.analyzeDemoCase(demo)
                        },
                        onXRayFrameMeasured = { durationMs, timestampMs, decodedCount, passSummary ->
                            viewModel.recordXRayFrame(durationMs, timestampMs, decodedCount, passSummary)
                        },
                    )
                }

                composable<ThreatOpsRoute> {
                    ThreatOpsScreen(
                        scans = scans,
                        auditLogs = auditLogs,
                        checkpointCount = checkpointCount,
                        auditVerification = auditVerification,
                        repository = viewModel.repository,
                        reducedMotion = prefs.reducedMotion,
                        role = activeRole,
                        onVerifyChain = {
                            viewModel.refreshAuditVerification()
                            scope.launch {
                                snackbarHostState.showSnackbar("Audit hash-chain & checkpoint verification completed.")
                            }
                        },
                        onOpenScan = { scanId ->
                            navController.navigate(ResultRoute(scanId))
                        },
                    )
                }

                composable<HistoryRoute> {
                    HistoryScreen(
                        scans = scans,
                        onOpenScan = { scanId ->
                            navController.navigate(ResultRoute(scanId))
                        },
                    )
                }

                composable<ToolkitRoute> {
                    ToolkitScreen(
                        hapticsEnabled = prefs.hapticsEnabled,
                        reducedMotion = prefs.reducedMotion,
                        isAdmin = isAdmin,
                        onOpenScanTab = {
                            navController.navigate(ScanRoute) {
                                popUpTo(ScanRoute) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onOpenGuardTab = {
                            navController.navigate(GuardRoute) {
                                popUpTo(ScanRoute) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onLaunchLiveXRay = {
                            xRayActivationTick++
                            navController.navigate(ScanRoute) {
                                popUpTo(ScanRoute) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onLaunchShareToCheck = {
                            showShareToCheckHub = true
                        },
                        onLaunchTrustedSpots = {
                            navController.navigate(TrustedSpotsRoute) {
                                launchSingleTop = true
                            }
                        },
                        onLaunchSpotTheScam = {
                            navController.navigate(SpotTheScamRoute) {
                                launchSingleTop = true
                            }
                        },
                        onLaunchFamilyGuard = {
                            navController.navigate(FamilyGuardRoute) {
                                launchSingleTop = true
                            }
                        },
                        onLaunchPosterStudio = {
                            navController.navigate(VerifiedPosterStudioRoute) {
                                launchSingleTop = true
                            }
                        },
                    )
                }

                composable<TrustedSpotsRoute> {
                    TrustedSpotsScreen(
                        spots = trustedSpots,
                        isAdmin = isAdmin,
                        onBack = { navController.popBackStack() },
                        onCheckSpotWithScanner = { spot ->
                            viewModel.selectActiveSpotForScan(spot)
                            navController.navigate(ScanRoute) {
                                popUpTo(ScanRoute) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onDeleteSpot = { spot ->
                            viewModel.deleteTrustedSpot(spot)
                        },
                    )
                }

                composable<FamilyGuardRoute> {
                    FamilyGuardScreen(
                        preferences = prefs,
                        onBack = { navController.popBackStack() },
                        onSavePin = { pin -> viewModel.saveElderPin(pin) },
                        onSetAutoReadAloud = { viewModel.setElderAutoReadAloud(it) },
                        onSetVoiceLanguage = { viewModel.setVoiceLanguageCode(it) },
                        onSetKioskPreset = { viewModel.setGuardianKioskPreset(it) },
                        onEnableElderMode = {
                            elderScannerOpen = false
                            viewModel.setElderModeEnabled(true)
                            navController.popBackStack()
                        },
                        onShowMessage = { msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        },
                    )
                }

                composable<SpotTheScamRoute> {
                    SpotTheScamScreen(
                        preferences = prefs,
                        datasetItems = viewModel.scamQuizItems,
                        onBack = { navController.popBackStack() },
                        onRecordRound = { isCorrect, spottedLookalike, spottedAtTrick, solvedHardCase, sessionCompleted ->
                            viewModel.recordScamRoundResult(
                                isCorrect = isCorrect,
                                spottedLookalike = spottedLookalike,
                                spottedAtTrick = spottedAtTrick,
                                solvedHardCase = solvedHardCase,
                                sessionCompleted = sessionCompleted,
                            )
                        },
                    )
                }

                composable<VerifiedPosterStudioRoute> {
                    VerifiedPosterStudioScreen(
                        preferences = prefs,
                        keyManager = viewModel.posterKeyManager,
                        onVerifySite = { domain -> viewModel.verifyPosterSite(domain) },
                        onBack = { navController.popBackStack() },
                        onShowMessage = { msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        },
                    )
                }

                composable<GuardRoute> {
                    GuardPolicyScreen(
                        preferences = prefs,
                        listEntries = listEntries,
                        policySimDiffs = policySimDiffs,
                        xRayTelemetry = xRayTelemetry,
                        scanCount = scans.size,
                        spotCount = trustedSpots.size,
                        onUpdatePolicy = { viewModel.updatePolicy(it) },
                        onSimulatePolicy = { viewModel.runPolicySimulation(it) },
                        onAddListEntry = { type, pat, note -> viewModel.addListEntry(type, pat, note) },
                        onRemoveListEntry = { viewModel.removeListEntry(it) },
                        onToggleTheme = { viewModel.toggleTheme() },
                        onSetReducedMotion = { viewModel.setReducedMotion(it) },
                        onSetHaptics = { viewModel.setHapticsEnabled(it) },
                        onPurgeAllData = { viewModel.deleteAllData() },
                        onExportAllData = {
                            viewModel.exportAllPrivacyData(context) { uri ->
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/json"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(share, "Export QRShield Data"))
                            }
                        },
                        onTestSignedPayload = { signedPayload ->
                            viewModel.analyzePayload(
                                rawPayload = signedPayload,
                                source = ScanSource.DEMO_LAB,
                                detectedCodeCount = 1,
                                userReportedSticker = false,
                                isDemo = true,
                            )
                        },
                    )
                }

                composable<ResultRoute> { backStackEntry ->
                    val route = backStackEntry.toRoute<ResultRoute>()
                    val scan by viewModel.observeScan(route.scanId)
                        .collectAsStateWithLifecycle(initialValue = null)
                    val verdictHistory by viewModel.observeVerdictHistory(route.scanId)
                        .collectAsStateWithLifecycle(initialValue = emptyList())
                    val activeScan = scan
                    if (activeScan != null) {
                        val role = runCatching { UserRole.valueOf(prefs.policy.role) }.getOrDefault(UserRole.USER)
                        ResultScreen(
                            scan = activeScan,
                            verdictHistory = verdictHistory,
                            toctouChecking = toctouChecking,
                            repository = viewModel.repository,
                            role = role,
                            reducedMotion = prefs.reducedMotion,
                            hapticsEnabled = prefs.hapticsEnabled,
                            elderModeActive = prefs.elderModeEnabled,
                            elderAutoReadAloud = prefs.elderAutoReadAloud,
                            voiceLanguageCode = prefs.voiceLanguageCode,
                            trustedSpots = trustedSpots,
                            spotComparison = scanSpotComparisons[activeScan.scanId],
                            onBack = {
                                elderScannerOpen = false
                                navController.popBackStack()
                            },
                            onGenerateReport = { entity, onReady ->
                                viewModel.generateReport(context, entity, onReady)
                            },
                            onRunToctouCheck = { entity, checkType, onOutcome ->
                                viewModel.runToctouCheck(entity, checkType, onOutcome)
                            },
                            onOverrideApproved = { id, justification ->
                                viewModel.recordOverride(id, justification) {}
                            },
                            onReportLocation = { id, note ->
                                viewModel.reportStickerLocation(id, note)
                            },
                            onAddAllowlist = { domain ->
                                viewModel.addListEntry("ALLOW", domain, "Added from Result screen")
                            },
                            onSaveTrustedSpot = { entity, name, lat, lon ->
                                viewModel.saveTrustedSpot(entity, name, lat, lon)
                            },
                            onCompareWithSpot = { entity, spot ->
                                viewModel.compareScanWithSpot(entity, spot)
                            },
                            onShowMessage = { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            },
                        )
                    }
                }
            }
            }
        }
    }

    if (showElderUnlockDialog) {
        ElderUnlockDialog(
            onVerifyPin = { pin -> viewModel.verifyElderPin(pin) },
            onUnlocked = {
                showElderUnlockDialog = false
                elderScannerOpen = false
                viewModel.setElderModeEnabled(false)
            },
            onDismiss = { showElderUnlockDialog = false },
        )
    }

    if (showShareToCheckHub) {
        ShareToCheckHubDialog(
            onPickPhotos = {
                showShareToCheckHub = false
                hubPhotoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onCheckClipboard = {
                showShareToCheckHub = false
                viewModel.inspectClipboardOnUserTap(context)
            },
            onPasteManual = {
                showShareToCheckHub = false
                pasteTriggerTick = true
                navController.navigate(ScanRoute) {
                    popUpTo(ScanRoute) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            },
            onDismiss = { showShareToCheckHub = false },
        )
    }

    val batch = pendingShareBatch
    if (batch != null && batch.first.isNotEmpty()) {
        SharedMultiQrPickerDialog(
            candidates = batch.first,
            notices = batch.second,
            onSelectCandidate = { candidate ->
                viewModel.selectShareCandidate(candidate)
            },
            onDismiss = { viewModel.dismissPendingShareBatch() },
        )
    }
}
