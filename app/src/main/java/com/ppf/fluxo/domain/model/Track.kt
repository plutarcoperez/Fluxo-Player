package com.ppf.fluxo.domain.model

/**
 * Representa una pista de audio local del dispositivo.
 *
 * @property id Identificador de la pista en MediaStore.
 * @property title Título de la canción.
 * @property artist Artista de la canción.
 * @property album Álbum al que pertenece la canción.
 * @property duration Duración en milisegundos.
 * @property uri URI de contenido de la pista en MediaStore.
 * @property artworkUri URI local de la carátula extraída (en cacheDir/artworks), o null si no tiene.
 * @property path Ruta completa del archivo en el dispositivo (columna DATA de MediaStore).
 * @property isFavorite Indica si la canción está marcada como favorita.
 */
data class Track(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val duration: Long,
    val uri: String,
    val artworkUri: String? = null,
    val path: String = "",
    val isFavorite: Boolean = false
) {
    /** Directorio padre del archivo (sin la barra final); cadena vacía si no tiene. */
    fun getParentDirectory(): String {
        val lastSlash = path.lastIndexOf('/')
        return if (lastSlash > 0) path.substring(0, lastSlash) else ""
    }
}
