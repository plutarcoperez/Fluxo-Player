package com.ppf.fluxo.ui.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ppf.fluxo.domain.model.Track
import com.ppf.fluxo.ui.components.TrackArtwork

/**
 * Pantalla completa de la cola de reproducción actual: muestra la canción en reproducción,
 * las que vienen a continuación (se pueden reordenar o quitar) y las ya reproducidas; permite
 * saltar a cualquier canción y limpiar la cola dejando solo la actual.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueScreen(
    viewModel: PlayerViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val queue by viewModel.queue.collectAsState()
    val currentIndex by viewModel.currentIndex.collectAsState()
    val currentTrack by viewModel.currentTrack.collectAsState()
    val sourceName by viewModel.sourceName.collectAsState()
    var showClearConfirmation by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Cola de reproducción",
                            color = MaterialTheme.colorScheme.onBackground,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = sourceName,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Atrás",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    if (queue.size > 1) {
                        IconButton(onClick = { showClearConfirmation = true }) {
                            Icon(
                                imageVector = Icons.Default.ClearAll,
                                contentDescription = "Limpiar cola",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // Información de la cola
            Text(
                text = "${queue.size} " +
                    (if (queue.size == 1) "canción en la cola" else "canciones en la cola"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )

            if (queue.isEmpty()) {
                // Estado vacío
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "La cola está vacía",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                val safeIndex = currentIndex.coerceIn(0, queue.lastIndex)
                val activeTrack = queue.getOrNull(safeIndex) ?: currentTrack
                val upcomingTracks = queue.drop(safeIndex + 1)
                val previousTracks = queue.take(safeIndex)

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = 24.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Sección "Reproduciendo ahora"
                    item(key = "header_now") {
                        SectionHeader(
                            text = "Reproduciendo ahora",
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    item(key = "current") {
                        activeTrack?.let { track ->
                            QueueTrackItem(
                                track = track,
                                position = safeIndex,
                                isCurrent = true,
                                onClick = { /* Ya está sonando */ }
                            )
                        }
                    }

                    // Sección "A continuación": se pueden reordenar y quitar canciones
                    if (upcomingTracks.isNotEmpty()) {
                        item(key = "header_next") {
                            SectionHeader(
                                text = "A continuación",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        itemsIndexed(
                            items = upcomingTracks,
                            key = { index, track -> "next_${safeIndex + 1 + index}_${track.id}" }
                        ) { index, track ->
                            val realIndex = safeIndex + 1 + index
                            QueueTrackItem(
                                track = track,
                                position = realIndex,
                                isCurrent = false,
                                onClick = { viewModel.playFromQueue(realIndex) },
                                onRemove = { viewModel.removeFromQueue(realIndex) },
                                onMoveUp = {
                                    viewModel.moveQueueItem(realIndex, realIndex - 1)
                                },
                                onMoveDown = {
                                    viewModel.moveQueueItem(realIndex, realIndex + 1)
                                },
                                canMoveUp = realIndex > safeIndex + 1,
                                canMoveDown = realIndex < queue.lastIndex
                            )
                        }
                    }

                    // Sección "Reproducidas anteriormente" (contexto; se pueden quitar o repetir)
                    if (previousTracks.isNotEmpty()) {
                        item(key = "header_prev") {
                            SectionHeader(
                                text = "Reproducidas anteriormente",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        itemsIndexed(
                            items = previousTracks.reversed(),
                            key = { index, track -> "prev_${safeIndex - 1 - index}_${track.id}" }
                        ) { index, track ->
                            val realIndex = safeIndex - 1 - index
                            QueueTrackItem(
                                track = track,
                                position = realIndex,
                                isCurrent = false,
                                onClick = { viewModel.playFromQueue(realIndex) },
                                onRemove = { viewModel.removeFromQueue(realIndex) }
                            )
                        }
                    }
                }
            }
        }
    }

    // Diálogo de confirmación para limpiar la cola
    if (showClearConfirmation) {
        AlertDialog(
            onDismissRequest = { showClearConfirmation = false },
            title = { Text("Limpiar cola") },
            text = { Text("¿Eliminar todas las canciones de la cola excepto la actual?") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearQueue()
                        showClearConfirmation = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Limpiar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmation = false }) {
                    Text("Cancelar")
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurface
        )
    }
}

/** Cabecera de sección dentro de la cola ("Reproduciendo ahora", "A continuación"...). */
@Composable
private fun SectionHeader(
    text: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        color = color,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp)
    )
}

/**
 * Devuelve los dos últimos niveles de la carpeta que contiene el archivo (p. ej.
 * "Musica/Pruebas Tags" o "Download"); cadena vacía si la ruta no tiene carpeta.
 */
private fun extractShortFolderName(path: String): String {
    if (path.isBlank()) return ""
    val prefix = "/storage/emulated/0/"
    val relative = if (path.startsWith(prefix)) path.removePrefix(prefix) else path.trimStart('/')
    val lastSlash = relative.lastIndexOf('/')
    val folderPath = if (lastSlash > 0) relative.substring(0, lastSlash) else ""
    if (folderPath.isBlank()) return ""
    return folderPath
        .split("/")
        .filter { segment -> segment.isNotBlank() }
        .takeLast(2)
        .joinToString("/")
}

/**
 * Fila de una canción en la cola: número de posición (o icono de reproducción si es la
 * actual), carátula, título y artista. Las canciones próximas muestran botones para subir,
 * bajar y quitar; las anteriores permiten repetir o quitar. La canción actual no se puede
 * quitar ni mover.
 */
@Composable
private fun QueueTrackItem(
    track: Track,
    position: Int,
    isCurrent: Boolean,
    onClick: () -> Unit,
    onRemove: (() -> Unit)? = null,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    canMoveUp: Boolean = true,
    canMoveDown: Boolean = true,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = if (isCurrent) {
            MaterialTheme.colorScheme.surfaceVariant
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = if (isCurrent) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Número de posición (o icono de reproducción si es la canción actual)
            if (isCurrent) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Reproduciendo",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            } else {
                Text(
                    text = "${position + 1}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))

            // Carátula mini
            TrackArtwork(
                artworkUri = track.artworkUri,
                title = track.title,
                size = 40.dp
            )
            Spacer(modifier = Modifier.width(10.dp))

            // Título y artista
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    color = if (isCurrent) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium
                )
                Text(
                    text = track.artist,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                // Carpeta de origen de la canción (últimos dos niveles de la ruta)
                val shortFolder = extractShortFolderName(track.path)
                if (shortFolder.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = null,
                            modifier = Modifier.size(10.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = shortFolder,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Indicador de reproducción de la canción actual
            if (isCurrent) {
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Default.Equalizer,
                    contentDescription = "Sonando",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .size(20.dp)
                )
            }

            // Reordenar: subir / bajar dentro de "A continuación"
            if (onMoveUp != null) {
                IconButton(
                    onClick = onMoveUp,
                    enabled = canMoveUp,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowUp,
                        contentDescription = "Subir ${track.title}",
                        tint = if (canMoveUp) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
                        },
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            if (onMoveDown != null) {
                IconButton(
                    onClick = onMoveDown,
                    enabled = canMoveDown,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "Bajar ${track.title}",
                        tint = if (canMoveDown) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
                        },
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // Quitar de la cola (no disponible para la canción actual)
            if (onRemove != null) {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Quitar ${track.title} de la cola",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
