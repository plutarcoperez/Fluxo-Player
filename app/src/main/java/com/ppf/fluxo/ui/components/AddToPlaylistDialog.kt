package com.ppf.fluxo.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ppf.fluxo.ui.playlists.PlaylistsViewModel

/**
 * Diálogo reutilizable "Agregar a playlist": lista las listas de reproducción del usuario
 * para añadir la pista [trackId] a la elegida, y permite crear una lista nueva al vuelo.
 * Se usa desde la biblioteca, el detalle de playlist, el detalle de carpeta, favoritos y
 * el menú de opciones del reproductor.
 */
@Composable
fun AddToPlaylistDialog(
    playlistsViewModel: PlaylistsViewModel,
    trackId: Long,
    onDismiss: () -> Unit
) {
    val playlists by playlistsViewModel.playlists.collectAsState()
    var showCreateDialog by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Agregar a playlist") },
        text = {
            Column {
                if (playlists.isEmpty()) {
                    Text(
                        text = "No tienes listas de reproducción. " +
                            "Crea una nueva para agregar esta canción.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(
                            items = playlists,
                            key = { playlist -> playlist.id }
                        ) { playlist ->
                            Surface(
                                onClick = {
                                    playlistsViewModel.addTrackToPlaylist(
                                        playlist.id,
                                        trackId
                                    )
                                    onDismiss()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface
                            ) {
                                Column(
                                    modifier = Modifier.padding(
                                        horizontal = 12.dp,
                                        vertical = 10.dp
                                    )
                                ) {
                                    Text(
                                        text = playlist.name,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${playlist.trackCount} " +
                                            (if (playlist.trackCount == 1) {
                                                "canción"
                                            } else {
                                                "canciones"
                                            }),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                )

                // Crear una lista nueva y añadir la canción directamente
                TextButton(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Crear nueva playlist",
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancelar")
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface
    )

    if (showCreateDialog) {
        CreatePlaylistDialog(
            onDismiss = { showCreateDialog = false },
            onCreate = { playlistName ->
                playlistsViewModel.createPlaylistWithTrack(playlistName, trackId)
                showCreateDialog = false
                onDismiss()
            }
        )
    }
}

/**
 * Diálogo para crear una lista de reproducción nueva con un nombre.
 * [onCreate] recibe el nombre ya recortado y no se invoca si está vacío.
 */
@Composable
fun CreatePlaylistDialog(
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit
) {
    var playlistName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Nueva lista de reproducción") },
        text = {
            OutlinedTextField(
                value = playlistName,
                onValueChange = { value -> playlistName = value },
                singleLine = true,
                placeholder = { Text(text = "Nombre de la lista") }
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onCreate(playlistName.trim()) },
                enabled = playlistName.isNotBlank()
            ) {
                Text(text = "Crear")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancelar")
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface
    )
}
