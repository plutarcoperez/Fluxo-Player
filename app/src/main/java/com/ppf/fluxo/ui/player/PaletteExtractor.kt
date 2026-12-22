package com.ppf.fluxo.ui.player

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.palette.graphics.Palette
import com.ppf.fluxo.ui.theme.FluxoElevated
import com.ppf.fluxo.ui.theme.FluxoPrimary
import com.ppf.fluxo.ui.theme.FluxoTextPrimary
import com.ppf.fluxo.ui.theme.FluxoTextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Colores dominantes de una carátula usados para el skin dinámico del reproductor. */
data class PaletteColors(
    val vibrant: Color,
    val darkVibrant: Color,
    val lightVibrant: Color,
    val muted: Color
)

/** Extrae paletas de color de las carátulas para adaptar el aspecto del reproductor. */
object PaletteExtractor {

    // Colores base de Fluxo como respaldo cuando la imagen no aporta swatches
    private val fluxoFallback = PaletteColors(
        vibrant = FluxoPrimary,
        darkVibrant = FluxoElevated,
        lightVibrant = FluxoTextPrimary,
        muted = FluxoTextSecondary
    )

    /**
     * Extrae los colores dominantes de la carátula indicada.
     *
     * Si no hay carátula o no se puede cargar, devuelve una paleta única derivada del
     * nombre del artista. Si la imagen no tiene colores vibrantes, usa los colores base
     * de Fluxo como respaldo.
     */
    suspend fun extractColors(artworkUri: String?, artistName: String? = null): PaletteColors =
        withContext(Dispatchers.IO) {
            val bitmap = loadBitmap(artworkUri)
                ?: return@withContext artistPalette(artistName)

            try {
                val palette = Palette.from(bitmap).generate()
                PaletteColors(
                    vibrant = Color(
                        palette.getVibrantColor(fluxoFallback.vibrant.toArgb())
                    ),
                    darkVibrant = Color(
                        palette.getDarkVibrantColor(fluxoFallback.darkVibrant.toArgb())
                    ),
                    lightVibrant = Color(
                        palette.getLightVibrantColor(fluxoFallback.lightVibrant.toArgb())
                    ),
                    muted = Color(
                        palette.getMutedColor(fluxoFallback.muted.toArgb())
                    )
                )
            } catch (error: RuntimeException) {
                fluxoFallback
            } finally {
                bitmap.recycle()
            }
        }

    /** Decodifica la carátula desde su URI local (file:// o ruta directa). */
    private fun loadBitmap(artworkUri: String?): Bitmap? {
        if (artworkUri.isNullOrBlank()) return null
        return try {
            val uri = Uri.parse(artworkUri)
            val path = when (uri.scheme) {
                "file" -> uri.path
                null -> artworkUri
                else -> null
            }
            path?.let { BitmapFactory.decodeFile(it) }
        } catch (error: Exception) {
            null
        }
    }

    /** Paleta determinista a partir del hash del artista: mismo artista, mismo color. */
    private fun artistPalette(artistName: String?): PaletteColors {
        val seed = artistName?.takeIf { it.isNotBlank() } ?: DEFAULT_ARTIST
        val hue = (((seed.hashCode() % 360) + 360) % 360).toFloat()
        return PaletteColors(
            vibrant = Color.hsl(hue, 0.65f, 0.62f),
            darkVibrant = Color.hsl(hue, 0.55f, 0.30f),
            lightVibrant = Color.hsl(hue, 0.70f, 0.75f),
            muted = Color.hsl(hue, 0.28f, 0.55f)
        )
    }

    private const val DEFAULT_ARTIST = "Fluxo"
}
