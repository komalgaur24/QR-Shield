package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.detection.Verdict
import com.example.ui.theme.QRShieldColors
import kotlin.math.roundToInt

@Composable
fun RiskGauge(
    riskScore: Int,
    confidence: Double,
    verdict: Verdict,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = QRShieldColors.current
    var played by remember(riskScore) { mutableStateOf(false) }
    LaunchedEffect(riskScore) { played = true }

    val targetFraction = (riskScore / 100f).coerceIn(0f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = if (played || reducedMotion) targetFraction else 0f,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 850, easing = FastOutSlowInEasing),
        label = "gauge_fraction",
    )
    val animatedScore by animateIntAsState(
        targetValue = if (played || reducedMotion) riskScore else 0,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 850, easing = FastOutSlowInEasing),
        label = "gauge_score",
    )

    val verdictColor = when (verdict) {
        Verdict.SAFE -> colors.safe
        Verdict.RISKY -> colors.risky
        Verdict.HIGHLY_MALICIOUS -> colors.malicious
    }
    val verdictContainer = when (verdict) {
        Verdict.SAFE -> colors.safeContainer
        Verdict.RISKY -> colors.riskyContainer
        Verdict.HIGHLY_MALICIOUS -> colors.maliciousContainer
    }
    val verdictIcon = when (verdict) {
        Verdict.SAFE -> Icons.Rounded.CheckCircle
        Verdict.RISKY -> Icons.Rounded.WarningAmber
        Verdict.HIGHLY_MALICIOUS -> Icons.Rounded.Block
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = "Verdict ${verdict.label}, risk score $riskScore of 100, confidence ${(confidence * 100).roundToInt()} percent"
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(width = 220.dp, height = 122.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val strokeW = 16.dp.toPx()
                val arcSize = Size(size.width - strokeW, (size.width - strokeW))
                val topLeft = Offset(strokeW / 2f, strokeW / 2f)

                drawArc(
                    color = colors.border,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round),
                )

                drawArc(
                    brush = Brush.horizontalGradient(
                        listOf(colors.safe, colors.risky, colors.malicious),
                    ),
                    startAngle = 180f,
                    sweepAngle = 180f * animatedFraction,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round),
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "$animatedScore",
                    style = MaterialTheme.typography.displayLarge,
                    color = verdictColor,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "RISK SCORE / 100",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                color = verdictContainer,
                shape = MaterialTheme.shapes.small,
                border = androidx.compose.foundation.BorderStroke(1.dp, verdictColor.copy(alpha = 0.5f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = verdictIcon,
                        contentDescription = null,
                        tint = verdictColor,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = verdict.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = verdictColor,
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Surface(
                color = colors.surfaceElevated,
                shape = MaterialTheme.shapes.small,
                border = androidx.compose.foundation.BorderStroke(1.dp, colors.border),
            ) {
                Text(
                    text = "CONF ${(confidence * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textPrimary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
}
