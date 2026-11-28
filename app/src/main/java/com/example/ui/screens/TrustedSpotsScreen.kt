package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.TrustedSpotEntity
import com.example.detection.TrustedSpotMatcher
import com.example.ui.components.AtmosphericGridBackground
import com.example.ui.components.HelpChip
import com.example.ui.components.PlainHelpDialog
import com.example.ui.components.SecurityCrestEmblem
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.QRShieldColors

@Composable
fun TrustedSpotsScreen(
    spots: List<TrustedSpotEntity>,
    isAdmin: Boolean = false,
    onBack: () -> Unit,
    onCheckSpotWithScanner: (TrustedSpotEntity) -> Unit,
    onDeleteSpot: (TrustedSpotEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = QRShieldColors.current
    val context = LocalContext.current
    var showHelp by remember { mutableStateOf(false) }
    var hasLocationPerm by remember {
        mutableStateOf(TrustedSpotMatcher.hasCoarseLocationPermission(context))
    }

    val locationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasLocationPerm = granted
    }

    Box(modifier = modifier.fillMaxSize()) {
        AtmosphericGridBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("spots_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.action_close),
                                tint = colors.textPrimary,
                            )
                        }
                        SecurityCrestEmblem(
                            reducedMotion = true,
                            accent = colors.safe,
                            size = 36.dp,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.spots_screen_title),
                                style = MaterialTheme.typography.headlineMedium,
                                color = colors.textPrimary,
                            )
                            Text(
                                text = stringResource(R.string.spots_screen_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted,
                            )
                        }
                    }
                    HelpChip(
                        onClick = { showHelp = true },
                        testTag = "spots_help_chip",
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Optional Coarse Location Status Card
                Surface(
                    color = colors.surface,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(
                        1.dp,
                        if (hasLocationPerm) colors.safe.copy(alpha = 0.45f) else colors.border,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("spots_location_status_card"),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocationOn,
                            contentDescription = null,
                            tint = if (hasLocationPerm) colors.safe else colors.textMuted,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(
                                if (hasLocationPerm) R.string.spots_location_status_on else R.string.spots_location_status_off
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        if (!hasLocationPerm) {
                            Spacer(modifier = Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = {
                                    locationPermLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                                },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("spots_enable_location_btn"),
                            ) {
                                Text(stringResource(R.string.spots_enable_location_btn))
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (spots.isEmpty()) {
                    Surface(
                        color = colors.surface,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, colors.border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("spots_empty_card"),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddLocationAlt,
                                contentDescription = null,
                                tint = colors.accentPrimary,
                                modifier = Modifier.size(36.dp),
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.spots_empty_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.spots_empty_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted,
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("trusted_spots_list"),
                    ) {
                        itemsIndexed(spots, key = { _, s -> s.spotId }) { idx, spot ->
                            Surface(
                                color = colors.surface,
                                shape = MaterialTheme.shapes.medium,
                                border = BorderStroke(1.dp, colors.safe.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("trusted_spot_card_$idx"),
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = spot.name,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = colors.textPrimary,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                            Text(
                                                text = stringResource(R.string.spots_domain_label, spot.registrableDomain),
                                                fontFamily = JetBrainsMonoFontFamily,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = colors.safe,
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDeleteSpot(spot) },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("delete_spot_btn_$idx"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = stringResource(R.string.spots_delete_cd, spot.name),
                                                tint = colors.malicious,
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(4.dp))
                                    if (isAdmin) {
                                        Text(
                                            text = stringResource(
                                                R.string.spots_fingerprint_label,
                                                "${spot.addressFingerprint.take(18)}…",
                                            ),
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.textMuted,
                                        )
                                    } else {
                                        Text(
                                            text = "Saved spot signature protected on device",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.textMuted,
                                        )
                                    }
                                    val areaText = if (spot.coarseLat != null && spot.coarseLon != null) {
                                        if (isAdmin) {
                                            stringResource(
                                                R.string.spots_area_attached,
                                                TrustedSpotMatcher.formatRoundedCoord(spot.coarseLat),
                                                TrustedSpotMatcher.formatRoundedCoord(spot.coarseLon),
                                            )
                                        } else {
                                            "Coarse ~100 m area attached"
                                        }
                                    } else {
                                        stringResource(R.string.spots_area_none)
                                    }
                                    Text(
                                        text = areaText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textMuted,
                                    )

                                    Spacer(modifier = Modifier.height(10.dp))
                                    Button(
                                        onClick = { onCheckSpotWithScanner(spot) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("check_spot_btn_$idx"),
                                    ) {
                                        Icon(Icons.Rounded.QrCodeScanner, contentDescription = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(stringResource(R.string.spots_scan_spot_btn))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showHelp) {
        PlainHelpDialog(
            title = stringResource(R.string.spots_help_title),
            body = stringResource(R.string.spots_help_body),
            onDismiss = { showHelp = false },
        )
    }
}
