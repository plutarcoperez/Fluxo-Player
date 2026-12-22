package com.ppf.fluxo.ui.playlists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ppf.fluxo.data.repository.MusicRepository
import com.ppf.fluxo.data.repository.PlaylistRepository
import com.ppf.fluxo.domain.model.Playlist
import com.ppf.fluxo.ui.player.PlaybackOrigin
import com.ppf.fluxo.ui.player.PlayerViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** ViewModel de la lista de listas de reproducción: crear, renombrar, eliminar y añadir pistas. */
class PlaylistsViewModel(
    private val repository: PlaylistRepository,
    musicRepository: MusicRepository
) : ViewModel() {

    /** Listas de reproducción con su número de canciones, actualizadas desde Room. */
    val playlists: StateFlow<List<Playlist>> = repository.getAllPlaylists()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptyList()
        )

    /** Número de canciones marcadas como favoritas (para la entrada "Favoritos"). */
    val favoriteCount: StateFlow<Int> = musicRepository.getFavoriteTracks()
        .map { favoriteTracks -> favoriteTracks.size }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = 0
        )

    /** Crea una lista nueva con el nombre indicado. */
    fun createPlaylist(name: String) {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) return
        viewModelScope.launch {
            repository.createPlaylist(trimmedName)
        }
    }

    /** Cambia el nombre de una lista. */
    fun renamePlaylist(playlistId: Long, newName: String) {
        val trimmedName = newName.trim()
        if (trimmedName.isEmpty()) return
        viewModelScope.launch {
            repository.renamePlaylist(playlistId, trimmedName)
        }
    }

    /** Elimina una lista (las canciones permanecen en la biblioteca). */
    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            repository.deletePlaylist(playlistId)
        }
    }

    /** Añade una pista a una lista de reproducción. */
    fun addTrackToPlaylist(playlistId: Long, trackId: Long) {
        viewModelScope.launch {
            repository.addTrackToPlaylist(playlistId, trackId)
        }
    }

    /** Crea una lista nueva con [name] y añade inmediatamente la pista [trackId]. */
    fun createPlaylistWithTrack(name: String, trackId: Long) {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) return
        viewModelScope.launch {
            val playlistId = repository.createPlaylist(trimmedName)
            repository.addTrackToPlaylist(playlistId, trackId)
        }
    }

    /**
     * Reproduce la lista [playlistId] desde su primera canción (o en aleatorio real si
     * [shuffle] es true). Invoca [onStarted] tras iniciar la reproducción y [onEmpty] si la
     * lista no tiene canciones (ambos se usan para navegar al detalle de la lista).
     */
    fun playPlaylist(
        playlistId: Long,
        shuffle: Boolean,
        playerViewModel: PlayerViewModel,
        onStarted: () -> Unit = {},
        onEmpty: () -> Unit = {}
    ) {
        viewModelScope.launch {
            val tracks = repository.getTracksInPlaylist(playlistId).first()
            if (tracks.isEmpty()) {
                onEmpty()
                return@launch
            }
            val playlist = playlists.value.firstOrNull { item -> item.id == playlistId }
            playerViewModel.playTracks(
                tracks = tracks,
                startIndex = 0,
                enableShuffle = shuffle,
                origin = PlaybackOrigin.PLAYLIST,
                originId = playlistId,
                sourceName = playlist?.name.orEmpty().ifBlank { "Lista de reproducción" }
            )
            onStarted()
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}

/** Fábrica para construir [PlaylistsViewModel] con su repositorio. */
class PlaylistsViewModelFactory(
    private val repository: PlaylistRepository,
    private val musicRepository: MusicRepository
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(PlaylistsViewModel::class.java)) {
            return PlaylistsViewModel(repository, musicRepository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
