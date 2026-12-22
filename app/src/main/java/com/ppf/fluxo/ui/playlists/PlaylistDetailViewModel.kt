package com.ppf.fluxo.ui.playlists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ppf.fluxo.data.repository.MusicRepository
import com.ppf.fluxo.data.repository.PlaylistRepository
import com.ppf.fluxo.domain.model.Track
import com.ppf.fluxo.ui.player.PlayerViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Criterios de ordenamiento disponibles para las canciones de una lista. */
enum class SortType {
    CUSTOM,
    TITLE_ASC,
    ARTIST_ASC,
    DATE_ADDED_DESC
}

/** ViewModel del detalle de una lista de reproducción concreta. */
class PlaylistDetailViewModel(
    val playlistId: Long,
    private val repository: PlaylistRepository,
    private val musicRepository: MusicRepository,
    private val playerViewModel: PlayerViewModel
) : ViewModel() {

    /** Nombre actual de la lista (se actualiza si se renombra). */
    val playlistName: StateFlow<String> = repository.getAllPlaylists()
        .map { playlists -> playlists.firstOrNull { it.id == playlistId }?.name.orEmpty() }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = ""
        )

    /** Canciones de la lista en orden de inserción. */
    val tracks: StateFlow<List<Track>> = repository.getTracksInPlaylist(playlistId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptyList()
        )

    private val _searchQuery = MutableStateFlow("")

    /** Texto actual de la búsqueda dentro de la lista. */
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _filteredTracks = MutableStateFlow<List<Track>>(emptyList())

    /** Canciones de la lista que coinciden con [searchQuery] por título, artista o álbum. */
    val filteredTracks: StateFlow<List<Track>> = _filteredTracks.asStateFlow()

    init {
        // Búsqueda en tiempo real: combina las canciones de la lista con el texto buscado
        viewModelScope.launch {
            combine(tracks, _searchQuery) { tracks, query ->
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

        // Si el usuario quita el filtro de búsqueda, la cola pasa a ser la lista completa
        // manteniendo la canción actual y su posición
        viewModelScope.launch {
            var filterWasActive = false
            _searchQuery.collect { query ->
                if (query.isBlank()) {
                    if (filterWasActive) {
                        val allTracks = tracks.value
                        if (allTracks.isNotEmpty()) {
                            playerViewModel.replaceQueueKeepingCurrent(allTracks)
                        }
                    }
                    filterWasActive = false
                } else {
                    filterWasActive = true
                }
            }
        }
    }

    /** Actualiza el texto de búsqueda; [filteredTracks] se recalcula automáticamente. */
    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    /** Marca o desmarca una canción como favorita (persiste en Room y actualiza la lista). */
    fun toggleFavorite(trackId: Long) {
        viewModelScope.launch {
            musicRepository.toggleFavorite(trackId)
        }
    }

    /** Quita una canción de esta lista de reproducción (el archivo permanece en el teléfono). */
    fun removeFromPlaylist(playlistId: Long, trackId: Long) {
        viewModelScope.launch {
            repository.removeTrackFromPlaylist(playlistId, trackId)
        }
    }

    /** Compatibilidad: quita una canción de la lista actual. */
    fun removeTrack(trackId: Long) {
        removeFromPlaylist(playlistId, trackId)
    }

    /**
     * Ordena las canciones de la lista según [sortType] y persiste el nuevo orden en Room
     * actualizando el campo position de cada pista. La UI se refresca sola vía Flow.
     */
    fun sortTracks(sortType: SortType) {
        viewModelScope.launch {
            val currentTracks = tracks.value
            if (currentTracks.isEmpty()) return@launch

            val addedTimes = repository.getTrackAddedTimes(playlistId)
            val sortedTracks = when (sortType) {
                // Orden original de alta de las canciones en la lista
                SortType.CUSTOM -> currentTracks.sortedWith(
                    compareBy<Track> { track -> addedTimes[track.id] ?: track.id }
                        .thenBy { track -> track.id }
                )
                SortType.TITLE_ASC -> currentTracks.sortedWith(
                    compareBy<Track> { track -> track.title.lowercase() }
                        .thenBy { track -> track.artist.lowercase() }
                        .thenBy { track -> track.id }
                )
                SortType.ARTIST_ASC -> currentTracks.sortedWith(
                    compareBy<Track> { track -> track.artist.lowercase() }
                        .thenBy { track -> track.title.lowercase() }
                        .thenBy { track -> track.id }
                )
                SortType.DATE_ADDED_DESC -> currentTracks.sortedWith(
                    compareByDescending<Track> { track -> addedTimes[track.id] ?: track.id }
                        .thenByDescending { track -> track.id }
                )
            }

            repository.updatePositions(playlistId, sortedTracks)
        }
    }

    /**
     * Elimina físicamente el archivo [filePath] del dispositivo y también la pista [trackId]
     * de la base de datos (y de todas las playlists). La lista se actualiza sola vía Room Flow.
     */
    fun deleteTrackAndFile(trackId: Long, filePath: String) {
        viewModelScope.launch {
            musicRepository.deletePhysicalFile(filePath)
            musicRepository.deleteTrack(trackId)
        }
    }

    /** Renombra la lista. */
    fun renamePlaylist(newName: String) {
        val trimmedName = newName.trim()
        if (trimmedName.isEmpty()) return
        viewModelScope.launch {
            repository.renamePlaylist(playlistId, trimmedName)
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}

/** Fábrica para construir [PlaylistDetailViewModel] con su lista y repositorio. */
class PlaylistDetailViewModelFactory(
    private val playlistId: Long,
    private val repository: PlaylistRepository,
    private val musicRepository: MusicRepository,
    private val playerViewModel: PlayerViewModel
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(PlaylistDetailViewModel::class.java)) {
            return PlaylistDetailViewModel(
                playlistId,
                repository,
                musicRepository,
                playerViewModel
            ) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
