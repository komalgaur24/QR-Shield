package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.detection.FamilyScore
import com.example.ui.theme.QRShieldColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun FamilyRadarChart(
    familyScores: List<FamilyScore>,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val colors = QRShieldColors.current
    if (familyScores.isEmpty()) return

    val summaryDesc = familyScores.joinToString(", ") {
        "${it.shortLabel}: ${(it.probability * 100).roundToInt()} percent"
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = "10-Family Risk Radar: $summaryDesc" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(
            modifier = Modifier
                .size(165.dp)
                .padding(8.dp)
        ) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val maxR = minOf(cx, cy) * 0.88f
            val n = familyScores.size

            // Concentric radar rings
            for (ring in 1..3) {
                val r = maxR * (ring / 3f)
                val ringPath = Path()
                for (i in 0 until n) {
                    val angle = (-PI / 2.0 + i * (2.0 * PI / n)).toFloat()
                    val px = cx + cos(angle) * r
                    val py = cy + sin(angle) * r
                    if (i == 0) ringPath.moveTo(px, py) else ringPath.lineTo(px, py)
                }
                ringPath.close()
                drawPath(ringPath, color = colors.border, style = Stroke(width = 1.4f))
            }

            // Spokes
            for (i in 0 until n) {
                val angle = (-PI / 2.0 + i * (2.0 * PI / n)).toFloat()
                drawLine(
                    color = colors.border,
                    start = Offset(cx, cy),
                    end = Offset(cx + cos(angle) * maxR, cy + sin(angle) * maxR),
                    strokeWidth = 1f,
                )
            }

            // Risk polygon
            val polyPath = Path()
            familyScores.forEachIndexed { i, fs ->
                val angle = (-PI / 2.0 + i * (2.0 * PI / n)).toFloat()
                val valR = maxR * (0.12f + fs.probability.toFloat() * 0.88f)
                val px = cx + cos(angle) * valR
                val py = cy + sin(angle) * valR
                if (i == 0) polyPath.moveTo(px, py) else polyPath.lineTo(px, py)
            }
            polyPath.close()
            drawPath(polyPath, color = accentColor.copy(alpha = 0.25f))
            drawPath(polyPath, color = accentColor, style = Stroke(width = 3f))

            // Vertices
            familyScores.forEachIndexed { i, fs ->
                val angle = (-PI / 2.0 + i * (2.0 * PI / n)).toFloat()
                val valR = maxR * (0.12f + fs.probability.toFloat() * 0.88f)
                val px = cx + cos(angle) * valR
                val py = cy + sin(angle) * valR
                drawCircle(
                    color = if (fs.probability >= 0.5) colors.malicious else accentColor,
                    radius = if (fs.probability > 0.05) 5f else 3f,
                    center = Offset(px, py),
                )
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            familyScores.filter { it.probability > 0.0 }.ifEmpty { familyScores.take(4) }.take(5).forEach { fs ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = fs.shortLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${(fs.probability * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = when {
                            fs.probability >= 0.65 -> colors.malicious
                            fs.probability >= 0.30 -> colors.risky
                            else -> colors.textPrimary
                        },
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Noisy-OR fusion across 10 families [39]",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted,
            )
        }
    }
}
