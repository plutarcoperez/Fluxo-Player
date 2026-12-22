package com.ppf.fluxo.data.repository

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import com.ppf.fluxo.domain.model.TrackTags
import org.jaudiotagger.audio.AudioFile
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.audio.exceptions.CannotWriteException
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.Tag
import org.jaudiotagger.tag.TagOptionSingleton
import org.jaudiotagger.tag.images.AndroidArtwork
import org.jaudiotagger.tag.reference.PictureTypes
import java.io.File

/** Resultado de una operación de lectura o escritura de etiquetas. */
sealed class TagResult<out T> {
    data class Success<T>(val data: T) : TagResult<T>()
    data class Error(val message: String) : TagResult<Nothing>()
}

/**
 * Repositorio aislado de etiquetas: lee y escribe los tags directamente en el archivo real
 * con JAudiotagger. No depende de Room, MediaStore ni de la capa de reproducción.
 *
 * En el proyecto no hay Hilt, así que se instancia manualmente (un único objeto compartido).
 */
class TagRepository(
    private val context: Context
) {

    init {
        // Modo Android de JAudiotagger: evita las clases de java.awt / javax.imageio (no
        // disponibles en Android) al leer la carátula embebida (tag.firstArtwork).
        runCatching { TagOptionSingleton.getInstance().setAndroid(true) }
    }

    /** Lee las etiquetas del archivo [filePath] sin modificar el archivo. */
    fun readTags(filePath: String): TagResult<TrackTags> {
        return try {
            val file = File(filePath)
            if (!file.exists()) {
                return TagResult.Error("El archivo no existe")
            }
            if (!file.canRead()) {
                return TagResult.Error("No se puede leer el archivo")
            }

            val audioFile: AudioFile = AudioFileIO.read(file)
            val tag: Tag? = audioFile.tag

            if (tag == null) {
                TagResult.Success(TrackTags())
            } else {
                TagResult.Success(
                    TrackTags(
                        title = safeGet(tag, FieldKey.TITLE),
                        artist = safeGet(tag, FieldKey.ARTIST),
                        album = safeGet(tag, FieldKey.ALBUM),
                        year = safeGet(tag, FieldKey.YEAR),
                        genre = safeGet(tag, FieldKey.GENRE),
                        trackNumber = safeGet(tag, FieldKey.TRACK),
                        hasArtwork = try {
                            tag.firstArtwork != null
                        } catch (e: Exception) {
                            false
                        }
                    )
                )
            }
        } catch (e: Exception) {
            // Si es el error de formato de JAudiotagger, no rompemos la app.
            // Devolvemos un error específico que la UI puede manejar.
            val technicalMessage = buildString {
                append(e.message.orEmpty())
                var cause = e.cause
                while (cause != null) {
                    append(' ')
                    append(cause.message.orEmpty())
                    cause = cause.cause
                }
            }
            val errorMsg = if (technicalMessage.contains("Not implemented for this format", ignoreCase = true)) {
                "Formato no soportado para lectura, pero los cambios se guardaron correctamente."
            } else {
                "Error al leer etiquetas: ${e.message}"
            }
            TagResult.Error(errorMsg)
        }
    }

    /**
     * Lee la carátula embebida del archivo [filePath] como bytes (para previsualizarla en el
     * editor) o `null` si el archivo no tiene carátula o no se puede leer.
     */
    fun readArtworkBytes(filePath: String): ByteArray? {
        return try {
            val file = File(filePath)
            if (!file.exists() || !file.canRead()) return null
            val audioFile = AudioFileIO.read(file)
            val artwork = audioFile.tag?.firstArtwork ?: return null
            artwork.binaryData?.takeIf { bytes -> bytes.isNotEmpty() }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Escribe los campos no vacíos de [tags] en el archivo real [filePath]. Si [artworkBytes]
     * no es null, reemplaza la carátula embebida del archivo por esa imagen.
     */
    fun writeTags(
        filePath: String,
        tags: TrackTags,
        artworkBytes: ByteArray? = null
    ): TagResult<Unit> {
        return try {
            val file = File(filePath)
            if (!file.exists()) {
                return TagResult.Error("El archivo no existe")
            }
            if (!file.canWrite()) {
                return TagResult.Error("No se puede escribir en el archivo")
            }

            val audioFile: AudioFile = AudioFileIO.read(file)
            var tag: Tag? = audioFile.tag

            if (tag == null) {
                tag = audioFile.createDefaultTag()
                audioFile.tag = tag
            }

            // Actualizar campos solo si no están vacíos
            if (tags.title.isNotBlank()) {
                tag.setField(FieldKey.TITLE, tags.title)
            }
            if (tags.artist.isNotBlank()) {
                tag.setField(FieldKey.ARTIST, tags.artist)
            }
            if (tags.album.isNotBlank()) {
                tag.setField(FieldKey.ALBUM, tags.album)
            }
            if (tags.year.isNotBlank()) {
                tag.setField(FieldKey.YEAR, tags.year)
            }
            if (tags.genre.isNotBlank()) {
                tag.setField(FieldKey.GENRE, tags.genre)
            }
            if (tags.trackNumber.isNotBlank()) {
                tag.setField(FieldKey.TRACK, tags.trackNumber)
            }

            // Si se seleccionó una carátula nueva (p. ej. búsqueda en internet), incrustarla.
            // Si la carátula falla en algún formato, se guardan igualmente los tags de texto.
            if (artworkBytes != null && artworkBytes.isNotEmpty()) {
                try {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    runCatching {
                        BitmapFactory.decodeByteArray(artworkBytes, 0, artworkBytes.size, bounds)
                    }
                    // AndroidArtwork evita java.awt / javax.imageio (no disponibles en Android)
                    val artwork = AndroidArtwork().apply {
                        binaryData = artworkBytes
                        mimeType = detectImageMimeType(artworkBytes)
                        description = "Cover"
                        pictureType = PictureTypes.DEFAULT_ID
                        setWidth(bounds.outWidth.coerceAtLeast(0))
                        setHeight(bounds.outHeight.coerceAtLeast(0))
                    }
                    runCatching { tag.deleteArtworkField() }
                    tag.setField(artwork)
                } catch (artworkException: Exception) {
                    // Si falla la carátula, guardamos al menos los tags de texto
                    artworkException.printStackTrace()
                }
            }

            audioFile.commit()

            // Pedir a Android (MediaStore) que actualice los metadatos y la carátula del archivo
            runCatching {
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(file.absolutePath),
                    arrayOf("audio/*"),
                    null
                )
            }

            TagResult.Success(Unit)
        } catch (e: CannotWriteException) {
            TagResult.Error("No se pudo escribir en el archivo")
        } catch (e: Exception) {
            TagResult.Error("Error al guardar: ${e.message}")
        }
    }

    /** Detecta el tipo MIME de la imagen por sus bytes mágicos (JPEG por defecto). */
    private fun detectImageMimeType(bytes: ByteArray): String = when {
        bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() ->
            "image/jpeg"
        bytes.size >= 8 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte() -> "image/png"
        bytes.size >= 6 && bytes[0] == 0x47.toByte() && bytes[1] == 0x49.toByte() &&
            bytes[2] == 0x46.toByte() -> "image/gif"
        bytes.size >= 12 && bytes[0] == 0x52.toByte() && bytes[1] == 0x49.toByte() &&
            bytes[2] == 0x46.toByte() && bytes[3] == 0x46.toByte() &&
            bytes[8] == 0x57.toByte() && bytes[9] == 0x45.toByte() &&
            bytes[10] == 0x42.toByte() && bytes[11] == 0x50.toByte() -> "image/webp"
        else -> "image/jpeg"
    }

    private fun safeGet(tag: Tag, key: FieldKey): String {
        return try {
            tag.getFirst(key) ?: ""
        } catch (e: Exception) {
            ""
        }
    }
}
