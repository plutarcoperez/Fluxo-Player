package com.ppf.fluxo.domain.model

/** Etiquetas (metadatos) de una canción leídas o editadas desde el archivo de audio. */
data class TrackTags(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val year: String = "",
    val genre: String = "",
    val trackNumber: String = "",
    val hasArtwork: Boolean = false
)
