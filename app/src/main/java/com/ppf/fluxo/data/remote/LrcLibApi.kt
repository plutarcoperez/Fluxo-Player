package com.ppf.fluxo.data.remote

import android.util.Log
import com.ppf.fluxo.data.model.LyricLine
import com.ppf.fluxo.data.model.Lyrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Cliente de la API pública de LRCLIB (sin API key) para obtener letras online.
 * Primero usa la letra sincronizada si existe; si no, la letra en texto plano.
 */
object LrcLibApi {

    private const val BASE_URL = "https://lrclib.net/api/get"
    private const val TAG = "LrcLibApi"
    private const val USER_AGENT = "Fluxo-Android/1.0"

    /** Busca en LRCLIB la letra de [title] de [artist]. Devuelve `null` si no existe o falla. */
    suspend fun searchLyrics(title: String, artist: String): Lyrics? =
        withContext(Dispatchers.IO) {
            if (title.isBlank() && artist.isBlank()) return@withContext null

            var connection: HttpURLConnection? = null
            try {
                val query = "track_name=${encode(title)}&artist_name=${encode(artist)}"
                val url = URL("$BASE_URL?$query")

                connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 10_000
                    setRequestProperty("User-Agent", USER_AGENT)
                    setRequestProperty("Accept", "application/json")
                }

                if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                    return@withContext null
                }

                val jsonText = connection.inputStream.bufferedReader().use { reader ->
                    reader.readText()
                }
                val json = JSONObject(jsonText)

                val syncedLyrics = if (json.isNull("syncedLyrics")) {
                    null
                } else {
                    json.optString("syncedLyrics").takeIf { it.isNotBlank() }
                }
                val plainLyrics = if (json.isNull("plainLyrics")) {
                    null
                } else {
                    json.optString("plainLyrics").takeIf { it.isNotBlank() }
                }

                when {
                    syncedLyrics != null -> parseSyncedLyrics(syncedLyrics)
                    plainLyrics != null -> parsePlainLyrics(plainLyrics)
                    else -> null
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(TAG, "No se pudo buscar la letra en LRCLIB ($title - $artist)", error)
                null
            } finally {
                connection?.disconnect()
            }
        }

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    /** Convierte `[mm:ss.xx] texto` de LRCLIB en [Lyrics] sincronizadas. */
    private fun parseSyncedLyrics(syncedText: String): Lyrics {
        val lines = mutableListOf<LyricLine>()

        syncedText.lines().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach

            val matches = TIME_TAG_REGEX.findAll(line).toList()
            if (matches.isEmpty()) {
                if (!METADATA_TAG_REGEX.matches(line)) {
                    lines += LyricLine(timestamp = null, text = line)
                }
                return@forEach
            }
            val text = line.substring(matches.last().range.last + 1).trim()
            matches.forEach { match ->
                val minutes = match.groupValues[1].toLongOrNull() ?: 0L
                val seconds = match.groupValues[2].toLongOrNull() ?: 0L
                val millis = when (match.groupValues[3].length) {
                    1 -> (match.groupValues[3].toLongOrNull() ?: 0L) * 100L
                    2 -> (match.groupValues[3].toLongOrNull() ?: 0L) * 10L
                    3 -> match.groupValues[3].toLongOrNull() ?: 0L
                    else -> 0L
                }
                lines += LyricLine(
                    timestamp = (minutes * 60L + seconds) * 1000L + millis,
                    text = text
                )
            }
        }

        val ordered = lines.sortedWith(
            compareBy<LyricLine> { line -> line.timestamp ?: Long.MAX_VALUE }
        )
        return Lyrics(
            text = ordered.joinToString("\n") { line -> line.text },
            isSynced = ordered.any { line -> line.timestamp != null },
            lines = ordered
        )
    }

    private fun parsePlainLyrics(plainText: String): Lyrics {
        val lines = plainText.lines().map { line -> LyricLine(timestamp = null, text = line) }
        return Lyrics(
            text = plainText,
            isSynced = false,
            lines = lines
        )
    }

    private val TIME_TAG_REGEX = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")
    private val METADATA_TAG_REGEX = Regex("^\\[[a-zA-Z#]+:.*]$")
}
