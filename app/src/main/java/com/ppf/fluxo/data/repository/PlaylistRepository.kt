package com.ppf.fluxo.data.repository

import com.ppf.fluxo.data.local.PlaylistDao
import com.ppf.fluxo.data.local.PlaylistEntity
import com.ppf.fluxo.data.local.PlaylistTrackEntity
import com.ppf.fluxo.data.local.toDomain
import com.ppf.fluxo.domain.model.Playlist
import com.ppf.fluxo.domain.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** Contrato de acceso a las listas de reproducción personalizadas. */
interface PlaylistRepository {

    /** Observa todas las listas con su número de canciones. */
    fun getAllPlaylists(): Flow<List<Playlist>>

    /** Crea una lista con el nombre indicado y devuelve su id. */
    suspend fun createPlaylist(name: String): Long

    /** Cambia el nombre de una lista. */
    suspend fun renamePlaylist(playlistId: Long, newName: String)

    /** Elimina una lista (sus canciones siguen en la biblioteca). */
    suspend fun deletePlaylist(playlistId: Long)

    /** Añade una pista a una lista. */
    suspend fun addTrackToPlaylist(playlistId: Long, trackId: Long)

    /** Quita una pista de una lista. */
    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: Long)

    /** Observa las pistas de una lista en el orden guardado (posición). */
    fun getTracksInPlaylist(playlistId: Long): Flow<List<Track>>

    /** Devuelve el instante de alta (addedAt) de cada pista dentro de la lista. */
    suspend fun getTrackAddedTimes(playlistId: Long): Map<Long, Long>

    /**
     * Persiste el nuevo orden de [tracks] dentro de la lista actualizando el campo position
     * de cada relación (0 = primera canción).
     */
    suspend fun updatePositions(playlistId: Long, tracks: List<Track>)

    /** Observa las listas de reproducción que contienen la pista indicada, por nombre (A-Z). */
    fun getPlaylistsContainingTrack(trackId: Long): Flow<List<Playlist>>
}

/** Implementación de [PlaylistRepository] basada en Room. */
class PlaylistRepositoryImpl(
    private val playlistDao: PlaylistDao
) : PlaylistRepository {

    override fun getAllPlaylists(): Flow<List<Playlist>> =
        playlistDao.getAllPlaylists().map { rows ->
            rows.map { row ->
                Playlist(
                    id = row.playlist.id,
                    name = row.playlist.name,
                    trackCount = row.trackCount,
                    createdAt = row.playlist.createdAt
                )
            }
        }

    override suspend fun createPlaylist(name: String): Long {
        val trimmedName = name.trim()
        return playlistDao.insertPlaylist(PlaylistEntity(name = trimmedName))
    }

    override suspend fun renamePlaylist(playlistId: Long, newName: String) {
        val trimmedName = newName.trim()
        if (trimmedName.isEmpty()) return
        val playlist = playlistDao.getPlaylistById(playlistId) ?: return
        playlistDao.updatePlaylist(playlist.copy(name = trimmedName))
    }

    override suspend fun deletePlaylist(playlistId: Long) {
        val playlist = playlistDao.getPlaylistById(playlistId) ?: return
        playlistDao.deletePlaylist(playlist)
    }

    override suspend fun addTrackToPlaylist(playlistId: Long, trackId: Long) {
        // La nueva pista se añade al final del orden actual
        val nextPosition = playlistDao.getNextPosition(playlistId)
        playlistDao.addTrackToPlaylist(
            PlaylistTrackEntity(
                playlistId = playlistId,
                trackId = trackId,
                position = nextPosition
            )
        )
    }

    override suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: Long) {
        playlistDao.removeTrackFromPlaylist(playlistId, trackId)
    }

    override fun getTracksInPlaylist(playlistId: Long): Flow<List<Track>> =
        playlistDao.getTracksInPlaylist(playlistId).map { entities ->
            entities.map { entity -> entity.toDomain() }
        }

    override suspend fun getTrackAddedTimes(playlistId: Long): Map<Long, Long> =
        playlistDao.getTrackTimes(playlistId).associate { row -> row.trackId to row.addedAt }

    override suspend fun updatePositions(playlistId: Long, tracks: List<Track>) {
        withContext(Dispatchers.IO) {
            tracks.forEachIndexed { index, track ->
                playlistDao.updateTrackPosition(playlistId, track.id, index)
            }
        }
    }

    override fun getPlaylistsContainingTrack(trackId: Long): Flow<List<Playlist>> =
        playlistDao.getPlaylistsContainingTrack(trackId).map { entities ->
            entities.map { entity ->
                // El contexto solo necesita id y nombre; el contador no aplica aquí
                Playlist(
                    id = entity.id,
                    name = entity.name,
                    trackCount = 0,
                    createdAt = entity.createdAt
                )
            }
        }
}
