package com.ppf.fluxo.ui.lyrics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ppf.fluxo.data.model.Lyrics
import com.ppf.fluxo.data.remote.LrcLibApi
import com.ppf.fluxo.data.repository.LyricsRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Estados de carga de la letra de la canción actual. */
sealed class LyricsState {
    object Loading : LyricsState()
    object SearchingOnline : LyricsState()
    data class Loaded(val lyrics: Lyrics, val source: String) : LyricsState()
    object NotFound : LyricsState()
}

/**
 * ViewModel de letras: busca primero en local (archivo `.lrc` o metadatos del audio) y, si no
 * encuentra nada, consulta LRCLIB en línea.
 */
class LyricsViewModel(
    private val lyricsRepository: LyricsRepository
) : ViewModel() {

    private val _lyrics = MutableStateFlow<LyricsState>(LyricsState.Loading)
    val lyrics: StateFlow<LyricsState> = _lyrics.asStateFlow()

    private var loadJob: Job? = null

    /** Carga las letras de [title] de [artist] para el archivo [filePath]. */
    fun loadLyrics(filePath: String, title: String, artist: String) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _lyrics.value = LyricsState.Loading

            // 1. Buscar primero localmente (.lrc o letra incrustada)
            val localLyrics = lyricsRepository.getLocalLyrics(filePath, title, artist)
            if (localLyrics != null) {
                _lyrics.value = LyricsState.Loaded(localLyrics, source = "Local")
                return@launch
            }

            // 2. Si no hay, intentar online (LRCLIB)
            _lyrics.value = LyricsState.SearchingOnline
            val onlineLyrics = LrcLibApi.searchLyrics(title, artist)
            _lyrics.value = if (onlineLyrics != null) {
                LyricsState.Loaded(onlineLyrics, source = "LRCLIB")
            } else {
                LyricsState.NotFound
            }
        }
    }
}

/** Fábrica manual del [LyricsViewModel] (el proyecto no usa Hilt). */
class LyricsViewModelFactory(
    private val lyricsRepository: LyricsRepository
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(LyricsViewModel::class.java)) {
            return LyricsViewModel(lyricsRepository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
