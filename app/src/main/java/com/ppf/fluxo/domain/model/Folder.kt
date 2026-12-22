package com.ppf.fluxo.domain.model

/**
 * Representa una carpeta del dispositivo que contiene canciones de la biblioteca.
 *
 * @property path Ruta completa del directorio (sin el nombre del archivo).
 * @property name Nombre legible de la carpeta (solo el último segmento de la ruta).
 * @property trackCount Número de canciones de la carpeta (en la navegación jerárquica incluye
 *   también las de sus subcarpetas).
 * @property parentPath Ruta de la carpeta padre, o `null` si es una carpeta raíz.
 * @property hasSubfolders Indica si la carpeta contiene subcarpetas con música.
 * @property subfolderCount Número de subcarpetas directas con música.
 */
data class Folder(
    val path: String,
    val name: String,
    val trackCount: Int,
    val parentPath: String? = null,
    val hasSubfolders: Boolean = false,
    val subfolderCount: Int = 0
) {
    /** Nombre descriptivo; incluye la carpeta padre entre paréntesis cuando existe. */
    val displayName: String
        get() = if (parentPath != null) "$name ($parentPath)" else name

    companion object {
        private const val DEFAULT_NAME = "Almacenamiento"

        /** Obtiene un nombre legible a partir de la ruta de un directorio. */
        fun nameFromPath(directoryPath: String): String =
            directoryPath
                .trimEnd('/')
                .substringAfterLast('/', missingDelimiterValue = "")
                .ifBlank { DEFAULT_NAME }
    }
}
