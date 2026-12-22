package com.ppf.fluxo.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.ppf.fluxo.R

// Familia Manrope empaquetada en res/font: funciona 100 % offline, sin Google Play Services
val ManropeFontFamily = FontFamily(
    Font(R.font.manrope_regular, FontWeight.Normal),
    Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_semibold, FontWeight.SemiBold),
    Font(R.font.manrope_bold, FontWeight.Bold)
)

// Escala tipográfica base de Material 3 con Manrope como tipografía de la app
private val DefaultTypography = Typography()

/** Tipografía de Fluxo: todos los estilos de Material 3 usan Manrope. */
val FluxoTypography = Typography(
    displayLarge = DefaultTypography.displayLarge.copy(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Bold
    ),
    displayMedium = DefaultTypography.displayMedium.copy(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Bold
    ),
    displaySmall = DefaultTypography.displaySmall.copy(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.SemiBold
    ),
    headlineLarge = DefaultTypography.headlineLarge.copy(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.SemiBold
    ),
    headlineMedium = DefaultTypography.headlineMedium.copy(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.SemiBold
    ),
    headlineSmall = DefaultTypography.headlineSmall.copy(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.SemiBold
    ),
    titleLarge = DefaultTypography.titleLarge.copy(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.SemiBold
    ),
    titleMedium = DefaultTypography.titleMedium.copy(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Medium
    ),
    titleSmall = DefaultTypography.titleSmall.copy(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Medium
    ),
    bodyLarge = DefaultTypography.bodyLarge.copy(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Normal
    ),
    bodyMedium = DefaultTypography.bodyMedium.copy(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Normal
    ),
    bodySmall = DefaultTypography.bodySmall.copy(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Normal
    ),
    labelLarge = DefaultTypography.labelLarge.copy(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Medium
    ),
    labelMedium = DefaultTypography.labelMedium.copy(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Medium
    ),
    labelSmall = DefaultTypography.labelSmall.copy(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Medium
    )
)
