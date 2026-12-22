package com.ppf.fluxo.ui.library

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ppf.fluxo.data.repository.MusicRepository
import com.ppf.fluxo.domain.model.Folder
import com.ppf.fluxo.domain.model.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** ViewModel de la biblioteca local: expone la caché de Room y coordina el escaneo. */
class LibraryViewModel(
    private val appContext: Context,
    private val musicRepository: MusicRepository
) : ViewModel() {

    private val _tracks = MutableStateFlow<List<Track>>(emptyList())

    /** Pistas guardadas en la base local, actualizadas automáticamente por Room. */
    val tracks: StateFlow<List<Track>> = _tracks.asStateFlow()

    private val _searchQuery = MutableStateFlow("")

    /** Texto actual de la búsqueda de la biblioteca. */
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _filteredTracks = MutableStateFlow<List<Track>>(emptyList())

    /** Pistas que coinciden con [searchQuery] por título, artista o álbum. */
    val filteredTracks: StateFlow<List<Track>> = _filteredTracks.asStateFlow()

    private val _folders = MutableStateFlow<List<Folder>>(emptyList())

    /** Carpetas del dispositivo que contienen canciones, agrupadas por directorio padre. */
    val folders: StateFlow<List<Folder>> = _folders.asStateFlow()

    /** Archivos omitidos por formato no soportado en el último escaneo. */
    val unsupportedFilesCount: StateFlow<Int> = musicRepository.unsupportedFilesCount

    private val _isInitialized = MutableStateFlow(false)

    /** Indica que la caché de Room ya se consultó por primera vez (evita parpadeos al abrir). */
    val isInitialized: StateFlow<Boolean> = _isInitialized.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _hasScanned = MutableStateFlow(false)

    /** Indica si ya se completó al menos un escaneo (para distinguir biblioteca vacía). */
    val hasScanned: StateFlow<Boolean> = _hasScanned.asStateFlow()

    private val _scanProgress = MutableStateFlow(0)

    /** Canciones procesadas hasta el momento en el escaneo en curso. */
    val scanProgress: StateFlow<Int> = _scanProgress.asStateFlow()

    private val _scanTotal = MutableStateFlow(0)

    /** Total de canciones a procesar en el escaneo en curso. */
    val scanTotal: StateFlow<Int> = _scanTotal.asStateFlow()

    init {
        viewModelScope.launch {
            var isFirstEmission = true

            // Room es la fuente de verdad: la lista se actualiza en tiempo real
            musicRepository.getAllTracks().collect { cachedTracks ->
                _tracks.value = cachedTracks
                if (_searchQuery.value.isBlank()) {
                    // Mantiene la lista filtrada sincronizada cuando no hay búsqueda activa
                    _filteredTracks.value = cachedTracks
                }

                if (isFirstEmission) {
                    isFirstEmission = false
                    _hasScanned.value = cachedTracks.isNotEmpty()

                    if (cachedTracks.isEmpty() && appContext.hasAudioPermission()) {
                        // Primer uso sin caché local: un único escaneo automático
                        scanMusic(appContext)
                    }
                    _isInitialized.value = true
                }
            }
        }

        // Las carpetas se recalculan automáticamente cuando cambia la tabla de pistas
        viewModelScope.launch {
            musicRepository.getFolders().collect { folders ->
                _folders.value = folders
            }
        }

        // Búsqueda en tiempo real: combina la lista de Room con el texto de búsqueda
        viewModelScope.launch {
            combine(_tracks, _searchQuery) { tracks, query ->
                val normalizedQuery = query.trim()
                if (normalizedQuery.isEmpty()) {
                    tracks
                } else {
                    tracks.filter { track ->
                        track.title.contains(normalizedQuery, ignoreCase = true) ||
                            track.artist.contains(normalizedQuery, ignoreCase = true) ||
                            track.album.contains(normalizedQuery, ignoreCase = true)
                    }
                }
            }.collect { filtered -> _filteredTracks.value = filtered }
        }
    }

    /** Actualiza el texto de búsqueda; [filteredTracks] se recalcula automáticamente. */
    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    /** Marca o desmarca una pista como favorita (persiste en Room). */
    fun toggleFavorite(trackId: Long) {
        viewModelScope.launch {
            musicRepository.toggleFavorite(trackId)
        }
    }

    /**
     * Escanea la música del dispositivo y actualiza la lista.
     * Solo se invoca desde la UI (botón/ícono de refrescar) o en el primer uso sin caché.
     * La lista se refresca sola al recoger el Flow de Room.
     */
    fun scanMusic(context: Context) {
        if (_isLoading.value) return

        viewModelScope.launch {
            _isLoading.value = true
            _scanProgress.value = 0
            _scanTotal.value = 0
            try {
                musicRepository.scanDeviceMusic(context.applicationContext) { current, total ->
                    // El callback llega desde Dispatchers.IO; StateFlow es seguro entre hilos
                    _scanProgress.value = current
                    _scanTotal.value = total
                }
                _hasScanned.value = true
            } catch (error: SecurityException) {
                // El permiso pudo revocarse entre la comprobación y la consulta
                _hasScanned.value = true
            } finally {
                _isLoading.value = false
            }
        }
    }
}

/** Fábrica simple para construir [LibraryViewModel] con su contexto y repositorio. */
class LibraryViewModelFactory(
    private val appContext: Context,
    private val musicRepository: MusicRepository
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(LibraryViewModel::class.java)) {
            return LibraryViewModel(appContext, musicRepository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
