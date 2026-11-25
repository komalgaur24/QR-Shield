package com.example.ui.components

import android.graphics.Rect
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.ui.theme.QRShieldColors

/**
 * Subtle Obsidian/Daylight security lattice background grid.
 */
@Composable
fun AtmosphericGridBackground(modifier: Modifier = Modifier) {
    val colors = QRShieldColors.current
    Canvas(modifier = modifier.fillMaxSize()) {
        val step = 36.dp.toPx()
        var x = 0f
        while (x < size.width) {
            drawLine(
                color = colors.gridLine,
                start = Offset(x, 0f),
                end = Offset(x, size.height),
                strokeWidth = 1f,
            )
            x += step
        }
        var y = 0f
        while (y < size.height) {
            drawLine(
                color = colors.gridLine,
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1f,
            )
            y += step
        }
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(colors.accentPrimary.copy(alpha = if (colors.isDark) 0.14f else 0.08f), Color.Transparent),
                center = Offset(size.width * 0.5f, size.height * 0.18f),
                radius = size.width * 0.75f,
            ),
            center = Offset(size.width * 0.5f, size.height * 0.18f),
            radius = size.width * 0.75f,
        )
    }
}

/**
 * Camera viewfinder corner-bracket reticle, sweeping laser beam,
 * and live ML Kit bounding box overlays.
 */
@Composable
fun QrViewfinderOverlay(
    detectedBoxes: List<Rect>,
    reducedMotion: Boolean,
    tapFocusPoint: Offset?,
    modifier: Modifier = Modifier,
) {
    val colors = QRShieldColors.current
    val infinite = rememberInfiniteTransition(label = "viewfinder_beam")
    val scanProgress by if (reducedMotion) {
        remember { mutableFloatStateOf(0.5f) }
    } else {
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(2100, easing = LinearEasing), RepeatMode.Reverse),
            label = "beam_y",
        )
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val boxSide = minOf(size.width, size.height) * 0.68f
        val left = (size.width - boxSide) / 2f
        val top = (size.height - boxSide) / 2f
        val right = left + boxSide
        val bottom = top + boxSide
        val bracketLen = 34.dp.toPx()
        val strokeW = 4.dp.toPx()

        val bracketColor = if (detectedBoxes.size > 1) colors.risky else colors.accentPrimary

        // Subtle darkened scrim outside viewfinder
        drawRect(color = Color.Black.copy(alpha = 0.28f), topLeft = Offset.Zero, size = Size(size.width, top))
        drawRect(color = Color.Black.copy(alpha = 0.28f), topLeft = Offset(0f, bottom), size = Size(size.width, size.height - bottom))
        drawRect(color = Color.Black.copy(alpha = 0.28f), topLeft = Offset(0f, top), size = Size(left, boxSide))
        drawRect(color = Color.Black.copy(alpha = 0.28f), topLeft = Offset(right, top), size = Size(size.width - right, boxSide))

        // Corner brackets (QR Finder Reticle)
        // Top-left
        drawLine(bracketColor, Offset(left, top), Offset(left + bracketLen, top), strokeW, cap = StrokeCap.Round)
        drawLine(bracketColor, Offset(left, top), Offset(left, top + bracketLen), strokeW, cap = StrokeCap.Round)
        // Top-right
        drawLine(bracketColor, Offset(right, top), Offset(right - bracketLen, top), strokeW, cap = StrokeCap.Round)
        drawLine(bracketColor, Offset(right, top), Offset(right, top + bracketLen), strokeW, cap = StrokeCap.Round)
        // Bottom-left
        drawLine(bracketColor, Offset(left, bottom), Offset(left + bracketLen, bottom), strokeW, cap = StrokeCap.Round)
        drawLine(bracketColor, Offset(left, bottom), Offset(left, bottom - bracketLen), strokeW, cap = StrokeCap.Round)
        // Bottom-right
        drawLine(bracketColor, Offset(right, bottom), Offset(right - bracketLen, bottom), strokeW, cap = StrokeCap.Round)
        drawLine(bracketColor, Offset(right, bottom), Offset(right, bottom - bracketLen), strokeW, cap = StrokeCap.Round)

        // Sweeping scan beam inside viewfinder
        val beamY = top + 12.dp.toPx() + (boxSide - 24.dp.toPx()) * scanProgress
        drawLine(
            brush = Brush.horizontalGradient(
                listOf(Color.Transparent, bracketColor, Color.White, bracketColor, Color.Transparent),
                startX = left,
                endX = right,
            ),
            start = Offset(left + 8.dp.toPx(), beamY),
            end = Offset(right - 8.dp.toPx(), beamY),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round,
        )

        // Live detected QR bounding boxes from ML Kit
        detectedBoxes.forEach { rect ->
            drawRoundRect(
                color = if (detectedBoxes.size > 1) colors.risky else colors.safe,
                topLeft = Offset(rect.left.toFloat(), rect.top.toFloat()),
                size = Size(rect.width().toFloat(), rect.height().toFloat()),
                cornerRadius = CornerRadius(12f, 12f),
                style = Stroke(width = 3.dp.toPx()),
            )
        }

        // Tap-to-focus reticle ring
        if (tapFocusPoint != null) {
            drawCircle(
                color = colors.accentPrimary.copy(alpha = 0.85f),
                radius = 24.dp.toPx(),
                center = tapFocusPoint,
                style = Stroke(width = 2.dp.toPx()),
            )
        }
    }
}
