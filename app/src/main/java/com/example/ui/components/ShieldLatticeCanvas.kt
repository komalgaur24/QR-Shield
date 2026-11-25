package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.detection.EvidenceFamily
import com.example.detection.FamilyScore
import com.example.detection.Verdict
import com.example.ui.theme.QRShieldColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * "The Shield & The Lattice" — interactive 3D-projected Shield, QR Lattice,
 * volumetric Scan Beam, Threat Particles, and 10-Family Orbiting Nodes.
 * Supports touch-drag 3D parallax tilt, node tap selection, and reduced-motion mode.
 */
@Composable
fun ShieldLatticeCanvas(
    verdict: Verdict?,
    riskScore: Int,
    familyScores: List<FamilyScore>,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    onFamilySelected: ((EvidenceFamily) -> Unit)? = null,
) {
    val colors = QRShieldColors.current
    val infinite = rememberInfiniteTransition(label = "shield_orbit")

    val phase by if (reducedMotion) {
        remember { mutableFloatStateOf(0.25f) }
    } else {
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
            label = "orbit_phase",
        )
    }

    val beamProgress by if (reducedMotion) {
        remember { mutableFloatStateOf(0.5f) }
    } else {
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "scan_beam",
        )
    }

    val shockwavePulse by if (reducedMotion) {
        remember { mutableFloatStateOf(0.4f) }
    } else {
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1900, easing = FastOutSlowInEasing), RepeatMode.Restart),
            label = "shockwave",
        )
    }

    var dragTiltX by remember { mutableFloatStateOf(0f) }
    var dragTiltY by remember { mutableFloatStateOf(0f) }
    val smoothTiltX by animateFloatAsState(dragTiltX, spring(stiffness = 220f), label = "tiltX")
    val smoothTiltY by animateFloatAsState(dragTiltY, spring(stiffness = 220f), label = "tiltY")

    val primaryColor = when (verdict) {
        Verdict.SAFE -> colors.safe
        Verdict.RISKY -> colors.risky
        Verdict.HIGHLY_MALICIOUS -> colors.malicious
        null -> colors.accentPrimary
    }
    val secondaryColor = when (verdict) {
        Verdict.SAFE -> colors.accentPrimary
        Verdict.RISKY -> Color(0xFFF97316)
        Verdict.HIGHLY_MALICIOUS -> Color(0xFFFB7185)
        null -> colors.accentSecondary
    }

    val a11ySummary = when (verdict) {
        null -> "QRShield 3D lattice idle and ready to scan"
        Verdict.SAFE -> "Shield state safe, risk score $riskScore out of 100"
        Verdict.RISKY -> "Shield state warning risky, risk score $riskScore out of 100"
        Verdict.HIGHLY_MALICIOUS -> "Shield state blocked malicious, risk score $riskScore out of 100"
    }

    val nodePositions = remember { Array(10) { Offset.Zero } }

    Box(modifier = modifier.semantics { contentDescription = a11ySummary }) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(reducedMotion) {
                    if (!reducedMotion) {
                        detectDragGestures(
                            onDragEnd = {
                                dragTiltX = 0f
                                dragTiltY = 0f
                            },
                            onDragCancel = {
                                dragTiltX = 0f
                                dragTiltY = 0f
                            },
                        ) { change, dragAmount ->
                            change.consume()
                            dragTiltX = (dragTiltX + dragAmount.x * 0.08f).coerceIn(-18f, 18f)
                            dragTiltY = (dragTiltY + dragAmount.y * 0.08f).coerceIn(-14f, 14f)
                        }
                    }
                }
                .pointerInput(onFamilySelected, familyScores) {
                    if (onFamilySelected != null) {
                        detectTapGestures { tapOffset ->
                            val families = EvidenceFamily.entries
                            var closestIdx = -1
                            var bestDist = Float.MAX_VALUE
                            nodePositions.forEachIndexed { idx, pos ->
                                val dx = tapOffset.x - pos.x
                                val dy = tapOffset.y - pos.y
                                val d = sqrt(dx * dx + dy * dy)
                                if (d < 46f && d < bestDist) {
                                    bestDist = d
                                    closestIdx = idx
                                }
                            }
                            if (closestIdx in families.indices) {
                                onFamilySelected(families[closestIdx])
                            }
                        }
                    }
                }
        ) {
            val w = size.width
            val h = size.height
            val cx = w * 0.5f + smoothTiltX * 1.4f
            val cy = h * 0.5f + smoothTiltY * 1.1f
            val radius = minOf(w, h) * 0.36f

            // Ambient radial glow behind shield
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(primaryColor.copy(alpha = if (colors.isDark) 0.28f else 0.16f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = radius * 2.1f,
                ),
                center = Offset(cx, cy),
                radius = radius * 2.1f,
            )

            // Shockwave or calm pulse ring
            val ringRadius = radius * (1.05f + shockwavePulse * 0.55f)
            val ringAlpha = (1f - shockwavePulse) * if (verdict == Verdict.HIGHLY_MALICIOUS) 0.65f else 0.32f
            drawCircle(
                color = primaryColor.copy(alpha = ringAlpha),
                radius = ringRadius,
                center = Offset(cx, cy),
                style = Stroke(width = if (verdict == Verdict.HIGHLY_MALICIOUS) 3.5f else 2f),
            )

            // 11x11 stylized QR Lattice inside/around center
            drawQrLattice(
                cx = cx,
                cy = cy,
                latticeSize = radius * 1.18f,
                verdict = verdict,
                beamProgress = beamProgress,
                shockwavePulse = shockwavePulse,
                primaryColor = primaryColor,
                secondaryColor = secondaryColor,
                tiltX = smoothTiltX,
                tiltY = smoothTiltY,
            )

            // 3D Bevelled Hexagonal Shield Frame
            drawHexShield(
                cx = cx,
                cy = cy,
                r = radius,
                tiltX = smoothTiltX,
                tiltY = smoothTiltY,
                verdict = verdict,
                primaryColor = primaryColor,
                secondaryColor = secondaryColor,
                isDark = colors.isDark,
            )

            // 10 Orbiting Evidence Family Nodes
            val families = EvidenceFamily.entries
            val orbitRx = minOf(w, h) * 0.43f
            val orbitRy = minOf(w, h) * 0.37f
            families.forEachIndexed { idx, fam ->
                val angle = phase * 0.5f + (idx.toFloat() / families.size) * (2f * PI.toFloat())
                val nx = cx + cos(angle) * orbitRx + smoothTiltX * 0.8f
                val ny = cy + sin(angle) * orbitRy * 0.86f + smoothTiltY * 0.6f
                nodePositions[idx] = Offset(nx, ny)

                val fProb = familyScores.firstOrNull { it.family == fam.name }?.probability ?: 0.0
                val nodeColor = when {
                    fProb >= 0.65 -> colors.malicious
                    fProb >= 0.30 -> colors.risky
                    verdict == Verdict.SAFE -> colors.safe
                    else -> colors.accentPrimary
                }
                val nodeRadius = (7f + (fProb.toFloat() * 8f))

                // Connection spoke
                drawLine(
                    color = nodeColor.copy(alpha = 0.14f + (fProb.toFloat() * 0.3f)),
                    start = Offset(cx, cy),
                    end = Offset(nx, ny),
                    strokeWidth = 1.4f,
                    pathEffect = if (fProb < 0.3) PathEffect.dashPathEffect(floatArrayOf(6f, 8f)) else null,
                )
                // Outer halo
                if (fProb >= 0.30) {
                    drawCircle(
                        color = nodeColor.copy(alpha = 0.25f),
                        radius = nodeRadius * 1.9f,
                        center = Offset(nx, ny),
                    )
                }
                drawCircle(
                    color = nodeColor,
                    radius = nodeRadius,
                    center = Offset(nx, ny),
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.8f),
                    radius = nodeRadius * 0.36f,
                    center = Offset(nx, ny),
                )
            }

            // Threat Particles repelled on BLOCK or drifting gently when SAFE/IDLE
            val particleCount = if (reducedMotion) 10 else 24
            for (i in 0 until particleCount) {
                val pAngle = (i * 137.5f * PI.toFloat() / 180f) + phase * 0.35f
                val distFactor = if (verdict == Verdict.HIGHLY_MALICIOUS) {
                    1.15f + ((shockwavePulse + i * 0.13f) % 1f) * 0.55f
                } else {
                    1.08f + 0.18f * sin(phase + i)
                }
                val px = cx + cos(pAngle) * radius * distFactor
                val py = cy + sin(pAngle) * radius * distFactor * 0.88f
                val pColor = if (i % 2 == 0) primaryColor else secondaryColor
                drawCircle(
                    color = pColor.copy(alpha = 0.55f),
                    radius = if (verdict == Verdict.HIGHLY_MALICIOUS) 3.4f else 2.2f,
                    center = Offset(px, py),
                )
            }
        }
    }
}

