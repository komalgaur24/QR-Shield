package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.QRShieldColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Purely decorative QRShield crest featuring concentric hexagonal shield rings
 * and a stylized 3x3 QR finder lattice emblem. Respects Reduced Motion.
 */
@Composable
fun SecurityCrestEmblem(
    reducedMotion: Boolean,
    accent: Color = QRShieldColors.current.accentPrimary,
    size: Dp = 46.dp,
    modifier: Modifier = Modifier,
) {
    val colors = QRShieldColors.current
    val infinite = rememberInfiniteTransition(label = "crest_pulse")
    val pulse by if (reducedMotion) {
        remember { mutableFloatStateOf(0.5f) }
    } else {
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(2400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "crest_alpha",
        )
    }

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            val cx = w * 0.5f
            val cy = h * 0.5f
            val r = minOf(w, h) * 0.44f

            // Ambient radial halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.18f + pulse * 0.14f),
                        Color.Transparent,
                    ),
                    center = Offset(cx, cy),
                    radius = r * 1.35f,
                ),
                center = Offset(cx, cy),
                radius = r * 1.35f,
            )

            // Outer hexagonal shield perimeter
            val hex = Path().apply {
                for (i in 0 until 6) {
                    val angle = (i * 60f - 90f) * (PI / 180.0)
                    val px = cx + (cos(angle) * r).toFloat()
                    val py = cy + (sin(angle) * r).toFloat()
                    if (i == 0) moveTo(px, py) else lineTo(px, py)
                }
                close()
            }
            drawPath(
                path = hex,
                brush = Brush.linearGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.18f),
                        colors.accentSecondary.copy(alpha = 0.10f),
                    ),
                ),
            )
            drawPath(
                path = hex,
                brush = Brush.linearGradient(
                    colors = listOf(accent, colors.accentSecondary),
                ),
                style = Stroke(width = 2.2f, join = StrokeJoin.Round, cap = StrokeCap.Round),
            )

            // Inner stylized 3x3 micro QR finder motif
            val cell = r * 0.25f
            val startX = cx - cell * 1.5f
            val startY = cy - cell * 1.5f
            val pattern = booleanArrayOf(
                true, true, false,
                true, false, true,
                false, true, true,
            )
            for (row in 0 until 3) {
                for (col in 0 until 3) {
                    if (!pattern[row * 3 + col]) continue
                    val pad = cell * 0.16f
                    drawRoundRect(
                        color = if (row == 1 && col == 2) colors.accentSecondary else accent,
                        topLeft = Offset(startX + col * cell + pad, startY + row * cell + pad),
                        size = Size(cell - pad * 2f, cell - pad * 2f),
                        cornerRadius = CornerRadius(2.5f, 2.5f),
                    )
                }
            }
        }
    }
}

/**
 * Clean ornamental QRShield header banner card for consumer-facing screens.
 * Displays decorative lattice/crest visual without exposing backend metrics or keys.
 */
@Composable
fun QRShieldHeroRibbon(
    title: String,
    subtitle: String,
    reducedMotion: Boolean,
    badgeLabel: String? = null,
    accent: Color = QRShieldColors.current.accentPrimary,
    modifier: Modifier = Modifier,
) {
    val colors = QRShieldColors.current
    Surface(
        color = colors.surface,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.36f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("qrshield_hero_ribbon"),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            // Subtle corner QR lattice accent on the trailing edge
            Canvas(
                modifier = Modifier
                    .matchParentSize(),
            ) {
                val cell = 6.dp.toPx()
                val cols = 5
                val rows = 4
                val originX = size.width - (cols * cell) - 12.dp.toPx()
                val originY = 8.dp.toPx()
                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        if ((r + c) % 2 == 0) {
                            drawRoundRect(
                                color = accent.copy(alpha = 0.08f + (c * 0.02f)),
                                topLeft = Offset(originX + c * cell, originY + r * cell),
                                size = Size(cell * 0.72f, cell * 0.72f),
                                cornerRadius = CornerRadius(2f, 2f),
                            )
                        }
                    }
                }
                drawLine(
                    brush = Brush.horizontalGradient(
                        listOf(accent.copy(alpha = 0.75f), colors.accentSecondary.copy(alpha = 0.35f), Color.Transparent)
                    ),
                    start = Offset(0f, size.height - 1.5f),
                    end = Offset(size.width, size.height - 1.5f),
                    strokeWidth = 2f,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SecurityCrestEmblem(
                    reducedMotion = reducedMotion,
                    accent = accent,
                    size = 44.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (!badgeLabel.isNullOrBlank()) {
                            Surface(
                                color = accent.copy(alpha = 0.14f),
                                shape = MaterialTheme.shapes.extraSmall,
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.38f)),
                            ) {
                                Text(
                                    text = badgeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                    )
                }
            }
        }
    }
}

/**
 * Decorative hexagonal security divider between sections.
 */
@Composable
fun ShieldLatticeDivider(
    accent: Color = QRShieldColors.current.accentPrimary,
    modifier: Modifier = Modifier,
) {
    val colors = QRShieldColors.current
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(14.dp),
    ) {
        val cy = size.height * 0.5f
        val cx = size.width * 0.5f
        val gap = 16.dp.toPx()

        drawLine(
            brush = Brush.horizontalGradient(
                listOf(Color.Transparent, colors.border, accent.copy(alpha = 0.5f))
            ),
            start = Offset(0f, cy),
            end = Offset(cx - gap, cy),
            strokeWidth = 1.2f,
        )
        drawLine(
            brush = Brush.horizontalGradient(
                listOf(accent.copy(alpha = 0.5f), colors.border, Color.Transparent)
            ),
            start = Offset(cx + gap, cy),
            end = Offset(size.width, cy),
            strokeWidth = 1.2f,
        )

        val d = 4.dp.toPx()
        val diamond = Path().apply {
            moveTo(cx, cy - d)
            lineTo(cx + d, cy)
            lineTo(cx, cy + d)
            lineTo(cx - d, cy)
            close()
        }
        drawPath(diamond, color = accent.copy(alpha = 0.7f))
        drawCircle(color = colors.accentSecondary.copy(alpha = 0.55f), radius = 2.dp.toPx(), center = Offset(cx - gap * 0.55f, cy))
        drawCircle(color = colors.accentSecondary.copy(alpha = 0.55f), radius = 2.dp.toPx(), center = Offset(cx + gap * 0.55f, cy))
    }
}
