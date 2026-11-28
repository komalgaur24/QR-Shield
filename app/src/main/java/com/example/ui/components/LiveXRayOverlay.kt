package com.example.ui.components

import android.graphics.RectF
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.detection.LiveXRayBadge
import com.example.detection.LiveXRayFrameState
import com.example.detection.LiveXRayGeometry
import com.example.detection.MultiPassQrDecoder
import com.example.detection.Verdict
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.QRShieldColors
import kotlin.math.roundToInt

/**
 * Live X-Ray Scan camera overlay:
 * - Draws tracked colored QR bounding boxes in view coordinates
 * - Floats tappable shield/amber/red badges with a 3-word reason over each code
 * - Shows "Several codes here, one may be a sticker." when overlap or nesting is detected
 * - Labels results "Preliminary · On-Device" and never opens any link automatically
 */
@Composable
fun LiveXRayOverlay(
    frameState: LiveXRayFrameState,
    frameWidth: Int,
    frameHeight: Int,
    reducedMotion: Boolean,
    tapFocusPoint: Offset?,
    onBadgeTapped: (LiveXRayBadge) -> Unit,
    onHelpClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = QRShieldColors.current
    val density = LocalDensity.current
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    val mappedRects: List<Pair<LiveXRayBadge, RectF>> = remember(
        frameState.badges,
        frameWidth,
        frameHeight,
        containerSize,
    ) {
        if (containerSize.width <= 0 || containerSize.height <= 0) {
            emptyList()
        } else {
            frameState.badges.map { badge ->
                badge to LiveXRayGeometry.mapNormalizedFrameBoxToView(
                    box = badge.normalizedBox,
                    frameW = frameWidth,
                    frameH = frameHeight,
                    viewW = containerSize.width.toFloat(),
                    viewH = containerSize.height.toFloat(),
                )
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it },
    ) {
        // Viewfinder reticle + colored QR frames + tap-to-focus ring
        Canvas(modifier = Modifier.fillMaxSize()) {
            val boxSide = minOf(size.width, size.height) * 0.72f
            val left = (size.width - boxSide) / 2f
            val top = (size.height - boxSide) / 2f
            val right = left + boxSide
            val bottom = top + boxSide
            val bracketLen = 28.dp.toPx()
            val strokeW = 3.dp.toPx()
            val frameTint = if (frameState.hasOverlapOrNested) colors.malicious else colors.accentPrimary.copy(alpha = 0.85f)

            // Subtle corner brackets (lighter scrim so multi-QR pages stay bright & readable)
            drawLine(frameTint, Offset(left, top), Offset(left + bracketLen, top), strokeW)
            drawLine(frameTint, Offset(left, top), Offset(left, top + bracketLen), strokeW)
            drawLine(frameTint, Offset(right, top), Offset(right - bracketLen, top), strokeW)
            drawLine(frameTint, Offset(right, top), Offset(right, top + bracketLen), strokeW)
            drawLine(frameTint, Offset(left, bottom), Offset(left + bracketLen, bottom), strokeW)
            drawLine(frameTint, Offset(left, bottom), Offset(left, bottom - bracketLen), strokeW)
            drawLine(frameTint, Offset(right, bottom), Offset(right - bracketLen, bottom), strokeW)
            drawLine(frameTint, Offset(right, bottom), Offset(right, bottom - bracketLen), strokeW)

            // Colored bounding box around every tracked QR code
            mappedRects.forEach { (badge, rect) ->
                val boxColor = when (badge.verdict) {
                    Verdict.SAFE -> colors.safe
                    Verdict.RISKY -> colors.risky
                    Verdict.HIGHLY_MALICIOUS -> colors.malicious
                }
                drawRoundRect(
                    color = boxColor.copy(alpha = 0.20f),
                    topLeft = Offset(rect.left, rect.top),
                    size = Size(rect.width(), rect.height()),
                    cornerRadius = CornerRadius(14f, 14f),
                )
                drawRoundRect(
                    color = boxColor,
                    topLeft = Offset(rect.left, rect.top),
                    size = Size(rect.width(), rect.height()),
                    cornerRadius = CornerRadius(14f, 14f),
                    style = Stroke(width = 3.dp.toPx()),
                )
            }

            if (tapFocusPoint != null) {
                drawCircle(
                    color = colors.accentPrimary.copy(alpha = 0.85f),
                    radius = 24.dp.toPx(),
                    center = tapFocusPoint,
                    style = Stroke(width = 2.dp.toPx()),
                )
            }
        }

        // Tappable live floating badges anchored over each tracked QR code
        val badgeWEstPx = with(density) { 176.dp.toPx() }
        val badgeHEstPx = with(density) { 54.dp.toPx() }
        val padPx = with(density) { 8.dp.toPx() }
        val topReservePx = with(density) { 56.dp.toPx() }
        val bottomReservePx = with(density) { 64.dp.toPx() }

        mappedRects.forEachIndexed { idx, (badge, rect) ->
            key(badge.payloadSha256) {
                val maxX = (containerSize.width - badgeWEstPx - padPx).coerceAtLeast(padPx)
                val maxY = (containerSize.height - badgeHEstPx - bottomReservePx).coerceAtLeast(topReservePx)
                val targetX = (rect.centerX() - badgeWEstPx * 0.5f).coerceIn(padPx, maxX)
                val preferredAbove = rect.top - badgeHEstPx - padPx
                val targetY = if (preferredAbove >= topReservePx) {
                    preferredAbove.coerceAtMost(maxY)
                } else {
                    (rect.bottom + padPx).coerceIn(topReservePx, maxY)
                }

                XRayFloatingBadge(
                    badge = badge,
                    testTag = "xray_badge_$idx",
                    onClick = { onBadgeTapped(badge) },
                    modifier = Modifier.offset {
                        IntOffset(targetX.roundToInt(), targetY.roundToInt())
                    },
                )
            }
        }

        // Overlap / nested sticker warning banner
        AnimatedVisibility(
            visible = frameState.hasOverlapOrNested,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 12.dp, start = 16.dp, end = 132.dp),
        ) {
            Surface(
                color = colors.maliciousContainer,
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.5.dp, colors.malicious),
                modifier = Modifier.testTag("xray_overlap_banner"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = colors.malicious,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.xray_overlap_banner),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.malicious,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        // Bottom X-Ray status HUD ("Preliminary · On-Device", code count, "?" help chip)
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, colors.border),
                modifier = Modifier
                    .weight(1f, fill = false)
                    .testTag("xray_hud_status"),
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = colors.accentPrimary,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = stringResource(R.string.preliminary_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.accentPrimary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                    val statusLine = when {
                        frameState.truncatedAtCap -> stringResource(
                            R.string.xray_cap_truncated,
                            MultiPassQrDecoder.MAX_CODES_PER_FRAME,
                            MultiPassQrDecoder.MAX_CODES_PER_FRAME,
                        )
                        frameState.badges.size > 1 -> stringResource(R.string.xray_multi_spaced_hint, frameState.badges.size)
                        frameState.badges.size == 1 -> stringResource(R.string.xray_single_hint)
                        else -> stringResource(R.string.xray_idle_hint)
                    }
                    Text(
                        text = statusLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Compact "?" help chip (48dp touch target)
            val helpCd = stringResource(R.string.help_chip_cd)
            Surface(
                onClick = onHelpClick,
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, colors.accentPrimary.copy(alpha = 0.75f)),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .semantics {
                        role = Role.Button
                        contentDescription = helpCd
                    }
                    .testTag("xray_help_chip"),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun XRayFloatingBadge(
    badge: LiveXRayBadge,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = QRShieldColors.current
    val (tierColor, tierBg, tierIcon, tierNameRes) = when (badge.verdict) {
        Verdict.SAFE -> Quad(colors.safe, colors.safeContainer, Icons.Rounded.VerifiedUser, R.string.verdict_safe)
        Verdict.RISKY -> Quad(colors.risky, colors.riskyContainer, Icons.Rounded.WarningAmber, R.string.verdict_risky)
        Verdict.HIGHLY_MALICIOUS -> Quad(colors.malicious, colors.maliciousContainer, Icons.Rounded.GppBad, R.string.verdict_malicious)
    }

    val tierName = stringResource(tierNameRes)
    val reasonText = stringResource(badge.reasonResId)
    val a11yCd = stringResource(R.string.xray_badge_cd, tierName, reasonText)

    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = colors.surface.copy(alpha = 0.94f),
        border = BorderStroke(1.5.dp, tierColor),
        shadowElevation = 6.dp,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .defaultMinSize(minWidth = 140.dp, minHeight = 48.dp)
            .widthIn(max = 196.dp)
            .semantics {
                role = Role.Button
                contentDescription = a11yCd
            }
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                color = tierBg,
                shape = CircleShape,
            ) {
                Icon(
                    imageVector = tierIcon,
                    contentDescription = null,
                    tint = tierColor,
                    modifier = Modifier
                        .padding(5.dp)
                        .size(16.dp),
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = reasonText,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "$tierName · ${badge.displayLabel}",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = tierColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private data class Quad<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D,
)
