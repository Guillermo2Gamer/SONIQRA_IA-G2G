/*
 * Copyright (C) 2026 SFG545
 *
 * This file is part of Orchard.
 *
 * Orchard is free software: you can redistribute it and/or modify it under the
 * terms of the GNU Affero General Public License as published by the Free
 * Software Foundation, either version 3 of the License, or (at your option) any
 * later version.
 *
 * Orchard is distributed in the hope that it will be useful, but WITHOUT ANY
 * WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR
 * A PARTICULAR PURPOSE. See the GNU Affero General Public License for more
 * details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with Orchard. If not, see <https://www.gnu.org/licenses/>.
 */

package dev.sfg.orchard.mobile.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.ColorUtils
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import dev.sfg.orchard.connect.R
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val OrchardColorScheme = darkColorScheme(
    primary = CanopyColors.Accent,
    onPrimary = Color.Black,
    secondary = CanopyColors.SecondaryAccent,
    onSecondary = Color.Black,
    tertiary = CanopyColors.Favorite,
    background = Color.Transparent,
    onBackground = CanopyColors.Text,
    surface = Color.White.copy(alpha = 0.10f),
    onSurface = CanopyColors.Text,
    surfaceVariant = Color.White.copy(alpha = 0.14f),
    onSurfaceVariant = CanopyColors.Muted,
    outline = Color.White.copy(alpha = 0.22f),
    outlineVariant = Color.White.copy(alpha = 0.32f),
    error = CanopyColors.Danger,
    // Windows/sheets: strong dark scrim + opaque containers so text stays readable.
    scrim = Color.Black.copy(alpha = 0.78f),
    surfaceContainerLowest = Color(0xFF0B0B10),
    surfaceContainerLow = Color(0xFF121218),
    surfaceContainer = Color(0xFF16161E),
    surfaceContainerHigh = Color(0xFF1B1B24),
    surfaceContainerHighest = Color(0xFF20202A),
)

/** Modern expressive rounded corners. */
private val OrchardShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private val InterFontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold)
)

/** Expressive typography scale inspired by SimpMusic. */
private fun soniqraTypography(accent: Color): Typography {
    // Neon glow in the colour Guille picked, kept soft so letters stay readable.
    val neonGlow = Shadow(color = accent.copy(alpha = 0.45f), offset = Offset.Zero, blurRadius = 5f)
    return Typography(
    displayLarge = TextStyle(
        fontFamily = InterFontFamily,
        shadow = neonGlow,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.8).sp,
        color = CanopyColors.Text,
    ),
    headlineLarge = TextStyle(
        fontFamily = InterFontFamily,
        shadow = neonGlow,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.5).sp,
        color = CanopyColors.Text,
    ),
    headlineMedium = TextStyle(
        fontFamily = InterFontFamily,
        shadow = neonGlow,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        color = CanopyColors.Text,
    ),
    titleLarge = TextStyle(
        fontFamily = InterFontFamily,
        shadow = neonGlow,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        color = CanopyColors.Text,
    ),
    titleMedium = TextStyle(
        fontFamily = InterFontFamily,
        shadow = neonGlow,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        color = CanopyColors.Text,
    ),
    titleSmall = TextStyle(
        fontFamily = InterFontFamily,
        shadow = neonGlow,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = CanopyColors.Text,
    ),
    bodyLarge = TextStyle(
        fontFamily = InterFontFamily,
        shadow = neonGlow,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        color = CanopyColors.Text,
    ),
    bodyMedium = TextStyle(
        fontFamily = InterFontFamily,
        shadow = neonGlow,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = CanopyColors.MutedStrong,
    ),
    bodySmall = TextStyle(
        fontFamily = InterFontFamily,
        shadow = neonGlow,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = CanopyColors.MutedStrong,
    ),
    labelLarge = TextStyle(
        fontFamily = InterFontFamily,
        shadow = neonGlow,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = InterFontFamily,
        shadow = neonGlow,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        letterSpacing = 0.2.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = InterFontFamily,
        shadow = neonGlow,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        letterSpacing = 0.6.sp,
    ),
    )
}

/**
 * The accent in force. Defaults to Orchard's green; becomes the wallpaper's colour when the user
 * opts into system colours. Read this rather than [CanopyColors.Accent] so both paths are honoured.
 */
val LocalAccent = staticCompositionLocalOf { CanopyColors.Accent }

/** SONIQRA theme colours the user can pick; the last word is always theirs. */
val SoniqraThemePresets: List<Pair<String, Color>> = listOf(
    "Verde" to Color(0xFF1ED760),
    "Rosa" to Color(0xFFFF2D78),
    "Morado" to Color(0xFF8B46FF),
    "Azul" to Color(0xFF2D9CDB),
    "Cian" to Color(0xFF00E5FF),
    "Naranja" to Color(0xFFFF8A3D),
    "Dorado" to Color(0xFFFFC94D),
    "Rojo" to Color(0xFFFF4757),
)

@Composable
fun OrchardTheme(useSystemColors: Boolean = false, themeAccentArgb: Int = 0, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val accent = remember(useSystemColors, themeAccentArgb) {
        when {
            themeAccentArgb != 0 -> Color(themeAccentArgb).legibleOnDarkChrome()
            useSystemColors -> dynamicDarkColorScheme(context).primary.legibleOnDarkChrome()
            else -> CanopyColors.Accent
        }
    }

    CompositionLocalProvider(LocalAccent provides accent) {
        MaterialTheme(
            colorScheme = OrchardColorScheme.copy(primary = accent, secondary = accent, tertiary = accent, primaryContainer = accent, secondaryContainer = accent.copy(alpha = 0.35f), surfaceTint = accent, inversePrimary = accent),
            typography = soniqraTypography(accent),
            shapes = OrchardShapes,
        ) {
            // FENORA-style glass needs colour behind the panes: a living gradient in the
            // chosen theme colour, never flat black.
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        listOf(accent.copy(alpha = 0.42f), Color(0xFF0B0E14), accent.copy(alpha = 0.20f)),
                    ),
                ),
            ) {
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.radialGradient(
                            listOf(accent.copy(alpha = 0.30f), Color.Transparent),
                        ),
                    ),
                )
                content()
            }
        }
    }
}

/**
 * Wallpaper-derived colours are tuned for Material's lighter surfaces and can land too dark or too
 * washed out against Orchard's near-black chrome, so saturation and lightness are held to a range
 * that stays readable.
 */
fun Color.legibleOnDarkChrome(): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(toArgb(), hsl)
    if (hsl[1] < 0.10f) return CanopyColors.Accent
    hsl[1] = hsl[1].coerceIn(0.45f, 0.95f)
    hsl[2] = hsl[2].coerceIn(0.58f, 0.78f)
    return Color(ColorUtils.HSLToColor(hsl))
}

