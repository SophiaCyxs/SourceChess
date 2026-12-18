package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val GrandmasterColorScheme =
  darkColorScheme(
    primary = EmberAmber,
    onPrimary = ObsidianBg,
    primaryContainer = EmberAmberDark,
    onPrimaryContainer = StonePrimary,
    secondary = EmberOrange,
    onSecondary = StonePrimary,
    tertiary = EmeraldBest,
    onTertiary = ObsidianBg,
    error = RosePremove,
    onError = StonePrimary,
    background = ObsidianBg,
    onBackground = StonePrimary,
    surface = ObsidianSurface,
    onSurface = StonePrimary,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = StoneMuted,
    outline = ObsidianBorder,
  )

@Composable
fun GrandmasterSightTheme(
  content: @Composable () -> Unit,
) {
  MaterialTheme(
    colorScheme = GrandmasterColorScheme,
    typography = GrandmasterTypography,
    content = content,
  )
}
