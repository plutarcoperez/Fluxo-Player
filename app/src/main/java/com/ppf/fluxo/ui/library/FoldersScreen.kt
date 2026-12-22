package com.ppf.fluxo.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ppf.fluxo.domain.model.Folder
import com.ppf.fluxo.domain.model.Track
import com.ppf.fluxo.ui.components.AddToPlaylistDialog
import com.ppf.fluxo.ui.components.PlaybackActionsRow
import com.ppf.fluxo.ui.components.Scrollbar
import com.ppf.fluxo.ui.components.SearchBar
import com.ppf.fluxo.ui.components.TrackArtwork
import com.ppf.fluxo.ui.player.PlaybackOrigin
import com.ppf.fluxo.ui.player.PlayerViewModel
import com.ppf.fluxo.ui.playlists.PlaylistsViewModel
import com.ppf.fluxo.ui.util.formatDuration

private const val PRIMARY_STORAGE_PREFIX = "/storage/emulated/0/"

/**
 * Explorador jerárquico de carpetas de la biblioteca (pestaña "Carpetas"): muestra las
 * subcarpetas y las canciones del nivel actual, con breadcrumb de la ruta completa para
 * entrar y salir de carpetas. En cada nivel se pueden reproducir las canciones (en orden o
 * aleatorio), buscarlas, marcarlas como favoritas y agregarlas a una playlist.
 */
