package com.ppf.fluxo.ui.flow

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ppf.fluxo.data.repository.FlowRepository
import com.ppf.fluxo.data.repository.MusicRepository
import com.ppf.fluxo.domain.model.Folder
import com.ppf.fluxo.domain.model.TimeMoment
import com.ppf.fluxo.domain.model.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * ViewModel del Modo Flujo: guarda si el usuario ya configuró Flow y la selección de carpetas
 * por momento del día (con navegación jerárquica), y genera la cola de reproducción ("Dame Flow").
 */
class FlowViewModel(
    private val flowRepository: FlowRepository,
    private val musicRepository: MusicRepository
) : ViewModel() {

    private val _isConfigured = MutableStateFlow(false)

    /** Indica si el Modo Flujo ya fue configurado (u omitido) alguna vez. */
    val isConfigured: StateFlow<Boolean> = _isConfigured.asStateFlow()

    private val _currentMoment = MutableStateFlow(TimeMoment.getCurrent())

    /** Momento del día actual, usado por el botón "Dame Flow" y su confirmación. */
    val currentMoment: StateFlow<TimeMoment> = _currentMoment.asStateFlow()

    private val _selectedFolders = MutableStateFlow<Set<String>>(emptySet())

    /** Rutas de carpeta seleccionadas para el momento que se está configurando. */
    val selectedFolders: StateFlow<Set<String>> = _selectedFolders.asStateFlow()

    private val _selectedMomentForConfig = MutableStateFlow(TimeMoment.MORNING)

    /** Momento del día cuya configuración de carpetas se está editando. */
    val selectedMomentForConfig: StateFlow<TimeMoment> = _selectedMomentForConfig.asStateFlow()

    // Selección local por momento (incluye cambios aún no guardados en DataStore)
    private val selectionsByMoment = mutableMapOf<TimeMoment, Set<String>>()

    init {
        viewModelScope.launch {
            _isConfigured.value = flowRepository.isFlowConfigured().first()
            loadSelections()
        }
    }

    /**
     * Observa las carpetas del nivel indicado para la navegación jerárquica de la pantalla
     * de configuración: `null` devuelve las carpetas raíz; una ruta, sus subcarpetas directas.
     */
    fun getFoldersAt(path: String?): Flow<List<Folder>> =
        if (path == null) {
            musicRepository.getRootFolders()
        } else {
            musicRepository.getSubfoldersOf(path)
        }

    /** Carga desde DataStore la selección guardada de cada momento del día. */
    private suspend fun loadSelections() {
        TimeMoment.values().forEach { moment ->
            selectionsByMoment[moment] = flowRepository.getFoldersForMoment(moment).first()
        }
        _selectedFolders.value = selectionsByMoment[_selectedMomentForConfig.value] ?: emptySet()
    }

    /** Cambia el momento del día que se está configurando en la pantalla de ajustes. */
    fun selectMomentForConfig(moment: TimeMoment) {
        _selectedMomentForConfig.value = moment
        _selectedFolders.value = selectionsByMoment[moment] ?: emptySet()
    }

    /** Marca o desmarca una carpeta para el momento que se está configurando. */
    fun toggleFolder(folderPath: String) {
        val current = _selectedFolders.value.toMutableSet()
        if (current.contains(folderPath)) {
            current.remove(folderPath)
        } else {
            current.add(folderPath)
        }
        val updated = current.toSet()
        _selectedFolders.value = updated
        selectionsByMoment[_selectedMomentForConfig.value] = updated
    }

    /**
     * Marca o desmarca de forma recursiva una carpeta con subcarpetas: al marcarla se
     * seleccionan también todas sus subcarpetas; al desmarcarla se quitan todas.
     */
    fun toggleFolderRecursive(folderPath: String) {
        viewModelScope.launch {
            val current = _selectedFolders.value.toMutableSet()

            if (current.contains(folderPath)) {
                // Desmarcar la carpeta y todas sus subcarpetas
                current.remove(folderPath)
                current.removeAll { selected -> selected.startsWith("$folderPath/") }
            } else {
                // Marcar la carpeta y todas sus subcarpetas
                current.add(folderPath)
                current.addAll(getAllSubfoldersRecursive(folderPath))
            }

            val updated = current.toSet()
            _selectedFolders.value = updated
            selectionsByMoment[_selectedMomentForConfig.value] = updated
        }
    }

    /** Obtiene recursivamente las rutas de todas las subcarpetas de [path]. */
    private suspend fun getAllSubfoldersRecursive(path: String): List<String> {
        val result = mutableListOf<String>()
        val subfolders = musicRepository.getSubfoldersOf(path).first()
        for (folder in subfolders) {
            result.add(folder.path)
            result.addAll(getAllSubfoldersRecursive(folder.path))
        }
        return result
    }

    /** Guarda en DataStore la configuración de todos los momentos y marca Flow como configurado. */
    fun saveConfiguration() {
        val toSave = selectionsByMoment.toMap()
        viewModelScope.launch {
            toSave.forEach { (moment, folderPaths) ->
                flowRepository.setFoldersForMoment(moment, folderPaths)
            }
            flowRepository.setFlowConfigured(true)
            _isConfigured.value = true
        }
    }

    /** Omite la configuración: Flow usará las heurísticas por nombre de carpeta. */
    fun skipConfiguration() {
        viewModelScope.launch {
            flowRepository.setFlowConfigured(true)
            _isConfigured.value = true
        }
    }

    /**
     * Restablece la configuración de Flow (carpetas por momento y estado configurado) para que
     * el usuario pueda volver a configurarlo desde cero.
     */
    fun resetConfiguration() {
        viewModelScope.launch {
            flowRepository.resetFlowConfiguration()
            selectionsByMoment.clear()
            _selectedFolders.value = emptySet()
            _selectedMomentForConfig.value = TimeMoment.MORNING
            _isConfigured.value = false
        }
    }

    /**
     * Genera la cola del momento actual (25 canciones por defecto) y devuelve las pistas
     * en el orden en que se reproducirán. Debe llamarse desde una coroutine.
     */
    suspend fun startFlow(): List<Track> {
        val moment = TimeMoment.getCurrent()
        _currentMoment.value = moment
        return flowRepository.generateFlowQueue(moment)
    }
}

/** Fábrica para construir [FlowViewModel] con sus repositorios (sin Hilt en el proyecto). */
class FlowViewModelFactory(
    private val flowRepository: FlowRepository,
    private val musicRepository: MusicRepository
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(FlowViewModel::class.java)) {
            return FlowViewModel(flowRepository, musicRepository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
