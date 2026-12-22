package com.ppf.fluxo.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

// Esquema de color oscuro de Fluxo (sin color dinámico para respetar la identidad de marca)
private val FluxoDarkColorScheme = darkColorScheme(
    primary = FluxoPrimary,
    onPrimary = FluxoTextPrimary,
    primaryContainer = FluxoElevated,
    onPrimaryContainer = FluxoTextPrimary,
    inversePrimary = FluxoPrimary,
    secondary = FluxoSecondary,
    onSecondary = FluxoTextPrimary,
    secondaryContainer = FluxoElevated,
    onSecondaryContainer = FluxoTextPrimary,
    tertiary = FluxoSecondary,
    onTertiary = FluxoTextPrimary,
    background = FluxoBackground,
    onBackground = FluxoTextPrimary,
    surface = FluxoSurface,
    onSurface = FluxoTextPrimary,
    surfaceVariant = FluxoElevated,
    onSurfaceVariant = FluxoTextSecondary,
    surfaceTint = FluxoPrimary,
    inverseSurface = FluxoTextPrimary,
    inverseOnSurface = FluxoBackground,
    outline = FluxoTextSecondary,
    outlineVariant = FluxoElevated,
    scrim = FluxoBackground,
    surfaceBright = FluxoElevated,
    surfaceDim = FluxoBackground,
    surfaceContainerLowest = FluxoBackground,
    surfaceContainerLow = FluxoSurface,
    surfaceContainer = FluxoSurface,
    surfaceContainerHigh = FluxoElevated,
    surfaceContainerHighest = FluxoElevated
)

/**
 * Tema visual de Fluxo.
 *
 * Por ahora la app usa únicamente el modo oscuro de la marca.
 */
@Composable
fun FluxoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FluxoDarkColorScheme,
        typography = FluxoTypography,
        content = content
    )
}
