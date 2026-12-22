package com.ppf.fluxo.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.ppf.fluxo.R

/**
 * Miniatura de la carátula de una canción (48 dp por defecto; p. ej. 40 dp en el mini
 * reproductor). Si no hay carátula usa el placeholder vectorial; si la carga falla,
 * Coil muestra el mismo placeholder.
 */
@Composable
fun TrackArtwork(
    artworkUri: String?,
    title: String,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp
) {
    val shape = RoundedCornerShape(6.dp)
    val placeholder = painterResource(id = R.drawable.placeholder_artwork)
    val context = LocalContext.current

    if (artworkUri.isNullOrBlank()) {
        Image(
            painter = placeholder,
            contentDescription = "Sin carátula para $title",
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(size)
                .clip(shape)
        )
    } else {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(artworkUri)
                // Sin crossfade: mantiene fluido el scroll en listas largas
                .crossfade(false)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .build(),
            contentDescription = "Carátula de $title",
            contentScale = ContentScale.Crop,
            placeholder = placeholder,
            error = placeholder,
            modifier = modifier
                .size(size)
                .clip(shape)
        )
    }
}
