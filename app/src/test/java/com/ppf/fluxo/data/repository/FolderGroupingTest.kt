package com.ppf.fluxo.data.repository

import com.ppf.fluxo.domain.model.Folder
import com.ppf.fluxo.domain.model.Track
import org.junit.Assert.assertEquals
import org.junit.Test

class FolderGroupingTest {

    private fun track(id: Long, path: String): Track = Track(
        id = id,
        title = "Canción $id",
        artist = "Artista",
        album = "Álbum",
        duration = 1000L,
        uri = "content://media/external/audio/media/$id",
        path = path
    )

    @Test
    fun `groups tracks by parent directory and sorts by folder name`() {
        val folders = buildFolders(
            listOf(
                track(1, "/storage/emulated/0/Music/Rock/song1.mp3"),
                track(2, "/storage/emulated/0/Music/Rock/song2.mp3"),
                track(3, "/storage/emulated/0/Music/Jazz/song3.flac"),
                track(4, "/storage/emulated/0/Music/song4.ogg"),
                track(5, "")
            )
        )

        assertEquals(
            listOf(
                Folder("/storage/emulated/0/Music/Jazz", "Jazz", 1),
                Folder("/storage/emulated/0/Music", "Music", 1),
                Folder("/storage/emulated/0/Music/Rock", "Rock", 2)
            ),
            folders
        )
    }

    @Test
    fun `folder name is the last path segment or a readable fallback`() {
        assertEquals("Rock", Folder.nameFromPath("/storage/emulated/0/Music/Rock"))
        assertEquals("Music", Folder.nameFromPath("/storage/emulated/0/Music/"))
        assertEquals("Almacenamiento", Folder.nameFromPath("/"))
        assertEquals("Almacenamiento", Folder.nameFromPath(""))
    }
}
