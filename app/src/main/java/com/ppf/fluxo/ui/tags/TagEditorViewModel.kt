package com.ppf.fluxo.ui.tags

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import coil.Coil
import coil.annotation.ExperimentalCoilApi
import com.ppf.fluxo.data.local.TrackDao
import com.ppf.fluxo.data.repository.CoverArtRepository
import com.ppf.fluxo.data.repository.CoverArtResult
import com.ppf.fluxo.data.repository.TagRepository
import com.ppf.fluxo.data.repository.TagResult
import com.ppf.fluxo.domain.model.TrackTags
import com.ppf.fluxo.util.TextFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Estado de la pantalla del editor de etiquetas. */
sealed class EditorState {
    object Loading : EditorState()
    data class Loaded(val tags: TrackTags) : EditorState()
    data class Error(val message: String) : EditorState()
    object Saving : EditorState()
    object Saved : EditorState()
}

/**
 * ViewModel aislado del editor de etiquetas: lee y escribe los tags con [TagRepository]
 * y, tras guardar el archivo real, actualiza título/artista/álbum en Room con [TrackDao].
 *
 * El proyecto no usa Hilt; se construye con [TagEditorViewModelFactory].
 */
class TagEditorViewModel(
    private val context: Context,
    private val tagRepository: TagRepository,
    private val trackDao: TrackDao
) : ViewModel() {

    // Instanciado manualmente (el proyecto no usa Hilt)
    private val coverArtRepository = CoverArtRepository()

    private val _state = MutableStateFlow<EditorState>(EditorState.Loading)
    val state: StateFlow<EditorState> = _state.asStateFlow()

    private val _currentTags = MutableStateFlow<TrackTags?>(null)
    val currentTags: StateFlow<TrackTags?> = _currentTags.asStateFlow()

    private val _searchResults = MutableStateFlow<List<CoverArtResult>>(emptyList())
    val searchResults: StateFlow<List<CoverArtResult>> = _searchResults.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private val _selectedCoverBytes = MutableStateFlow<ByteArray?>(null)

    /** Carátula elegida de la búsqueda online, pendiente de guardarse en el archivo. */
    val selectedCoverBytes: StateFlow<ByteArray?> = _selectedCoverBytes.asStateFlow()

    private val _currentArtworkBytes = MutableStateFlow<ByteArray?>(null)

    /** Carátula actualmente embebida en el archivo (para previsualizarla en el editor). */
    val currentArtworkBytes: StateFlow<ByteArray?> = _currentArtworkBytes.asStateFlow()

    private var originalTags: TrackTags? = null
    private var currentTrackId: Long? = null
    private var currentFilePath: String? = null

    /**
     * En Android 11+ la escritura directa sobre archivos de audio compartidos requiere el
     * permiso de acceso completo al almacenamiento (MANAGE_EXTERNAL_STORAGE). En versiones
     * anteriores se asume disponible el permiso clásico de almacenamiento.
     */
    fun hasPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }
    }

    /** Carga las etiquetas reales del archivo de la pista [trackId] (ruta [filePath]). */
    fun loadTags(trackId: Long, filePath: String) {
        // 1. LIMPIAR ESTADO ANTERIOR (CRUCIAL PARA EVITAR DATOS FANTASMA DE OTRA CANCIÓN)
        currentTrackId = trackId
        currentFilePath = filePath
        originalTags = null
        _currentTags.value = null
        _selectedCoverBytes.value = null
        _currentArtworkBytes.value = null
        _searchResults.value = emptyList()
        _isSearching.value = false
        _state.value = EditorState.Loading

        // 2. Ahora sí, cargar los nuevos datos desde el repositorio
        viewModelScope.launch {
            val (result, artworkBytes) = withContext(Dispatchers.IO) {
                val tagsResult = tagRepository.readTags(filePath)
                val artwork = if (tagsResult is TagResult.Success && tagsResult.data.hasArtwork) {
                    tagRepository.readArtworkBytes(filePath)
                } else {
                    null
                }
                tagsResult to artwork
            }
            // Si ya se pidió otra pista mientras se leía, descartar este resultado antiguo
            if (currentTrackId != trackId || currentFilePath != filePath) return@launch
            when (result) {
                is TagResult.Success -> {
                    // Formatear los valores existentes para que coincidan con el estándar
                    val formattedTags = result.data.copy(
                        title = TextFormatter.toSentenceCase(result.data.title),
                        artist = TextFormatter.toTitleCase(result.data.artist),
                        album = TextFormatter.toTitleCase(result.data.album),
                        genre = TextFormatter.toTitleCase(result.data.genre)
                    )
                    originalTags = formattedTags
                    _currentTags.value = formattedTags
                    _currentArtworkBytes.value = artworkBytes
                    _state.value = EditorState.Loaded(formattedTags)
                }
                is TagResult.Error -> {
                    _state.value = EditorState.Error(result.message)
                }
            }
        }
    }

    fun updateTitle(value: String) {
        _currentTags.value = _currentTags.value?.copy(title = value)
    }

    /** Limpia automáticamente del título la "basura" común (vídeos oficiales, Lyrics, etc.). */
    fun cleanTitle() {
        val current = _currentTags.value ?: return
        val cleanedTitle = cleanSearchQuery(current.title)

        // Solo actualizamos si realmente cambió algo
        if (cleanedTitle != current.title) {
            _currentTags.value = current.copy(title = cleanedTitle)
        }
    }

    /** Misma lógica de limpieza que usa la búsqueda de carátulas en internet. */
    private fun cleanSearchQuery(query: String): String {
        if (query.isBlank()) return ""
        var cleaned = query
        cleaned = cleaned.replace(Regex("\\(.*?\\)"), "").trim()
        cleaned = cleaned.replace(Regex("\\[.*?\\]"), "").trim()
        val commonSuffixes = listOf(
            "Official Video", "Official Music Video", "Audio", "Lyrics",
            "Lyric Video", "HD", "HQ", "Remastered", "Remaster",
            "Extended Mix", "Radio Edit", "Live"
        )
        for (suffix in commonSuffixes) {
            cleaned = cleaned.replace(suffix, "").trim()
        }
        cleaned = cleaned.replace(Regex("(?i)\\s*(ft|feat|featuring|vs|vs\\.).*"), "").trim()
        cleaned = cleaned.replace(Regex("^\\d+\\s*[-–—]\\s*"), "").trim()
        return cleaned
    }

    fun updateArtist(value: String) {
        _currentTags.value = _currentTags.value?.copy(artist = value)
    }

    fun updateAlbum(value: String) {
        _currentTags.value = _currentTags.value?.copy(album = value)
    }

    fun updateYear(value: String) {
        _currentTags.value = _currentTags.value?.copy(year = value)
    }

    fun updateGenre(value: String) {
        _currentTags.value = _currentTags.value?.copy(genre = value)
    }

    fun updateTrackNumber(value: String) {
        _currentTags.value = _currentTags.value?.copy(trackNumber = value)
    }

    /**
     * Indica si hay cambios pendientes: los tags de texto son distintos del original O se
     * seleccionó una carátula nueva (aunque no se haya tocado ningún campo de texto).
     */
    fun hasChanges(): Boolean {
        val current = _currentTags.value
        val original = originalTags

        // Hay cambios si los tags de texto son diferentes...
        val tagsChanged = current != null && original != null && current != original

        // ... O si hay una carátula nueva seleccionada
        val coverChanged = _selectedCoverBytes.value != null

        return tagsChanged || coverChanged
    }

    /** Descarta las ediciones (incluida la carátula elegida) y vuelve a los tags originales. */
    fun resetChanges() {
        _currentTags.value = originalTags
        _selectedCoverBytes.value = null
        _searchResults.value = emptyList()
        _isSearching.value = false
    }

    /**
     * Busca carátulas en internet (iTunes Search): primero por canción (título + artista) y,
     * si no hay resultados, por álbum (artista + álbum).
     */
    fun searchOnlineCovers() {
        val tags = _currentTags.value ?: return
        // Usamos el título de la canción para la búsqueda principal
        val trackTitle = tags.title

        viewModelScope.launch {
            _isSearching.value = true
            _searchResults.value = emptyList()
            try {
                _searchResults.value = coverArtRepository.searchCovers(
                    artist = tags.artist,
                    album = tags.album,
                    trackTitle = trackTitle
                )
            } finally {
                _isSearching.value = false
            }
        }
    }

    /** Descarga la carátula del resultado elegido y la deja seleccionada para el guardado. */
    fun selectCover(result: CoverArtResult) {
        viewModelScope.launch {
            val bytes = coverArtRepository.downloadImageBytes(result.artworkUrl)
            if (bytes != null && bytes.isNotEmpty()) {
                _selectedCoverBytes.value = bytes
            }
        }
    }

    /**
     * Escribe las etiquetas en el archivo real y, si tiene éxito, actualiza título, artista
     * y álbum en Room. Un fallo al actualizar la base de datos no invalida el guardado del
     * archivo (el archivo ya quedó modificado).
     */
    fun save() {
        val tags = _currentTags.value ?: return
        val filePath = currentFilePath ?: return
        val trackId = currentTrackId ?: return
        if (_state.value is EditorState.Saving) return
        val selectedCoverBytes = _selectedCoverBytes.value

        viewModelScope.launch {
            _state.value = EditorState.Saving

            val result = withContext(Dispatchers.IO) {
                // Si hay una carátula seleccionada de internet, se incrusta en el archivo
                tagRepository.writeTags(filePath, tags, selectedCoverBytes)
            }
            when (result) {
                is TagResult.Success -> {
                    // 1. Actualizar los tags de texto en Room
                    try {
                        trackDao.updateTrackMetadata(
                            trackId = trackId,
                            title = tags.title,
                            artist = tags.artist,
                            album = tags.album
                        )
                    } catch (e: Exception) {
                        // No crítico: el archivo ya se guardó
                    }

                    // 2. Si se guardó una carátula nueva, cachearla con un nombre nuevo y
                    //    actualizar Room para que biblioteca y reproductor la muestren ya
                    var savedArtworkUri: String? = null
                    if (selectedCoverBytes != null) {
                        savedArtworkUri = cacheSavedArtwork(trackId, selectedCoverBytes)
                        if (savedArtworkUri != null) {
                            try {
                                trackDao.updateTrackArtwork(trackId, savedArtworkUri)
                            } catch (e: Exception) {
                                // No crítico: la carátula ya está en el archivo
                            }
                        }
                    }

                    // 3. Borrar la caché de imágenes de Coil (memoria y disco) para forzar
                    //    que se cargue la nueva carátula
                    clearImageCache()

                    val savedTags = if (selectedCoverBytes != null) {
                        tags.copy(hasArtwork = true)
                    } else {
                        tags
                    }
                    originalTags = savedTags
                    _currentTags.value = savedTags
                    if (selectedCoverBytes != null) {
                        _currentArtworkBytes.value = selectedCoverBytes
                    }
                    _selectedCoverBytes.value = null
                    _searchResults.value = emptyList()
                    _state.value = EditorState.Saved
                }
                is TagResult.Error -> {
                    _state.value = EditorState.Error(result.message)
                }
            }
        }
    }

    /**
     * Guarda [bytes] en la caché de carátulas de la app con un nombre nuevo (para que Coil
     * no reutilice la imagen anterior de la misma URI) y devuelve su URI `file://`. Borra la
     * carátula anterior de la caché si estaba en la misma carpeta `artworks`.
     */
    private suspend fun cacheSavedArtwork(trackId: Long, bytes: ByteArray): String? =
        withContext(Dispatchers.IO) {
            try {
                val artworksDir = File(context.cacheDir, ARTWORKS_DIR).apply { mkdirs() }
                val artworkFile = File(
                    artworksDir,
                    "${trackId}_${System.currentTimeMillis()}.jpg"
                )
                artworkFile.writeBytes(bytes)

                val previousUri = try {
                    trackDao.getTrackById(trackId)?.artworkUri
                } catch (e: Exception) {
                    null
                }
                if (!previousUri.isNullOrBlank() && previousUri.startsWith("file:")) {
                    val previousFile = Uri.parse(previousUri).path?.let { path -> File(path) }
                    if (previousFile != null &&
                        previousFile.parentFile?.canonicalPath == artworksDir.canonicalPath &&
                        previousFile.absolutePath != artworkFile.absolutePath
                    ) {
                        runCatching { previousFile.delete() }
                    }
                }

                Uri.fromFile(artworkFile).toString()
            } catch (e: Exception) {
                null
            }
        }

    /** Limpia la caché de memoria y disco del ImageLoader global de Coil. */
    @OptIn(ExperimentalCoilApi::class)
    private suspend fun clearImageCache() {
        withContext(Dispatchers.IO) {
            try {
                val imageLoader = Coil.imageLoader(context)
                imageLoader.memoryCache?.clear()
                imageLoader.diskCache?.clear()
            } catch (e: Exception) {
                // Ignorar si no hay caché configurada
            }
        }
    }

    /** Vuelve al estado editando si había etiquetas cargadas (descarta el último error). */
    fun clearError() {
        val current = _currentTags.value
        if (current != null) {
            _state.value = EditorState.Loaded(current)
        }
    }

    private companion object {
        const val ARTWORKS_DIR = "artworks"
    }
}

/** Fábrica manual del [TagEditorViewModel] (el proyecto no usa Hilt). */
class TagEditorViewModelFactory(
    private val context: Context,
    private val tagRepository: TagRepository,
    private val trackDao: TrackDao
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(TagEditorViewModel::class.java)) {
            return TagEditorViewModel(
                context.applicationContext,
                tagRepository,
                trackDao
            ) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
