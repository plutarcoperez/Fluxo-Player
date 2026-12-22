package com.ppf.fluxo.data.repository

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFormatFilterTest {

    @Test
    fun `supported extensions are accepted regardless of case`() {
        listOf(
            "cancion.mp3",
            "cancion.MP3",
            "tema.flac",
            "tema.ogg",
            "tema.wav",
            "tema.m4a",
            "tema.opus",
            "tema.Opus"
        ).forEach { name ->
            assertTrue("$name debería ser soportado", isSupportedAudioFile(name))
        }
    }

    @Test
    fun `unsupported extensions are rejected`() {
        listOf(
            "cancion.wma",
            "cancion.WMA",
            "tema.aac",
            "tono.amr",
            "video.mp4",
            "sin_extension"
        ).forEach { name ->
            assertFalse("$name no debería ser soportado", isSupportedAudioFile(name))
        }
    }
}
