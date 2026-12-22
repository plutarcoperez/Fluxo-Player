package com.ppf.fluxo.data.repository

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import com.ppf.fluxo.data.local.TrackDao
import com.ppf.fluxo.data.local.TrackEntity
import com.ppf.fluxo.data.local.toDomain
import com.ppf.fluxo.data.local.toEntity
import com.ppf.fluxo.domain.model.Folder
import com.ppf.fluxo.domain.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** Contrato de acceso a la música local del dispositivo. */
interface MusicRepository {

    /**
     * Escanea las pistas del dispositivo, las guarda en la base local y las devuelve.
     * [onProgress] se invoca en segundo plano tras procesar cada canción con el número
     * de canciones procesadas y el total.
     */
    suspend fun scanDeviceMusic(
        context: Context,
        onProgress: (current: Int, total: Int) -> Unit
    ): List<Track>

    /** Observa las pistas guardadas en la base local. */
    fun getAllTracks(): Flow<List<Track>>

    /** Devuelve una pista por su id, o null si no existe en la base local. */
    suspend fun getTrackById(trackId: Long): Track?

    /**
     * Devuelve el id de la pista guardada cuya ruta es [filePath] o, si no existe todavía,
     * la registra en Room leyendo sus metadatos básicos del archivo (título, artista, álbum,
     * duración y carátula). Devuelve `null` si no se pudo registrar.
     */
    suspend fun getOrInsertTrack(filePath: String): Long?

    /** Observa las carpetas que contienen canciones, agrupadas por directorio padre. */
    fun getFolders(): Flow<List<Folder>>

    /** Observa las carpetas de nivel superior (primer nivel dentro del almacenamiento). */
    fun getRootFolders(): Flow<List<Folder>>

    /** Observa las subcarpetas directas de [parentPath]. */
    fun getSubfoldersOf(parentPath: String): Flow<List<Folder>>

    /** Observa las canciones que están directamente dentro de [folderPath] (sin subcarpetas). */
    fun getTracksInFolder(folderPath: String): Flow<List<Track>>

    /** Indica si [folderPath] contiene al menos una subcarpeta con música. */
    suspend fun hasSubfolders(folderPath: String): Boolean

    /** Invierte el estado de favorito de una pista en la base local. */
    suspend fun toggleFavorite(trackId: Long)

    /** Indica si la pista indicada está marcada como favorita en la base local. */
    suspend fun isFavorite(trackId: Long): Boolean

    /** Observa las pistas marcadas como favoritas, ordenadas por título. */
    fun getFavoriteTracks(): Flow<List<Track>>

    /** Elimina físicamente del almacenamiento el archivo de audio [filePath], si existe. */
    suspend fun deletePhysicalFile(filePath: String)

    /**
     * Elimina la pista [trackId] de la base de datos local. Las relaciones con las playlists
     * se eliminan en cascada; el archivo de audio no se toca.
     */
    suspend fun deleteTrack(trackId: Long)

    /** Número de archivos omitidos por formato no soportado en el último escaneo. */
    val unsupportedFilesCount: StateFlow<Int>
}

