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
  val accentCyan: Color,
  val accentBlue: Color,
  val accentGreen: Color,
  val accentAmber: Color,
  val accentRed: Color,
  val accentViolet: Color,
)

val DarkGlassPalette =
  AeroGlassPalette(
    isDark = true,
    bgTop = DarkBgTop,
    bgMid = DarkBgMid,
    bgBottom = DarkBgBottom,
    orbPrimary = Color(0xFF00B8D4),
    orbSecondary = Color(0xFF1A4CFF),
    orbTertiary = Color(0xFF6A1B9A),
    glassFill = DarkGlassFill,
    glassFillElevated = DarkGlassFillElevated,
    glassBorderTop = DarkGlassBorderTop,
    glassBorderBottom = DarkGlassBorderBottom,
    textPrimary = DarkTextPrimary,
    textSecondary = DarkTextSecondary,
    accentCyan = ElectricCyan,
    accentBlue = DeepAzure,
    accentGreen = MintEmerald,
    accentAmber = AmberPulse,
    accentRed = CoralAlert,
    accentViolet = VioletPrism,
  )

val LightGlassPalette =
  AeroGlassPalette(
    isDark = false,
    bgTop = LightBgTop,
    bgMid = LightBgMid,
    bgBottom = LightBgBottom,
    orbPrimary = Color(0xFF38BDF8),
    orbSecondary = Color(0xFF6366F1),
    orbTertiary = Color(0xFF34D399),
    glassFill = LightGlassFill,
    glassFillElevated = LightGlassFillElevated,
    glassBorderTop = LightGlassBorderTop,
    glassBorderBottom = LightGlassBorderBottom,
    textPrimary = LightTextPrimary,
    textSecondary = LightTextSecondary,
    accentCyan = Color(0xFF0284C7),
    accentBlue = Color(0xFF2563EB),
    accentGreen = Color(0xFF059669),
    accentAmber = Color(0xFFD97706),
    accentRed = Color(0xFFDC2626),
    accentViolet = Color(0xFF6D28D9),
  )

val LocalAeroPalette = staticCompositionLocalOf { DarkGlassPalette }

private val AeroDarkColorScheme =
  darkColorScheme(
    primary = ElectricCyan,
    onPrimary = Color(0xFF001F29),
    secondary = DeepAzure,
    onSecondary = Color.White,
    tertiary = MintEmerald,
    background = DarkBgTop,
    onBackground = DarkTextPrimary,
    surface = DarkBgMid,
    onSurface = DarkTextPrimary,
    surfaceVariant = Color(0xFF17223B),
    onSurfaceVariant = DarkTextSecondary,
    error = CoralAlert,
  )

private val AeroLightColorScheme =
  lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color.White,
    secondary = Color(0xFF2563EB),
    onSecondary = Color.White,
    tertiary = Color(0xFF059669),
    background = LightBgTop,
    onBackground = LightTextPrimary,
    surface = LightBgMid,
    onSurface = LightTextPrimary,
    surfaceVariant = Color(0xFFDCE7FA),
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
