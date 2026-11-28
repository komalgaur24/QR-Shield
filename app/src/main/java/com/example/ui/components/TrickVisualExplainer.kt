package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.detection.TrickDiagramKind
import com.example.ui.theme.QRShieldColors

@Composable
fun TrickVisualExplainer(
    kind: TrickDiagramKind,
    isHindi: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = QRShieldColors.current
    val copy = diagramCopy(kind, isHindi)
    val a11yDescription = "${copy.header}: 1) ${copy.panel1Label}. 2) ${copy.panel2Label}. 3) ${copy.panel3Label}."

    Surface(
        color = colors.surfaceElevated,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, colors.border),
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = a11yDescription }
            .testTag("trick_3panel_diagram"),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = copy.header,
                style = MaterialTheme.typography.labelLarge,
                color = colors.accentPrimary,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ExplainerPanel(
                    stepNum = "1",
                    stepTitle = if (isHindi) "क्या दिखता है" else "What you see",
                    caption = copy.panel1Label,
                    accent = colors.accentPrimary,
                    modifier = Modifier.weight(1f),
                ) {
                    DrawPanelOneShape(
                        kind = kind,
                        accent = colors.accentPrimary,
                        safe = colors.safe,
                        risky = colors.risky,
                        blocked = colors.malicious,
                        muted = colors.textMuted,
                    )
                }

                ExplainerPanel(
                    stepNum = "2",
                    stepTitle = if (isHindi) "छिपी चाल" else "Hidden trick",
                    caption = copy.panel2Label,
                    accent = copy.midAccent(colors.safe, colors.risky, colors.malicious, colors.accentSecondary),
                    modifier = Modifier.weight(1f),
                ) {
                    DrawPanelTwoShape(
                        kind = kind,
                        accent = colors.accentPrimary,
                        safe = colors.safe,
                        risky = colors.risky,
                        blocked = colors.malicious,
                        muted = colors.textMuted,
                    )
                }

                ExplainerPanel(
                    stepNum = "3",
                    stepTitle = if (isHindi) "असली असर" else "Outcome",
                    caption = copy.panel3Label,
                    accent = copy.endAccent(colors.safe, colors.risky, colors.malicious),
                    modifier = Modifier.weight(1f),
                ) {
                    DrawPanelThreeShape(
                        kind = kind,
                        safe = colors.safe,
                        risky = colors.risky,
                        blocked = colors.malicious,
                    )
                }
            }
        }
    }
}