/** Implementación de [MusicRepository] basada en MediaStore y Room. */
class MusicRepositoryImpl(
    private val trackDao: TrackDao,
    private val appContext: Context? = null
) : MusicRepository {

    private val _unsupportedFilesCount = MutableStateFlow(0)
    override val unsupportedFilesCount: StateFlow<Int> = _unsupportedFilesCount.asStateFlow()

    override suspend fun scanDeviceMusic(
        context: Context,
        onProgress: (current: Int, total: Int) -> Unit
    ): List<Track> =
        withContext(Dispatchers.IO) {
            // Metadatos de MediaStore (consulta) y total de canciones a procesar
            val result = queryDeviceTracks(context)
            val totalTracks = result.tracks.size
            onProgress(0, totalTracks)

            // Conserva los favoritos existentes para que un re-escaneo no los pierda
            val favoriteIds = trackDao.getFavoriteTrackIds().toSet()

            // Extrae la carátula embebida de cada pista (trabajo pesado, fuera del hilo principal)
            var artworksExtracted = 0
            val tracksWithArtwork = result.tracks.mapIndexed { index, track ->
                val artworkUri = extractArtwork(context, track.id, track.uri)
                if (artworkUri != null) artworksExtracted++

                // Notifica el progreso después de procesar cada canción (metadatos + carátula)
                onProgress(index + 1, totalTracks)

                track.copy(
                    artworkUri = artworkUri,
                    isFavorite = track.id in favoriteIds
                )
            }
            Log.d(TAG, "Carátulas extraídas: $artworksExtracted/$totalTracks")

            // Conserva las pistas externas (id negativo) que aún no están en MediaStore para
            // que un re-escaneo no las elimine de Room ni de las listas de reproducción
            val scannedPaths = tracksWithArtwork.mapTo(HashSet()) { track -> track.path }
            val preservedExternalTracks = trackDao.getAllTracksSync()
                .filter { entity -> entity.id < 0L && entity.path !in scannedPaths }

            // Reemplaza la biblioteca local para no conservar pistas antiguas no soportadas
            trackDao.replaceAll(
                tracksWithArtwork.map { it.toEntity() } + preservedExternalTracks
            )

            _unsupportedFilesCount.value = result.unsupportedCount
            Log.d(TAG, "Filtrados ${result.unsupportedCount} archivos no soportados")

            tracksWithArtwork
        }

    override fun getAllTracks(): Flow<List<Track>> =
        trackDao.getAllTracks().map { entities -> entities.map { it.toDomain() } }

    override suspend fun getTrackById(trackId: Long): Track? =
        trackDao.getTrackById(trackId)?.toDomain()

    override suspend fun getOrInsertTrack(filePath: String): Long? =
        withContext(Dispatchers.IO) {
            val file = File(filePath)
            if (!file.isFile) return@withContext null

            // Normaliza la ruta (/sdcard/... y /storage/emulated/0/... son el mismo archivo)
            val canonicalPath = try {
                file.canonicalPath
            } catch (error: Exception) {
                file.absolutePath
            }

            // 1. Si ya existe una pista guardada con esa ruta, se reutiliza su id
            trackDao.getTrackByPath(filePath)?.let { existing -> return@withContext existing.id }
            if (canonicalPath != filePath) {
                trackDao.getTrackByPath(canonicalPath)?.let { existing ->
                    return@withContext existing.id
                }
            }

            // 2. Si no existe, extraer metadatos básicos con MediaMetadataRetriever
            val fileName = file.nameWithoutExtension.ifBlank { UNKNOWN_TITLE }
            var title = fileName
            var artist = "Desconocido"
            var album = "Desconocido"
            var duration = 0L
            var artworkBytes: ByteArray? = null

            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(canonicalPath)
                title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                    ?.trim().orEmpty().ifBlank { fileName }
                artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?.trim().orEmpty()
                    .ifBlank {
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                            ?.trim().orEmpty()
                    }
                    .ifBlank { "Desconocido" }
                album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                    ?.trim().orEmpty().ifBlank { "Desconocido" }
                duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                artworkBytes = retriever.embeddedPicture
            } catch (error: Exception) {
                Log.w(TAG, "No se pudieron leer los metadatos de $filePath", error)
            } finally {
                try {
                    retriever.release()
                } catch (error: Exception) {
                    Log.w(TAG, "No se pudo liberar MediaMetadataRetriever", error)
                }
            }

            // 3. Id negativo reservado para pistas externas (MediaStore usa ids positivos)
            var newId = -(kotlin.math.abs(canonicalPath.hashCode().toLong()) + 1L)
            while (trackDao.getTrackById(newId) != null) {
                newId -= 1L
            }

            // 4. Guardar la carátula embebida (si la hay) en la caché de la app
            val artworkUri = artworkBytes
                ?.takeIf { bytes -> bytes.isNotEmpty() }
                ?.let { bytes ->
                    appContext?.let { context ->
                        try {
                            val artworksDir = File(context.cacheDir, ARTWORKS_DIR).apply { mkdirs() }
                            val artworkFile = File(artworksDir, "$newId.jpg")
                            artworkFile.writeBytes(bytes)
                            Uri.fromFile(artworkFile).toString()
                        } catch (error: Exception) {
                            Log.w(TAG, "No se pudo guardar la carátula de $filePath", error)
                            null
                        }
                    }
                }

            val canonicalFile = File(canonicalPath)
            val newTrack = TrackEntity(
                id = newId,
                title = title,
                artist = artist,
                album = album,
                duration = duration,
                uri = Uri.fromFile(canonicalFile).toString(),
                artworkUri = artworkUri,
                path = canonicalPath,
                isFavorite = false
            )
            try {
                trackDao.insertTrack(newTrack)
                newId
            } catch (error: Exception) {
                Log.w(TAG, "No se pudo registrar la pista externa $filePath", error)
                null
            }
        }

    override fun getFolders(): Flow<List<Folder>> =
        getAllTracks().map { tracks -> buildFolders(tracks) }

    override fun getRootFolders(): Flow<List<Folder>> =
        getAllTracks().map { tracks ->
            val directories = tracks
                .map { track -> track.getParentDirectory() }
                .filter { directory -> directory.isNotBlank() }
            directories
                .mapNotNull { directory -> extractRootFolder(directory) }
                .distinct()
                .map { rootPath ->
                    buildHierarchicalFolder(rootPath, parentPath = null, tracks = tracks)
                }
                .sortedBy { folder -> folder.name.lowercase(Locale.ROOT) }
        }

    override fun getSubfoldersOf(parentPath: String): Flow<List<Folder>> =
        getAllTracks().map { tracks ->
            val normalizedParent = normalizeDirectory(parentPath)
            val prefix = if (normalizedParent == "/") "/" else "$normalizedParent/"
            tracks
                .map { track -> track.getParentDirectory() }
                // Solo directorios dentro del padre; se toma el primer segmento para
                // quedarse únicamente con las subcarpetas directas (un nivel más abajo)
                .filter { directory ->
                    directory.startsWith(prefix) && directory.length > prefix.length
                }
                .map { directory ->
                    prefix + directory.removePrefix(prefix).substringBefore('/')
                }
                .distinct()
                .map { subfolderPath ->
                    buildHierarchicalFolder(
                        folderPath = subfolderPath,
                        parentPath = normalizedParent,
                        tracks = tracks
                    )
                }
                .sortedBy { folder -> folder.name.lowercase(Locale.ROOT) }
        }

    override fun getTracksInFolder(folderPath: String): Flow<List<Track>> =
        getAllTracks().map { tracks ->
            val normalizedFolder = normalizeDirectory(folderPath)
            tracks.filter { track -> track.getParentDirectory() == normalizedFolder }
        }

    override suspend fun hasSubfolders(folderPath: String): Boolean {
        val normalizedFolder = normalizeDirectory(folderPath)
        val tracks = trackDao.getAllTracksSync().map { entity -> entity.toDomain() }
        return countDirectSubfolders(normalizedFolder, tracks) > 0
    }

    /** Normaliza una ruta de directorio quitando barras finales (salvo la raíz "/"). */
    private fun normalizeDirectory(path: String): String {
        val trimmed = path.trimEnd('/')
        return if (trimmed.isEmpty() && path.startsWith("/")) "/" else trimmed
    }

    /**
     * Extrae la carpeta raíz de nivel superior para una ruta de directorio: en el
     * almacenamiento principal es el primer segmento tras `/storage/emulated/0/`.
     */
    private fun extractRootFolder(directoryPath: String): String? {
        val normalized = normalizeDirectory(directoryPath)
        if (normalized.isEmpty()) return null
        val primaryPrefix = "/storage/emulated/0/"
        if (normalized.startsWith(primaryPrefix)) {
            val relative = normalized.removePrefix(primaryPrefix)
            val firstSegment = relative.substringBefore('/')
            return if (firstSegment.isEmpty()) primaryPrefix.trimEnd('/') else primaryPrefix + firstSegment
        }
        // Otras unidades (p. ej. tarjeta SD): la raíz es el volumen /storage/<volumen>
        if (normalized.startsWith("/storage/")) {
            val volume = normalized.removePrefix("/storage/").substringBefore('/')
            return if (volume.isEmpty()) null else "/storage/$volume"
        }
        return null
    }

    /** Construye un [Folder] jerárquico con contadores de canciones y subcarpetas directas. */
    private fun buildHierarchicalFolder(
        folderPath: String,
        parentPath: String?,
        tracks: List<Track>
    ): Folder {
        val directories = tracks.map { track -> track.getParentDirectory() }
        val recursiveTrackCount = directories.count { directory ->
            directory == folderPath || directory.startsWith("$folderPath/")
        }
        val subfolderCount = countDirectSubfolders(folderPath, tracks)
        return Folder(
            path = folderPath,
            name = folderPath.substringAfterLast('/').ifBlank { Folder.nameFromPath(folderPath) },
            trackCount = recursiveTrackCount,
            parentPath = parentPath,
            hasSubfolders = subfolderCount > 0,
            subfolderCount = subfolderCount
        )
    }

    /** Cuenta las subcarpetas directas (un nivel) de [folderPath] que contienen canciones. */
    private fun countDirectSubfolders(folderPath: String, tracks: List<Track>): Int {
        val prefix = if (folderPath == "/") "/" else "$folderPath/"
        return tracks
            .map { track -> track.getParentDirectory() }
            .filter { directory -> directory.startsWith(prefix) && directory.length > prefix.length }
            .map { directory -> directory.removePrefix(prefix).substringBefore('/') }
            .filter { segment -> segment.isNotEmpty() }
            .distinct()
            .size
    }

    override suspend fun toggleFavorite(trackId: Long) {
        val currentState = trackDao.getFavoriteState(trackId) ?: return
        trackDao.updateFavorite(trackId, !currentState)
    }

    override suspend fun isFavorite(trackId: Long): Boolean =
        trackDao.getTrackById(trackId)?.isFavorite ?: false

    override fun getFavoriteTracks(): Flow<List<Track>> =
        trackDao.getFavoriteTracks().map { entities -> entities.map { it.toDomain() } }

    override suspend fun deletePhysicalFile(filePath: String) {
        if (filePath.isBlank()) return
        withContext(Dispatchers.IO) {
            val file = File(filePath)
            var deleted = try {
                !file.exists() || file.delete()
            } catch (error: Exception) {
                Log.w(TAG, "No se pudo borrar el archivo $filePath", error)
                false
            }

            val context = appContext
            if (!deleted && context != null) {
                // Fallback para Scoped Storage (Android 10+): borrar a través de MediaStore
                try {
                    val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                    val selection = "${MediaStore.Audio.Media.DATA} = ?"
                    val selectionArgs = arrayOf(filePath)

                    // 1) Intento directo por selección sobre la colección de audio
                    var rows = try {
                        context.contentResolver.delete(collection, selection, selectionArgs)
                    } catch (error: Exception) {
                        Log.w(TAG, "No se pudo borrar por selección en MediaStore: $filePath", error)
                        0
                    }

                    // 2) Si no, localizar los IDs que apuntan al archivo y borrar sus URIs
                    if (rows <= 0) {
                        context.contentResolver.query(
                            collection,
                            arrayOf(MediaStore.Audio.Media._ID),
                            selection,
                            selectionArgs,
                            null
                        )?.use { cursor ->
                            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                            while (cursor.moveToNext()) {
                                val uri = ContentUris.withAppendedId(
                                    collection,
                                    cursor.getLong(idColumn)
                                )
                                try {
                                    rows += context.contentResolver.delete(uri, null, null)
                                } catch (error: Exception) {
                                    Log.w(TAG, "No se pudo borrar el URI de MediaStore $uri", error)
                                }
                            }
                        }
                    }
                    if (rows > 0) deleted = !file.exists()
                } catch (error: Exception) {
                    Log.w(TAG, "No se pudo borrar el archivo desde MediaStore: $filePath", error)
                }
            }

            // Si el archivo ya no existe (o se borró), pedir a MediaStore que actualice su índice
            if (!file.exists()) {
                context?.let { ctx ->
                    runCatching {
                        android.media.MediaScannerConnection.scanFile(
                            ctx,
                            arrayOf(filePath),
                            arrayOf("audio/*"),
                            null
                        )
                    }
                }
            } else {
                Log.w(TAG, "El archivo no se pudo eliminar físicamente: $filePath")
            }
        }
    }

    override suspend fun deleteTrack(trackId: Long) {
        withContext(Dispatchers.IO) {
            try {
                trackDao.deleteTracksByIds(listOf(trackId))
            } catch (error: Exception) {
                Log.w(TAG, "No se pudo eliminar la pista $trackId de Room", error)
            }
            // Limpia la carátula cacheada de la pista si existía
            appContext?.let { context ->
                runCatching {
                    File(File(context.cacheDir, ARTWORKS_DIR), "$trackId.jpg").delete()
                }
            }
        }
    }

    /** Consulta MediaStore para obtener las pistas de música soportadas del almacenamiento externo. */
    private fun queryDeviceTracks(context: Context): ScanResult {
        val contentResolver = context.contentResolver
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DATA
        )
        // Solo pistas de música reales (excluye tonos, alarmas y notificaciones)
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

        val tracks = mutableListOf<Track>()
        var unsupportedCount = 0

        contentResolver.query(
            collection,
            projection,
            selection,
            null,
            sortOrder
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val displayNameColumn =
                cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val pathColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)

            while (cursor.moveToNext()) {
                val displayName = cursor.getString(displayNameColumn).orEmpty()
                // Ignora formatos que ExoPlayer no reproduce (wma, aac, amr, etc.)
                if (!isSupportedAudioFile(displayName)) {
                    unsupportedCount++
                    continue
                }

                val id = cursor.getLong(idColumn)
                val title = cursor.getString(titleColumn).orUnknown(UNKNOWN_TITLE)
                val artist = cursor.getString(artistColumn).orUnknown(UNKNOWN_ARTIST)
                val album = cursor.getString(albumColumn).orUnknown(UNKNOWN_ALBUM)
                val duration = cursor.getLong(durationColumn)
                val uri = ContentUris.withAppendedId(collection, id).toString()
                // DATA contiene la ruta completa del archivo (necesaria para agrupar por carpetas)
                val path = cursor.getString(pathColumn).orEmpty()

                tracks += Track(
                    id = id,
                    title = title,
                    artist = artist,
                    album = album,
                    duration = duration,
                    uri = uri,
                    path = path
                )
            }
        }

        return ScanResult(tracks = tracks, unsupportedCount = unsupportedCount)
    }

    /**
     * Obtiene la carátula embebida de una pista con [MediaMetadataRetriever], la guarda
     * como JPEG en `cacheDir/artworks/{trackId}.jpg` y devuelve su URI local.
     */
    private fun extractArtwork(context: Context, trackId: Long, mediaUri: String): String? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, Uri.parse(mediaUri))
            val picture = retriever.embeddedPicture
            if (picture == null || picture.isEmpty()) return null

            val artworksDir = File(context.cacheDir, ARTWORKS_DIR).apply { mkdirs() }
            val artworkFile = File(artworksDir, "$trackId.jpg")
            artworkFile.writeBytes(picture)
            Uri.fromFile(artworkFile).toString()
        } catch (error: Exception) {
            Log.w(TAG, "No se pudo extraer la carátula de la pista $trackId", error)
            null
        } finally {
            try {
                retriever.release()
            } catch (error: Exception) {
                Log.w(TAG, "No se pudo liberar MediaMetadataRetriever", error)
            }
        }
    }

    /** Devuelve un texto de reserva si MediaStore no conoce el dato ("<unknown>" o vacío). */
    private fun String?.orUnknown(fallback: String): String =
        if (isNullOrBlank() || this == MediaStore.UNKNOWN_STRING) fallback else this

    private data class ScanResult(
        val tracks: List<Track>,
        val unsupportedCount: Int
    )

    private companion object {
        const val TAG = "MusicRepository"
        const val ARTWORKS_DIR = "artworks"
        const val UNKNOWN_TITLE = "Sin título"
        const val UNKNOWN_ARTIST = "Artista desconocido"
        const val UNKNOWN_ALBUM = "Álbum desconocido"
    }
}

