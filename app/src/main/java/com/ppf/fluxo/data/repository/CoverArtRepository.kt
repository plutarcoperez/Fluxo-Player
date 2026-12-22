package com.ppf.fluxo.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class CoverArtResult(
    val artworkUrl: String,
    val collectionName: String,
    val artistName: String
)

class CoverArtRepository {

    suspend fun searchCovers(artist: String, album: String, trackTitle: String): List<CoverArtResult> {
        return withContext(Dispatchers.IO) {
            // Limpiar los inputs antes de buscar
            val cleanArtist = cleanSearchQuery(artist)
            val cleanTitle = cleanSearchQuery(trackTitle)
            val cleanAlbum = cleanSearchQuery(album)

            // 1. Búsqueda principal: Canción + Artista
            var results = searchItunes(cleanArtist, cleanTitle, "song")

            // 2. FALLBACK 1: Solo Artista (si el título tiene basura no removible)
            if (results.isEmpty() && cleanArtist.isNotBlank()) {
                results = searchItunes(cleanArtist, "", "album")
            }

            // 3. FALLBACK 2: Solo Canción (si el artista es "Various" o está muy mal)
            if (results.isEmpty() && cleanTitle.isNotBlank()) {
                results = searchItunes("", cleanTitle, "song")
            }

            // 4. FALLBACK 3: Solo Álbum
            if (results.isEmpty() && cleanAlbum.isNotBlank()) {
                results = searchItunes(cleanArtist, cleanAlbum, "album")
            }

            results
        }
    }

    /**
     * Elimina "basura" común de los nombres de canciones y artistas
     * para mejorar la precisión de la búsqueda en iTunes.
     */
    private fun cleanSearchQuery(query: String): String {
        if (query.isBlank()) return ""

        var cleaned = query

        // Eliminar contenido entre paréntesis y corchetes (ej: "(Official Video)", "[Remix]")
        cleaned = cleaned.replace(Regex("\\(.*?\\)"), "").trim()
        cleaned = cleaned.replace(Regex("\\[.*?\\]"), "").trim()

        // Eliminar sufijos comunes de YouTube/Descargas
        val commonSuffixes = listOf(
            "Official Video", "Official Music Video", "Audio", "Lyrics",
            "Lyric Video", "HD", "HQ", "Remastered", "Remaster",
            "Extended Mix", "Radio Edit", "Live"
        )
        for (suffix in commonSuffixes) {
            cleaned = cleaned.replace(suffix, "").trim()
        }

        // Eliminar "ft." o "feat." y lo que sigue (a veces confunde a iTunes)
        cleaned = cleaned.replace(Regex("(?i)\\s*(ft|feat|featuring|vs|vs\\.).*"), "").trim()

        // Eliminar números de pista al inicio (ej: "01 - Angel...")
        cleaned = cleaned.replace(Regex("^\\d+\\s*[-–—]\\s*"), "").trim()

        // Eliminar "Various Artists" o "Unknown Artist"
        if (cleaned.equals("Various Artists", ignoreCase = true) ||
            cleaned.equals("Unknown Artist", ignoreCase = true)) {
            cleaned = ""
        }

        return cleaned
    }

    private fun searchItunes(artist: String, searchTerm: String, entity: String): List<CoverArtResult> {
        val results = mutableListOf<CoverArtResult>()

        val queryBuilder = StringBuilder()
        if (artist.isNotBlank()) queryBuilder.append("$artist ")
        if (searchTerm.isNotBlank()) queryBuilder.append(searchTerm)

        if (queryBuilder.isBlank()) return results

        try {
            val query = URLEncoder.encode(queryBuilder.toString().trim(), "UTF-8")
            val url = URL("https://itunes.apple.com/search?term=$query&entity=$entity&limit=8")

            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "GET"
            connection.connectTimeout = 10000
            connection.readTimeout = 10000
            connection.setRequestProperty("User-Agent", "Fluxo-Android/1.0")

            if (connection.responseCode == 200) {
                val response = connection.inputStream.bufferedReader().readText()
                val json = JSONObject(response)
                val jsonArray = json.getJSONArray("results")

                for (i in 0 until jsonArray.length()) {
                    val item = jsonArray.getJSONObject(i)
                    val lowResUrl = item.optString("artworkUrl100", "")
                    if (lowResUrl.isNotEmpty()) {
                        val highResUrl = lowResUrl.replace("100x100", "600x600")
                        results.add(
                            CoverArtResult(
                                artworkUrl = highResUrl,
                                collectionName = item.optString("collectionName", ""),
                                artistName = item.optString("artistName", "")
                            )
                        )
                    }
                }
            }
            connection.disconnect()
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return results
    }

    suspend fun downloadImageBytes(imageUrl: String): ByteArray? {
        return withContext(Dispatchers.IO) {
            try {
                val url = URL(imageUrl)
                val connection = url.openConnection() as HttpURLConnection
                connection.connectTimeout = 10000
                connection.readTimeout = 10000
                connection.inputStream.readBytes()
            } catch (e: Exception) {
                null
            }
        }
    }
}
