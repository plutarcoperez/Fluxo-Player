package com.ppf.fluxo.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Entidad de Room que representa una lista de reproducción. */
@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis()
)
