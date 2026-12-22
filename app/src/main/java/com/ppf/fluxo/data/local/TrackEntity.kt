package com.ppf.fluxo.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.ppf.fluxo.domain.model.Track

/** Entidad de Room que representa una pista de audio en la base de datos local. */
@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val duration: Long,
    val uri: String,
    val artworkUri: String?,
    val path: String = "",
    val isFavorite: Boolean = false
)

/** Convierte la entidad de Room al modelo de dominio. */
fun TrackEntity.toDomain(): Track = Track(
    id = id,
    title = title,
    artist = artist,
    album = album,
    duration = duration,
    uri = uri,
    artworkUri = artworkUri,
    path = path,
    isFavorite = isFavorite
)

/** Convierte el modelo de dominio en una entidad de Room. */
fun Track.toEntity(): TrackEntity = TrackEntity(
    id = id,
    title = title,
    artist = artist,
    album = album,
    duration = duration,
    uri = uri,
    artworkUri = artworkUri,
    path = path,
    isFavorite = isFavorite
)
