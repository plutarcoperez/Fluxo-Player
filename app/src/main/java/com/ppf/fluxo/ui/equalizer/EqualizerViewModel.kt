package com.ppf.fluxo.ui.equalizer

import androidx.lifecycle.ViewModel
import com.ppf.fluxo.data.repository.EqualizerRepository
import com.ppf.fluxo.data.repository.EqualizerRepositoryImpl
import com.ppf.fluxo.domain.model.EqualizerBand
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** ViewModel del ecualizador: carga las bandas y presets del dispositivo y aplica cambios. */
class EqualizerViewModel : ViewModel() {

    private var repository: EqualizerRepository? = null
    private var initializedSessionId: Int? = null

    private val _bands = MutableStateFlow<List<EqualizerBand>>(emptyList())
    val bands: StateFlow<List<EqualizerBand>> = _bands.asStateFlow()

    private val _presets = MutableStateFlow<List<String>>(emptyList())
    val presets: StateFlow<List<String>> = _presets.asStateFlow()

    private val _selectedPreset = MutableStateFlow<String?>(null)
    val selectedPreset: StateFlow<String?> = _selectedPreset.asStateFlow()

    /**
     * Crea el ecualizador para la sesión de audio indicada y carga las bandas y presets.
     * Si ya estaba inicializado con la misma sesión, no vuelve a crearlo.
     */
    fun initialize(audioSessionId: Int) {
        if (repository != null && initializedSessionId == audioSessionId) return

        repository?.release()
        initializedSessionId = audioSessionId

        val newRepository = EqualizerRepositoryImpl(audioSessionId)
        repository = newRepository

        _bands.value = newRepository.getBands()
        _presets.value = newRepository.getPresets()
        // El ecualizador arranca con su preset por defecto (el primero del dispositivo)
        _selectedPreset.value = _presets.value.firstOrNull()
    }

    /** Actualiza el nivel de una banda y lo aplica al ecualizador. */
    fun updateBandLevel(bandIndex: Short, level: Short) {
        val currentRepository = repository ?: return
        currentRepository.setBandLevel(bandIndex, level)

        _bands.value = _bands.value.map { band ->
            if (band.index == bandIndex) band.copy(currentLevel = level) else band
        }
        // Un ajuste manual ya no corresponde a un preset del dispositivo
        _selectedPreset.value = null
    }

    /** Aplica un preset y refresca los niveles de las bandas. */
    fun selectPreset(presetName: String) {
        val currentRepository = repository ?: return
        currentRepository.applyPreset(presetName)
        _selectedPreset.value = presetName
        _bands.value = currentRepository.getBands()
    }

    override fun onCleared() {
        repository?.release()
        repository = null
        super.onCleared()
    }
}