private fun DrawScope.drawQrLattice(
    cx: Float,
    cy: Float,
    latticeSize: Float,
    verdict: Verdict?,
    beamProgress: Float,
    shockwavePulse: Float,
    primaryColor: Color,
    secondaryColor: Color,
    tiltX: Float,
    tiltY: Float,
) {
    val grid = 11
    val cell = latticeSize / grid
    val startX = cx - latticeSize * 0.5f + tiltX * 0.45f
    val startY = cy - latticeSize * 0.5f + tiltY * 0.45f
    val beamY = startY + beamProgress * latticeSize

    for (row in 0 until grid) {
        for (col in 0 until grid) {
            val isFinder = (row < 3 && col < 3) || (row < 3 && col >= grid - 3) || (row >= grid - 3 && col < 3)
            val isDataModule = ((row * 31 + col * 17) % 5) < 2
            if (!isFinder && !isDataModule) continue

            val moduleCy = startY + (row + 0.5f) * cell
            val moduleCx = startX + (col + 0.5f) * cell

            // Fragmentation offset for HIGHLY_MALICIOUS
            var dx = 0f
            var dy = 0f
            if (verdict == Verdict.HIGHLY_MALICIOUS && !isFinder) {
                val vx = moduleCx - cx
                val vy = moduleCy - cy
                val push = 0.18f + shockwavePulse * 0.16f
                dx = vx * push
                dy = vy * push
            }

            val distToBeam = kotlin.math.abs(moduleCy - beamY)
            val beamLit = (1f - (distToBeam / (cell * 2.2f)).coerceIn(0f, 1f))
            val alpha = if (isFinder) {
                0.78f
            } else {
                0.24f + beamLit * 0.55f
            }

            val moduleColor = if (isFinder) primaryColor else secondaryColor
            val pad = cell * 0.16f
            drawRoundRect(
                color = moduleColor.copy(alpha = alpha.coerceIn(0.1f, 0.9f)),
                topLeft = Offset(startX + col * cell + pad + dx, startY + row * cell + pad + dy),
                size = Size(cell - pad * 2f, cell - pad * 2f),
                cornerRadius = CornerRadius(3f, 3f),
            )
        }
    }

    // Sweeping Scan Beam
    drawLine(
        brush = Brush.horizontalGradient(
            listOf(Color.Transparent, primaryColor, Color.White.copy(alpha = 0.9f), primaryColor, Color.Transparent),
            startX = startX - 18f,
            endX = startX + latticeSize + 18f,
        ),
        start = Offset(startX - 14f, beamY),
        end = Offset(startX + latticeSize + 14f, beamY),
        strokeWidth = 3.2f,
        cap = StrokeCap.Round,
    )
}

