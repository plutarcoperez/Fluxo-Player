package com.ppf.fluxo.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class M3uParserTest {

    @Test
    fun `parser skips comments metadata and blank lines`() {
        val lines = listOf(
            "\uFEFF#EXTM3U",
            "#EXTINF:210,Artista - Canción",
            "",
            "  /storage/emulated/0/Music/Rock/song1.mp3  ",
            "# otro comentario",
            "/storage/emulated/0/Music/Jazz/song2.flac"
        )

        assertEquals(
            listOf(
                "/storage/emulated/0/Music/Rock/song1.mp3",
                "/storage/emulated/0/Music/Jazz/song2.flac"
            ),
            parseM3uTrackPaths(lines)
        )
    }

    @Test
    fun `playlist name removes m3u and m3u8 extensions`() {
        assertEquals("Mis favoritas", playlistNameFromFileName("Mis favoritas.m3u"))
        assertEquals("Rock 80s", playlistNameFromFileName("Rock 80s.M3U8"))
        assertEquals("Lista importada", playlistNameFromFileName(".m3u"))
    }

    @Test
    fun `relative and absolute entries resolve to the same canonical path`() {
        val playlistPath = File("/tmp/playlists/list.m3u").path
        val parent = File(playlistPath).parent

        val relative = resolveM3uEntryPath(playlistPath, "song.mp3")
        val absolute = resolveM3uEntryPath(playlistPath, File(parent, "song.mp3").path)

        assertEquals(absolute, relative)
    }

    @Test
    fun `file uri entries are resolved and streaming urls ignored`() {
        val playlistPath = File("/tmp/playlists/list.m3u").path
        val absolute = resolveM3uEntryPath(playlistPath, "/tmp/playlists/song.mp3")
        val fileUri = resolveM3uEntryPath(playlistPath, "file:///tmp/playlists/song.mp3")

        assertEquals(absolute, fileUri)
        assertNull(resolveM3uEntryPath(playlistPath, "https://example.com/song.mp3"))
    }
}
