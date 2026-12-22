package com.ppf.fluxo.ui.favorites

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ppf.fluxo.data.repository.MusicRepository
import com.ppf.fluxo.domain.model.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** ViewModel de la lista automática de canciones favoritas. */
class FavoritesViewModel(
    private val musicRepository: MusicRepository
) : ViewModel() {

    /** Canciones favoritas observadas desde Room, ordenadas por título. */
    val favoriteTracks: StateFlow<List<Track>> = musicRepository.getFavoriteTracks()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptyList()
        )

    private val _unmarkedTrackIds = MutableStateFlow<Set<Long>>(emptySet())

    /**
     * Ids de canciones desmarcadas en Favoritos pero aún no eliminadas de Room.
     * Se aplican al salir de la pantalla (o al pulsar "Listo").
     */
    val unmarkedTrackIds: StateFlow<Set<Long>> = _unmarkedTrackIds.asStateFlow()

    /**
     * Alterna el corazón en Favoritos sin borrar la canción de la lista: la desmarca o la
     * vuelve a marcar localmente. Room no se modifica hasta [applyChanges], de modo que el
     * usuario puede deshacer si se equivocó.
     */
    fun toggleFavorite(trackId: Long) {
        val currentUnmarked = _unmarkedTrackIds.value.toMutableSet()
        if (currentUnmarked.contains(trackId)) {
            // Ya estaba desmarcada: se vuelve a marcar (en Room nunca dejó de ser favorita)
            currentUnmarked.remove(trackId)
        } else {
            // Se desmarca solo en la vista; la canción sigue en la lista hasta salir
            currentUnmarked.add(trackId)
        }
        _unmarkedTrackIds.value = currentUnmarked
    }

    /**
     * Aplica los cambios pendientes: elimina de favoritos en Room las canciones desmarcadas.
     * Es idempotente: vacía la lista de pendientes antes de lanzar la escritura, de modo que
     * una segunda llamada (p. ej. tras "Listo" y el onDispose de la pantalla) no repite toggles.
     */
    fun applyChanges() {
        val idsToRemove = _unmarkedTrackIds.value
        if (idsToRemove.isEmpty()) return
        _unmarkedTrackIds.value = emptySet()
        viewModelScope.launch {
            idsToRemove.forEach { trackId ->
                // En Room siguen marcadas como favoritas, así que toggle las quita
                musicRepository.toggleFavorite(trackId)
            }
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}

/** Fábrica para construir [FavoritesViewModel] con el repositorio de música. */
class FavoritesViewModelFactory(
    private val musicRepository: MusicRepository
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(FavoritesViewModel::class.java)) {
            return FavoritesViewModel(musicRepository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
