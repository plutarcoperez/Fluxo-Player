package com.ppf.fluxo.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ppf.fluxo.data.repository.MusicRepository
import com.ppf.fluxo.domain.model.Folder
import com.ppf.fluxo.domain.model.Track
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * ViewModel de la pestaña "Carpetas": navegación jerárquica tipo explorador con pila de
 * rutas (para el breadcrumb), subcarpetas y canciones del nivel actual.
 */
class FoldersViewModel(
    private val repository: MusicRepository
) : ViewModel() {

    private val _navigationStack = MutableStateFlow<List<String>>(emptyList())

    /** Pila de rutas desde la carpeta raíz hasta la carpeta actual (breadcrumb). */
    val navigationStack: StateFlow<List<String>> = _navigationStack.asStateFlow()

    private val _currentFolders = MutableStateFlow<List<Folder>>(emptyList())

    /** Subcarpetas directas del nivel actual (en la raíz: carpetas de nivel superior). */
    val currentFolders: StateFlow<List<Folder>> = _currentFolders.asStateFlow()

    private val _currentTracks = MutableStateFlow<List<Track>>(emptyList())

    /** Canciones que están directamente en la carpeta actual (sin subcarpetas). */
    val currentTracks: StateFlow<List<Track>> = _currentTracks.asStateFlow()

    private val _isAtRoot = MutableStateFlow(true)

    /** Indica si la navegación está en la raíz (pila de rutas vacía). */
    val isAtRoot: StateFlow<Boolean> = _isAtRoot.asStateFlow()

    private var levelJob: Job? = null

    init {
        viewModelScope.launch {
            _navigationStack.collect { stack ->
                loadLevel(stack.lastOrNull())
            }
        }
    }

    /**
     * Observa en vivo las subcarpetas y las canciones del nivel indicado (null = raíz).
     * Cancela la observación del nivel anterior para no mezclar contenidos.
     */
    private fun loadLevel(path: String?) {
        levelJob?.cancel()
        _isAtRoot.value = path == null
        _currentFolders.value = emptyList()
        _currentTracks.value = emptyList()

        levelJob = viewModelScope.launch {
            if (path == null) {
                repository.getRootFolders().collect { folders ->
                    _currentFolders.value = folders
                    _currentTracks.value = emptyList()
                }
            } else {
                coroutineScope {
                    launch {
                        repository.getSubfoldersOf(path).collect { subfolders ->
                            _currentFolders.value = subfolders
                        }
                    }
                    launch {
                        repository.getTracksInFolder(path).collect { tracks ->
                            _currentTracks.value = tracks
                        }
                    }
                }
            }
        }
    }

    /** Entra en una subcarpeta (añade su ruta a la pila de navegación). */
    fun enterFolder(folder: Folder) {
        _navigationStack.value = _navigationStack.value + folder.path
    }

    /** Navega directamente a un nivel del breadcrumb (descarta los niveles posteriores). */
    fun navigateTo(path: String) {
        val stack = _navigationStack.value
        val index = stack.indexOf(path)
        if (index >= 0) {
            _navigationStack.value = stack.subList(0, index + 1).toList()
        }
    }

    /**
     * Navega directamente a la carpeta que contiene el archivo [fullPath] (ruta completa del
     * archivo), reconstruyendo la pila de navegación nivel por nivel desde la raíz para que el
     * breadcrumb muestre la ruta completa. El contenido del nivel lo carga el observador de
     * [_navigationStack] al cambiar la pila.
     */
    fun navigateToPath(fullPath: String) {
        if (fullPath.isBlank()) return
        val prefix = "/storage/emulated/0/"
        val hasPrimaryPrefix = fullPath.startsWith(prefix)
        val relativePath = if (hasPrimaryPrefix) {
            fullPath.removePrefix(prefix)
        } else {
            fullPath.trimStart('/')
        }
        // Quitar el nombre del archivo para quedarse con la carpeta que lo contiene
        val folderPath = relativePath.substringBeforeLast('/', missingDelimiterValue = "")
        val parts = folderPath.split("/").filter { part -> part.isNotEmpty() }

        val stack = mutableListOf<String>()
        var currentPath = if (hasPrimaryPrefix) prefix else "/"
        for (part in parts) {
            currentPath += part
            stack.add(currentPath)
            currentPath += "/"
        }

        _navigationStack.value = stack
        _isAtRoot.value = stack.isEmpty()
    }

    /** Sube un nivel en la jerarquía; devuelve false si ya estaba en la raíz. */
    fun navigateBack(): Boolean {
        val stack = _navigationStack.value
        if (stack.isEmpty()) return false
        _navigationStack.value = stack.dropLast(1)
        return true
    }

    /** Marca o desmarca una canción como favorita (persiste en Room y actualiza la lista). */
    fun toggleFavorite(trackId: Long) {
        viewModelScope.launch {
            repository.toggleFavorite(trackId)
        }
    }
}

/** Fábrica para construir [FoldersViewModel] con el repositorio de música. */
class FoldersViewModelFactory(
    private val repository: MusicRepository
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(FoldersViewModel::class.java)) {
            return FoldersViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}

/** Indica si la ruta del archivo está dentro del directorio indicado (con límite de barra). */
internal fun Track.belongsToFolder(folderPath: String): Boolean {
    val normalized = folderPath.trimEnd('/')
    if (normalized.isEmpty()) return path.startsWith("/")
    return path.startsWith("$normalized/")
}
