package com.ppf.fluxo.ui.playlists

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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.ppf.fluxo.ui.components.SearchBar
import com.ppf.fluxo.ui.components.TrackArtwork
import com.ppf.fluxo.ui.player.PlaybackOrigin
import com.ppf.fluxo.ui.player.PlayerViewModel

/** Pantalla de detalle de una lista: renombrar, ver canciones, quitarlas y reproducirlas. */
@Composable
fun PlaylistDetailScreen(
    viewModel: PlaylistDetailViewModel,
    playerViewModel: PlayerViewModel,
    playlistsViewModel: PlaylistsViewModel,
    onTrackClick: (Int, List<Track>) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val playlistName by viewModel.playlistName.collectAsState()
    val tracks by viewModel.tracks.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val filteredTracks by viewModel.filteredTracks.collectAsState()
    val currentTrack by playerViewModel.currentTrack.collectAsState()
    val listState = rememberLazyListState()

    var showRenameDialog by remember { mutableStateOf(false) }
    var renameText by remember { mutableStateOf("") }
    var trackToDelete by remember { mutableStateOf<Track?>(null) }
    var trackForPlaylistDialog by remember { mutableStateOf<Track?>(null) }
    var showSortMenu by remember { mutableStateOf(false) }
    var currentSortType by rememberSaveable { mutableStateOf("Personalizado") }

    // Al abrir la lista (o cambiar de canción), hace scroll suave hasta la canción actual
    // solo si no está visible en pantalla (usando la lista filtrada por la búsqueda)
    LaunchedEffect(currentTrack?.id, filteredTracks) {
        val activeTrackId = currentTrack?.id ?: return@LaunchedEffect
        if (filteredTracks.isEmpty()) return@LaunchedEffect

        val currentIndex = filteredTracks.indexOfFirst { track -> track.id == activeTrackId }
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
        // Barra superior: botón de atrás a la izquierda y menú de ordenamiento a la derecha
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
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
            Spacer(Modifier.weight(1f))
            Box {
                IconButton(onClick = { showSortMenu = true }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Sort,
                        contentDescription = "Ordenar",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                DropdownMenu(
                    expanded = showSortMenu,
                    onDismissRequest = { showSortMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Personalizado (Original)") },
                        onClick = {
                            currentSortType = "Personalizado"
                            viewModel.sortTracks(SortType.CUSTOM)
                            showSortMenu = false
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Título (A-Z)") },
                        onClick = {
                            currentSortType = "Título"
                            viewModel.sortTracks(SortType.TITLE_ASC)
                            showSortMenu = false
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Artista (A-Z)") },
                        onClick = {
                            currentSortType = "Artista"
                            viewModel.sortTracks(SortType.ARTIST_ASC)
                            showSortMenu = false
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Más recientes") },
                        onClick = {
                            currentSortType = "Recientes"
                            viewModel.sortTracks(SortType.DATE_ADDED_DESC)
                            showSortMenu = false
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Nombre de la lista con botón de lápiz para renombrar
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = playlistName.ifBlank { "Lista de reproducción" },
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            IconButton(
                onClick = {
                    renameText = playlistName
                    showRenameDialog = true
                }
            ) {
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = "Renombrar lista",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Text(
            text = "${tracks.size} ${if (tracks.size == 1) "canción" else "canciones"}" +
                " · Orden: $currentSortType",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )

        Spacer(modifier = Modifier.height(12.dp))

        if (tracks.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Esta lista aún no tiene canciones",
                        color = MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Agrégalas desde tu biblioteca con el menú de opciones",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            // Barra de búsqueda dentro de esta lista
            SearchBar(
                query = searchQuery,
                placeholder = "Buscar en esta lista...",
                onQueryChange = viewModel::updateSearchQuery,
                onClear = { viewModel.updateSearchQuery("") },
                modifier = Modifier.padding(vertical = 8.dp)
            )

            // Inicio rápido: respeta el filtro de búsqueda actual (solo si hay canciones)
            if (filteredTracks.isNotEmpty()) {
                PlaybackActionsRow(
                    onPlayAll = {
                        playerViewModel.playTracks(
                            tracks = filteredTracks,
                            startIndex = 0,
                            enableShuffle = false,
                            origin = PlaybackOrigin.PLAYLIST,
                            originId = viewModel.playlistId,
                            sourceName = playlistName
                        )
                    },
                    onShuffleAll = {
                        playerViewModel.playTracks(
                            tracks = filteredTracks,
                            startIndex = 0,
                            enableShuffle = true,
                            origin = PlaybackOrigin.PLAYLIST,
                            originId = viewModel.playlistId,
                            sourceName = playlistName
                        )
                    },
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }

            if (filteredTracks.isEmpty() && searchQuery.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No se encontraron resultados para \"$searchQuery\"",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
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
                            items = filteredTracks,
                            key = { _, track -> track.id }
                        ) { index, track ->
                            PlaylistTrackItem(
                                track = track,
                                isCurrent = track.id == currentTrack?.id,
                                onClick = { onTrackClick(index, filteredTracks) },
                                onToggleFavorite = { viewModel.toggleFavorite(track.id) },
                                onAddToPlaylistClick = { trackForPlaylistDialog = track },
                                onRemove = { trackToDelete = track }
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
    }

    // Diálogo para renombrar la lista
    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text(text = "Renombrar lista") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { value -> renameText = value },
                    singleLine = true,
                    placeholder = { Text(text = "Nombre de la lista") }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.renamePlaylist(renameText)
                        showRenameDialog = false
                    },
                    enabled = renameText.isNotBlank()
                ) {
                    Text(text = "Guardar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text(text = "Cancelar")
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurface
        )
    }

    // Diálogo de opciones para quitar la canción de la lista o eliminar el archivo físico
    val pendingDelete = trackToDelete
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { trackToDelete = null },
            title = { Text(text = "¿Qué deseas hacer?") },
            text = {
                Column {
                    Text(
                        text = "Selecciona cómo quieres eliminar " +
                            "\"${pendingDelete.title}\""
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = {
                            viewModel.removeFromPlaylist(viewModel.playlistId, pendingDelete.id)
                            trackToDelete = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Text("Quitar de la lista")
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            viewModel.deleteTrackAndFile(pendingDelete.id, pendingDelete.path)
                            trackToDelete = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Text(
                            text = "Eliminar archivo del dispositivo",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { trackToDelete = null }) {
                    Text(text = "Cancelar")
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurface
        )
    }

    // Diálogo reutilizable para agregar la canción a otra lista de reproducción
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
 * Fila de una canción dentro de una lista, con miniatura, corazón de favorito, menú de
 * tres puntos (agregar a playlist...) y botón para quitarla de la lista. Si es la canción
 * actual se resalta igual que en la biblioteca: fondo elevado, borde Primary, icono de
 * reproducción y título en Primary y negrita.
 */
@Composable
private fun PlaylistTrackItem(
    track: Track,
    isCurrent: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToPlaylistClick: () -> Unit,
    onRemove: () -> Unit,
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
            // Corazón de favorito (antes del menú de tres puntos)
            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = if (track.isFavorite) {
                        Icons.Default.Favorite
                    } else {
                        Icons.Default.FavoriteBorder
                    },
                    contentDescription = if (track.isFavorite) {
                        "Quitar de favoritos"
                    } else {
                        "Añadir a favoritos"
                    },
                    tint = if (track.isFavorite) {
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

            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Eliminar ${track.title}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