@Composable
private fun ExplainerPanel(
    stepNum: String,
    stepTitle: String,
    caption: String,
    accent: Color,
    modifier: Modifier = Modifier,
    drawContent: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit,
) {
    val colors = QRShieldColors.current
    Surface(
        color = colors.surface,
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.28f)),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "$stepNum. $stepTitle",
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
            ) {
                drawContent()
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = caption,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPanelFrameBase(
    w: Float,
    h: Float,
    color: Color,
) {
    drawRoundRect(
        color = color.copy(alpha = 0.14f),
        topLeft = Offset(w * 0.12f, h * 0.12f),
        size = Size(w * 0.76f, h * 0.76f),
        cornerRadius = CornerRadius(10f, 10f),
    )
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.DrawPanelOneShape(
    kind: TrickDiagramKind,
    accent: Color,
    safe: Color,
    risky: Color,
    blocked: Color,
    muted: Color,
) {
    val w = size.width
    val h = size.height
    drawPanelFrameBase(w, h, accent)
    // QR card icon made of 3 finder squares + decoy/clean bars
    val qrSize = minOf(w, h) * 0.56f
    val left = (w - qrSize) / 2f
    val top = (h - qrSize) / 2f
    val finder = qrSize * 0.34f
    val dotColor = when (kind) {
        TrickDiagramKind.SAFE_SHIELD, TrickDiagramKind.ODD_LOOKING_SAFE -> safe
        TrickDiagramKind.SHORT_LINK, TrickDiagramKind.UNENCRYPTED_OR_PAYMENT -> risky
        else -> blocked
    }
    drawRoundRect(
        color = accent,
        topLeft = Offset(left, top),
        size = Size(finder, finder),
        cornerRadius = CornerRadius(4f, 4f),
        style = Stroke(width = 3f),
    )
    drawRoundRect(
        color = accent,
        topLeft = Offset(left + qrSize - finder, top),
        size = Size(finder, finder),
        cornerRadius = CornerRadius(4f, 4f),
        style = Stroke(width = 3f),
    )
    drawRoundRect(
        color = accent,
        topLeft = Offset(left, top + qrSize - finder),
        size = Size(finder, finder),
        cornerRadius = CornerRadius(4f, 4f),
        style = Stroke(width = 3f),
    )
    // Link/badge bar across bottom
    drawRoundRect(
        color = dotColor.copy(alpha = 0.75f),
        topLeft = Offset(left + finder + 4f, top + qrSize - finder * 0.6f),
        size = Size(qrSize - finder - 4f, finder * 0.55f),
        cornerRadius = CornerRadius(4f, 4f),
    )
    drawLine(
        color = muted.copy(alpha = 0.4f),
        start = Offset(w * 0.86f, h * 0.5f),
        end = Offset(w * 0.96f, h * 0.5f),
        strokeWidth = 3f,
        cap = StrokeCap.Round,
    )
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.DrawPanelTwoShape(
    kind: TrickDiagramKind,
    accent: Color,
    safe: Color,
    risky: Color,
    blocked: Color,
    muted: Color,
) {
    val w = size.width
    val h = size.height
    when (kind) {
        TrickDiagramKind.LOOKALIKE_LETTERS -> {
            // Left circle (real letter) vs Right magnified dashed circle (fake script glyph)
            drawCircle(
                color = safe.copy(alpha = 0.2f),
                radius = h * 0.30f,
                center = Offset(w * 0.30f, h * 0.50f),
            )
            drawCircle(
                color = safe,
                radius = h * 0.30f,
                center = Offset(w * 0.30f, h * 0.50f),
                style = Stroke(width = 3f),
            )
            drawCircle(
                color = blocked.copy(alpha = 0.25f),
                radius = h * 0.34f,
                center = Offset(w * 0.70f, h * 0.50f),
            )
            drawCircle(
                color = blocked,
                radius = h * 0.34f,
                center = Offset(w * 0.70f, h * 0.50f),
                style = Stroke(width = 3.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 5f))),
            )
            // Not-equal slash bar
            drawLine(
                color = blocked,
                start = Offset(w * 0.44f, h * 0.24f),
                end = Offset(w * 0.56f, h * 0.76f),
                strokeWidth = 4f,
                cap = StrokeCap.Round,
            )
        }
        TrickDiagramKind.AT_TRICK -> {
            // [Decoy] --skip--> @ [REAL HOST]
            drawRoundRect(
                color = muted.copy(alpha = 0.30f),
                topLeft = Offset(w * 0.06f, h * 0.34f),
                size = Size(w * 0.32f, h * 0.32f),
                cornerRadius = CornerRadius(6f, 6f),
            )
            drawLine(
                color = muted,
                start = Offset(w * 0.08f, h * 0.34f),
                end = Offset(w * 0.36f, h * 0.66f),
                strokeWidth = 3f,
            )
            drawCircle(
                color = risky,
                radius = h * 0.14f,
                center = Offset(w * 0.49f, h * 0.50f),
            )
            drawRoundRect(
                color = blocked,
                topLeft = Offset(w * 0.61f, h * 0.28f),
                size = Size(w * 0.33f, h * 0.44f),
                cornerRadius = CornerRadius(6f, 6f),
            )
        }
        TrickDiagramKind.BRAND_SUBDOMAIN -> {
            // Three chained blocks emphasizing the rightmost true owner
            drawRoundRect(
                color = accent.copy(alpha = 0.35f),
                topLeft = Offset(w * 0.05f, h * 0.36f),
                size = Size(w * 0.26f, h * 0.28f),
                cornerRadius = CornerRadius(5f, 5f),
            )
            drawRoundRect(
                color = risky.copy(alpha = 0.45f),
                topLeft = Offset(w * 0.36f, h * 0.36f),
                size = Size(w * 0.24f, h * 0.28f),
                cornerRadius = CornerRadius(5f, 5f),
            )
            drawRoundRect(
                color = blocked,
                topLeft = Offset(w * 0.65f, h * 0.26f),
                size = Size(w * 0.30f, h * 0.48f),
                cornerRadius = CornerRadius(7f, 7f),
            )
        }
        TrickDiagramKind.SHORT_LINK -> {
            // Dashed hidden redirect hop to mystery box
            drawRoundRect(
                color = accent.copy(alpha = 0.35f),
                topLeft = Offset(w * 0.08f, h * 0.35f),
                size = Size(w * 0.26f, h * 0.30f),
                cornerRadius = CornerRadius(6f, 6f),
            )
            drawLine(
                color = risky,
                start = Offset(w * 0.36f, h * 0.50f),
                end = Offset(w * 0.62f, h * 0.50f),
                strokeWidth = 4f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 7f)),
            )
            drawRoundRect(
                color = risky,
                topLeft = Offset(w * 0.64f, h * 0.26f),
                size = Size(w * 0.28f, h * 0.48f),
                cornerRadius = CornerRadius(8f, 8f),
                style = Stroke(width = 4f),
            )
        }
        TrickDiagramKind.APK_DOWNLOAD -> {
            // Bypass store barrier downward arrow into package square
            drawRoundRect(
                color = safe.copy(alpha = 0.3f),
                topLeft = Offset(w * 0.14f, h * 0.16f),
                size = Size(w * 0.72f, h * 0.20f),
                cornerRadius = CornerRadius(5f, 5f),
            )
            drawLine(
                color = blocked,
                start = Offset(w * 0.50f, h * 0.22f),
                end = Offset(w * 0.50f, h * 0.68f),
                strokeWidth = 5f,
                cap = StrokeCap.Round,
            )
            drawRoundRect(
                color = blocked,
                topLeft = Offset(w * 0.34f, h * 0.56f),
                size = Size(w * 0.32f, h * 0.32f),
                cornerRadius = CornerRadius(6f, 6f),
            )
        }
        TrickDiagramKind.ODD_LOOKING_SAFE -> {
            // Long query tail pointing cleanly into verified anchor block
            drawRoundRect(
                color = safe,
                topLeft = Offset(w * 0.10f, h * 0.30f),
                size = Size(w * 0.36f, h * 0.40f),
                cornerRadius = CornerRadius(7f, 7f),
            )
            drawLine(
                color = muted,
                start = Offset(w * 0.52f, h * 0.42f),
                end = Offset(w * 0.90f, h * 0.42f),
                strokeWidth = 4f,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = muted.copy(alpha = 0.6f),
                start = Offset(w * 0.52f, h * 0.60f),
                end = Offset(w * 0.82f, h * 0.60f),
                strokeWidth = 4f,
                cap = StrokeCap.Round,
            )
        }
        TrickDiagramKind.UNENCRYPTED_OR_PAYMENT, TrickDiagramKind.SAFE_SHIELD -> {
            val ringColor = if (kind == TrickDiagramKind.SAFE_SHIELD) safe else risky
            drawCircle(
                color = ringColor.copy(alpha = 0.2f),
                radius = h * 0.34f,
                center = Offset(w * 0.50f, h * 0.50f),
            )
            drawCircle(
                color = ringColor,
                radius = h * 0.34f,
                center = Offset(w * 0.50f, h * 0.50f),
                style = Stroke(width = 4f),
            )
            if (kind != TrickDiagramKind.SAFE_SHIELD) {
                drawLine(
                    color = blocked,
                    start = Offset(w * 0.38f, h * 0.32f),
                    end = Offset(w * 0.62f, h * 0.68f),
                    strokeWidth = 4f,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.DrawPanelThreeShape(
    kind: TrickDiagramKind,
    safe: Color,
    risky: Color,
    blocked: Color,
) {
    val w = size.width
    val h = size.height
    val cx = w / 2f
    val cy = h / 2f
    val r = minOf(w, h) * 0.36f

    when (kind) {
        TrickDiagramKind.SAFE_SHIELD, TrickDiagramKind.ODD_LOOKING_SAFE -> {
            // Shield + check mark
            val shield = Path().apply {
                moveTo(cx, cy - r)
                lineTo(cx + r * 0.85f, cy - r * 0.55f)
                lineTo(cx + r * 0.70f, cy + r * 0.45f)
                lineTo(cx, cy + r)
                lineTo(cx - r * 0.70f, cy + r * 0.45f)
                lineTo(cx - r * 0.85f, cy - r * 0.55f)
                close()
            }
            drawPath(shield, color = safe.copy(alpha = 0.22f))
            drawPath(shield, color = safe, style = Stroke(width = 3.5f))
            drawLine(
                color = safe,
                start = Offset(cx - r * 0.35f, cy + r * 0.05f),
                end = Offset(cx - r * 0.08f, cy + r * 0.34f),
                strokeWidth = 4f,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = safe,
                start = Offset(cx - r * 0.08f, cy + r * 0.34f),
                end = Offset(cx + r * 0.38f, cy - r * 0.22f),
                strokeWidth = 4f,
                cap = StrokeCap.Round,
            )
        }
        TrickDiagramKind.SHORT_LINK, TrickDiagramKind.UNENCRYPTED_OR_PAYMENT -> {
            // Amber pause / caution triangle
            val tri = Path().apply {
                moveTo(cx, cy - r)
                lineTo(cx + r, cy + r * 0.85f)
                lineTo(cx - r, cy + r * 0.85f)
                close()
            }
            drawPath(tri, color = risky.copy(alpha = 0.22f))
            drawPath(tri, color = risky, style = Stroke(width = 3.5f))
            drawLine(
                color = risky,
                start = Offset(cx, cy - r * 0.25f),
                end = Offset(cx, cy + r * 0.35f),
                strokeWidth = 4.5f,
                cap = StrokeCap.Round,
            )
            drawCircle(
                color = risky,
                radius = 3.5f,
                center = Offset(cx, cy + r * 0.58f),
            )
        }
        else -> {
            // Red block octagon/circle with X
            drawCircle(color = blocked.copy(alpha = 0.20f), radius = r, center = Offset(cx, cy))
            drawCircle(color = blocked, radius = r, center = Offset(cx, cy), style = Stroke(width = 3.5f))
            drawLine(
                color = blocked,
                start = Offset(cx - r * 0.42f, cy - r * 0.42f),
                end = Offset(cx + r * 0.42f, cy + r * 0.42f),
                strokeWidth = 4.5f,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = blocked,
                start = Offset(cx + r * 0.42f, cy - r * 0.42f),
                end = Offset(cx - r * 0.42f, cy + r * 0.42f),
                strokeWidth = 4.5f,
                cap = StrokeCap.Round,
            )
        }
    }
}

private data class DiagramCopy(
    val header: String,
    val panel1Label: String,
    val panel2Label: String,
    val panel3Label: String,
    val kind: TrickDiagramKind,
) {
    fun midAccent(safe: Color, risky: Color, blocked: Color, alt: Color): Color = when (kind) {
        TrickDiagramKind.SAFE_SHIELD, TrickDiagramKind.ODD_LOOKING_SAFE -> safe
        TrickDiagramKind.SHORT_LINK, TrickDiagramKind.UNENCRYPTED_OR_PAYMENT -> risky
        else -> blocked
    }

    fun endAccent(safe: Color, risky: Color, blocked: Color): Color = when (kind) {
        TrickDiagramKind.SAFE_SHIELD, TrickDiagramKind.ODD_LOOKING_SAFE -> safe
        TrickDiagramKind.SHORT_LINK, TrickDiagramKind.UNENCRYPTED_OR_PAYMENT -> risky
        else -> blocked
    }
}

private fun diagramCopy(kind: TrickDiagramKind, isHindi: Boolean): DiagramCopy {
    return when (kind) {
        TrickDiagramKind.LOOKALIKE_LETTERS -> if (isHindi) {
            DiagramCopy("यह चाल कैसे काम करती है", "जाना-पहचाना नाम", "दूसरी लिपि का नकली अक्षर", "नकली वेबसाइट पर ब्लॉक", kind)
        } else {
            DiagramCopy("How this trick works", "Familiar brand look", "Swap 1 look-alike letter", "Trap caught & blocked", kind)
        }
        TrickDiagramKind.AT_TRICK -> if (isHindi) {
            DiagramCopy("यह चाल कैसे काम करती है", "आगे असली नाम दिखता है", "'@' से पहले वाला नाम बेकार", "दाईं साइट पर खतरा, ब्लॉक", kind)
        } else {
            DiagramCopy("How this trick works", "Trusted text at left", "Browser skips past '@'", "Opens attacker on right", kind)
        }
        TrickDiagramKind.BRAND_SUBDOMAIN -> if (isHindi) {
            DiagramCopy("यह चाल कैसे काम करती है", "शुरू में बैंक/ब्रांड नाम", "असली मालिक अंत में है", "नकली सबडोमेन ब्लॉक", kind)
        } else {
            DiagramCopy("How this trick works", "Brand name in front", "True owner sits at end", "Impostor host blocked", kind)
        }
        TrickDiagramKind.SHORT_LINK -> if (isHindi) {
            DiagramCopy("यह चाल कैसे काम करती है", "छोटा और साफ लिंक", "असली पता अंदर छिपा है", "खोलने से पहले सावधान", kind)
        } else {
            DiagramCopy("How this trick works", "Short tidy link", "Final host is hidden", "Pause before opening", kind)
        }
        TrickDiagramKind.APK_DOWNLOAD -> if (isHindi) {
            DiagramCopy("यह चाल कैसे काम करती है", "नकली रसीद या इनाम", "Play Store से बाहर APK", "खतरनाक ऐप रोकें", kind)
        } else {
            DiagramCopy("How this trick works", "Urgent bill or claim", "Bypasses app store", "Do not install file", kind)
        }
        TrickDiagramKind.ODD_LOOKING_SAFE -> if (isHindi) {
            DiagramCopy("यह कैसे काम करता है", "लंबा या अजीब दिखने वाला पता", "असली वेबसाइट साफ और सुरक्षित", "सही हो तो सुरक्षित खोलें", kind)
        } else {
            DiagramCopy("How this works", "Long or odd parameters", "Main domain is clean", "Safe to verify & open", kind)
        }
        TrickDiagramKind.UNENCRYPTED_OR_PAYMENT -> if (isHindi) {
            DiagramCopy("यह चाल कैसे काम करती है", "भुगतान या http:// कोड", "असली गंतव्य संदिग्ध", "पैसे या पासवर्ड न डालें", kind)
        } else {
            DiagramCopy("How this trick works", "Prefilled pay / plain HTTP", "Exposed or risky target", "Verify carefully first", kind)
        }
        TrickDiagramKind.SAFE_SHIELD -> if (isHindi) {
            DiagramCopy("यह कैसे काम करता है", "साफ आधिकारिक पता", "कोई छुपी चाल नहीं मिली", "विश्वास के साथ सुरक्षित", kind)
        } else {
            DiagramCopy("How this works", "Clean official link", "No spoofing tricks found", "Safe destination", kind)
        }
    }
}
