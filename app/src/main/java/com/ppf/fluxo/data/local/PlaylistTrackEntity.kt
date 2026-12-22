package com.ppf.fluxo.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

/** Relación muchos-a-muchos entre listas de reproducción y pistas. */
@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "trackId"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["playlistId"]),
        Index(value = ["trackId"])
    ]
)
data class PlaylistTrackEntity(
    val playlistId: Long,
    val trackId: Long,
    val addedAt: Long = System.currentTimeMillis(),
    /** Posición dentro de la lista para el orden personalizado (0 = primera). */
    val position: Int = 0
)

/** Proyección con el momento en que se añadió una pista a una lista. */
data class PlaylistTrackTime(
    val trackId: Long,
    val addedAt: Long
)
