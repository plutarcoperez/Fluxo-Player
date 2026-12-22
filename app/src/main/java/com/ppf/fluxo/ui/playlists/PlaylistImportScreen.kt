package com.ppf.fluxo.ui.playlists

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ppf.fluxo.data.repository.PlaylistFile

/** Pantalla para buscar e importar playlists desde archivos .m3u / .m3u8 del dispositivo. */
@Composable
fun PlaylistImportScreen(
    viewModel: PlaylistImportViewModel,
    onImportComplete: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val availablePlaylists by viewModel.availablePlaylists.collectAsState()
    val importStatus by viewModel.importStatus.collectAsState()
    val importSucceeded by viewModel.importSucceeded.collectAsState()
    val isScanning by viewModel.isScanning.collectAsState()
    val hasScanned by viewModel.hasScanned.collectAsState()
    val isImporting by viewModel.isImporting.collectAsState()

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
                enabled = !isImporting,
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

        Text(
            text = "Importar playlists",
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "Busca archivos .m3u o .m3u8 en tu dispositivo y conviértelos en listas de Fluxo.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = { viewModel.scanForPlaylists(context) },
            enabled = !isScanning && !isImporting,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        ) {
            Text(
                text = if (isScanning) "Buscando playlists..." else "Buscar playlists",
                style = MaterialTheme.typography.titleSmall
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        when {
            isScanning -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                }
            }

            availablePlaylists.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (hasScanned) {
                            "No se encontraron archivos .m3u o .m3u8 en tu dispositivo"
                        } else {
                            "Toca \"Buscar playlists\" para encontrar tus listas"
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                }
            }

            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(
                        items = availablePlaylists,
                        key = { playlistFile -> playlistFile.path }
                    ) { playlistFile ->
                        PlaylistFileItem(
                            playlistFile = playlistFile,
                            isImporting = isImporting,
                            onImportClick = {
                                viewModel.importPlaylist(context, playlistFile)
                            }
                        )
                    }
                }
            }
        }
    }

    // Diálogo con el resultado de la importación (éxito con nº de canciones o error)
    val status = importStatus
    if (status != null) {
        AlertDialog(
            onDismissRequest = { viewModel.clearStatus() },
            title = {
                Text(
                    text = if (importSucceeded) {
                        "Playlist importada"
                    } else {
                        "No se pudo importar"
                    }
                )
            },
            text = { Text(text = status) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val succeeded = importSucceeded
                        viewModel.clearStatus()
                        if (succeeded) {
                            onImportComplete()
                        }
                    }
                ) {
                    Text(text = "Aceptar")
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurface
        )
    }
}

/** Tarjeta de un archivo M3U/M3U8 encontrado con su botón "Importar". */
@Composable
private fun PlaylistFileItem(
    playlistFile: PlaylistFile,
    isImporting: Boolean,
    onImportClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playlistFile.name,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${playlistFile.trackCount} " +
                        (if (playlistFile.trackCount == 1) "canción" else "canciones"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Button(
                onClick = onImportClick,
                enabled = !isImporting,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text(
                    text = "Importar",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}
