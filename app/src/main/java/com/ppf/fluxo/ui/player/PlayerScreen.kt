package com.ppf.fluxo.ui.player

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome as AutoAwesomeFilled
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.AutoAwesome as AutoAwesomeOutlined
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.ppf.fluxo.domain.model.Playlist
import com.ppf.fluxo.domain.model.Track
import com.ppf.fluxo.ui.components.AddToPlaylistDialog
import com.ppf.fluxo.ui.playlists.PlaylistsViewModel
import com.ppf.fluxo.ui.theme.FluxoBackground
import com.ppf.fluxo.ui.theme.FluxoTextPrimary
import com.ppf.fluxo.ui.util.formatDuration
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

// Duración de la transición de color del skin dinámico
private const val SKIN_COLOR_ANIMATION_MS = 800

// Duración de los mensajes temporales (aleatorio, repetir)
private const val TOAST_DURATION_MS = 2_000L

/** Pantalla del reproductor: carátula, progreso y controles de la canción actual. */
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    playlistsViewModel: PlaylistsViewModel,
    onBackToLibrary: () -> Unit,
    onBackToPlaylist: (Long) -> Unit,
    onBackToFolder: () -> Unit,
    onBackToFavorites: () -> Unit,
    onNavigateToQueue: () -> Unit,
    onNavigateToFolder: (String) -> Unit,
    onNavigateToPlaylist: (Long) -> Unit,
    onNavigateToTagEditor: (Long, String) -> Unit = { _, _ -> },
    onNavigateToEqualizer: () -> Unit,
    onNavigateToLyrics: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isPlaying by viewModel.isPlaying.collectAsState()
    val currentTrack by viewModel.currentTrack.collectAsState()
    val playbackOrigin by viewModel.playbackOrigin.collectAsState()
    val originId by viewModel.originId.collectAsState()
    val currentPosition by viewModel.currentPosition.collectAsState()
    val duration by viewModel.duration.collectAsState()
    val playbackError by viewModel.playbackError.collectAsState()
    val volume by viewModel.volume.collectAsState()
    val dynamicColors by viewModel.dynamicColors.collectAsState()
    val shuffleEnabled by viewModel.shuffleEnabled.collectAsState()
    val repeatMode by viewModel.repeatMode.collectAsState()
    val sourceName by viewModel.sourceName.collectAsState()
    val trackFolderName by viewModel.trackFolderName.collectAsState()
    val trackFullPath by viewModel.trackFullPath.collectAsState()
    val playlistsContainingTrack by viewModel.playlistsContainingTrack.collectAsState()
    val isFavorite by viewModel.isCurrentTrackFavorite.collectAsState()
    val sleepTimerMinutes by viewModel.sleepTimerMinutes.collectAsState()
    val sleepTimerRemainingSeconds by viewModel.sleepTimerRemainingSeconds.collectAsState()
    val smoothTransitionEnabled by viewModel.smoothTransitionEnabled.collectAsState()
    var showTimerDialog by remember { mutableStateOf(false) }
    var showTrackMenu by remember { mutableStateOf(false) }
    var showAddToPlaylistDialog by remember { mutableStateOf(false) }
    var showTrackDetailsDialog by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    // En Android 13+ se pide permiso de notificaciones para ver los controles en la barra
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // El mensaje de error desaparece automáticamente a los 2 segundos
    LaunchedEffect(playbackError) {
        if (playbackError != null) {
            delay(2_000L)
            viewModel.clearError()
        }
    }

    // Mensajes temporales de los controles (aleatorio, repetir): visibles ~2 segundos
    LaunchedEffect(Unit) {
        viewModel.toastMessage.collect { message ->
            snackbarHostState.currentSnackbarData?.dismiss()
            withTimeoutOrNull(TOAST_DURATION_MS) {
                snackbarHostState.showSnackbar(
                    message = message,
                    duration = SnackbarDuration.Short
                )
            }
        }
    }

    // Aviso breve cuando el Modo Flow (o el aleatorio global) arranca automáticamente al
    // terminar la cola, para que el usuario sepa por qué cambió la reproducción
    LaunchedEffect(sourceName) {
        val autoMessage = when {
            sourceName.contains("automático") && sourceName.startsWith("🌊") -> {
                val momentName = sourceName
                    .removePrefix("🌊 Flow ")
                    .removeSuffix(" (automático)")
                    .trim()
                if (momentName.isNotBlank()) {
                    "🌊 Continuando con Flow $momentName"
                } else {
                    "🌊 Continuando con Flow"
                }
            }
            sourceName.contains("automático") && sourceName.startsWith("🔀") ->
                "🔀 Mezclando toda tu biblioteca"
            else -> null
        }
        if (autoMessage != null) {
            snackbarHostState.currentSnackbarData?.dismiss()
            withTimeoutOrNull(TOAST_DURATION_MS) {
                snackbarHostState.showSnackbar(
                    message = autoMessage,
                    duration = SnackbarDuration.Short
                )
            }
        }
    }

    // Actualiza la posición cada 500 ms mientras esté reproduciendo
    LaunchedEffect(isPlaying) {
        viewModel.refreshPosition()
        while (isPlaying) {
            delay(500L)
            viewModel.refreshPosition()
        }
    }

    // Posición mientras el usuario arrastra el Slider (null cuando no está arrastrando)
    var draggedPositionMs by remember(currentTrack?.id) { mutableStateOf<Float?>(null) }

    val totalDuration = duration.coerceAtLeast(0L)
    val maxSliderValue = totalDuration.coerceAtLeast(1L).toFloat()
    val sliderValue = (draggedPositionMs ?: currentPosition.toFloat()).coerceIn(0f, maxSliderValue)
    val displayedPosition = if (draggedPositionMs != null) {
        draggedPositionMs!!.toLong()
    } else {
        currentPosition
    }

    // Colores del skin dinámico con transición suave de 800 ms
    val vibrant by animateColorAsState(
        targetValue = dynamicColors?.vibrant ?: MaterialTheme.colorScheme.primary,
        animationSpec = tween(durationMillis = SKIN_COLOR_ANIMATION_MS),
        label = "vibrantColor"
    )
    val darkVibrant by animateColorAsState(
        targetValue = dynamicColors?.darkVibrant ?: FluxoBackground,
        animationSpec = tween(durationMillis = SKIN_COLOR_ANIMATION_MS),
        label = "darkVibrantColor"
    )
    val muted by animateColorAsState(
        targetValue = dynamicColors?.muted ?: MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(durationMillis = SKIN_COLOR_ANIMATION_MS),
        label = "mutedColor"
    )
    // Icono legible sobre el color vibrante del botón play
    val playIconColor = if (vibrant.luminance() > 0.5f) FluxoBackground else FluxoTextPrimary

    Box(
        modifier = modifier
            .fillMaxSize()
            // Fondo base opaco para que el gradiente translúcido no deje ver el fondo de la ventana
            .background(FluxoBackground)
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        darkVibrant.copy(alpha = 0.15f),
                        FluxoBackground
                    )
                )
            )
            .safeDrawingPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp)
        ) {
            // Botón de atrás arriba a la izquierda: vuelve al origen de la reproducción
            Row(modifier = Modifier.fillMaxWidth()) {
                IconButton(
                    onClick = {
                        when (playbackOrigin) {
                            PlaybackOrigin.LIBRARY -> onBackToLibrary()
                            PlaybackOrigin.PLAYLIST ->
                                originId?.let(onBackToPlaylist) ?: onBackToLibrary()
                            PlaybackOrigin.FOLDER -> onBackToFolder()
                            PlaybackOrigin.FAVORITES -> onBackToFavorites()
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Atrás",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                // Letra de la canción actual (local .lrc/metadatos o LRCLIB)
                if (currentTrack != null) {
                    IconButton(onClick = onNavigateToLyrics) {
                        Icon(
                            imageVector = Icons.Default.Lyrics,
                            contentDescription = "Ver letra",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                // Corazón de favorito de la canción actual (barra superior, junto al timer)
                IconButton(onClick = viewModel::toggleCurrentTrackFavorite) {
                    Icon(
                        imageVector = if (isFavorite) {
                            Icons.Default.Favorite
                        } else {
                            Icons.Default.FavoriteBorder
                        },
                        contentDescription = if (isFavorite) {
                            "Quitar de favoritos"
                        } else {
                            "Añadir a favoritos"
                        },
                        tint = if (isFavorite) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(24.dp)
                    )
                }

                // Temporizador para dormir (acción frecuente, antes del menú)
                IconButton(onClick = { showTimerDialog = true }) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Bedtime,
                            contentDescription = if (sleepTimerMinutes != null) {
                                "Temporizador activo"
                            } else {
                                "Temporizador"
                            },
                            tint = if (sleepTimerMinutes != null) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(24.dp)
                        )
                        if (sleepTimerMinutes != null) {
                            // Punto indicador de temporizador activo
                            Badge(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(8.dp),
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            )
                        }
                    }
                }

                // Transición suave de volumen (fade out / fade in) entre canciones
                IconButton(onClick = viewModel::toggleSmoothTransition) {
                    Icon(
                        imageVector = if (smoothTransitionEnabled) {
                            Icons.Default.AutoAwesomeFilled
                        } else {
                            Icons.Outlined.AutoAwesomeOutlined
                        },
                        contentDescription = "Transición suave",
                        tint = if (smoothTransitionEnabled) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(24.dp)
                    )
                }

                // Menú de tres puntos en el extremo derecho: solo acciones menos frecuentes
                // ("Agregar a playlist...", "Editar etiquetas" y "Ver detalles"); el favorito
                // es el corazón directo
                if (currentTrack != null) {
                    Box {
                        IconButton(onClick = { showTrackMenu = true }) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "Más opciones",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = showTrackMenu,
                            onDismissRequest = { showTrackMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Agregar a playlist...") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                onClick = {
                                    showTrackMenu = false
                                    showAddToPlaylistDialog = true
                                }
                            )
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.surfaceVariant
                            )
                            DropdownMenuItem(
                                text = { Text("Editar etiquetas") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                onClick = {
                                    showTrackMenu = false
                                    val currentTrack = viewModel.currentTrack.value
                                    if (currentTrack != null) {
                                        onNavigateToTagEditor(currentTrack.id, currentTrack.path)
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Ver detalles") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Info,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                onClick = {
                                    showTrackMenu = false
                                    showTrackDetailsDialog = true
                                }
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                // Carátula real si existe; si no, placeholder con gradiente dinámico
                AlbumArt(
                    artworkUri = currentTrack?.artworkUri,
                    vibrant = vibrant,
                    muted = muted
                )

                Spacer(modifier = Modifier.height(28.dp))

                // Título de la canción en texto primario
                Text(
                    text = currentTrack?.title ?: "Sin reproducción",
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(6.dp))

                // Artista en texto secundario
                Text(
                    text = currentTrack?.artist ?: "Elige una canción en tu biblioteca",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Fuente de reproducción (Mi biblioteca, lista, carpeta...) de forma discreta
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = when (playbackOrigin) {
                            PlaybackOrigin.LIBRARY -> Icons.Default.LibraryMusic
                            PlaybackOrigin.PLAYLIST -> Icons.AutoMirrored.Filled.QueueMusic
                            PlaybackOrigin.FOLDER -> Icons.Default.Folder
                            PlaybackOrigin.FAVORITES -> Icons.Default.Favorite
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = sourceName,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Carpeta real del archivo (breadcrumb legible), debajo de la fuente y solo
                // si aporta información distinta al nombre de la fuente
                val folderBreadcrumb = trackFolderName
                if (!folderBreadcrumb.isNullOrBlank() && folderBreadcrumb != sourceName) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.padding(horizontal = 24.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = folderBreadcrumb,
                            color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Barra de progreso y tiempos
                Column(modifier = Modifier.fillMaxWidth()) {
                    Slider(
                        value = sliderValue,
                        onValueChange = { newValue -> draggedPositionMs = newValue },
                        onValueChangeFinished = {
                            draggedPositionMs?.let { position ->
                                viewModel.seekTo(position.toLong())
                            }
                            draggedPositionMs = null
                        },
                        valueRange = 0f..maxSliderValue,
                        colors = SliderDefaults.colors(
                            thumbColor = vibrant,
                            activeTrackColor = vibrant,
                            inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatDuration(displayedPosition),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelMedium
                        )
                        Text(
                            text = formatDuration(totalDuration),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }

                    // Cuenta atrás discreta del temporizador para dormir, si está activo
                    val remainingSeconds = sleepTimerRemainingSeconds
                    if (remainingSeconds != null) {
                        val timerMinutes = remainingSeconds / 60
                        val timerSeconds = remainingSeconds % 60
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bedtime,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Se detiene en $timerMinutes:" +
                                    timerSeconds.toString().padStart(2, '0'),
                                color = MaterialTheme.colorScheme.secondary,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }

                    // Más aire entre el progreso (elemento principal) y el volumen
                    Spacer(modifier = Modifier.height(24.dp))

                    // Control de volumen discreto debajo del progreso
                    VolumeControl(
                        volume = volume,
                        onVolumeChange = viewModel::setVolume
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Controles: aleatorio, anterior, play/pausa (grande y con el color primario),
                // siguiente y repetir
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    // Aleatorio: se activa/desactiva al tocar; Primary cuando está activo
                    IconButton(onClick = viewModel::toggleShuffle) {
                        Icon(
                            imageVector = Icons.Default.Shuffle,
                            contentDescription = if (shuffleEnabled) {
                                "Desactivar aleatorio"
                            } else {
                                "Activar aleatorio"
                            },
                            tint = if (shuffleEnabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    MediaControlButton(
                        isNext = false,
                        onClick = viewModel::previous
                    )
                    Surface(
                        onClick = viewModel::playPause,
                        modifier = Modifier.size(72.dp),
                        shape = CircleShape,
                        color = vibrant
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            PlayPauseIcon(
                                isPlaying = isPlaying,
                                tint = playIconColor,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                    MediaControlButton(
                        isNext = true,
                        onClick = viewModel::next
                    )
                    // Repetir: cicla OFF → ALL → ONE → OFF; Primary cuando está activo
                    IconButton(onClick = viewModel::cycleRepeatMode) {
                        Icon(
                            imageVector = when (repeatMode) {
                                RepeatMode.ONE -> Icons.Default.RepeatOne
                                RepeatMode.ALL, RepeatMode.OFF -> Icons.Default.Repeat
                            },
                            contentDescription = when (repeatMode) {
                                RepeatMode.OFF -> "Activar repetición"
                                RepeatMode.ALL -> "Repetir todas"
                                RepeatMode.ONE -> "Repetir una"
                            },
                            tint = if (repeatMode != RepeatMode.OFF) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Acciones secundarias: cola de reproducción y ecualizador
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(24.dp)
                ) {
                    IconButton(
                        onClick = onNavigateToQueue,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                            contentDescription = "Cola de reproducción",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    IconButton(
                        onClick = onNavigateToEqualizer,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Equalizer,
                            contentDescription = "Ecualizador",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }

        // Mensaje temporal de error en la parte superior de la pantalla
        if (playbackError != null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(top = 56.dp, start = 16.dp, end = 16.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.secondary
            ) {
                Text(
                    text = "Error: $playbackError",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    color = MaterialTheme.colorScheme.onSecondary,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
            }
        }

        // Mensajes temporales (aleatorio, repetir) en la parte inferior, con los colores de Fluxo
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
        ) { data ->
            Snackbar(
                snackbarData = data,
                shape = RoundedCornerShape(12.dp),
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurface
            )
        }
    }

    // Diálogo reutilizable para agregar la canción actual a una playlist
    val trackForPlaylist = currentTrack
    if (showAddToPlaylistDialog && trackForPlaylist != null) {
        AddToPlaylistDialog(
            playlistsViewModel = playlistsViewModel,
            trackId = trackForPlaylist.id,
            onDismiss = { showAddToPlaylistDialog = false }
        )
    }

    // Diálogo de detalles de la canción actual: datos básicos, ubicación física y listas
    val trackForDetails = currentTrack
    if (showTrackDetailsDialog && trackForDetails != null) {
        TrackDetailsDialog(
            track = trackForDetails,
            folderName = trackFolderName,
            fullPath = trackFullPath,
            playlists = playlistsContainingTrack,
            onNavigateToFolder = onNavigateToFolder,
            onNavigateToPlaylist = onNavigateToPlaylist,
            onDismiss = { showTrackDetailsDialog = false }
        )
    }

    // Diálogo del temporizador para dormir: elegir duración o cancelar el activo
    if (showTimerDialog) {
        AlertDialog(
            onDismissRequest = { showTimerDialog = false },
            title = {
                Text(
                    text = "Temporizador para dormir",
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column {
                    val activeMinutes = sleepTimerMinutes
                    if (activeMinutes != null) {
                        // Timer activo: opción de cancelar
                        Text(
                            text = "Temporizador activo: $activeMinutes minutos",
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = {
                                viewModel.cancelSleepTimer()
                                showTimerDialog = false
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            )
                        ) {
                            Text("Cancelar temporizador")
                        }
                    } else {
                        // Timer inactivo: opciones predefinidas
                        listOf(15, 30, 45, 60).forEach { minutes ->
                            TextButton(
                                onClick = {
                                    viewModel.startSleepTimer(minutes)
                                    showTimerDialog = false
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "$minutes minutos",
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTimerDialog = false }) {
                    Text("Cerrar")
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * Diálogo de detalles de la canción actual: información básica, ubicación física (carpeta
 * como breadcrumb legible + ruta completa) y listas de reproducción en las que aparece.
 */
@Composable
private fun TrackDetailsDialog(
    track: Track,
    folderName: String?,
    fullPath: String?,
    playlists: List<Playlist>,
    onNavigateToFolder: (String) -> Unit,
    onNavigateToPlaylist: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Detalles de la canción") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                // Información básica
                DetailRow(label = "Título", value = track.title)
                DetailRow(label = "Artista", value = track.artist)
                DetailRow(label = "Álbum", value = track.album)
                DetailRow(label = "Duración", value = formatDuration(track.duration))
                DetailRow(label = "Formato", value = trackFormatLabel(track))

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                )

                // Ubicación física
                Text(
                    text = "Ubicación",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = folderName?.ifBlank { null } ?: "Desconocida",
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                val displayedPath = fullPath?.ifBlank { null } ?: track.path.ifBlank { null }
                if (displayedPath != null) {
                    Text(
                        text = displayedPath,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(start = 24.dp, top = 4.dp)
                    )

                    // Acción rápida: abrir la carpeta que contiene la canción en el explorador
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onNavigateToFolder(displayedPath)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.primary
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = "Ir a la carpeta")
                    }
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                )

                // Listas de reproducción en las que aparece la canción (tocar una abre su detalle)
                if (playlists.isNotEmpty()) {
                    Text(
                        text = if (playlists.size == 1) {
                            "Aparece en 1 lista"
                        } else {
                            "Aparece en ${playlists.size} listas"
                        },
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                    playlists.forEach { playlist ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    onDismiss()
                                    onNavigateToPlaylist(playlist.id)
                                }
                                .padding(
                                    start = 12.dp,
                                    end = 4.dp,
                                    top = 6.dp,
                                    bottom = 6.dp
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = playlist.name,
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = "Ver lista",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                } else {
                    Text(
                        text = "No aparece en ninguna lista de reproducción",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(start = 12.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cerrar")
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface
    )
}

/** Formato del archivo según la extensión de su ruta (o URI); "—" si no se conoce. */
private fun trackFormatLabel(track: Track): String {
    val source = track.path.ifBlank { track.uri }
    val extension = source
        .substringAfterLast('.', missingDelimiterValue = "")
        .substringBefore('?')
        .trim()
    return extension.uppercase(Locale.ROOT).ifBlank { "—" }
}

/** Fila etiqueta/valor del diálogo de detalles; se omite si el valor está vacío. */
@Composable
private fun DetailRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    if (value.isNotBlank()) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
        ) {
            Text(
                text = "$label:",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.width(80.dp)
            )
            Text(
                text = value,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * Control de volumen discreto: icono de bocina pequeño según el nivel y un Slider
 * de 24 dp de alto con thumb de 12 dp y riel de solo 2 dp, para que no compita con
 * la barra de progreso.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VolumeControl(
    volume: Float,
    onVolumeChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeVolume = volume.coerceIn(0f, 1f)
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = when {
                safeVolume <= 0f -> Icons.AutoMirrored.Filled.VolumeOff
                safeVolume < 0.5f -> Icons.AutoMirrored.Filled.VolumeDown
                else -> Icons.AutoMirrored.Filled.VolumeUp
            },
            contentDescription = "Volumen",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Slider(
            value = safeVolume,
            onValueChange = onVolumeChange,
            valueRange = 0f..1f,
            modifier = Modifier
                .weight(1f)
                .height(24.dp),
            thumb = {
                // Thumb pequeño (12 dp) en color Secondary
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .background(MaterialTheme.colorScheme.secondary, CircleShape)
                )
            },
            track = { sliderState ->
                // Riel de solo 2 dp: inactivo en Surface y activo en Secondary al 60 %
                val range = sliderState.valueRange
                val fraction = if (range.endInclusive > range.start) {
                    ((sliderState.value - range.start) / (range.endInclusive - range.start))
                        .coerceIn(0f, 1f)
                } else {
                    0f
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(MaterialTheme.colorScheme.surface)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(2.dp)
                            .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f))
                    )
                }
            },
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.secondary,
                activeTrackColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f),
                inactiveTrackColor = MaterialTheme.colorScheme.surface
            )
        )
    }
}

/**
 * Carátula del reproductor: muestra la imagen real con Coil si existe y, detrás, un
 * placeholder con gradiente dinámico por si no hay carátula o falla la carga.
 */
@Composable
private fun AlbumArt(
    artworkUri: String?,
    vibrant: Color,
    muted: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth(0.8f)
            .aspectRatio(1f)
            .clip(RoundedCornerShape(28.dp))
    ) {
        AlbumArtPlaceholder(
            vibrant = vibrant,
            muted = muted,
            modifier = Modifier.fillMaxSize()
        )
        if (!artworkUri.isNullOrBlank()) {
            val context = LocalContext.current
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(artworkUri)
                    .crossfade(true)
                    .build(),
                contentDescription = "Carátula del álbum",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/** Placeholder cuadrado con gradiente basado en los colores dinámicos de la pista. */
@Composable
private fun AlbumArtPlaceholder(
    vibrant: Color,
    muted: Color,
    modifier: Modifier = Modifier
) {
    val noteColor = if (vibrant.luminance() > 0.5f) {
        FluxoBackground.copy(alpha = 0.8f)
    } else {
        FluxoTextPrimary.copy(alpha = 0.85f)
    }
    Box(
        modifier = modifier.background(
            Brush.linearGradient(
                colors = listOf(vibrant, muted)
            )
        ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "♪",
            color = noteColor,
            fontSize = 96.sp
        )
    }
}

/** Botón de control secundario (anterior / siguiente). */
@Composable
private fun MediaControlButton(
    isNext: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val iconColor = MaterialTheme.colorScheme.onBackground
    IconButton(
        onClick = onClick,
        modifier = modifier.size(56.dp)
    ) {
        SkipIcon(
            isNext = isNext,
            tint = iconColor,
            modifier = Modifier.size(30.dp)
        )
    }
}

/** Icono vectorial de reproducir (triángulo) o pausa (dos barras). */
@Composable
private fun PlayPauseIcon(
    isPlaying: Boolean,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (isPlaying) {
            // Dos barras redondeadas para el estado de pausa
            val barWidth = size.width * 0.20f
            val barHeight = size.height * 0.64f
            val top = (size.height - barHeight) / 2f
            val corner = CornerRadius(size.width * 0.06f, size.width * 0.06f)
            drawRoundRect(
                color = tint,
                topLeft = Offset(size.width * 0.22f, top),
                size = Size(barWidth, barHeight),
                cornerRadius = corner
            )
            drawRoundRect(
                color = tint,
                topLeft = Offset(size.width * 0.58f, top),
                size = Size(barWidth, barHeight),
                cornerRadius = corner
            )
        } else {
            // Triángulo apuntando a la derecha para el estado de reproducción
            val path = Path().apply {
                moveTo(size.width * 0.28f, size.height * 0.16f)
                lineTo(size.width * 0.84f, size.height * 0.50f)
                lineTo(size.width * 0.28f, size.height * 0.84f)
                close()
            }
            drawPath(path, tint)
        }
    }
}

/** Icono vectorial de canción anterior o siguiente. */
@Composable
private fun SkipIcon(
    isNext: Boolean,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val barWidth = size.width * 0.11f
        val barHeight = size.height * 0.60f
        val barTop = (size.height - barHeight) / 2f
        val corner = CornerRadius(size.width * 0.05f, size.width * 0.05f)

        val path = Path()
        if (isNext) {
            // Triángulo a la derecha y barra vertical al final
            path.moveTo(size.width * 0.14f, size.height * 0.20f)
            path.lineTo(size.width * 0.68f, size.height * 0.50f)
            path.lineTo(size.width * 0.14f, size.height * 0.80f)
            path.close()
            drawPath(path, tint)
            drawRoundRect(
                color = tint,
                topLeft = Offset(size.width * 0.74f, barTop),
                size = Size(barWidth, barHeight),
                cornerRadius = corner
            )
        } else {
            // Barra vertical al inicio y triángulo a la izquierda
            drawRoundRect(
                color = tint,
                topLeft = Offset(size.width * 0.15f, barTop),
                size = Size(barWidth, barHeight),
                cornerRadius = corner
            )
            path.moveTo(size.width * 0.86f, size.height * 0.20f)
            path.lineTo(size.width * 0.32f, size.height * 0.50f)
            path.lineTo(size.width * 0.86f, size.height * 0.80f)
            path.close()
            drawPath(path, tint)
        }
    }
}
