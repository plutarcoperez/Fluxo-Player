package com.ppf.fluxo.ui.library

import com.ppf.fluxo.domain.model.Track
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderFilterTest {

    private fun track(path: String): Track = Track(
        id = 1L,
        title = "Canción",
        artist = "Artista",
        album = "Álbum",
        duration = 1000L,
        uri = "content://media/external/audio/media/1",
        path = path
    )

    @Test
    fun `track belongs to folder only when path is inside that directory`() {
        assertTrue(track("/storage/emulated/0/Music/Rock/song.mp3").belongsToFolder("/storage/emulated/0/Music/Rock"))
        assertTrue(track("/storage/emulated/0/Music/Rock/song.mp3").belongsToFolder("/storage/emulated/0/Music/Rock/"))
        // No debe confundir carpetas con prefijo parecido
        assertFalse(track("/storage/emulated/0/Music/Rock2/song.mp3").belongsToFolder("/storage/emulated/0/Music/Rock"))
        assertFalse(track("/storage/emulated/0/Music/Jazz/song.mp3").belongsToFolder("/storage/emulated/0/Music/Rock"))
    }
}