private fun DrawScope.drawHexShield(
    cx: Float,
    cy: Float,
    r: Float,
    tiltX: Float,
    tiltY: Float,
    verdict: Verdict?,
    primaryColor: Color,
    secondaryColor: Color,
    isDark: Boolean,
) {
    val shieldPath = Path().apply {
        val topY = cy - r * 1.02f + tiltY * 0.3f
        val shoulderY = cy - r * 0.56f + tiltY * 0.2f
        val waistY = cy + r * 0.24f
        val tipY = cy + r * 1.06f - tiltY * 0.2f
        val halfW = r * 0.88f

        moveTo(cx, topY)
        lineTo(cx + halfW, shoulderY)
        lineTo(cx + halfW * 0.92f, waistY)
        lineTo(cx, tipY)
        lineTo(cx - halfW * 0.92f, waistY)
        lineTo(cx - halfW, shoulderY)
        close()
    }

    // Translucent glass fill
    drawPath(
        path = shieldPath,
        brush = Brush.linearGradient(
            colors = listOf(
                primaryColor.copy(alpha = if (isDark) 0.18f else 0.11f),
                secondaryColor.copy(alpha = if (isDark) 0.10f else 0.06f),
            ),
            start = Offset(cx - r, cy - r),
            end = Offset(cx + r, cy + r),
        ),
    )

    // Bevelled glowing outline
    drawPath(
        path = shieldPath,
        brush = Brush.linearGradient(
            colors = listOf(primaryColor, secondaryColor, primaryColor),
            start = Offset(cx - r, cy - r),
            end = Offset(cx + r, cy + r),
        ),
        style = Stroke(width = 4.2f, join = StrokeJoin.Round, cap = StrokeCap.Round),
    )

    // Hairline fracture cracks in RISKY or HIGHLY_MALICIOUS state
    if (verdict == Verdict.RISKY || verdict == Verdict.HIGHLY_MALICIOUS) {
        val crackPath = Path().apply {
            moveTo(cx - r * 0.32f, cy - r * 0.45f)
            lineTo(cx - r * 0.08f, cy - r * 0.14f)
            lineTo(cx - r * 0.22f, cy + r * 0.12f)
            lineTo(cx + r * 0.06f, cy + r * 0.42f)
            if (verdict == Verdict.HIGHLY_MALICIOUS) {
                moveTo(cx + r * 0.34f, cy - r * 0.28f)
                lineTo(cx + r * 0.12f, cy + r * 0.04f)
                lineTo(cx + r * 0.28f, cy + r * 0.30f)
            }
        }
        drawPath(
            path = crackPath,
            color = primaryColor.copy(alpha = 0.85f),
            style = Stroke(width = 2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}
