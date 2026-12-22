package com.ppf.fluxo.ui.favorites

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ppf.fluxo.domain.model.Track
import com.ppf.fluxo.ui.components.AddToPlaylistDialog
import com.ppf.fluxo.ui.components.PlaybackActionsRow
import com.ppf.fluxo.ui.components.Scrollbar
import com.ppf.fluxo.ui.components.TrackArtwork
import com.ppf.fluxo.ui.player.PlaybackOrigin
import com.ppf.fluxo.ui.player.PlayerViewModel
import com.ppf.fluxo.ui.playlists.PlaylistsViewModel
import com.ppf.fluxo.ui.util.formatDuration

/** Pantalla de la lista automática "Favoritos": canciones marcadas con corazón. */
@Composable
fun FavoritesScreen(
    viewModel: FavoritesViewModel,
    playerViewModel: PlayerViewModel,
    playlistsViewModel: PlaylistsViewModel,
    onTrackClick: (Int, List<Track>) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tracks by viewModel.favoriteTracks.collectAsState()
    val unmarkedTrackIds by viewModel.unmarkedTrackIds.collectAsState()
    val currentTrack by playerViewModel.currentTrack.collectAsState()
    val listState = rememberLazyListState()

    // Pista para la que se está eligiendo una lista de reproducción
    var trackForPlaylistDialog by remember { mutableStateOf<Track?>(null) }

    // Al salir de Favoritos (atrás, "Listo" u otra pantalla) se aplican los cambios:
    // las canciones desmarcadas se eliminan definitivamente de favoritos en Room
    DisposableEffect(Unit) {
        onDispose {
            viewModel.applyChanges()
        }
    }

    // Al abrir la lista (o cambiar de canción), hace scroll suave hasta la canción actual
    // solo si no está visible en pantalla
    LaunchedEffect(currentTrack?.id, tracks) {
        val activeTrackId = currentTrack?.id ?: return@LaunchedEffect
        if (tracks.isEmpty()) return@LaunchedEffect

        val currentIndex = tracks.indexOfFirst { track -> track.id == activeTrackId }
        if (currentIndex == -1) return@LaunchedEffect

        val isVisible = listState.layoutInfo.visibleItemsInfo.any { item ->
            item.index == currentIndex
        }
        if (!isVisible) {
            listState.scrollToItem(index = currentIndex, scrollOffset = -200)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .padding(horizontal = 20.dp)
    ) {
        // Botón de atrás arriba a la izquierda
        Row(modifier = Modifier.fillMaxWidth()) {
            TextButton(
                onClick = onBack,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "←  Atrás",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Favoritos",
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            // Botón "Listo": confirma y quita de Favoritos las canciones desmarcadas
            if (unmarkedTrackIds.isNotEmpty()) {
                Button(
                    onClick = {
                        viewModel.applyChanges()
                        onBack()
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(text = "Listo")
                }
            }
        }

        Spacer(modifier = Modifier.height(2.dp))

        Text(
            text = "${tracks.size} ${if (tracks.size == 1) "canción" else "canciones"}" +
                if (unmarkedTrackIds.isNotEmpty()) {
                    " · ${unmarkedTrackIds.size} por quitar"
                } else {
                    ""
                },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )

        Spacer(modifier = Modifier.height(12.dp))

        if (tracks.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.Favorite,
                        contentDescription = null,
                        modifier = Modifier.size(64.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "No tienes favoritos",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Marca canciones con el corazón ❤️ para verlas aquí",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            // Inicio rápido: Favoritos es una lista especial; conserva su origen para que
            // el reproductor muestre "Favoritos" y el botón atrás vuelva aquí
            PlaybackActionsRow(
                onPlayAll = {
                    playerViewModel.playTracks(
                        tracks = tracks,
                        startIndex = 0,
                        enableShuffle = false,
                        origin = PlaybackOrigin.FAVORITES,
                        sourceName = "Favoritos"
                    )
                },
                onShuffleAll = {
                    playerViewModel.playTracks(
                        tracks = tracks,
                        startIndex = 0,
                        enableShuffle = true,
                        origin = PlaybackOrigin.FAVORITES,
                        sourceName = "Favoritos"
                    )
                },
                modifier = Modifier.padding(vertical = 8.dp)
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    // 16 dp base + 64 dp extra para dejar aire sobre el mini reproductor
                    contentPadding = PaddingValues(end = 12.dp, bottom = 80.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(
                        items = tracks,
                        key = { _, track -> track.id }
                    ) { index, track ->
                        FavoriteTrackItem(
                            track = track,
                            isCurrent = track.id == currentTrack?.id,
                            isFavorite = track.isFavorite && !unmarkedTrackIds.contains(track.id),
                            onClick = { onTrackClick(index, tracks) },
                            onToggleFavorite = { viewModel.toggleFavorite(track.id) },
                            onAddToPlaylistClick = { trackForPlaylistDialog = track }
                        )
                    }
                }

                // Barra de desplazamiento arrastrable en el lado derecho de la lista
                Scrollbar(
                    lazyListState = listState,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(top = 8.dp, bottom = 8.dp)
                )
            }
        }
    }

    // Diálogo reutilizable para agregar la canción a una lista de reproducción
    val trackToAdd = trackForPlaylistDialog
    if (trackToAdd != null) {
        AddToPlaylistDialog(
            playlistsViewModel = playlistsViewModel,
            trackId = trackToAdd.id,
            onDismiss = { trackForPlaylistDialog = null }
        )
    }
}

/**
 * Fila de una canción favorita. Si es la canción actual se resalta igual que en la
 * biblioteca: fondo elevado, borde Primary, icono de reproducción y título en Primary.
 * [isFavorite] es el estado visual del corazón (marcada o desmarcada localmente): al tocarlo
 * se desmarca sin quitar la fila de la lista, permitiendo volver a marcarla antes de salir.
 * El menú de tres puntos permite agregarla a una playlist.
 */
@Composable
private fun FavoriteTrackItem(
    track: Track,
    isCurrent: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToPlaylistClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = if (isCurrent) {
            MaterialTheme.colorScheme.surfaceVariant
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = if (isCurrent) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TrackArtwork(
                artworkUri = track.artworkUri,
                title = track.title
            )
            Spacer(modifier = Modifier.width(12.dp))
            if (isCurrent) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Reproduciendo",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    color = if (isCurrent) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = track.artist,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = formatDuration(track.duration),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium
            )
            // Corazón: se desmarca o vuelve a marcar localmente sin sacar la canción de la
            // lista; los cambios se aplican al salir de Favoritos o pulsar "Listo"
            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = if (isFavorite) {
                        Icons.Default.Favorite
                    } else {
                        Icons.Default.FavoriteBorder
                    },
                    contentDescription = if (isFavorite) {
                        "Quitar de favoritos"
                    } else {
                        "Agregar a favoritos"
                    },
                    tint = if (isFavorite) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(22.dp)
                )
            }

            // Menú de tres puntos con acciones de la canción
            var menuExpanded by remember { mutableStateOf(false) }
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Más opciones para ${track.title}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(text = "Agregar a playlist...") },
                        onClick = {
                            menuExpanded = false
                            onAddToPlaylistClick()
                        }
                    )
                }
            }
        }
    }
}
