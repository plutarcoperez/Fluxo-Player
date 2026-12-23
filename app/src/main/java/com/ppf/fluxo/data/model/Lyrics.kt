package com.ppf.fluxo.data.model

/** Letra de una canción, esté sincronizada por marcas de tiempo o sea texto plano. */
data class Lyrics(
    val text: String,
    val isSynced: Boolean = false,
    val lines: List<LyricLine> = emptyList()
)

/**
 * Una línea de la letra.
 *
 * @property timestamp Momento en milisegundos en que debe resaltarse, o `null` si la letra no
 * está sincronizada.
 * @property text Texto de la línea.
 */
data class LyricLine(
    val timestamp: Long? = null,
    val text: String
)
