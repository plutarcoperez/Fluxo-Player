package com.ppf.fluxo.ui.library

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.ppf.fluxo.domain.model.TimeMoment
import com.ppf.fluxo.domain.model.Track
import com.ppf.fluxo.ui.components.AddToPlaylistDialog
import com.ppf.fluxo.ui.components.PlaybackActionsRow
import com.ppf.fluxo.ui.components.Scrollbar
import com.ppf.fluxo.ui.components.SearchBar
import com.ppf.fluxo.ui.components.TrackArtwork
import com.ppf.fluxo.ui.flow.FlowViewModel
import com.ppf.fluxo.ui.player.PlaybackOrigin
import com.ppf.fluxo.ui.player.PlayerViewModel
import com.ppf.fluxo.ui.playlists.PlaylistsContent
import com.ppf.fluxo.ui.playlists.PlaylistsViewModel
import com.ppf.fluxo.ui.util.formatDuration
import kotlinx.coroutines.launch
import java.util.Locale

/** Permiso de audio necesario según la versión de Android. */
internal fun requiredAudioPermission(): String =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

/** Permisos a pedir: audio y, en Android 13+, también notificaciones para los controles. */
private fun permissionsToRequest(): Array<String> = buildList {
    add(requiredAudioPermission())
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        add(Manifest.permission.POST_NOTIFICATIONS)
    }
}.toTypedArray()

/** Comprueba si la app ya tiene concedido el permiso de lectura de audio. */
internal fun Context.hasAudioPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, requiredAudioPermission()) ==
        PackageManager.PERMISSION_GRANTED

