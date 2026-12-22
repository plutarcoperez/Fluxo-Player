package com.ppf.fluxo.domain.model

/**
 * Representa una banda del ecualizador del dispositivo.
 *
 * @property index Índice de la banda en el ecualizador (0..numberOfBands - 1).
 * @property centerFreqHz Frecuencia central de la banda en hercios (Hz).
 * @property minLevel Nivel mínimo permitido en milibelios (mB).
 * @property maxLevel Nivel máximo permitido en milibelios (mB).
 * @property currentLevel Nivel actual de la banda en milibelios (mB).
 */
data class EqualizerBand(
    val index: Short,
    val centerFreqHz: Int,
    val minLevel: Short,
    val maxLevel: Short,
    var currentLevel: Short
)
