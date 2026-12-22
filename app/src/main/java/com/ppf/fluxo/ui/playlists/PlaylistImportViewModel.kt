package com.ppf.fluxo.ui.playlists

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ppf.fluxo.data.repository.PlaylistFile
import com.ppf.fluxo.data.repository.PlaylistImportRepository
import com.ppf.fluxo.data.repository.PlaylistRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** ViewModel de la pantalla de importación de playlists M3U/M3U8. */
class PlaylistImportViewModel(
    private val importRepository: PlaylistImportRepository,
    private val playlistRepository: PlaylistRepository
) : ViewModel() {

    private val _availablePlaylists = MutableStateFlow<List<PlaylistFile>>(emptyList())

    /** Archivos .m3u/.m3u8 encontrados en el último escaneo. */
    val availablePlaylists: StateFlow<List<PlaylistFile>> = _availablePlaylists.asStateFlow()

    private val _importStatus = MutableStateFlow<String?>(null)

    /** Mensaje del resultado de la última importación (éxito con nº de canciones o error). */
    val importStatus: StateFlow<String?> = _importStatus.asStateFlow()

    private val _importSucceeded = MutableStateFlow(false)
    val importSucceeded: StateFlow<Boolean> = _importSucceeded.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _hasScanned = MutableStateFlow(false)

    /** Indica si ya se realizó al menos una búsqueda de playlists. */
    val hasScanned: StateFlow<Boolean> = _hasScanned.asStateFlow()

    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    /** Busca archivos .m3u y .m3u8 en el dispositivo. */
    fun scanForPlaylists(context: Context) {
        if (_isScanning.value || _isImporting.value) return

        viewModelScope.launch {
            _isScanning.value = true
            _importStatus.value = null
            try {
                _availablePlaylists.value = importRepository.scanPlaylistFiles(
                    context.applicationContext
                )
            } catch (error: Exception) {
                _availablePlaylists.value = emptyList()
                _importSucceeded.value = false
                _importStatus.value = "No se pudieron buscar playlists en el dispositivo"
            } finally {
                _isScanning.value = false
                _hasScanned.value = true
            }
        }
    }

    /** Importa la playlist seleccionada como una lista nueva de Fluxo. */
    fun importPlaylist(context: Context, playlistFile: PlaylistFile) {
        if (_isImporting.value || _isScanning.value) return

        viewModelScope.launch {
            _isImporting.value = true
            _importStatus.value = null
            _importSucceeded.value = false
            try {
                val playlistId = importRepository.importPlaylist(
                    context.applicationContext,
                    playlistFile
                )
                val importedCount = playlistRepository
                    .getTracksInPlaylist(playlistId)
                    .first()
                    .size
                _importSucceeded.value = true
                _importStatus.value = if (importedCount == 1) {
                    "Se importó 1 canción en \"${playlistFile.name}\""
                } else {
                    "Se importaron $importedCount canciones en \"${playlistFile.name}\""
                }
            } catch (error: Exception) {
                _importSucceeded.value = false
                _importStatus.value = "No se pudo importar \"${playlistFile.name}\""
            } finally {
                _isImporting.value = false
            }
        }
    }

    /** Limpia el mensaje de estado tras mostrar el resultado al usuario. */
    fun clearStatus() {
        _importStatus.value = null
        _importSucceeded.value = false
    }
}

/** Fábrica para construir [PlaylistImportViewModel] con sus repositorios. */
class PlaylistImportViewModelFactory(
    private val importRepository: PlaylistImportRepository,
    private val playlistRepository: PlaylistRepository
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(PlaylistImportViewModel::class.java)) {
            return PlaylistImportViewModel(importRepository, playlistRepository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
