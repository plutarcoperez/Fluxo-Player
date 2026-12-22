package com.ppf.fluxo.data.repository

import android.content.ContentUris
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** Archivo de lista de reproducción (.m3u / .m3u8) encontrado en el dispositivo. */
data class PlaylistFile(
    val name: String,
    val path: String,
    val trackCount: Int
)

/** Contrato para buscar e importar listas de reproducción en formato M3U/M3U8. */
interface PlaylistImportRepository {

    /** Busca archivos .m3u y .m3u8 en el dispositivo. */
    suspend fun scanPlaylistFiles(context: Context): List<PlaylistFile>

    /** Importa el archivo indicado como una lista de Fluxo y devuelve el id de la lista creada. */
    suspend fun importPlaylist(context: Context, playlistFile: PlaylistFile): Long
}

/**
 * Implementación de [PlaylistImportRepository]: busca playlists en MediaStore y en las
 * carpetas comunes de almacenamiento, y las convierte en listas de Fluxo emparejando
 * las rutas del M3U con las pistas guardadas en Room.
 */
class PlaylistImportRepositoryImpl(
    private val playlistRepository: PlaylistRepository,
    private val musicRepository: MusicRepository
) : PlaylistImportRepository {

    override suspend fun scanPlaylistFiles(context: Context): List<PlaylistFile> =
        withContext(Dispatchers.IO) {
            val candidates = linkedMapOf<String, File>()

            queryMediaStorePlaylists(context).forEach { file -> addCandidate(candidates, file) }
            collectStoragePlaylists(context).forEach { file -> addCandidate(candidates, file) }

            candidates.values
                .mapNotNull { file ->
                    val path = canonicalPath(file)
                    val fileName = file.name
                    if (!isPlaylistFileName(fileName)) return@mapNotNull null

                    val lines = readPlaylistLines(context, path)
                    val trackCount = parseM3uTrackPaths(lines).distinct().size
                    PlaylistFile(
                        name = playlistNameFromFileName(fileName),
                        path = path,
                        trackCount = trackCount
                    )
                }
                .sortedBy { playlist -> playlist.name.lowercase(Locale.ROOT) }
        }

    override suspend fun importPlaylist(
        context: Context,
        playlistFile: PlaylistFile
    ): Long = withContext(Dispatchers.IO) {
        val lines = readPlaylistLines(context, playlistFile.path)
        val entries = parseM3uTrackPaths(lines)

        // Índice de pistas de Room por ruta canónica para emparejar las entradas del M3U
        val tracksByPath = musicRepository.getAllTracks()
            .first()
            .filter { track -> track.path.isNotBlank() }
            .associateBy { track -> canonicalPath(track.path) }

        val matchedTrackIds = LinkedHashSet<Long>()
        for (entry in entries) {
            val resolvedPath = resolveM3uEntryPath(playlistFile.path, entry) ?: continue
            val track = tracksByPath[resolvedPath] ?: continue
            matchedTrackIds += track.id
        }

        val playlistName = playlistFile.name.trim().ifBlank {
            playlistNameFromFileName(File(playlistFile.path).name)
        }
        val playlistId = playlistRepository.createPlaylist(playlistName)
        matchedTrackIds.forEach { trackId ->
            playlistRepository.addTrackToPlaylist(playlistId, trackId)
        }

        Log.d(
            TAG,
            "Playlist \"$playlistName\" importada con ${matchedTrackIds.size} canciones"
        )
        playlistId
    }

    /** Consulta MediaStore.Files buscando archivos con extensión .m3u o .m3u8. */
    @Suppress("DEPRECATION")
    private fun queryMediaStorePlaylists(context: Context): List<File> {
        val result = mutableListOf<File>()
        val collection = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.DATA
        )
        val selection = "(${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ? " +
            "OR ${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ?)"
        val selectionArgs = arrayOf("%.m3u", "%.m3u8")

        try {
            context.contentResolver.query(
                collection,
                projection,
                selection,
                selectionArgs,
                null
            )?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val dataIndex = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA)
                while (cursor.moveToNext()) {
                    val name = if (nameIndex >= 0) cursor.getString(nameIndex) else null
                    val data = if (dataIndex >= 0) cursor.getString(dataIndex) else null
                    if (!data.isNullOrBlank()) {
                        val fileName = name ?: File(data).name
                        if (isPlaylistFileName(fileName)) {
                            result += File(data)
                        }
                    }
                }
            }
        } catch (error: Exception) {
            Log.w(TAG, "No se pudo consultar MediaStore para buscar playlists", error)
        }
        return result
    }

    /** Recorre las carpetas comunes (Music y Download) buscando playlists M3U/M3U8. */
    private fun collectStoragePlaylists(context: Context): List<File> {
        val roots = buildList {
            add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC))
            add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS))
            context.getExternalFilesDir(Environment.DIRECTORY_MUSIC)?.let { add(it) }
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.let { add(it) }
        }

        val found = linkedMapOf<String, File>()
        roots.forEach { root ->
            try {
                walkPlaylistFiles(root, depth = 0, out = found)
            } catch (error: Exception) {
                Log.w(TAG, "No se pudo recorrer la carpeta ${root.path}", error)
            }
        }
        return found.values.toList()
    }

    private fun walkPlaylistFiles(
        directory: File,
        depth: Int,
        out: MutableMap<String, File>
    ) {
        if (depth > MAX_SCAN_DEPTH || !directory.isDirectory) return
        val children = try {
            directory.listFiles()
        } catch (error: SecurityException) {
            Log.w(TAG, "Sin acceso a la carpeta ${directory.path}", error)
            null
        } ?: return

        for (child in children) {
            if (child.name.startsWith(".")) continue
            if (child.isDirectory) {
                walkPlaylistFiles(child, depth + 1, out)
            } else if (isPlaylistFileName(child.name)) {
                addCandidate(out, child)
            }
        }
    }

    private fun addCandidate(candidates: MutableMap<String, File>, file: File) {
        val path = canonicalPath(file)
        candidates.putIfAbsent(path, File(path))
    }

    /** Lee el archivo M3U como UTF-8; si la ruta directa falla, intenta vía MediaStore. */
    private fun readPlaylistLines(context: Context, path: String): List<String> {
        val direct = try {
            val file = File(path)
            if (file.isFile && file.canRead()) file.readLines(Charsets.UTF_8) else null
        } catch (error: Exception) {
            Log.w(TAG, "Lectura directa fallida para $path", error)
            null
        }
        if (direct != null) return direct
        return readPlaylistLinesFromMediaStore(context, path).orEmpty()
    }

    @Suppress("DEPRECATION")
    private fun readPlaylistLinesFromMediaStore(context: Context, path: String): List<String>? {
        return try {
            val collection = MediaStore.Files.getContentUri("external")
            val projection = arrayOf(MediaStore.Files.FileColumns._ID)
            val selection = "${MediaStore.Files.FileColumns.DATA} = ?"
            context.contentResolver.query(
                collection,
                projection,
                selection,
                arrayOf(path),
                null
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return null
                val uri = ContentUris.withAppendedId(collection, cursor.getLong(0))
                context.contentResolver.openInputStream(uri)
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { reader -> reader.readLines() }
            }
        } catch (error: Exception) {
            Log.w(TAG, "Lectura vía MediaStore fallida para $path", error)
            null
        }
    }

    private companion object {
        const val TAG = "PlaylistImportRepository"
        const val MAX_SCAN_DEPTH = 4
    }
}

