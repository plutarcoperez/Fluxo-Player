package com.ppf.fluxo

import android.content.ComponentName
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.ppf.fluxo.data.local.FluxoDatabase
import com.ppf.fluxo.data.local.PlaylistEntity
import com.ppf.fluxo.data.local.PlaylistTrackEntity
import com.ppf.fluxo.data.local.TrackEntity
import com.ppf.fluxo.service.PlaybackService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Verifica que el árbol de biblioteca de PlaybackService responde para Android Auto. */
@RunWith(AndroidJUnit4::class)
class PlaybackServiceBrowseTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    /** Ejecuta la llamada a MediaBrowser en el hilo principal (lo exige Media3) y espera el resultado. */
    private fun <T> awaitOnMain(block: () -> ListenableFuture<T>): T {
        val latch = CountDownLatch(1)
        val resultRef = AtomicReference<T>()
        val errorRef = AtomicReference<Throwable?>()
        instrumentation.runOnMainSync {
            try {
                val future = block()
                future.addListener(
                    {
                        try {
                            resultRef.set(future.get())
                        } catch (error: Throwable) {
                            errorRef.set(error)
                        }
                        latch.countDown()
                    },
                    MoreExecutors.directExecutor()
                )
            } catch (error: Throwable) {
                errorRef.set(error)
                latch.countDown()
            }
        }
        assertTrue("Tiempo de espera agotado", latch.await(15, TimeUnit.SECONDS))
        errorRef.get()?.let { error -> throw error }
        return resultRef.get()
    }

    @Test
    fun browseTreeExposesLibraryForAndroidAuto() {
        val context = instrumentation.targetContext
        val database = FluxoDatabase.getInstance(context)
        val trackDao = database.trackDao()
        val playlistDao = database.playlistDao()

        val playlistId = runBlocking(Dispatchers.IO) {
            database.clearAllTables()
            trackDao.replaceAll(
                listOf(
                    TrackEntity(
                        id = 1L,
                        title = "Canción A",
                        artist = "Artista A",
                        album = "Álbum A",
                        duration = 1_000L,
                        uri = "content://media/external/audio/media/1",
                        artworkUri = null,
                        path = "/storage/emulated/0/Music/Rock/cancionA.mp3",
                        isFavorite = true
                    ),
                    TrackEntity(
                        id = 2L,
                        title = "Canción B",
                        artist = "Artista B",
                        album = "Álbum B",
                        duration = 2_000L,
                        uri = "content://media/external/audio/media/2",
                        artworkUri = null,
                        path = "/storage/emulated/0/Music/Rock/Sub/cancionB.mp3",
                        isFavorite = false
                    )
                )
            )
            val newPlaylistId = playlistDao.insertPlaylist(PlaylistEntity(name = "Road Trip"))
            playlistDao.addTrackToPlaylist(
                PlaylistTrackEntity(playlistId = newPlaylistId, trackId = 1L)
            )
            newPlaylistId
        }

        val sessionToken = SessionToken(
            context,
            ComponentName(context, PlaybackService::class.java)
        )
        val browser = awaitOnMain {
            MediaBrowser.Builder(context, sessionToken).buildAsync()
        }

        try {
            val root = awaitOnMain { browser.getLibraryRoot(null) }
            assertEquals(LibraryResult.RESULT_SUCCESS, root.resultCode)
            assertEquals("root", root.value?.mediaId)

            val rootChildren = awaitOnMain { browser.getChildren("root", 0, 10, null) }
                .value
                .orEmpty()
            assertEquals(
                listOf(
                    "Listas de reproducción",
                    "Favoritos",
                    "Carpetas",
                    "Todas las canciones",
                    "Artistas",
                    "Álbumes"
                ),
                rootChildren.map { item -> item.mediaMetadata.title?.toString() }
            )
            // Las tres categorías nuevas llevan icono de recurso local (android.resource://)
            assertEquals(
                listOf("android.resource", "android.resource", "android.resource"),
                rootChildren.take(3).map { item -> item.mediaMetadata.artworkUri?.scheme }
            )

            // Listas de reproducción -> canciones de la lista
            val playlists = awaitOnMain { browser.getChildren("playlists", 0, 10, null) }
                .value
                .orEmpty()
            assertEquals(
                listOf("Road Trip"),
                playlists.map { item -> item.mediaMetadata.title?.toString() }
            )
            val playlistItemId = "playlist_$playlistId"
            assertEquals(playlistItemId, playlists.single().mediaId)
            val playlistTracks = awaitOnMain {
                browser.getChildren(playlistItemId, 0, 10, null)
            }.value.orEmpty()
            assertEquals(
                listOf("Canción A"),
                playlistTracks.map { item -> item.mediaMetadata.title?.toString() }
            )
            assertEquals(true, playlistTracks.single().mediaMetadata.isPlayable)

            // Favoritos
            val favorites = awaitOnMain { browser.getChildren("favorites", 0, 10, null) }
                .value
                .orEmpty()
            assertEquals(
                listOf("Canción A"),
                favorites.map { item -> item.mediaMetadata.title?.toString() }
            )

            // Carpetas: raíz -> subcarpetas -> pistas
            val rootFolders = awaitOnMain { browser.getChildren("folders", 0, 10, null) }
                .value
                .orEmpty()
            assertEquals(
                listOf("Music"),
                rootFolders.map { item -> item.mediaMetadata.title?.toString() }
            )
            assertEquals("folder_/storage/emulated/0/Music", rootFolders.single().mediaId)
            val musicChildren = awaitOnMain {
                browser.getChildren("folder_/storage/emulated/0/Music", 0, 10, null)
            }.value.orEmpty()
            assertEquals(
                listOf("Rock"),
                musicChildren.map { item -> item.mediaMetadata.title?.toString() }
            )
            val rockChildren = awaitOnMain {
                browser.getChildren("folder_/storage/emulated/0/Music/Rock", 0, 10, null)
            }.value.orEmpty()
            assertEquals(
                listOf("Sub", "Canción A"),
                rockChildren.map { item -> item.mediaMetadata.title?.toString() }
            )
            assertEquals(true, rockChildren.last().mediaMetadata.isPlayable)
            val subChildren = awaitOnMain {
                browser.getChildren("folder_/storage/emulated/0/Music/Rock/Sub", 0, 10, null)
            }.value.orEmpty()
            assertEquals(
                listOf("Canción B"),
                subChildren.map { item -> item.mediaMetadata.title?.toString() }
            )

            // Vistas previas: canciones, artistas y álbumes
            val songs = awaitOnMain { browser.getChildren("songs", 0, 10, null) }
                .value
                .orEmpty()
            assertEquals(2, songs.size)
            assertEquals("Canción A", songs.first().mediaMetadata.title?.toString())
            assertTrue(songs.all { item -> item.mediaMetadata.isPlayable == true })

            val artists = awaitOnMain { browser.getChildren("artists", 0, 10, null) }
                .value
                .orEmpty()
            assertEquals(
                listOf("Artista A", "Artista B"),
                artists.map { item -> item.mediaMetadata.title?.toString() }
            )

            val artistSongs = awaitOnMain {
                browser.getChildren("artist:Artista A", 0, 10, null)
            }.value.orEmpty()
            assertEquals(
                listOf("Canción A"),
                artistSongs.map { item -> item.mediaMetadata.title?.toString() }
            )

            val albums = awaitOnMain { browser.getChildren("albums", 0, 10, null) }
                .value
                .orEmpty()
            assertEquals(
                listOf("Álbum A", "Álbum B"),
                albums.map { item -> item.mediaMetadata.title?.toString() }
            )

            // Paginación básica: la primera página de 1 elemento solo devuelve la primera canción
            val firstPage = awaitOnMain { browser.getChildren("songs", 0, 1, null) }
                .value
                .orEmpty()
            assertEquals(1, firstPage.size)
            assertEquals("Canción A", firstPage.first().mediaMetadata.title?.toString())
        } finally {
            instrumentation.runOnMainSync { browser.release() }
            runBlocking(Dispatchers.IO) { database.clearAllTables() }
        }
    }
}
