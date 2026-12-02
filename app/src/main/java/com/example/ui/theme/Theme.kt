package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class AeroGlassPalette(
  val isDark: Boolean,
  val bgTop: Color,
  val bgMid: Color,
  val bgBottom: Color,
  val orbPrimary: Color,
  val orbSecondary: Color,
  val orbTertiary: Color,
  val glassFill: Color,
  val glassFillElevated: Color,
  val glassBorderTop: Color,
  val glassBorderBottom: Color,
  val textPrimary: Color,
  val textSecondary: Color,
  val accentCyan: Color, // Primary crimson-red/dracula highlight
  val accentBlue: Color, // Secondary deep ruby/purple highlight
  val accentGreen: Color,
  val accentAmber: Color,
  val accentRed: Color,
  val accentViolet: Color,
)

val DarkGlassPalette =
  AeroGlassPalette(
    isDark = true,
    bgTop = DraculaBgTop,
    bgMid = DraculaBgMid,
    bgBottom = DraculaBgBottom,
    orbPrimary = DraculaCrimson,
    orbSecondary = DraculaPurple,
    orbTertiary = DraculaPink,
    glassFill = DraculaGlassFill,
    glassFillElevated = DraculaGlassFillElevated,
    glassBorderTop = DraculaGlassBorderTop,
    glassBorderBottom = DraculaGlassBorderBottom,
    textPrimary = DraculaTextPrimary,
    textSecondary = DraculaTextSecondary,
    accentCyan = DraculaRed,
    accentBlue = DraculaCrimson,
    accentGreen = DraculaGreen,
    accentAmber = DraculaOrange,
    accentRed = DraculaRed,
    accentViolet = DraculaPurple,
  )

val LightGlassPalette =
  AeroGlassPalette(
    isDark = false,
    bgTop = LightBgTop,
    bgMid = LightBgMid,
    bgBottom = LightBgBottom,
    orbPrimary = Color(0xFFFB7185),
    orbSecondary = Color(0xFFA855F7),
    orbTertiary = Color(0xFFF43F5E),
    glassFill = LightGlassFill,
    glassFillElevated = LightGlassFillElevated,
    glassBorderTop = LightGlassBorderTop,
    glassBorderBottom = LightGlassBorderBottom,
    textPrimary = LightTextPrimary,
    textSecondary = LightTextSecondary,
    accentCyan = Color(0xFFE11D48),
    accentBlue = Color(0xFF9F1239),
    accentGreen = Color(0xFF059669),
    accentAmber = Color(0xFFD97706),
    accentRed = Color(0xFFDC2626),
    accentViolet = Color(0xFF7C3AED),
  )

val LocalAeroPalette = staticCompositionLocalOf { DarkGlassPalette }

private val AeroDarkColorScheme =
  darkColorScheme(
    primary = DraculaRed,
    onPrimary = Color.White,
    secondary = DraculaPurple,
    onSecondary = Color(0xFF1A1423),
    tertiary = DraculaGreen,
    background = DraculaBgTop,
    onBackground = DraculaTextPrimary,
    surface = DraculaBgMid,
    onSurface = DraculaTextPrimary,
    surfaceVariant = Color(0xFF332940),
    onSurfaceVariant = DraculaTextSecondary,
    error = DraculaCrimson,
  )

private val AeroLightColorScheme =
  lightColorScheme(
    primary = Color(0xFFE11D48),
    onPrimary = Color.White,
    secondary = Color(0xFF7C3AED),
    onSecondary = Color.White,
    tertiary = Color(0xFF059669),
    background = LightBgTop,
    onBackground = LightTextPrimary,
    surface = LightBgMid,
    onSurface = LightTextPrimary,
    surfaceVariant = Color(0xFFF3E5EC),
    onSurfaceVariant = LightTextSecondary,
    error = Color(0xFFDC2626),
  )

@Composable
fun AeroBoostTheme(
  darkTheme: Boolean,
  content: @Composable () -> Unit,
) {
  val palette = if (darkTheme) DarkGlassPalette else LightGlassPalette
  val colorScheme = if (darkTheme) AeroDarkColorScheme else AeroLightColorScheme

  CompositionLocalProvider(LocalAeroPalette provides palette) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = AeroTypography,
      content = content,
    )
  }
}
