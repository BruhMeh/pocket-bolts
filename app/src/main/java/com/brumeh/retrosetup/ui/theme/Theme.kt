package com.brumeh.retrosetup.ui.theme

import android.graphics.Typeface
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.Shapes
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp

private val Accent = Color(0xFFA88BFF)
private val AccentDim = Color(0xFF34295A)

private val DarkColors = darkColorScheme(
    primary = Accent,
    onPrimary = Color(0xFF140B2E),
    primaryContainer = AccentDim,
    onPrimaryContainer = Color(0xFFE6DDFF),
    secondary = Color(0xFF8FB8FF),
    // Selected chips and the side bar indicator: the accent, so the choice stands out.
    secondaryContainer = AccentDim,
    onSecondaryContainer = Color(0xFFE6DDFF),
    surfaceContainerLow = Color(0xFF17181B),
    background = Color(0xFF111214),
    onBackground = Color(0xFFE6E6E8),
    surface = Color(0xFF111214),
    onSurface = Color(0xFFE6E6E8),
    surfaceContainer = Color(0xFF1C1D21),
    surfaceContainerHigh = Color(0xFF25262B),
    onSurfaceVariant = Color(0xFFB4B5BC),
    outline = Color(0xFF6B6C72),
    outlineVariant = Color(0xFF3A3B41),
    error = Color(0xFFFF6B6B),
)

/**
 * These handhelds are driven with a D-pad, and Material's focus layer (10% of the content color)
 * cannot be found on a chip, switch or slider (Pocket ACE). Every Material component draws its
 * focus through the ripple, so one setting here makes it an accent tint everywhere.
 */
@OptIn(ExperimentalMaterial3Api::class)
private val DpadRipple = RippleConfiguration(
    color = Accent,
    rippleAlpha = RippleAlpha(draggedAlpha = 0.24f, focusedAlpha = 0.45f, hoveredAlpha = 0.08f, pressedAlpha = 0.24f),
)

/** Titles: a condensed face reads like a console's system menu. shortcut: Android's built-in one until Chakra Petch is bundled. */
val DisplayFont = FontFamily(Typeface.create("sans-serif-condensed", Typeface.BOLD))

/**
 * One scale for every screen, read at arm's length on small bright handheld screens: titles 24/18,
 * body and details 16 (never below 14), buttons 16.
 */
private val AppTypography = Typography().let { t ->
    val title = { size: Int, line: Int -> TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = size.sp, lineHeight = line.sp) }
    t.copy(
        headlineSmall = title(24, 32),
        titleLarge = title(20, 28),
        titleMedium = title(18, 24),
        titleSmall = t.titleSmall.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
        bodyLarge = t.bodyLarge.copy(fontSize = 16.sp, lineHeight = 24.sp),
        bodyMedium = t.bodyMedium.copy(fontSize = 16.sp, lineHeight = 22.sp),
        bodySmall = t.bodySmall.copy(fontSize = 14.sp, lineHeight = 20.sp),
        labelLarge = t.labelLarge.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
        labelMedium = t.labelMedium.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold),
    )
}

/** Tiles and cards 18-20 dp, chips 10 dp. */
private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(20.dp),
)

/** Always dark: handheld screens, often played at night. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RetroSetupTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DarkColors, typography = AppTypography, shapes = AppShapes) {
        CompositionLocalProvider(LocalRippleConfiguration provides DpadRipple, content = content)
    }
}

val OkColor = Color(0xFF5FD38D)
val WarnColor = Color(0xFFFFC857)