@Composable
fun FoldersScreen(
    viewModel: FoldersViewModel,
    playerViewModel: PlayerViewModel,
    playlistsViewModel: PlaylistsViewModel,
    onFolderClick: (Folder) -> Unit,
    onTrackClick: (Int, List<Track>) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val navigationStack by viewModel.navigationStack.collectAsState()
    val currentFolders by viewModel.currentFolders.collectAsState()
    val currentTracks by viewModel.currentTracks.collectAsState()
    val currentTrack by playerViewModel.currentTrack.collectAsState()
    val playbackOrigin by playerViewModel.playbackOrigin.collectAsState()
    val originPath by playerViewModel.originPath.collectAsState()
    val activeFolderPath = originPath.takeIf { playbackOrigin == PlaybackOrigin.FOLDER }

    val currentPath = navigationStack.lastOrNull()
    val currentFolderName = currentPath?.substringAfterLast('/')?.ifBlank { "Carpeta" } ?: "Carpeta"

    var searchQuery by remember { mutableStateOf("") }
    var trackForPlaylistDialog by remember { mutableStateOf<Track?>(null) }
    val listState = rememberLazyListState()

    // Al cambiar de carpeta se limpia la búsqueda local
    LaunchedEffect(navigationStack) {
        searchQuery = ""
    }

    // Botón atrás del sistema: sube un nivel de carpeta; en la raíz vuelve a "Canciones"
    BackHandler {
        if (!viewModel.navigateBack()) {
            onBack()
        }
    }

    val filteredTracks = if (searchQuery.isBlank()) {
        currentTracks
    } else {
        val query = searchQuery.trim()
        currentTracks.filter { track ->
            track.title.contains(query, ignoreCase = true) ||
                track.artist.contains(query, ignoreCase = true) ||
                track.album.contains(query, ignoreCase = true)
        }
    }

    // Al cambiar de canción o de carpeta:
    // - si la canción actual está en la lista filtrada, hace scroll suave hasta ella (si no
    //   está visible);
    // - si no está (o no hay reproducción), vuelve arriba del todo para que se vean siempre
    //   el breadcrumb y las subcarpetas del nivel (evita que LazyColumn conserve anclada la
    //   sección de canciones al insertarse carpetas por encima).
    LaunchedEffect(currentTrack?.id, filteredTracks, currentFolders, searchQuery) {
        if (filteredTracks.isEmpty() && currentFolders.isEmpty()) {
            // Estado vacío: no hay LazyColumn que desplazar
            return@LaunchedEffect
        }

        val activeTrackId = currentTrack?.id
        val indexInTracks = if (activeTrackId != null) {
            filteredTracks.indexOfFirst { track -> track.id == activeTrackId }
        } else {
            -1
        }

        if (indexInTracks == -1) {
            if (listState.firstVisibleItemIndex != 0 ||
                listState.firstVisibleItemScrollOffset != 0
            ) {
                listState.scrollToItem(0)
            }
            return@LaunchedEffect
        }

        // Índice del elemento en el LazyColumn: cabecera/subcarpetas + cabecera de canciones
        // + barra de búsqueda + acciones + pista
        val foldersBlockSize = if (currentFolders.isNotEmpty()) 1 + currentFolders.size else 0
        val itemIndex = foldersBlockSize + 3 + indexInTracks
        val isVisible = listState.layoutInfo.visibleItemsInfo.any { item ->
            item.index == itemIndex
        }
        if (!isVisible) {
            listState.scrollToItem(index = itemIndex, scrollOffset = -200)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Breadcrumb con la ruta completa (solo dentro de una carpeta)
        if (navigationStack.isNotEmpty()) {
            BreadcrumbNavigation(
                stack = navigationStack,
                onNavigateTo = { path -> viewModel.navigateTo(path) },
                onBack = { viewModel.navigateBack() },
                modifier = Modifier
                    .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp)
                    .clip(RoundedCornerShape(12.dp))
            )
        }

        if (currentFolders.isEmpty() && currentTracks.isEmpty()) {
            // Estado vacío
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (navigationStack.isEmpty()) {
                        "No hay carpetas de música"
                    } else {
                        "Carpeta vacía"
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    // 16 dp base + 64 dp extra para dejar aire sobre el mini reproductor
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = 80.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                // Subcarpetas primero
                if (currentFolders.isNotEmpty()) {
                    item(key = "folders_header") {
                        SectionLabel(
                            text = "Carpetas",
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    items(
                        items = currentFolders,
                        key = { folder -> "folder_${folder.path}" }
                    ) { folder ->
                        FolderItem(
                            folder = folder,
                            isActive = folder.path == activeFolderPath,
                            onClick = { onFolderClick(folder) }
                        )
                    }
                }

                // Canciones del nivel actual después
                if (currentTracks.isNotEmpty()) {
                    item(key = "tracks_header") {
                        SectionLabel(
                            text = "Canciones (${currentTracks.size})",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    item(key = "search") {
                        SearchBar(
                            query = searchQuery,
                            placeholder = "Buscar en esta carpeta...",
                            onQueryChange = { query -> searchQuery = query },
                            onClear = { searchQuery = "" }
                        )
                    }
                    if (filteredTracks.isNotEmpty()) {
                        item(key = "actions") {
                            PlaybackActionsRow(
                                onPlayAll = {
                                    playerViewModel.playTracks(
                                        tracks = filteredTracks,
                                        startIndex = 0,
                                        enableShuffle = false,
                                        origin = PlaybackOrigin.FOLDER,
                                        originPath = currentPath,
                                        sourceName = currentFolderName
                                    )
                                },
                                onShuffleAll = {
                                    playerViewModel.playTracks(
                                        tracks = filteredTracks,
                                        startIndex = 0,
                                        enableShuffle = true,
                                        origin = PlaybackOrigin.FOLDER,
                                        originPath = currentPath,
                                        sourceName = currentFolderName
                                    )
                                }
                            )
                        }
                        itemsIndexed(
                            items = filteredTracks,
                            key = { _, track -> "track_${track.id}" }
                        ) { index, track ->
                            FolderTrackItem(
                                track = track,
                                isCurrent = track.id == currentTrack?.id,
                                onClick = { onTrackClick(index, filteredTracks) },
                                onToggleFavorite = { viewModel.toggleFavorite(track.id) },
                                onAddToPlaylistClick = { trackForPlaylistDialog = track }
                            )
                        }
                    } else {
                        item(key = "no_results") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "No se encontraron resultados para \"$searchQuery\"",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyMedium,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }

                // Barra de desplazamiento arrastrable en el lado derecho de la lista
                Scrollbar(
                    lazyListState = listState,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 4.dp, top = 8.dp, bottom = 8.dp)
                )
            }
        }
    }

    // Diálogo reutilizable para agregar una canción a una lista de reproducción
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
 * Barra de navegación (breadcrumb) para carpetas: botón atrás, icono de raíz y un tramo por
 * cada nivel de [stack] con su nombre; los niveles anteriores son clicables para saltar a
 * ellos y el último (carpeta actual) se resalta en Primary.
 */
@Composable
fun BreadcrumbNavigation(
    stack: List<String>,
    onNavigateTo: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Botón atrás: sube un nivel
        IconButton(
            onClick = onBack,
            modifier = Modifier.size(32.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Atrás",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }

        // "Raíz" (siempre visible)
        Text(
            text = "📁",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        // Cada nivel del breadcrumb
        stack.forEachIndexed { index, path ->
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )

            val folderName = path.substringAfterLast('/')
            val isLast = index == stack.lastIndex
            Text(
                text = folderName,
                color = if (isLast) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isLast) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                modifier = Modifier
                    .clickable(enabled = !isLast) { onNavigateTo(path) }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }
    }
}

/**
 * Construye la pila de rutas desde la carpeta raíz hasta [path] (incluida), para mostrar el
 * breadcrumb completo en pantallas que navegan con una sola ruta actual (p. ej. Flow).
 */
fun buildPathStack(path: String): List<String> {
    val normalized = path.trimEnd('/')
    if (!normalized.startsWith(PRIMARY_STORAGE_PREFIX)) {
        return if (normalized.isBlank()) emptyList() else listOf(normalized)
    }
    val relative = normalized.removePrefix(PRIMARY_STORAGE_PREFIX)
    if (relative.isEmpty()) return emptyList()
    val segments = relative.split('/').filter { segment -> segment.isNotEmpty() }
    val stack = mutableListOf<String>()
    var current = PRIMARY_STORAGE_PREFIX
    segments.forEachIndexed { index, segment ->
        current = if (index == 0) {
            PRIMARY_STORAGE_PREFIX + segment
        } else {
            "$current/$segment"
        }
        stack.add(current)
    }
    return stack
}

/**
 * Devuelve la ruta de la carpeta padre de [path], o null si [path] ya es una carpeta raíz
 * (primer nivel dentro del almacenamiento) o null.
 */
fun getParentPath(path: String?): String? {
    if (path == null) return null
    val normalized = path.trimEnd('/')
    if (!normalized.startsWith(PRIMARY_STORAGE_PREFIX)) return null
    val relative = normalized.removePrefix(PRIMARY_STORAGE_PREFIX)
    if (relative.isEmpty() || !relative.contains('/')) return null
    return normalized.substringBeforeLast('/')
}

/** Cabecera de sección dentro del explorador ("Carpetas", "Canciones (N)"). */
@Composable
private fun SectionLabel(
    text: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        color = color,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier.padding(start = 4.dp, top = 4.dp)
    )
}

/**
 * Tarjeta de una carpeta: icono, nombre, número de canciones y subcarpetas y chevron para
 * entrar. Si es la carpeta desde la que se reproduce actualmente, se resalta con borde
 * Primary, icono de play y título en Primary.
 */
@Composable
private fun FolderItem(
    folder: Folder,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = if (isActive) {
            MaterialTheme.colorScheme.surfaceVariant
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = if (isActive) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isActive) Icons.Default.PlayArrow else Icons.Default.Folder,
                contentDescription = if (isActive) "Reproduciendo desde esta carpeta" else null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.name,
                    color = if (isActive) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row {
                    Text(
                        text = folderTrackCountLabel(folder.trackCount),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (folder.hasSubfolders) {
                        Text(
                            text = " • ",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = folderSubfolderCountLabel(folder.subfolderCount),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = "Entrar",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Fila de una canción dentro de la carpeta actual: miniatura, título, artista, duración,
 * corazón de favorito y menú de tres puntos (agregar a playlist...). Si es la canción actual
 * se resalta con fondo elevado, borde Primary, icono de play y título en Primary.
 */
@Composable
private fun FolderTrackItem(
    track: Track,
    isCurrent: Boolean,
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
            Spacer(modifier = Modifier.width(2.dp))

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
        }
    }
}

private fun folderTrackCountLabel(count: Int): String =
    "$count ${if (count == 1) "canción" else "canciones"}"

private fun folderSubfolderCountLabel(count: Int): String =
    "$count ${if (count == 1) "subcarpeta" else "subcarpetas"}"
