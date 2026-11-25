package com.example.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val QRShieldShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun QRShieldTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val target = if (darkTheme) ObsidianExtendedColors else DaylightExtendedColors
    val animSpec = tween<Color>(durationMillis = 480)

    val bg by animateColorAsState(target.background, animSpec, label = "bg")
    val surface by animateColorAsState(target.surface, animSpec, label = "surface")
    val surfaceElev by animateColorAsState(target.surfaceElevated, animSpec, label = "surfaceElev")
    val textPrimary by animateColorAsState(target.textPrimary, animSpec, label = "textPrimary")
    val textMuted by animateColorAsState(target.textMuted, animSpec, label = "textMuted")
    val accentPrimary by animateColorAsState(target.accentPrimary, animSpec, label = "accentPrimary")
    val accentSecondary by animateColorAsState(target.accentSecondary, animSpec, label = "accentSecondary")

    val animatedExtended = target.copy(
        background = bg,
        surface = surface,
        surfaceElevated = surfaceElev,
        textPrimary = textPrimary,
        textMuted = textMuted,
        accentPrimary = accentPrimary,
        accentSecondary = accentSecondary,
    )

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = accentPrimary,
            onPrimary = ObsidianBg,
            primaryContainer = ObsidianSurfaceVariant,
            onPrimaryContainer = ObsidianText,
            secondary = accentSecondary,
            onSecondary = Color.White,
            secondaryContainer = Color(0x337C5CFF),
            onSecondaryContainer = ObsidianText,
            tertiary = ObsidianSafe,
            background = bg,
            onBackground = textPrimary,
            surface = surface,
            onSurface = textPrimary,
            surfaceVariant = surfaceElev,
            onSurfaceVariant = textMuted,
            outline = ObsidianBorder,
            error = ObsidianMalicious,
            onError = Color.White,
        )
    } else {
        lightColorScheme(
            primary = accentPrimary,
            onPrimary = Color.White,
            primaryContainer = Color(0xFFE0E7FF),
            onPrimaryContainer = DaylightText,
            secondary = accentSecondary,
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFCFFAFE),
            onSecondaryContainer = DaylightText,
            tertiary = DaylightSafe,
            background = bg,
            onBackground = textPrimary,
            surface = surface,
            onSurface = textPrimary,
            surfaceVariant = surfaceElev,
            onSurfaceVariant = textMuted,
            outline = DaylightBorder,
            error = DaylightMalicious,
            onError = Color.White,
        )
    }

    CompositionLocalProvider(LocalQRShieldColors provides animatedExtended) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = QRShieldTypography,
            shapes = QRShieldShapes,
            content = content,
        )
    }
}

object QRShieldColors {
    val current: QRShieldExtendedColors
        @Composable
        get() = LocalQRShieldColors.current
}
