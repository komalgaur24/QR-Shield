package com.example.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.R
import com.example.detection.ScanSource
import com.example.detection.UserRole
import com.example.ui.screens.GuardPolicyScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.ResultScreen
import com.example.ui.screens.ScannerScreen
import com.example.ui.screens.ThreatOpsScreen
import com.example.ui.theme.QRShieldColors
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable object ScanRoute
@Serializable object ThreatOpsRoute
@Serializable object HistoryRoute
@Serializable object GuardRoute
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
    val showBottomBar = currentDest?.hasRoute<ResultRoute>() != true

    val navItems = listOf(
        Triple(ScanRoute, R.string.nav_scan, Icons.Rounded.QrCodeScanner),
        Triple(ThreatOpsRoute, R.string.nav_ops, Icons.Rounded.Shield),
        Triple(HistoryRoute, R.string.nav_history, Icons.Rounded.History),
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
                                )
                            },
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
            NavHost(
                navController = navController,
                startDestination = ScanRoute,
            ) {
                composable<ScanRoute> {
                    ScannerScreen(
                        isObsidianDark = prefs.isObsidianDark,
                        reducedMotion = prefs.reducedMotion,
                        chainValid = auditVerification?.isValid != false,
                        analysisProgress = analysisProgress,
                        openPasteImmediately = openPasteImmediately,
                        onToggleTheme = { viewModel.toggleTheme() },
                        onPayloadDecoded = { payload, source, count, sticker ->
                            viewModel.analyzePayload(payload, source, count, sticker)
                        },
                        onImagePicked = { uri, sticker ->
                            viewModel.analyzePickedImageUri(context, uri, sticker)
                        },
                        onDemoSelected = { demo ->
                            viewModel.analyzeDemoCase(demo)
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

                composable<GuardRoute> {
                    GuardPolicyScreen(
                        preferences = prefs,
                        listEntries = listEntries,
                        policySimDiffs = policySimDiffs,
                        onUpdatePolicy = { viewModel.updatePolicy(it) },
                        onSimulatePolicy = { viewModel.runPolicySimulation(it) },
                        onAddListEntry = { type, pat, note -> viewModel.addListEntry(type, pat, note) },
                        onRemoveListEntry = { viewModel.removeListEntry(it) },
                        onToggleTheme = { viewModel.toggleTheme() },
                        onSetReducedMotion = { viewModel.setReducedMotion(it) },
                        onSetHaptics = { viewModel.setHapticsEnabled(it) },
                        onPurgeAllData = { viewModel.deleteAllData() },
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
                            onBack = { navController.popBackStack() },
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