private fun isPlaylistFileName(fileName: String): Boolean =
    fileName.endsWith(".m3u", ignoreCase = true) ||
        fileName.endsWith(".m3u8", ignoreCase = true)

/** Quita la extensión .m3u/.m3u8 del nombre del archivo para usarlo como nombre de la lista. */
internal fun playlistNameFromFileName(fileName: String): String {
    val name = when {
        fileName.endsWith(".m3u8", ignoreCase = true) -> fileName.dropLast(5)
        fileName.endsWith(".m3u", ignoreCase = true) -> fileName.dropLast(4)
        else -> fileName.substringBeforeLast('.', fileName)
    }
    return name.trim().ifBlank { "Lista importada" }
}

/**
 * Devuelve las rutas de canciones de un M3U: ignora líneas vacías y las que empiezan
 * por '#' (comentarios y metadatos como #EXTM3U o #EXTINF), y quita el BOM si existe.
 */
internal fun parseM3uTrackPaths(lines: List<String>): List<String> =
    lines.asSequence()
        .map { line -> line.trim().removePrefix("\uFEFF").trim() }
        .filter { line -> line.isNotEmpty() && !line.startsWith("#") }
        .toList()

/**
 * Resuelve una entrada de un M3U a una ruta canónica del dispositivo.
 * Soporta rutas absolutas, relativas al archivo M3U y URIs file://. Las URLs de red
 * (streaming) se ignoran porque Fluxo es offline.
 */
internal fun resolveM3uEntryPath(playlistFilePath: String, entry: String): String? {
    val trimmed = entry.trim().removePrefix("\uFEFF").trim()
    if (trimmed.isEmpty()) return null

    val unified = trimmed.replace('\\', '/')
    val rawPath = when {
        unified.startsWith("file://", ignoreCase = true) -> {
            val rest = unified.substring("file://".length)
            if (rest.startsWith("/")) rest else rest.substringAfter('/', missingDelimiterValue = "")
        }
        unified.contains("://") -> return null
        unified.startsWith("/") -> unified
        else -> {
            val parent = File(playlistFilePath).parent ?: return null
            File(parent, unified).path
        }
    }
    return canonicalPath(rawPath)
}

private fun canonicalPath(path: String): String =
    canonicalPath(File(path))

private fun canonicalPath(file: File): String =
    try {
        file.canonicalPath
    } catch (error: Exception) {
        file.absolutePath
    }
