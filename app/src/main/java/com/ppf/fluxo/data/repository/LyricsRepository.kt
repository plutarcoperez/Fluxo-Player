package com.ppf.fluxo.data.repository

import android.content.Context
import android.net.Uri
import android.util.Log
import com.ppf.fluxo.data.model.LyricLine
import com.ppf.fluxo.data.model.Lyrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.TagOptionSingleton
import java.io.File

/**
 * Lee letras locales de una canción:
 * 1. Archivo externo `.lrc` junto al audio (mismo nombre, extensión `.lrc`).
 * 2. Letras incrustadas en los metadatos del audio (por ejemplo USLT/ID3), vía JAudiotagger.
 */
class LyricsRepository(private val context: Context) {

    init {
        // JAudiotagger necesita el modo Android antes de leer metadatos en el dispositivo
        runCatching { TagOptionSingleton.getInstance().setAndroid(true) }
    }

    /**
     * Devuelve la letra local de [filePath] si existe como `.lrc` adyacente o incrustada en los
     * tags del archivo; `null` si no hay ninguna.
     */
    suspend fun getLocalLyrics(
        filePath: String,
        title: String,
        artist: String
    ): Lyrics? = withContext(Dispatchers.IO) {
        if (filePath.isBlank()) return@withContext null
        try {
            val localFile = resolveLocalFile(filePath) ?: return@withContext null

            // 1. Archivo .lrc externo junto al archivo de audio
            val basePath = if (filePath.startsWith("content://")) {
                localFile.absolutePath
            } else {
                filePath
            }
            val lrcFile = File(basePath.substringBeforeLast('.', basePath) + ".lrc")
            if (lrcFile.isFile && lrcFile.canRead()) {
                val content = runCatching { lrcFile.readText() }.getOrNull()
                if (!content.isNullOrBlank()) {
                    return@withContext parseLrcContent(content)
                }
            }

            // 2. Letras incrustadas en los metadatos del archivo
            val embeddedLyrics = readEmbeddedLyrics(localFile)
            if (!embeddedLyrics.isNullOrBlank()) {
                return@withContext parseLrcContent(embeddedLyrics)
            }

            null
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "No se pudieron leer letras locales de $filePath", error)
            null
        }
    }

    /** Devuelve un [File] legible para [filePath]; copia URIs `content://` a caché si hace falta. */
    private fun resolveLocalFile(filePath: String): File? {
        if (filePath.startsWith("content://")) {
            return try {
                val cached = File(context.cacheDir, "lyrics_source_${filePath.hashCode()}.audio")
                if (!cached.isFile || cached.length() == 0L) {
                    val input = context.contentResolver.openInputStream(Uri.parse(filePath))
                        ?: return null
                    input.use { source ->
                        cached.outputStream().use { target -> source.copyTo(target) }
                    }
                }
                cached.takeIf { it.isFile && it.length() > 0L }
            } catch (error: Exception) {
                Log.w(TAG, "No se pudo abrir el URI de audio para letras: $filePath", error)
                null
            }
        }
        return File(filePath).takeIf { it.isFile }
    }

    /** Lee la letra incrustada en los tags (USLT/ID3, Vorbis LYRICS, etc.) con JAudiotagger. */
    private fun readEmbeddedLyrics(file: File): String? {
        return try {
            val audioFile = AudioFileIO.read(file)
            val tag = audioFile.tag ?: return null
            tag.getFirst(FieldKey.LYRICS)?.trim()?.takeIf { it.isNotEmpty() }
        } catch (error: Exception) {
            Log.w(TAG, "No se pudo leer la letra incrustada de ${file.absolutePath}", error)
            null
        }
    }

    /**
     * Interpreta contenido LRC o texto plano. Admite varias marcas de tiempo por línea,
     * marcas `[mm:ss.xx]` / `[mm:ss.xxx]` / `[mm:ss:xx]` y omite etiquetas de metadatos LRC
     * como `[ar:...]`, `[ti:...]` u `[offset:...]`.
     */
    internal fun parseLrcContent(content: String): Lyrics {
        val lines = mutableListOf<LyricLine>()

        content.lines().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach

            val timeMatches = LRC_TIME_TAG_REGEX.findAll(line).toList()
            if (timeMatches.isNotEmpty()) {
                val text = line.substring(timeMatches.last().range.last + 1).trim()
                timeMatches.forEach { match ->
                    val minutes = match.groupValues[1].toLongOrNull() ?: 0L
                    val seconds = match.groupValues[2].toLongOrNull() ?: 0L
                    val millis = fractionToMillis(match.groupValues[3])
                    lines += LyricLine(
                        timestamp = (minutes * 60L + seconds) * 1000L + millis,
                        text = text
                    )
                }
            } else if (!LRC_METADATA_TAG_REGEX.matches(line)) {
                lines += LyricLine(timestamp = null, text = line)
            }
        }

        val isSynced = lines.any { line -> line.timestamp != null }
        val ordered = if (isSynced) {
            lines.sortedWith(
                compareBy<LyricLine> { line -> line.timestamp ?: Long.MAX_VALUE }
            )
        } else {
            lines
        }
        return Lyrics(
            text = ordered.joinToString("\n") { line -> line.text },
            isSynced = isSynced,
            lines = ordered
        )
    }

    private fun fractionToMillis(fraction: String): Long = when (fraction.length) {
        1 -> fraction.toLongOrNull()?.times(100L) ?: 0L
        2 -> fraction.toLongOrNull()?.times(10L) ?: 0L
        3 -> fraction.toLongOrNull() ?: 0L
        else -> 0L
    }

    private companion object {
        const val TAG = "LyricsRepository"
        val LRC_TIME_TAG_REGEX = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")
        val LRC_METADATA_TAG_REGEX = Regex("^\\[[a-zA-Z#]+:.*]$")
    }
}
