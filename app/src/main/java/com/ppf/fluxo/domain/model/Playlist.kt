package com.ppf.fluxo.domain.model

/**
 * Representa una lista de reproducción personalizada de Fluxo.
 *
 * @property id Identificador único de la lista.
 * @property name Nombre visible de la lista.
 * @property trackCount Número de canciones que contiene.
 * @property createdAt Marca de tiempo de creación en milisegundos.
 */
data class Playlist(
    val id: Long,
    val name: String,
    val trackCount: Int,
    val createdAt: Long
)
