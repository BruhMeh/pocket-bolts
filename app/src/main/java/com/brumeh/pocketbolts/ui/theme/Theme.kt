package com.brumeh.pocketbolts.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.Shapes
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.brumeh.pocketbolts.R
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
    onSecondary = Color(0xFF0B1A33),
    tertiary = Color(0xFF8FB8FF),
    onTertiary = Color(0xFF0B1A33),
    // Selected chips and the side bar indicator: the accent, so the choice stands out.
    secondaryContainer = AccentDim,
    onSecondaryContainer = Color(0xFFE6DDFF),
    surfaceContainerLowest = Color(0xFF0C0D0F),
    surfaceContainerLow = Color(0xFF17181B),
    background = Color(0xFF111214),
    onBackground = Color(0xFFE6E6E8),
    surface = Color(0xFF111214),
    onSurface = Color(0xFFE6E6E8),
    surfaceContainer = Color(0xFF1C1D21),
    surfaceContainerHigh = Color(0xFF25262B),
    surfaceContainerHighest = Color(0xFF2E2F35),
    surfaceVariant = Color(0xFF2E2F35),
    surfaceBright = Color(0xFF37383E),
    surfaceDim = Color(0xFF111214),
    inverseSurface = Color(0xFFE6E6E8),
    inverseOnSurface = Color(0xFF1C1D21),
    onSurfaceVariant = Color(0xFFB4B5BC),
    outline = Color(0xFF8B8D95),
    outlineVariant = Color(0xFF6A6C74),
    error = Color(0xFFFF6B6B),
    errorContainer = Color(0xFF5C1A1A),
    onErrorContainer = Color(0xFFFFDAD6),
)

/**
 * These handhelds are driven with a D-pad, and Material's focus layer (10% of the content color)
 * cannot be found on a chip, switch or slider (Pocket ACE). Every Material component draws its
 * focus through the ripple, so one setting here makes it an accent tint everywhere.
 */
@OptIn(ExperimentalMaterial3Api::class)
private val DpadRipple = RippleConfiguration(
    color = Accent,
    rippleAlpha = RippleAlpha(draggedAlpha = 0.24f, focusedAlpha = 0.12f, hoveredAlpha = 0.08f, pressedAlpha = 0.24f),
)

/** Chips and choice tiles: focus never fills them (the ring shows it), so a focused one never looks selected. */
@OptIn(ExperimentalMaterial3Api::class)
val ChipRipple = RippleConfiguration(
    color = Accent,
    rippleAlpha = RippleAlpha(draggedAlpha = 0.24f, focusedAlpha = 0f, hoveredAlpha = 0.08f, pressedAlpha = 0.24f),
)

/** Titles: Chakra Petch reads like a console's system menu. */
val DisplayFont = FontFamily(Font(R.font.chakra_petch_bold, FontWeight.Bold))

/** Everything else: Inter, one variable file for every weight. */
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private val BodyFont = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map {
        Font(R.font.inter, it, variationSettings = FontVariation.Settings(FontVariation.weight(it.weight)))
    },
)

/**
 * One scale for every screen, read at arm's length on small bright handheld screens: titles 24/18,
 * body and details 16 (never below 14), buttons 16.
 */
private val AppTypography = Typography().let { base ->
    val body = { s: TextStyle -> s.copy(fontFamily = BodyFont) }
    val t = base.copy(
        bodyLarge = body(base.bodyLarge), bodyMedium = body(base.bodyMedium), bodySmall = body(base.bodySmall),
        labelLarge = body(base.labelLarge), labelMedium = body(base.labelMedium), labelSmall = body(base.labelSmall),
        titleSmall = body(base.titleSmall),
    )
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

private val AppShapes = Shapes(
    // One radius for every card, tile and panel (Dimens.radius); 12 for rows and nav items.
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(16.dp),
)

/** Always dark: handheld screens, often played at night. */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun PocketBoltsTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DarkColors, typography = AppTypography, shapes = AppShapes) {
        CompositionLocalProvider(
            LocalRippleConfiguration provides DpadRipple,
            androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides com.brumeh.pocketbolts.ui.FocusMarginSpec(
                with(androidx.compose.ui.platform.LocalDensity.current) { com.brumeh.pocketbolts.ui.FOCUS_MARGIN.toPx() },
            ),
            content = content,
        )
    }
}

val OkColor = Color(0xFF5FD38D)
val WarnColor = Color(0xFFFFC857)
