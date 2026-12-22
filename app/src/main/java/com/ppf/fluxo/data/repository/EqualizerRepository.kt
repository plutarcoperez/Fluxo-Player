package com.ppf.fluxo.data.repository

import android.media.audiofx.Equalizer
import android.util.Log
import com.ppf.fluxo.domain.model.EqualizerBand

/** Contrato de acceso al ecualizador de audio del dispositivo. */
interface EqualizerRepository {

    /** Devuelve las bandas disponibles con su frecuencia central y su rango de niveles. */
    fun getBands(): List<EqualizerBand>

    /** Fija el nivel (en milibelios) de una banda concreta. */
    fun setBandLevel(bandIndex: Short, level: Short)

    /** Aplica un preset del dispositivo por su nombre. */
    fun applyPreset(presetName: String)

    /** Devuelve los nombres de los presets que ofrece el dispositivo. */
    fun getPresets(): List<String>

    /** Libera los recursos del ecualizador. */
    fun release()
}

/**
 * Implementación de [EqualizerRepository] basada en [Equalizer] de Android,
 * asociado a la sesión de audio del reproductor.
 */
class EqualizerRepositoryImpl(audioSessionId: Int) : EqualizerRepository {

    private var equalizer: Equalizer? = createEqualizer(audioSessionId)
    private val presetNames: List<String> = loadPresets(equalizer)

    init {
        // Activa el efecto en cuanto se crea para que los ajustes tengan efecto
        equalizer?.let { eq ->
            try {
                @Suppress("DEPRECATION")
                eq.enabled = true
            } catch (error: RuntimeException) {
                Log.w(TAG, "No se pudo activar el ecualizador", error)
            }
        }
    }

    override fun getBands(): List<EqualizerBand> {
        val eq = equalizer ?: return emptyList()
        return try {
            val numberOfBands = eq.numberOfBands.toInt()
            // El rango se expresa en milibelios: [mínimo, máximo]
            val levelRange = eq.bandLevelRange
            val minLevel = levelRange[0]
            val maxLevel = levelRange[1]

            List(numberOfBands) { bandNumber ->
                val bandIndex = bandNumber.toShort()
                EqualizerBand(
                    index = bandIndex,
                    // getCenterFreq devuelve milihercios; se convierten a hercios
                    centerFreqHz = eq.getCenterFreq(bandIndex) / 1000,
                    minLevel = minLevel,
                    maxLevel = maxLevel,
                    currentLevel = eq.getBandLevel(bandIndex)
                )
            }
        } catch (error: RuntimeException) {
            Log.w(TAG, "No se pudieron leer las bandas del ecualizador", error)
            emptyList()
        }
    }

    override fun setBandLevel(bandIndex: Short, level: Short) {
        val eq = equalizer ?: return
        try {
            eq.setBandLevel(bandIndex, level)
        } catch (error: RuntimeException) {
            Log.w(TAG, "No se pudo ajustar la banda $bandIndex al nivel $level", error)
        }
    }

    override fun applyPreset(presetName: String) {
        val eq = equalizer ?: return
        val presetIndex = presetNames.indexOf(presetName)
        if (presetIndex < 0) return
        try {
            eq.usePreset(presetIndex.toShort())
        } catch (error: RuntimeException) {
            Log.w(TAG, "No se pudo aplicar el preset \"$presetName\"", error)
        }
    }

    override fun getPresets(): List<String> = presetNames

    override fun release() {
        equalizer?.let { eq ->
            try {
                eq.release()
            } catch (error: RuntimeException) {
                Log.w(TAG, "No se pudo liberar el ecualizador", error)
            }
        }
        equalizer = null
    }

    /** Crea el ecualizador para la sesión de audio indicada, si es válida. */
    private fun createEqualizer(audioSessionId: Int): Equalizer? {
        if (audioSessionId <= 0) {
            Log.w(TAG, "Sesión de audio inválida ($audioSessionId); no se crea el ecualizador")
            return null
        }
        return try {
            Equalizer(0, audioSessionId)
        } catch (error: RuntimeException) {
            Log.w(TAG, "No se pudo crear el ecualizador para la sesión $audioSessionId", error)
            null
        }
    }

    /** Lee los nombres de los presets disponibles en el dispositivo. */
    private fun loadPresets(eq: Equalizer?): List<String> {
        if (eq == null) return emptyList()
        return try {
            val numberOfPresets = eq.numberOfPresets.toInt()
            List(numberOfPresets) { index -> eq.getPresetName(index.toShort()) }
        } catch (error: RuntimeException) {
            Log.w(TAG, "No se pudieron leer los presets del ecualizador", error)
            emptyList()
        }
    }

    private companion object {
        const val TAG = "EqualizerRepository"
    }
}
