package com.ppf.fluxo.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Acceso a datos de las pistas almacenadas en Room. */
@Dao
interface TrackDao {

    /** Observa todas las pistas guardadas ordenadas por título. */
    @Query("SELECT * FROM tracks ORDER BY title COLLATE NOCASE ASC")
    fun getAllTracks(): Flow<List<TrackEntity>>

    /** Devuelve todas las pistas guardadas (consulta puntual para generar colas como Flow). */
    @Query("SELECT * FROM tracks ORDER BY title COLLATE NOCASE ASC")
    suspend fun getAllTracksSync(): List<TrackEntity>

    /** Observa las pistas favoritas ordenadas por título. */
    @Query("SELECT * FROM tracks WHERE isFavorite = 1 ORDER BY title ASC")
    fun getFavoriteTracks(): Flow<List<TrackEntity>>

    /** Marca o desmarca una pista como favorita. */
    @Query("UPDATE tracks SET isFavorite = :isFavorite WHERE id = :trackId")
    suspend fun updateFavorite(trackId: Long, isFavorite: Boolean)

    /** Actualiza los metadatos básicos (título, artista y álbum) de una pista editada. */
    @Query("UPDATE tracks SET title = :title, artist = :artist, album = :album WHERE id = :trackId")
    suspend fun updateTrackMetadata(trackId: Long, title: String, artist: String, album: String)

    /** Actualiza la carátula (URI local en caché) de una pista editada. */
    @Query("UPDATE tracks SET artworkUri = :artworkUri WHERE id = :trackId")
    suspend fun updateTrackArtwork(trackId: Long, artworkUri: String?)

    /** Devuelve una pista por su ruta de archivo, o null si no existe en la base local. */
    @Query("SELECT * FROM tracks WHERE path = :path LIMIT 1")
    suspend fun getTrackByPath(path: String): TrackEntity?

    /** Inserta una pista externa (p. ej. abierta desde el explorador de archivos). */
    @Insert
    suspend fun insertTrack(track: TrackEntity): Long

    /** Devuelve una pista por su id, o null si no existe en la base local. */
    @Query("SELECT * FROM tracks WHERE id = :trackId")
    suspend fun getTrackById(trackId: Long): TrackEntity?

    /** Devuelve el estado de favorito actual de una pista, o null si no existe. */
    @Query("SELECT isFavorite FROM tracks WHERE id = :trackId")
    suspend fun getFavoriteState(trackId: Long): Boolean?

    /** Ids de las pistas marcadas como favoritas (para conservarlas tras un escaneo). */
    @Query("SELECT id FROM tracks WHERE isFavorite = 1")
    suspend fun getFavoriteTrackIds(): List<Long>

    /** Inserta o actualiza las pistas sin borrar las filas existentes (conserva relaciones). */
    @Upsert
    suspend fun upsertAll(tracks: List<TrackEntity>)

    /** Ids de todas las pistas guardadas actualmente. */
    @Query("SELECT id FROM tracks")
    suspend fun getAllTrackIds(): List<Long>

    /** Elimina las pistas indicadas (sus relaciones en playlist_tracks caen en cascada). */
    @Query("DELETE FROM tracks WHERE id IN (:trackIds)")
    suspend fun deleteTracksByIds(trackIds: List<Long>)

    /**
     * Sustituye la biblioteca local por la lista indicada de forma atómica.
     * Usa upsert y solo elimina las pistas que ya no existen, conservando así
     * los favoritos y las relaciones con playlists de las pistas que siguen presentes.
     */
    @Transaction
    suspend fun replaceAll(tracks: List<TrackEntity>) {
        val incomingIds = tracks.mapTo(HashSet()) { track -> track.id }
        val removedIds = getAllTrackIds().filterNot { id -> id in incomingIds }
        removedIds.chunked(SQLITE_BIND_CHUNK).forEach { chunk ->
            deleteTracksByIds(chunk)
        }
        upsertAll(tracks)
    }

    private companion object {
        // Límite conservador de parámetros por consulta SQLite
        const val SQLITE_BIND_CHUNK = 500
    }
}
