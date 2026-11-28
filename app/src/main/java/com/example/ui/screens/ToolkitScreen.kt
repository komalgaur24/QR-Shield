package com.example.ui.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.FamilyRestroom
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.AtmosphericGridBackground
import com.example.ui.components.HelpChip
import com.example.ui.components.PlainHelpDialog
import com.example.ui.components.SecurityCrestEmblem
import com.example.ui.components.ShieldLatticeDivider
import com.example.ui.theme.QRShieldColors

enum class ToolkitFeatureId {
    LIVE_XRAY,
    TRUSTED_SPOTS,
    SHARE_TO_CHECK,
    SPOT_THE_SCAM,
    FAMILY_GUARD,
    POSTER_STUDIO,
}

private data class ToolkitTileSpec(
    val id: ToolkitFeatureId,
    val testTag: String,
    val icon: ImageVector,
    val titleRes: Int,
    val descRes: Int,
    val cdRes: Int,
    val accent: Color,
    val routeHint: RouteHint,
)

private enum class RouteHint {
    SCAN_TAB,
    GUARD_TAB,
}

@Composable
fun ToolkitScreen(
    hapticsEnabled: Boolean,
    reducedMotion: Boolean,
    isAdmin: Boolean = false,
    onOpenScanTab: () -> Unit,
    onOpenGuardTab: () -> Unit,
    onLaunchLiveXRay: () -> Unit = onOpenScanTab,
    onLaunchShareToCheck: () -> Unit = onOpenScanTab,
    onLaunchTrustedSpots: () -> Unit = onOpenScanTab,
    onLaunchSpotTheScam: () -> Unit = onOpenScanTab,
    onLaunchFamilyGuard: () -> Unit = onOpenGuardTab,
    onLaunchPosterStudio: () -> Unit = onOpenGuardTab,
    modifier: Modifier = Modifier,
) {
    val colors = QRShieldColors.current
    val haptics = LocalHapticFeedback.current
    var showHelp by remember { mutableStateOf(false) }
    var selectedTile by remember { mutableStateOf<ToolkitTileSpec?>(null) }

    val tiles = remember(colors) {
        listOf(
            ToolkitTileSpec(
                id = ToolkitFeatureId.LIVE_XRAY,
                testTag = "toolkit_tile_xray",
                icon = Icons.Rounded.CenterFocusStrong,
                titleRes = R.string.tile_xray_title,
                descRes = R.string.tile_xray_desc,
                cdRes = R.string.tile_xray_cd,
                accent = colors.accentPrimary,
                routeHint = RouteHint.SCAN_TAB,
            ),
            ToolkitTileSpec(
                id = ToolkitFeatureId.TRUSTED_SPOTS,
                testTag = "toolkit_tile_spots",
                icon = Icons.Rounded.AddLocationAlt,
                titleRes = R.string.tile_spots_title,
                descRes = R.string.tile_spots_desc,
                cdRes = R.string.tile_spots_cd,
                accent = colors.safe,
                routeHint = RouteHint.SCAN_TAB,
            ),
            ToolkitTileSpec(
                id = ToolkitFeatureId.SHARE_TO_CHECK,
                testTag = "toolkit_tile_share",
                icon = Icons.Rounded.Share,
                titleRes = R.string.tile_share_title,
                descRes = R.string.tile_share_desc,
                cdRes = R.string.tile_share_cd,
                accent = colors.accentSecondary,
                routeHint = RouteHint.SCAN_TAB,
            ),
            ToolkitTileSpec(
                id = ToolkitFeatureId.SPOT_THE_SCAM,
                testTag = "toolkit_tile_scam_game",
                icon = Icons.Rounded.Quiz,
                titleRes = R.string.tile_scam_game_title,
                descRes = R.string.tile_scam_game_desc,
                cdRes = R.string.tile_scam_game_cd,
                accent = colors.risky,
                routeHint = RouteHint.SCAN_TAB,
            ),
            ToolkitTileSpec(
                id = ToolkitFeatureId.FAMILY_GUARD,
                testTag = "toolkit_tile_family",
                icon = Icons.Rounded.FamilyRestroom,
                titleRes = R.string.tile_family_title,
                descRes = R.string.tile_family_desc,
                cdRes = R.string.tile_family_cd,
                accent = colors.safe,
                routeHint = RouteHint.GUARD_TAB,
            ),
            ToolkitTileSpec(
                id = ToolkitFeatureId.POSTER_STUDIO,
                testTag = "toolkit_tile_poster",
                icon = Icons.Rounded.QrCode2,
                titleRes = R.string.tile_poster_title,
                descRes = R.string.tile_poster_desc,
                cdRes = R.string.tile_poster_cd,
                accent = colors.accentPrimary,
                routeHint = RouteHint.GUARD_TAB,
            ),
        )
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
                // Header Row + "?" Help Chip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        SecurityCrestEmblem(
                            reducedMotion = reducedMotion,
                            accent = colors.accentPrimary,
                            size = 44.dp,
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.toolkit_title),
                                style = MaterialTheme.typography.headlineLarge,
                                color = colors.textPrimary,
                            )
                            Text(
                                text = stringResource(R.string.toolkit_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))
                    HelpChip(
                        onClick = {
                            if (hapticsEnabled) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            showHelp = true
                        },
                        testTag = "toolkit_help_chip",
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 2 x 3 Grid of Six Large Toolkit Tiles
                val rows = tiles.chunked(2)
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    rows.forEach { rowTiles ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            rowTiles.forEach { tile ->
                                ToolkitTileCard(
                                    tile = tile,
                                    onClick = {
                                        if (hapticsEnabled) {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        when (tile.id) {
                                            ToolkitFeatureId.LIVE_XRAY -> onLaunchLiveXRay()
                                            ToolkitFeatureId.TRUSTED_SPOTS -> onLaunchTrustedSpots()
                                            ToolkitFeatureId.SHARE_TO_CHECK -> onLaunchShareToCheck()
                                            ToolkitFeatureId.SPOT_THE_SCAM -> onLaunchSpotTheScam()
                                            ToolkitFeatureId.FAMILY_GUARD -> onLaunchFamilyGuard()
                                            ToolkitFeatureId.POSTER_STUDIO -> onLaunchPosterStudio()
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                ShieldLatticeDivider(accent = colors.accentPrimary)
                Spacer(modifier = Modifier.height(10.dp))

                // Shared Smart QR Shield Status Card (technical pass details shown only to Admin)
                Surface(
                    color = colors.surface,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shared_decoder_status_card"),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Surface(
                            color = colors.safe.copy(alpha = 0.14f),
                            shape = MaterialTheme.shapes.small,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Memory,
                                contentDescription = null,
                                tint = colors.safe,
                                modifier = Modifier
                                    .padding(8.dp)
                                    .size(20.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (isAdmin) {
                                        stringResource(R.string.toolkit_decoder_title)
                                    } else {
                                        "On-Device QRShield Protection"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary,
                                    modifier = Modifier.weight(1f),
                                )
                                Surface(
                                    color = colors.safeContainer,
                                    shape = MaterialTheme.shapes.extraSmall,
                                ) {
                                    Text(
                                        text = stringResource(R.string.toolkit_stage_ready),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.safe,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (isAdmin) {
                                    stringResource(R.string.toolkit_decoder_body)
                                } else {
                                    "All scans are checked privately on your phone — nothing is uploaded in the background."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    if (showHelp) {
        PlainHelpDialog(
            title = stringResource(R.string.toolkit_help_title),
            body = stringResource(R.string.toolkit_help_body),
            onDismiss = { showHelp = false },
        )
    }

    val tile = selectedTile
    if (tile != null) {
        val tileTitle = stringResource(tile.titleRes)
        val tileDesc = stringResource(tile.descRes)
        AlertDialog(
            onDismissRequest = { selectedTile = null },
            containerColor = colors.surface,
            icon = {
                Icon(
                    imageVector = tile.icon,
                    contentDescription = null,
                    tint = tile.accent,
                )
            },
            title = {
                Text(
                    text = tileTitle,
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textPrimary,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = tileDesc,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textPrimary,
                    )
                    Surface(
                        color = colors.surfaceElevated,
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, colors.border),
                    ) {
                        Text(
                            text = stringResource(R.string.toolkit_stage_next),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.accentPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        selectedTile = null
                        when (tile.routeHint) {
                            RouteHint.SCAN_TAB -> onOpenScanTab()
                            RouteHint.GUARD_TAB -> onOpenGuardTab()
                        }
                    },
                ) {
                    Text(
                        text = when (tile.routeHint) {
                            RouteHint.SCAN_TAB -> stringResource(R.string.toolkit_open_scanner)
                            RouteHint.GUARD_TAB -> stringResource(R.string.toolkit_open_guard)
                        }
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedTile = null }) {
                    Text(stringResource(R.string.action_close))
                }
            },
        )
    }
}

@Composable
private fun ToolkitTileCard(
    tile: ToolkitTileSpec,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = QRShieldColors.current
    val tileCd = stringResource(tile.cdRes)
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = colors.surface,
        border = BorderStroke(1.dp, tile.accent.copy(alpha = 0.38f)),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .defaultMinSize(minHeight = 148.dp)
            .semantics {
                role = Role.Button
                contentDescription = tileCd
            }
            .testTag(tile.testTag),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Surface(
                color = tile.accent.copy(alpha = 0.14f),
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, tile.accent.copy(alpha = 0.35f)),
            ) {
                Icon(
                    imageVector = tile.icon,
                    contentDescription = null,
                    tint = tile.accent,
                    modifier = Modifier
                        .padding(10.dp)
                        .size(24.dp),
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = stringResource(tile.titleRes),
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
                fontWeight = FontWeight.SemiBold,
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = stringResource(tile.descRes),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textMuted,
            )
        }
    }
}