/**
 * Pantalla principal de Fluxo: cabecera, pestañas persistentes (Canciones / Listas / Carpetas)
 * y el contenido de la pestaña seleccionada. [selectedView] y [onSelectView] se controlan desde
 * la actividad para conservar la pestaña activa al volver de otras pantallas.
 */
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    playerViewModel: PlayerViewModel,
    playlistsViewModel: PlaylistsViewModel,
    foldersViewModel: FoldersViewModel,
    flowViewModel: FlowViewModel,
    onNavigateToFlowSetup: () -> Unit,
    selectedView: String,
    onSelectView: (String) -> Unit,
    onNavigateToPlaylistDetail: (Long) -> Unit,
    onOpenFavorites: () -> Unit,
    onImportPlaylists: () -> Unit,
    onOpenPlayer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tracks by viewModel.tracks.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val filteredTracks by viewModel.filteredTracks.collectAsState()
    val isInitialized by viewModel.isInitialized.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val scanProgress by viewModel.scanProgress.collectAsState()
    val scanTotal by viewModel.scanTotal.collectAsState()
    val unsupportedFilesCount by viewModel.unsupportedFilesCount.collectAsState()
    val currentTrack by playerViewModel.currentTrack.collectAsState()
    val playlists by playlistsViewModel.playlists.collectAsState()
    var hasPermission by remember { mutableStateOf(context.hasAudioPermission()) }
    // Pista para la que se está eligiendo una lista de reproducción
    var trackForPlaylistDialog by remember { mutableStateOf<Track?>(null) }
    // Estado del LazyColumn de canciones para poder hacer scroll hasta la canción actual
    val listState = rememberLazyListState()
    // Modo Flujo ("Dame Flow"): configuración inicial y confirmación antes de iniciar
    val isFlowConfigured by flowViewModel.isConfigured.collectAsState()
    val currentMoment by flowViewModel.currentMoment.collectAsState()
    var showFlowConfirmation by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // Lanzador de permisos; al conceder el de audio se inicia el escaneo
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[requiredAudioPermission()] == true || context.hasAudioPermission()
        hasPermission = granted
        if (granted) {
            viewModel.scanMusic(context)
        }
    }

    // Escaneo manual: si falta permiso se solicita primero y, al concederlo, se escanea
    val requestRescan: () -> Unit = {
        if (context.hasAudioPermission()) {
            hasPermission = true
            viewModel.scanMusic(context)
        } else {
            permissionLauncher.launch(permissionsToRequest())
        }
    }

    // Al volver a la biblioteca o cambiar la canción actual, hace scroll suave hasta ella
    // solo si no está visible en pantalla (usando la lista filtrada por la búsqueda)
    LaunchedEffect(currentTrack?.id, filteredTracks, selectedView) {
        val activeTrackId = currentTrack?.id ?: return@LaunchedEffect
        if (filteredTracks.isEmpty() || selectedView != LIBRARY_VIEW_SONGS) return@LaunchedEffect

        val currentIndex = filteredTracks.indexOfFirst { track -> track.id == activeTrackId }
        if (currentIndex == -1) return@LaunchedEffect

        val isVisible = listState.layoutInfo.visibleItemsInfo.any { item ->
            item.index == currentIndex
        }
        if (!isVisible) {
            // Desplazamiento instantáneo y con margen para dejar la canción a la vista
            listState.scrollToItem(
                index = currentIndex,
                scrollOffset = -200
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Cabecera de la pantalla principal: título, contador y re-escanear
            LibraryHeader(
                title = when (selectedView) {
                    LIBRARY_VIEW_PLAYLISTS -> "Listas de reproducción"
                    else -> "Mi biblioteca"
                },
                subtitle = when (selectedView) {
                    LIBRARY_VIEW_PLAYLISTS -> {
                        val count = playlists.size
                        "$count ${if (count == 1) "lista" else "listas"}"
                    }
                    else -> {
                        val count = tracks.size
                        "$count ${if (count == 1) "canción" else "canciones"}"
                    }
                },
                unsupportedFilesCount = if (selectedView == LIBRARY_VIEW_PLAYLISTS) {
                    0
                } else {
                    unsupportedFilesCount
                },
                showRescan = selectedView != LIBRARY_VIEW_PLAYLISTS,
                onRescan = { requestRescan() }
            )

            // Botón destacado "Dame Flow": al tocarlo abre un menú (iniciar, configurar o restablecer)
            FlowButton(
                moment = currentMoment,
                isConfigured = isFlowConfigured,
                onStartFlow = { showFlowConfirmation = true },
                onConfigureFlow = onNavigateToFlowSetup,
                onResetConfiguration = { flowViewModel.resetConfiguration() }
            )

            // Pestañas persistentes de navegación: Canciones / Listas / Carpetas
            LibraryTabRow(
                selectedView = selectedView,
                onSelectView = onSelectView
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                when {
                    // Esperando la primera lectura de la caché de Room (evita parpadeos)
                    !isInitialized -> Box(modifier = Modifier.fillMaxSize())

                    // Escaneo en curso: barra de progreso, contador y porcentaje
                    isLoading -> ScanProgressContent(
                        scanProgress = scanProgress,
                        scanTotal = scanTotal
                    )

                    // Pestaña "Listas": Favoritos y listas del usuario (siempre disponibles)
                    selectedView == LIBRARY_VIEW_PLAYLISTS -> PlaylistsContent(
                        viewModel = playlistsViewModel,
                        playerViewModel = playerViewModel,
                        onNavigateToPlaylistDetail = onNavigateToPlaylistDetail,
                        onFavoritesClick = onOpenFavorites,
                        onImportClick = onImportPlaylists,
                        modifier = Modifier.fillMaxSize()
                    )

                    // Pestaña "Carpetas": explorador jerárquico con breadcrumb, o permiso / vacía
                    selectedView == LIBRARY_VIEW_FOLDERS -> when {
                        tracks.isNotEmpty() -> FoldersScreen(
                            viewModel = foldersViewModel,
                            playerViewModel = playerViewModel,
                            playlistsViewModel = playlistsViewModel,
                            onFolderClick = { folder -> foldersViewModel.enterFolder(folder) },
                            onTrackClick = { index, tracksInFolder ->
                                val track = tracksInFolder.getOrNull(index)
                                // Si ya es la canción actual no se reinicia la reproducción
                                if (track != null &&
                                    track.id != playerViewModel.currentTrack.value?.id
                                ) {
                                    val folderPath =
                                        foldersViewModel.navigationStack.value.lastOrNull()
                                    playerViewModel.setQueue(
                                        tracks = tracksInFolder,
                                        startIndex = index,
                                        origin = PlaybackOrigin.FOLDER,
                                        originPath = folderPath,
                                        sourceName = folderPath?.substringAfterLast('/')
                                            ?.ifBlank { "Carpeta" } ?: "Carpeta"
                                    )
                                }
                                onOpenPlayer()
                            },
                            onBack = { onSelectView(LIBRARY_VIEW_SONGS) },
                            modifier = Modifier.fillMaxSize()
                        )
                        !hasPermission -> PermissionRequestContent(
                            isLoading = isLoading,
                            onRequestPermission = {
                                permissionLauncher.launch(permissionsToRequest())
                            }
                        )
                        else -> EmptyLibraryContent(
                            unsupportedFilesCount = unsupportedFilesCount,
                            onRescan = { requestRescan() }
                        )
                    }

                    // Pestaña "Canciones": búsqueda, inicio rápido y lista de canciones
                    tracks.isNotEmpty() -> Column(modifier = Modifier.fillMaxSize()) {
                        SearchBar(
                            query = searchQuery,
                            placeholder = "Buscar canciones, artistas, álbumes...",
                            onQueryChange = viewModel::updateSearchQuery,
                            onClear = { viewModel.updateSearchQuery("") },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )

                        // Inicio rápido: respeta el filtro de búsqueda actual (solo si hay canciones)
                        if (filteredTracks.isNotEmpty()) {
                            PlaybackActionsRow(
                                onPlayAll = {
                                    playerViewModel.playTracks(
                                        tracks = filteredTracks,
                                        startIndex = 0,
                                        enableShuffle = false,
                                        origin = PlaybackOrigin.LIBRARY,
                                        sourceName = "Mi biblioteca"
                                    )
                                },
                                onShuffleAll = {
                                    playerViewModel.playTracks(
                                        tracks = filteredTracks,
                                        startIndex = 0,
                                        enableShuffle = true,
                                        origin = PlaybackOrigin.LIBRARY,
                                        sourceName = "Mi biblioteca"
                                    )
                                },
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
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
                            TrackList(
                                listState = listState,
                                tracks = filteredTracks,
                                currentTrackId = currentTrack?.id,
                                onTrackClick = { index, track ->
                                    // Si ya es la canción actual no se reinicia la reproducción
                                    if (track.id != playerViewModel.currentTrack.value?.id) {
                                        playerViewModel.setQueue(
                                            tracks = filteredTracks,
                                            startIndex = index,
                                            origin = PlaybackOrigin.LIBRARY,
                                            sourceName = "Mi biblioteca"
                                        )
                                    }
                                    onOpenPlayer()
                                },
                                onAddToPlaylistClick = { track ->
                                    trackForPlaylistDialog = track
                                },
                                onToggleFavorite = { trackId ->
                                    viewModel.toggleFavorite(trackId)
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    // Primer uso sin permiso: botón grande para solicitarlo y escanear
                    !hasPermission -> PermissionRequestContent(
                        isLoading = isLoading,
                        onRequestPermission = {
                            permissionLauncher.launch(permissionsToRequest())
                        }
                    )

                    // Biblioteca vacía tras el escaneo: permite volver a escanear manualmente
                    else -> EmptyLibraryContent(
                        unsupportedFilesCount = unsupportedFilesCount,
                        onRescan = { requestRescan() }
                    )
                }
            }
        }
    }

    // Diálogo reutilizable para elegir la lista a la que añadir la canción seleccionada
    val trackToAdd = trackForPlaylistDialog
    if (trackToAdd != null) {
        AddToPlaylistDialog(
            playlistsViewModel = playlistsViewModel,
            trackId = trackToAdd.id,
            onDismiss = { trackForPlaylistDialog = null }
        )
    }

    // Confirmación antes de iniciar el Modo Flujo
    if (showFlowConfirmation) {
        val momentForDialog = currentMoment
        AlertDialog(
            onDismissRequest = { showFlowConfirmation = false },
            title = { Text(text = "Iniciar Flow ${momentForDialog.emoji}") },
            text = {
                Text(
                    text = "Se generará una cola de 25 canciones perfectas para " +
                        "${momentForDialog.displayName.lowercase()}. ¿Continuar?"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showFlowConfirmation = false
                        scope.launch {
                            val tracks = flowViewModel.startFlow()
                            if (tracks.isNotEmpty()) {
                                val activeMoment = flowViewModel.currentMoment.value
                                playerViewModel.setQueue(
                                    tracks = tracks,
                                    startIndex = 0,
                                    origin = PlaybackOrigin.LIBRARY,
                                    sourceName = "Flow ${activeMoment.displayName}"
                                )
                                // El Modo Flujo activa siempre el modo aleatorio
                                playerViewModel.enableShuffle()
                                onOpenPlayer()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(text = "¡Dale!")
                }
            },
            dismissButton = {
                TextButton(onClick = { showFlowConfirmation = false }) {
                    Text(text = "Cancelar")
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * Tarjeta destacada "Dame Flow": muestra el emoji y nombre del momento del día actual y, al
 * tocarla, abre un menú para iniciar Flow, configurar las carpetas por momento o (si ya está
 * configurado) restablecer la configuración con confirmación.
 */
@Composable
private fun FlowButton(
    moment: TimeMoment,
    isConfigured: Boolean,
    onStartFlow: () -> Unit,
    onConfigureFlow: () -> Unit,
    onResetConfiguration: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showFlowMenu by remember { mutableStateOf(false) }
    var showResetConfirmation by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { showFlowMenu = true },
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primary
                ),
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = moment.emoji,
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Dame Flow",
                            color = MaterialTheme.colorScheme.onPrimary,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Música perfecta para ${moment.displayName.lowercase()}",
                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    // Icono de menú
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Opciones de Flow",
                        tint = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }

            // Menú desplegable de Flow
            DropdownMenu(
                expanded = showFlowMenu,
                onDismissRequest = { showFlowMenu = false }
            ) {
                DropdownMenuItem(
                    text = { Text("Iniciar Flow ahora") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    onClick = {
                        showFlowMenu = false
                        onStartFlow()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Configurar carpetas...") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    onClick = {
                        showFlowMenu = false
                        onConfigureFlow()
                    }
                )
                if (isConfigured) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Restablecer configuración",
                                color = MaterialTheme.colorScheme.error
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        onClick = {
                            showFlowMenu = false
                            showResetConfirmation = true
                        }
                    )
                }
            }
        }
    }

    // Confirmación antes de restablecer la configuración de Flow
    if (showResetConfirmation) {
        AlertDialog(
            onDismissRequest = { showResetConfirmation = false },
            title = { Text("Restablecer configuración") },
            text = {
                Text(
                    "Se borrarán tus preferencias. La próxima vez, Fluxo usará su " +
                        "heurística inteligente para adivinar tus gustos."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onResetConfiguration()
                        showResetConfirmation = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Restablecer")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirmation = false }) {
                    Text("Cancelar")
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurface
        )
    }
}

/** Contenido mostrado cuando aún no hay permiso de lectura de audio. */
@Composable
private fun PermissionRequestContent(
    isLoading: Boolean,
    onRequestPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Tu música, en tu dispositivo",
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Fluxo solo lee las canciones guardadas en tu teléfono. Nada sale de él.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(24.dp))
        Button(
            onClick = onRequestPermission,
            // Deshabilitado mientras hay un escaneo en curso para evitar escaneos simultáneos
            enabled = !isLoading,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        ) {
            Text(
                text = "Escanear mi música",
                style = MaterialTheme.typography.titleMedium
            )
        }
    }
}

/** Formatea un entero con separador de miles con punto: 1234 -> "1.234". */
internal fun Int.formatWithDots(): String =
    String.format(Locale.US, "%,d", this).replace(',', '.')

/** Progreso detallado del escaneo: contador de canciones, barra lineal y porcentaje. */
@Composable
private fun ScanProgressContent(
    scanProgress: Int,
    scanTotal: Int,
    modifier: Modifier = Modifier
) {
    val progress = if (scanTotal > 0) {
        (scanProgress.toFloat() / scanTotal.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp), // Reducido de 24.dp a 16.dp
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Texto de escaneo - SIEMPRE en 1 línea
            Text(
                text = "Escaneando ${scanProgress.formatWithDots()} de ${scanTotal.formatWithDots()} canciones...",
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.bodySmall, // Reducido de bodyMedium a bodySmall
                maxLines = 1, // Fuerza a que SIEMPRE sea 1 línea
                overflow = TextOverflow.Ellipsis, // Si no cabe, muestra "..."
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = "Extrayendo carátulas y metadatos...",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(12.dp))

            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "${(progress * 100).toInt()}%",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

/** Mensaje mostrado cuando el dispositivo no tiene canciones. */
@Composable
private fun EmptyLibraryContent(
    unsupportedFilesCount: Int,
    onRescan: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "No encontramos música en tu dispositivo",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center
            )
            if (unsupportedFilesCount > 0) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = unsupportedFilesMessage(unsupportedFilesCount),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onRescan,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text(
                    text = "Escanear mi música",
                    style = MaterialTheme.typography.titleSmall
                )
            }
        }
    }
}

// Claves de las pestañas persistentes de la pantalla principal
const val LIBRARY_VIEW_SONGS = "canciones"
const val LIBRARY_VIEW_PLAYLISTS = "listas"
const val LIBRARY_VIEW_FOLDERS = "carpetas"

/** Cabecera de la pantalla principal: título, contador e icono para re-escanear. */
@Composable
private fun LibraryHeader(
    title: String,
    subtitle: String,
    unsupportedFilesCount: Int,
    showRescan: Boolean,
    onRescan: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 4.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.headlineMedium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
                if (unsupportedFilesCount > 0) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = unsupportedFilesMessage(unsupportedFilesCount),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            // Re-escanear manualmente la biblioteca
            if (showRescan) {
                IconButton(
                    onClick = onRescan,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Re-escanear",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * Pestañas persistentes de navegación de la pantalla principal: Canciones, Listas y Carpetas.
 * El tab seleccionado usa el color Primary tanto en el indicador como en el texto.
 */
@Composable
private fun LibraryTabRow(
    selectedView: String,
    onSelectView: (String) -> Unit
) {
    val tabs = listOf(
        LIBRARY_VIEW_SONGS to "Canciones",
        LIBRARY_VIEW_PLAYLISTS to "Listas",
        LIBRARY_VIEW_FOLDERS to "Carpetas"
    )
    val selectedIndex = tabs.indexOfFirst { (view, _) -> view == selectedView }.coerceAtLeast(0)
    PrimaryTabRow(
        selectedTabIndex = selectedIndex,
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.primary
    ) {
        tabs.forEach { (view, label) ->
            val selected = selectedView == view
            Tab(
                selected = selected,
                onClick = { onSelectView(view) },
                selectedContentColor = MaterialTheme.colorScheme.primary,
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                text = {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                    )
                }
            )
        }
    }
}

/** Lista de canciones de la biblioteca local. */
@Composable
private fun TrackList(
    listState: LazyListState,
    tracks: List<Track>,
    currentTrackId: Long?,
    onTrackClick: (Int, Track) -> Unit,
    onAddToPlaylistClick: (Track) -> Unit,
    onToggleFavorite: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            // 16 dp base + 64 dp extra para dejar aire sobre el mini reproductor
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 80.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(
                items = tracks,
                key = { _, track -> track.id }
            ) { index, track ->
                TrackItem(
                    track = track,
                    isCurrent = track.id == currentTrackId,
                    onClick = { onTrackClick(index, track) },
                    onAddToPlaylistClick = { onAddToPlaylistClick(track) },
                    onToggleFavorite = { onToggleFavorite(track.id) }
                )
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

/** Texto informativo con la cantidad de archivos omitidos por formato no soportado. */
private fun unsupportedFilesMessage(count: Int): String =
    if (count == 1) {
        "Se omitió 1 archivo en formato no soportado"
    } else {
        "Se omitieron $count archivos en formato no soportado"
    }

/**
 * Tarjeta de una canción: título en texto primario y artista en texto secundario.
 * Si es la canción actual, se resalta con borde y fondo elevado, título en Primary
 * y un icono de reproducción.
 */
@Composable
private fun TrackItem(
    track: Track,
    isCurrent: Boolean,
    onClick: () -> Unit,
    onAddToPlaylistClick: () -> Unit,
    onToggleFavorite: () -> Unit,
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
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Miniatura de la carátula (o placeholder con nota musical)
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
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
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
