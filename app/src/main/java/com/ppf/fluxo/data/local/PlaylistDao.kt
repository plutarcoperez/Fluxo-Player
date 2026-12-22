package com.ppf.fluxo.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** Proyección de una lista de reproducción con el número de canciones que contiene. */
data class PlaylistWithCount(
    @Embedded val playlist: PlaylistEntity,
    val trackCount: Int
)

/** Acceso a datos de las listas de reproducción y su relación con las pistas. */
@Dao
interface PlaylistDao {

    /** Observa todas las listas ordenadas alfabéticamente por nombre (A-Z). */
    @Query(
        "SELECT p.*, COUNT(pt.trackId) as trackCount FROM playlists p " +
            "LEFT JOIN playlist_tracks pt ON p.id = pt.playlistId " +
            "GROUP BY p.id ORDER BY p.name ASC"
    )
    fun getAllPlaylists(): Flow<List<PlaylistWithCount>>

    /** Busca una lista por su identificador. */
    @Query("SELECT * FROM playlists WHERE id = :playlistId LIMIT 1")
    suspend fun getPlaylistById(playlistId: Long): PlaylistEntity?

    /** Inserta una lista nueva y devuelve su id generado. */
    @Insert
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    /** Actualiza una lista existente (por ejemplo, para renombrarla). */
    @Update
    suspend fun updatePlaylist(playlist: PlaylistEntity)

    /** Elimina una lista; la relación con sus pistas se borra en cascada. */
    @Delete
    suspend fun deletePlaylist(playlist: PlaylistEntity)

    /** Añade una pista a una lista; si ya estaba, se ignora. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addTrackToPlaylist(playlistTrack: PlaylistTrackEntity)

    /** Devuelve la siguiente posición libre al final de la lista. */
    @Query(
        "SELECT COALESCE(MAX(position) + 1, 0) FROM playlist_tracks " +
            "WHERE playlistId = :playlistId"
    )
    suspend fun getNextPosition(playlistId: Long): Int

    /** Actualiza la posición de una pista dentro de una lista (para ordenarla). */
    @Query(
        "UPDATE playlist_tracks SET position = :newPosition " +
            "WHERE playlistId = :playlistId AND trackId = :trackId"
    )
    suspend fun updateTrackPosition(playlistId: Long, trackId: Long, newPosition: Int)

    /** Quita una pista concreta de una lista. */
    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: Long)

    /** Observa las pistas de una lista en el orden guardado (posición) y luego por alta. */
    @Query(
        "SELECT t.* FROM tracks t INNER JOIN playlist_tracks pt ON t.id = pt.trackId " +
            "WHERE pt.playlistId = :playlistId ORDER BY pt.position ASC, pt.addedAt ASC"
    )
    fun getTracksInPlaylist(playlistId: Long): Flow<List<TrackEntity>>

    /** Devuelve el instante de alta de cada pista de la lista (para ordenar por fecha). */
    @Query("SELECT trackId, addedAt FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun getTrackTimes(playlistId: Long): List<PlaylistTrackTime>

    /** Observa las listas de reproducción que contienen la pista indicada, ordenadas por nombre. */
    @Query(
        "SELECT p.* FROM playlists p " +
            "INNER JOIN playlist_tracks pt ON p.id = pt.playlistId " +
            "WHERE pt.trackId = :trackId ORDER BY p.name ASC"
    )
    fun getPlaylistsContainingTrack(trackId: Long): Flow<List<PlaylistEntity>>
}
