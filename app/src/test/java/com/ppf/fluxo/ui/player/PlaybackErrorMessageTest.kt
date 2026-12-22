package com.ppf.fluxo.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackErrorMessageTest {

    @Test
    fun `source error maps to file not found or corrupt`() {
        assertEquals(
            "Archivo no encontrado o corrupto",
            friendlyPlaybackMessage("ERROR_CODE_IO_FILE_NOT_FOUND", "Source error")
        )
    }

    @Test
    fun `io error maps to file not found or corrupt`() {
        assertEquals(
            "Archivo no encontrado o corrupto",
            friendlyPlaybackMessage("ERROR_CODE_IO_UNSPECIFIED", null)
        )
    }

    @Test
    fun `decoder error maps to unsupported format`() {
        assertEquals(
            "Formato no soportado",
            friendlyPlaybackMessage("ERROR_CODE_DECODER_INIT_FAILED", null)
        )
    }

    @Test
    fun `format error maps to unsupported format`() {
        assertEquals(
            "Formato no soportado",
            friendlyPlaybackMessage("ERROR_CODE_UNSPECIFIED", "UnrecognizedInputFormatException")
        )
    }

    @Test
    fun `unknown error maps to generic message`() {
        assertEquals(
            "Error al reproducir",
            friendlyPlaybackMessage("ERROR_CODE_UNSPECIFIED", "Algo inesperado")
        )
    }

    @Test
    fun `exception suffix does not count as IO error`() {
        assertEquals(
            "Error al reproducir",
            friendlyPlaybackMessage("ERROR_CODE_UNSPECIFIED", "PlaybackException")
        )
    }
}