// Extensiones de audio que ExoPlayer reproduce de forma fiable en local
private val SUPPORTED_AUDIO_EXTENSIONS = setOf("mp3", "flac", "ogg", "wav", "m4a", "opus")

/**
 * Agrupa las pistas por su directorio padre y devuelve las carpetas con su nombre
 * legible y número de canciones, ordenadas alfabéticamente por nombre.
 */
internal fun buildFolders(tracks: List<Track>): List<Folder> =
    tracks
        .filter { track -> track.path.isNotBlank() }
        .groupBy { track -> track.path.substringBeforeLast('/', missingDelimiterValue = "") }
        .map { (directory, directoryTracks) ->
            Folder(
                path = directory,
                name = Folder.nameFromPath(directory),
                trackCount = directoryTracks.size
            )
        }
        .sortedBy { folder -> folder.name.lowercase(Locale.ROOT) }

/**
 * Indica si el nombre de archivo tiene una extensión soportada.
 * Se excluyen explícitamente formatos como .wma, .aac y .amr.
 */
internal fun isSupportedAudioFile(displayName: String): Boolean {
    val extension = displayName
        .substringAfterLast('.', missingDelimiterValue = "")
        .lowercase(Locale.ROOT)
    return extension in SUPPORTED_AUDIO_EXTENSIONS
}
