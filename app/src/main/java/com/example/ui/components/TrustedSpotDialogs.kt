package com.example.ui.components

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.local.ScanEntity
import com.example.data.local.TrustedSpotEntity
import com.example.detection.SpotCheckStatus
import com.example.detection.SpotComparisonResult
import com.example.detection.TrustedSpotMatcher
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.QRShieldColors

@Composable
fun SaveTrustedSpotDialog(
    scan: ScanEntity,
    onSave: (name: String, coarseLat: Double?, coarseLon: Double?) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = QRShieldColors.current
    val context = LocalContext.current

    var spotName by remember { mutableStateOf("") }
    var attachLocation by remember { mutableStateOf(false) }
    var permissionDeniedNote by remember { mutableStateOf(false) }
    var coarseCoords by remember {
        mutableStateOf(TrustedSpotMatcher.readCoarseLocationRounded(context))
    }

    val locationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            permissionDeniedNote = false
            attachLocation = true
            coarseCoords = TrustedSpotMatcher.readCoarseLocationRounded(context)
        } else {
            permissionDeniedNote = true
            attachLocation = false
        }
    }

    val domainPreview = remember(scan.scanId) { TrustedSpotMatcher.extractDomainKey(scan) }
    val fingerprintPreview = remember(scan.scanId) {
        TrustedSpotMatcher.computeAddressFingerprint(scan).take(16)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        icon = {
            Icon(
                imageVector = Icons.Rounded.AddLocationAlt,
                contentDescription = null,
                tint = colors.safe,
            )
        },
        title = {
            Text(
                text = stringResource(R.string.spots_save_title),
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.testTag("save_spot_dialog"),
            ) {
                OutlinedTextField(
                    value = spotName,
                    onValueChange = { spotName = it },
                    label = { Text(stringResource(R.string.spots_save_name_label)) },
                    placeholder = { Text(stringResource(R.string.spots_save_name_hint)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_spot_name_input"),
                )

                Surface(
                    color = colors.surfaceElevated,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = stringResource(R.string.spots_domain_label, domainPreview),
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textPrimary,
                        )
                        Text(
                            text = stringResource(R.string.spots_fingerprint_label, "$fingerprintPreview…"),
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textMuted,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = stringResource(R.string.spots_save_attach_location),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.textPrimary,
                        )
                        Text(
                            text = stringResource(R.string.spots_save_location_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textMuted,
                        )
                    }
                    Switch(
                        checked = attachLocation,
                        onCheckedChange = { checked ->
                            if (checked) {
                                if (TrustedSpotMatcher.hasCoarseLocationPermission(context)) {
                                    attachLocation = true
                                    permissionDeniedNote = false
                                    coarseCoords = TrustedSpotMatcher.readCoarseLocationRounded(context)
                                } else {
                                    locationLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                                }
                            } else {
                                attachLocation = false
                            }
                        },
                        modifier = Modifier.testTag("save_spot_location_toggle"),
                    )
                }

                if (permissionDeniedNote) {
                    Text(
                        text = stringResource(R.string.spots_save_location_denied),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.risky,
                    )
                } else if (attachLocation && coarseCoords != null) {
                    val (lat, lon) = coarseCoords!!
                    Text(
                        text = stringResource(
                            R.string.spots_area_attached,
                            TrustedSpotMatcher.formatRoundedCoord(lat),
                            TrustedSpotMatcher.formatRoundedCoord(lon),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.safe,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = spotName.trim()
                    if (clean.isNotEmpty()) {
                        val coords = if (attachLocation) coarseCoords else null
                        onSave(clean, coords?.first, coords?.second)
                    }
                },
                enabled = spotName.isNotBlank(),
                modifier = Modifier.testTag("confirm_save_spot_button"),
            ) {
                Text(stringResource(R.string.spots_confirm_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}

@Composable
fun PickSpotCompareDialog(
    spots: List<TrustedSpotEntity>,
    onPickSpot: (TrustedSpotEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = QRShieldColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        icon = {
            Icon(
                imageVector = Icons.Rounded.CompareArrows,
                contentDescription = null,
                tint = colors.accentPrimary,
            )
        },
        title = {
            Text(
                text = stringResource(R.string.spots_pick_title),
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
            )
        },
        text = {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .height(260.dp)
                    .testTag("pick_spot_compare_list"),
            ) {
                items(spots.size) { idx ->
                    val spot = spots[idx]
                    Surface(
                        onClick = { onPickSpot(spot) },
                        color = colors.surfaceElevated,
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, colors.border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp)
                            .testTag("pick_spot_item_$idx"),
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = spot.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.textPrimary,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = spot.registrableDomain,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.accentPrimary,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}

@Composable
fun SpotMatchBannerCard(
    comparison: SpotComparisonResult?,
    hasSavedSpots: Boolean,
    onPickSpotToCompare: () -> Unit,
    onOpenSwapAlert: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = QRShieldColors.current
    when {
        comparison != null && comparison.status == SpotCheckStatus.MATCHES_SPOT -> {
            Surface(
                color = colors.safeContainer,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, colors.safe.copy(alpha = 0.55f)),
                modifier = modifier
                    .fillMaxWidth()
                    .testTag("spot_match_badge"),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VerifiedUser,
                        contentDescription = null,
                        tint = colors.safe,
                        modifier = Modifier.size(24.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.spots_matches_badge),
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.safe,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = stringResource(
                                R.string.spots_matches_detail,
                                comparison.spot.name,
                                comparison.expectedDomain,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textPrimary,
                        )
                        Text(
                            text = stringResource(
                                if (comparison.exactAddressMatch) {
                                    R.string.spots_exact_match_note
                                } else {
                                    R.string.spots_path_changed_note
                                }
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (comparison.exactAddressMatch) colors.safe else colors.risky,
                        )
                    }
                }
            }
        }
        comparison != null && comparison.status == SpotCheckStatus.SWAPPED_STICKER -> {
            Surface(
                onClick = onOpenSwapAlert,
                color = colors.maliciousContainer,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.5.dp, colors.malicious),
                modifier = modifier
                    .fillMaxWidth()
                    .testTag("spot_swap_warning_banner"),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GppBad,
                        contentDescription = null,
                        tint = colors.malicious,
                        modifier = Modifier.size(26.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.spots_swap_alert_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.malicious,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "${comparison.expectedDomain} -> ${comparison.foundDomain}",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textPrimary,
                        )
                    }
                }
            }
        }
        hasSavedSpots -> {
            OutlinedButton(
                onClick = onPickSpotToCompare,
                modifier = modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("compare_saved_spot_button"),
            ) {
                Icon(Icons.Rounded.LocationOn, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.spots_check_against))
            }
        }
    }
}

@Composable
fun SwapAlarmFullScreenOverlay(
    comparison: SpotComparisonResult,
    scan: ScanEntity,
    alreadyReported: Boolean,
    onReportSpot: () -> Unit,
    onDoNotOpen: () -> Unit,
    onInspectDetails: () -> Unit,
) {
    val colors = QRShieldColors.current
    Dialog(
        onDismissRequest = onDoNotOpen,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.background)
                .testTag("swap_alarm_screen"),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        color = colors.maliciousContainer,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(2.dp, colors.malicious),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = stringResource(R.string.spots_swap_alert_title),
                                tint = colors.malicious,
                                modifier = Modifier.size(48.dp),
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.spots_swap_alert_title),
                                style = MaterialTheme.typography.headlineMedium,
                                color = colors.malicious,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.spots_swap_alert_subtitle, comparison.spot.name),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textPrimary,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Side-by-side comparison (Expected vs Found)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            color = colors.safeContainer.copy(alpha = 0.7f),
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(1.dp, colors.safe),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("swap_alarm_expected_card"),
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = colors.safe,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = stringResource(R.string.spots_swap_expected),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.safe,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = comparison.spot.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.textPrimary,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = comparison.expectedDomain,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.safe,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = comparison.spot.expectedDisplay,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textMuted,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Surface(
                            color = colors.maliciousContainer.copy(alpha = 0.85f),
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(1.dp, colors.malicious),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("swap_alarm_found_card"),
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.Block,
                                        contentDescription = null,
                                        tint = colors.malicious,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = stringResource(R.string.spots_swap_found),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.malicious,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "${scan.verdict} (${scan.riskScore}/100)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.malicious,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = comparison.foundDomain,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.malicious,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = scan.defangedDisplay,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textMuted,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onDoNotOpen,
                        colors = ButtonDefaults.buttonColors(containerColor = colors.safe),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp)
                            .testTag("swap_alarm_do_not_open_btn"),
                    ) {
                        Icon(Icons.Rounded.VerifiedUser, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.spots_swap_do_not_open))
                    }

                    OutlinedButton(
                        onClick = onReportSpot,
                        enabled = !alreadyReported,
                        border = BorderStroke(1.dp, colors.malicious),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("swap_alarm_report_btn"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Flag,
                            contentDescription = null,
                            tint = colors.malicious,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(
                                if (alreadyReported) R.string.spots_swap_reported else R.string.spots_swap_report_btn
                            ),
                            color = colors.malicious,
                        )
                    }

                    TextButton(
                        onClick = onInspectDetails,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("swap_alarm_details_btn"),
                    ) {
                        Text(
                            text = stringResource(R.string.spots_swap_inspect_anyway),
                            color = colors.textMuted,
                        )
                    }
                }
            }
        }
    }
}
