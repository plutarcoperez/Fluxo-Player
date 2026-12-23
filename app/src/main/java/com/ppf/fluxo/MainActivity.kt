package com.ppf.fluxo

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.lifecycleScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ppf.fluxo.data.local.FluxoDatabase
import com.ppf.fluxo.data.preferences.FlowPreferences
import com.ppf.fluxo.data.repository.FlowRepository
import com.ppf.fluxo.data.repository.FlowRepositoryImpl
import com.ppf.fluxo.data.repository.LyricsRepository
import com.ppf.fluxo.data.repository.MusicRepository
import com.ppf.fluxo.data.repository.MusicRepositoryImpl
import com.ppf.fluxo.data.repository.PlaylistImportRepository
import com.ppf.fluxo.data.repository.PlaylistImportRepositoryImpl
import com.ppf.fluxo.data.repository.PlaylistRepository
import com.ppf.fluxo.data.repository.PlaylistRepositoryImpl
import com.ppf.fluxo.data.repository.TagRepository
import com.ppf.fluxo.domain.model.Track
import com.ppf.fluxo.service.PlaybackService
import com.ppf.fluxo.ui.components.MiniPlayer
import com.ppf.fluxo.ui.equalizer.EqualizerScreen
import com.ppf.fluxo.ui.equalizer.EqualizerViewModel
import com.ppf.fluxo.ui.favorites.FavoritesScreen
import com.ppf.fluxo.ui.favorites.FavoritesViewModel
import com.ppf.fluxo.ui.favorites.FavoritesViewModelFactory
import com.ppf.fluxo.ui.flow.FlowSetupScreen
import com.ppf.fluxo.ui.flow.FlowViewModel
import com.ppf.fluxo.ui.flow.FlowViewModelFactory
import com.ppf.fluxo.ui.library.FoldersViewModel
import com.ppf.fluxo.ui.library.FoldersViewModelFactory
import com.ppf.fluxo.ui.library.LIBRARY_VIEW_FOLDERS
import com.ppf.fluxo.ui.library.LIBRARY_VIEW_PLAYLISTS
import com.ppf.fluxo.ui.library.LIBRARY_VIEW_SONGS
import com.ppf.fluxo.ui.library.LibraryScreen
import com.ppf.fluxo.ui.library.LibraryViewModel
import com.ppf.fluxo.ui.library.LibraryViewModelFactory
import com.ppf.fluxo.ui.lyrics.LyricsScreen
import com.ppf.fluxo.ui.lyrics.LyricsViewModel
import com.ppf.fluxo.ui.lyrics.LyricsViewModelFactory
import com.ppf.fluxo.ui.player.PlaybackOrigin
import com.ppf.fluxo.ui.player.PlayerScreen
import com.ppf.fluxo.ui.player.PlayerViewModel
import com.ppf.fluxo.ui.player.PlayerViewModelFactory
import com.ppf.fluxo.ui.player.QueueScreen
import com.ppf.fluxo.ui.playlists.PlaylistDetailScreen
import com.ppf.fluxo.ui.playlists.PlaylistDetailViewModel
import com.ppf.fluxo.ui.playlists.PlaylistDetailViewModelFactory
import com.ppf.fluxo.ui.playlists.PlaylistImportScreen
import com.ppf.fluxo.ui.playlists.PlaylistImportViewModel
import com.ppf.fluxo.ui.playlists.PlaylistImportViewModelFactory
import com.ppf.fluxo.ui.playlists.PlaylistsViewModel
import com.ppf.fluxo.ui.playlists.PlaylistsViewModelFactory
import com.ppf.fluxo.ui.splash.FluxoSplashScreen
import com.ppf.fluxo.ui.tags.TagEditorScreen
import com.ppf.fluxo.ui.tags.TagEditorViewModel
import com.ppf.fluxo.ui.tags.TagEditorViewModelFactory
import com.ppf.fluxo.ui.theme.FluxoTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class MainActivity : ComponentActivity() {

    // Solicitud de apertura de un archivo de audio externo ("Abrir con..." del explorador)
    private data class ExternalAudioRequest(val requestId: Long, val uri: Uri)
    private data class PendingExternalTrack(val requestId: Long, val track: Track)

    private val pendingExternalAudio = MutableStateFlow<ExternalAudioRequest?>(null)
    private val externalTrackToPlay = MutableStateFlow<PendingExternalTrack?>(null)

    // Repositorio de música local (Room/MediaStore) compartido por las pantallas
    private val musicRepository: MusicRepository by lazy {
        MusicRepositoryImpl(
            FluxoDatabase.getInstance(applicationContext).trackDao(),
            applicationContext
        )
    }

    // Repositorio aislado de etiquetas (JAudiotagger + MediaScanner): no depende de la reproducción
    private val tagRepository: TagRepository by lazy {
        TagRepository(applicationContext)
    }

    // Repositorio de letras (archivo .lrc, letras embebidas y LRCLIB online)
    private val lyricsRepository: LyricsRepository by lazy {
        LyricsRepository(applicationContext)
    }

    // Fábrica manual del ViewModel de letras (el proyecto no usa Hilt)
    private val lyricsViewModelFactory: LyricsViewModelFactory by lazy {
        LyricsViewModelFactory(lyricsRepository)
    }

    // Fábrica manual del ViewModel del editor (contexto + etiquetas + DAO de Room)
    private val tagEditorViewModelFactory: TagEditorViewModelFactory by lazy {
        TagEditorViewModelFactory(
            applicationContext,
            tagRepository,
            FluxoDatabase.getInstance(applicationContext).trackDao()
        )
    }

    // ViewModel de la biblioteca construido con la base de datos local
    private val libraryViewModel: LibraryViewModel by viewModels {
        LibraryViewModelFactory(applicationContext, musicRepository)
    }

    // ViewModel de navegación jerárquica de carpetas (pestaña "Carpetas")
    private val foldersViewModel: FoldersViewModel by viewModels {
        FoldersViewModelFactory(musicRepository)
    }

    // ViewModel del reproductor, conectado al servicio y con acceso a favoritos y listas en Room
    private val playerViewModel: PlayerViewModel by viewModels {
        PlayerViewModelFactory(musicRepository, playlistRepository, flowRepository)
    }

    // ViewModel del ecualizador, asociado a la sesión de audio del reproductor
    private val equalizerViewModel: EqualizerViewModel by viewModels()

    // Repositorio de listas de reproducción compartido por las pantallas
    private val playlistRepository: PlaylistRepository by lazy {
        PlaylistRepositoryImpl(FluxoDatabase.getInstance(applicationContext).playlistDao())
    }

    // ViewModel de las listas de reproducción
    private val playlistsViewModel: PlaylistsViewModel by viewModels {
        PlaylistsViewModelFactory(playlistRepository, musicRepository)
    }

    // ViewModel de la lista automática de canciones favoritas
    private val favoritesViewModel: FavoritesViewModel by viewModels {
        FavoritesViewModelFactory(musicRepository)
    }

    // Repositorio para importar playlists desde archivos M3U/M3U8
    private val playlistImportRepository: PlaylistImportRepository by lazy {
        PlaylistImportRepositoryImpl(playlistRepository, musicRepository)
    }

    // ViewModel de la pantalla de importación de playlists
    private val playlistImportViewModel: PlaylistImportViewModel by viewModels {
        PlaylistImportViewModelFactory(playlistImportRepository, playlistRepository)
    }

    // Preferencias DataStore del Modo Flujo (configuración de carpetas por momento del día)
    private val flowPreferences: FlowPreferences by lazy {
        FlowPreferences(applicationContext)
    }

    // Repositorio del Modo Flujo: preferencias DataStore + pistas de Room
    private val flowRepository: FlowRepository by lazy {
        FlowRepositoryImpl(
            FluxoDatabase.getInstance(applicationContext).trackDao(),
            flowPreferences
        )
    }

    // ViewModel del Modo Flujo ("Dame Flow")
    private val flowViewModel: FlowViewModel by viewModels {
        FlowViewModelFactory(flowRepository, musicRepository)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Opción Nuclear: Forzar el fondo oscuro para evitar el flash blanco de Compose
        window.setBackgroundDrawable(
            android.graphics.drawable.ColorDrawable(
                android.graphics.Color.parseColor("#0B1020")
            )
        )

        // Barras del sistema transparentes con iconos claros, ya que el tema es oscuro
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )

        // Deja el servicio listo desde el arranque. Se usa startService (no
        // startForegroundService) porque Media3 pasa el servicio a primer plano cuando
        // empieza la reproducción; arrancarlo en primer plano sin reproducir provocaría
        // ForegroundServiceDidNotStartInTimeException. Si el sistema no permite iniciarlo
        // (app en segundo plano), se ignora: el controlador de Media3 lo vincula igualmente.
        try {
            startService(Intent(this, PlaybackService::class.java))
        } catch (error: IllegalStateException) {
            Log.w(TAG, "No se pudo iniciar PlaybackService en este momento", error)
        }

        // Conecta el controlador de Media3 con el servicio
        playerViewModel.connect(applicationContext)

        // Reproduce el archivo si la app se abrió desde "Abrir con..." del explorador
        handleExternalIntent(intent)

        setContent {
            FluxoTheme {
                // Primero se muestra la splash screen personalizada; al terminar, la app
                var isSplashFinished by rememberSaveable { mutableStateOf(false) }

                if (!isSplashFinished) {
                    FluxoSplashScreen(
                        onFinish = { isSplashFinished = true }
                    )
                } else {
                // Navegación simple entre la pantalla principal (con pestañas), reproductor,
                // ecualizador, detalle de lista/carpeta, favoritos e importación
                var currentScreen by rememberSaveable { mutableStateOf(SCREEN_LIBRARY) }
                // Pestaña activa de la pantalla principal: se conserva al volver de otras pantallas
                var mainTab by rememberSaveable { mutableStateOf(LIBRARY_VIEW_SONGS) }
                var selectedPlaylistId by rememberSaveable { mutableStateOf(-1L) }
                // Pista y ruta del archivo que se editan en el editor de etiquetas
                var tagEditorTrackId by remember { mutableStateOf<Long?>(null) }
                var tagEditorFilePath by remember { mutableStateOf<String?>(null) }
                // Sesión del editor: cada apertura estrena ViewModel (estado limpio)
                var tagEditorSession by remember { mutableStateOf(0) }

                // Estado del mini reproductor: si el usuario lo oculta con la X, el
                // Scaffold recibe un bottomBar vacío y se muestra un FAB para recuperarlo
                val isMiniPlayerVisible by playerViewModel.isMiniPlayerVisible.collectAsState()
                val currentTrack by playerViewModel.currentTrack.collectAsState()
                val pendingExternalTrack by externalTrackToPlay.collectAsState()

                // Al recibir una canción externa ("Abrir con..."), reproducirla y abrir el reproductor
                LaunchedEffect(pendingExternalTrack) {
                    val request = pendingExternalTrack ?: return@LaunchedEffect
                    playerViewModel.setQueue(
                        tracks = listOf(request.track),
                        startIndex = 0,
                        origin = PlaybackOrigin.LIBRARY,
                        sourceName = "Archivo externo"
                    )
                    currentScreen = SCREEN_PLAYER
                    if (externalTrackToPlay.value?.requestId == request.requestId) {
                        externalTrackToPlay.value = null
                    }
                }

                // Scaffold con el mini reproductor persistente en la parte inferior de todas
                // las pantallas excepto el reproductor completo. Las pantallas ya aplican
                // safeDrawingPadding; se consumen los insets del padding del Scaffold para que
                // el contenido termine justo encima del mini reproductor (sin hueco extra) y
                // siga respetando la barra de estado/cutout.
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    bottomBar = {
                        // El mini reproductor se oculta en el reproductor completo, la cola y el editor
                        if (currentScreen != SCREEN_PLAYER &&
                            currentScreen != SCREEN_QUEUE &&
                            currentScreen != SCREEN_TAG_EDITOR &&
                            currentScreen != SCREEN_LYRICS
                        ) {
                            MiniPlayer(
                                playerViewModel = playerViewModel,
                                onPlayerClick = { currentScreen = SCREEN_PLAYER }
                            )
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .consumeWindowInsets(innerPadding)
                    ) {
                when (currentScreen) {
                    SCREEN_PLAYER -> PlayerScreen(
                        viewModel = playerViewModel,
                        playlistsViewModel = playlistsViewModel,
                        onBackToLibrary = { currentScreen = SCREEN_LIBRARY },
                        onBackToPlaylist = { playlistId ->
                            selectedPlaylistId = playlistId
                            currentScreen = SCREEN_PLAYLIST_DETAIL
                        },
                        onBackToFolder = {
                            // Vuelve a la pestaña "Carpetas", que conserva la navegación jerárquica
                            mainTab = LIBRARY_VIEW_FOLDERS
                            currentScreen = SCREEN_LIBRARY
                        },
                        onBackToFavorites = { currentScreen = SCREEN_FAVORITES },
                        onNavigateToQueue = { currentScreen = SCREEN_QUEUE },
                        onNavigateToFolder = { fullPath ->
                            // Abre la pestaña "Carpetas" en la carpeta que contiene la canción
                            foldersViewModel.navigateToPath(fullPath)
                            mainTab = LIBRARY_VIEW_FOLDERS
                            currentScreen = SCREEN_LIBRARY
                        },
                        onNavigateToPlaylist = { playlistId ->
                            // Abre la vista de detalle de la playlist tocada
                            mainTab = LIBRARY_VIEW_PLAYLISTS
                            selectedPlaylistId = playlistId
                            currentScreen = SCREEN_PLAYLIST_DETAIL
                        },
                        onNavigateToTagEditor = { trackId, filePath ->
                            // Abre el editor de etiquetas de la canción actual del reproductor
                            tagEditorTrackId = trackId
                            tagEditorFilePath = filePath
                            tagEditorSession++
                            currentScreen = SCREEN_TAG_EDITOR
                        },
                        onNavigateToEqualizer = { currentScreen = SCREEN_EQUALIZER },
                        onNavigateToLyrics = { currentScreen = SCREEN_LYRICS }
                    )

                    SCREEN_LYRICS -> {
                        val lyricsTrack = currentTrack
                        if (lyricsTrack == null) {
                            // Sin canción activa (p. ej. estado restaurado): vuelve al reproductor
                            LaunchedEffect(Unit) { currentScreen = SCREEN_PLAYER }
                        } else {
                            val lyricsViewModel: LyricsViewModel = viewModel(
                                key = "lyrics_${lyricsTrack.id}_${lyricsTrack.path}",
                                factory = lyricsViewModelFactory
                            )
                            val isPlaying by playerViewModel.isPlaying.collectAsState()
                            val lyricsPosition by playerViewModel.currentPosition.collectAsState()

                            // Cargar letra al entrar o si cambia la pista (local primero, LRCLIB después)
                            LaunchedEffect(lyricsTrack.id, lyricsTrack.path) {
                                lyricsViewModel.loadLyrics(
                                    filePath = lyricsTrack.path,
                                    title = lyricsTrack.title,
                                    artist = lyricsTrack.artist
                                )
                            }

                            // Mantener la posición actualizada para resaltar letras sincronizadas
                            LaunchedEffect(isPlaying, lyricsTrack.id) {
                                if (isPlaying) {
                                    while (true) {
                                        playerViewModel.refreshPosition()
                                        delay(250L)
                                    }
                                }
                            }

                            LyricsScreen(
                                viewModel = lyricsViewModel,
                                onBack = { currentScreen = SCREEN_PLAYER },
                                currentPositionMs = lyricsPosition
                            )
                        }
                    }

                    SCREEN_TAG_EDITOR -> {
                        val trackId = tagEditorTrackId
                        if (trackId == null) {
                            // Sin pista seleccionada (p. ej. tras restaurar estado): vuelve al reproductor
                            LaunchedEffect(Unit) { currentScreen = SCREEN_PLAYER }
                        } else {
                            // ViewModel propio por apertura del editor (módulo aislado)
                            val editorViewModel: TagEditorViewModel = viewModel(
                                key = "tag_editor_$tagEditorSession",
                                factory = tagEditorViewModelFactory
                            )
                            TagEditorScreen(
                                trackId = trackId,
                                filePath = tagEditorFilePath.orEmpty(),
                                onBack = { currentScreen = SCREEN_PLAYER },
                                viewModel = editorViewModel,
                                onTagsSaved = {
                                    // Al guardar etiquetas, refrescar la pista actual del
                                    // reproductor desde Room sin reiniciar la reproducción
                                    playerViewModel.refreshCurrentTrackMetadata()
                                }
                            )
                        }
                    }

                    SCREEN_QUEUE -> QueueScreen(
                        viewModel = playerViewModel,
                        onBack = { currentScreen = SCREEN_PLAYER }
                    )

                    SCREEN_EQUALIZER -> {
                        // Sesión de audio de ExoPlayer: se pasa al ecualizador al abrir la pantalla
                        val audioSessionId = PlaybackService.getInstance()?.getAudioSessionId()
                            ?.takeIf { it > 0 }
                            ?: playerViewModel.getAudioSessionId()
                        LaunchedEffect(audioSessionId) {
                            equalizerViewModel.initialize(audioSessionId)
                        }
                        EqualizerScreen(
                            viewModel = equalizerViewModel,
                            onBack = { currentScreen = SCREEN_PLAYER }
                        )
                    }

                    SCREEN_FAVORITES -> FavoritesScreen(
                        viewModel = favoritesViewModel,
                        playerViewModel = playerViewModel,
                        playlistsViewModel = playlistsViewModel,
                        onTrackClick = { index, tracks ->
                            val track = tracks.getOrNull(index)
                            // Si ya es la canción actual no se reinicia la reproducción
                            if (track != null &&
                                track.id != playerViewModel.currentTrack.value?.id
                            ) {
                                playerViewModel.setQueue(
                                    tracks = tracks,
                                    startIndex = index,
                                    origin = PlaybackOrigin.FAVORITES,
                                    sourceName = "Favoritos"
                                )
                            }
                            currentScreen = SCREEN_PLAYER
                        },
                        onBack = {
                            // Vuelve a la pantalla principal con la pestaña "Listas" activa
                            mainTab = LIBRARY_VIEW_PLAYLISTS
                            currentScreen = SCREEN_LIBRARY
                        }
                    )

                    SCREEN_PLAYLIST_IMPORT -> PlaylistImportScreen(
                        viewModel = playlistImportViewModel,
                        onImportComplete = {
                            mainTab = LIBRARY_VIEW_PLAYLISTS
                            currentScreen = SCREEN_LIBRARY
                        },
                        onBack = {
                            mainTab = LIBRARY_VIEW_PLAYLISTS
                            currentScreen = SCREEN_LIBRARY
                        }
                    )

                    SCREEN_PLAYLIST_DETAIL -> {
                        val playlistId = selectedPlaylistId
                        if (playlistId <= 0L) {
                            // Sin lista seleccionada (por ejemplo, tras restaurar estado): vuelve a listas
                            LaunchedEffect(Unit) {
                                mainTab = LIBRARY_VIEW_PLAYLISTS
                                currentScreen = SCREEN_LIBRARY
                            }
                        } else {
                            val detailViewModel: PlaylistDetailViewModel = viewModel(
                                key = "playlist_detail_$playlistId",
                                factory = PlaylistDetailViewModelFactory(
                                    playlistId,
                                    playlistRepository,
                                    musicRepository,
                                    playerViewModel
                                )
                            )
                            PlaylistDetailScreen(
                                viewModel = detailViewModel,
                                playerViewModel = playerViewModel,
                                playlistsViewModel = playlistsViewModel,
                                onTrackClick = { index, tracks ->
                                    val track = tracks.getOrNull(index)
                                    // Si ya es la canción actual no se reinicia la reproducción
                                    if (track != null &&
                                        track.id != playerViewModel.currentTrack.value?.id
                                    ) {
                                        playerViewModel.setQueue(
                                            tracks = tracks,
                                            startIndex = index,
                                            origin = PlaybackOrigin.PLAYLIST,
                                            originId = playlistId,
                                            sourceName = detailViewModel.playlistName.value
                                        )
                                    }
                                    currentScreen = SCREEN_PLAYER
                                },
                                onBack = {
                                    // Vuelve a la pantalla principal con la pestaña "Listas" activa
                                    mainTab = LIBRARY_VIEW_PLAYLISTS
                                    currentScreen = SCREEN_LIBRARY
                                }
                            )
                        }
                    }

                    SCREEN_FLOW_SETUP -> FlowSetupScreen(
                        viewModel = flowViewModel,
                        onComplete = { currentScreen = SCREEN_LIBRARY },
                        onSkip = { currentScreen = SCREEN_LIBRARY }
                    )

                    else -> LibraryScreen(
                        viewModel = libraryViewModel,
                        playerViewModel = playerViewModel,
                        playlistsViewModel = playlistsViewModel,
                        foldersViewModel = foldersViewModel,
                        flowViewModel = flowViewModel,
                        onNavigateToFlowSetup = { currentScreen = SCREEN_FLOW_SETUP },
                        selectedView = mainTab,
                        onSelectView = { tab -> mainTab = tab },
                        onNavigateToPlaylistDetail = { playlistId ->
                            selectedPlaylistId = playlistId
                            currentScreen = SCREEN_PLAYLIST_DETAIL
                        },
                        onOpenFavorites = { currentScreen = SCREEN_FAVORITES },
                        onImportPlaylists = { currentScreen = SCREEN_PLAYLIST_IMPORT },
                        onOpenPlayer = { currentScreen = SCREEN_PLAYER }
                    )
                }

                // Botón flotante para volver a mostrar el mini reproductor si se ocultó
                if (!isMiniPlayerVisible && currentTrack != null &&
                    currentScreen != SCREEN_PLAYER &&
                    currentScreen != SCREEN_QUEUE &&
                    currentScreen != SCREEN_TAG_EDITOR &&
                    currentScreen != SCREEN_LYRICS
                ) {
                    FloatingActionButton(
                        onClick = { playerViewModel.showMiniPlayer() },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .navigationBarsPadding()
                            .padding(16.dp),
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ) {
                        Icon(
                            imageVector = Icons.Default.MusicNote,
                            contentDescription = "Mostrar reproductor",
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
                    }
                }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleExternalIntent(intent)
    }

    /**
     * Detecta si la Activity se abrió con un archivo de audio (ACTION_VIEW) y lo prepara para
     * reproducirlo: resuelve su ruta real o lo copia a caché si es un `content://`, lo registra
     * en Room (para que el editor de etiquetas y las playlists funcionen) y pide reproducirlo.
     */
    private fun handleExternalIntent(intent: Intent?) {
        if (intent == null || intent.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return
        // Evita volver a procesar el mismo intent si la Activity se recrea (p. ej. al rotar)
        intent.action = Intent.ACTION_MAIN
        intent.data = null

        val requestId = System.nanoTime()
        pendingExternalAudio.value = ExternalAudioRequest(requestId, uri)

        lifecycleScope.launch {
            val track = withContext(Dispatchers.IO) {
                val filePath = resolveAudioFilePath(uri)
                if (filePath == null) {
                    Log.w(TAG, "URI externa sin archivo accesible: $uri")
                    null
                } else {
                    val trackId = musicRepository.getOrInsertTrack(filePath)
                    if (trackId == null) {
                        Log.w(TAG, "No se pudo registrar la pista externa: $filePath")
                        null
                    } else {
                        musicRepository.getTrackById(trackId)
                    }
                }
            }
            // Solo aplicar el resultado si sigue siendo la solicitud más reciente
            if (pendingExternalAudio.value?.requestId != requestId) return@launch
            pendingExternalAudio.value = null
            if (track != null) {
                externalTrackToPlay.value = PendingExternalTrack(requestId, track)
            } else {
                Toast.makeText(
                    this@MainActivity,
                    "No se pudo abrir el archivo de audio",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    /** Devuelve una ruta de archivo legible para [uri] (`file://` o `content://`). */
    private fun resolveAudioFilePath(uri: Uri): String? =
        when (uri.scheme?.lowercase(Locale.ROOT)) {
            "file" -> uri.path?.takeIf { path -> File(path).isFile }
            "content" -> {
                // Solo se usa la ruta real si la app tiene acceso al almacenamiento; si no,
                // se copia el contenido a caché (el URI trae permiso temporal de lectura)
                val realPath = if (canReadSharedStorage()) queryContentRealPath(uri) else null
                realPath ?: copyContentUriToCache(uri)
            }
            else -> null
        }

    /** Indica si la app puede leer directamente archivos de audio del almacenamiento compartido. */
    private fun canReadSharedStorage(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            Environment.isExternalStorageManager()
        ) {
            return true
        }
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Intenta obtener la ruta real de un `content://` consultando la columna `_data`
     * (funciona con URIs de MediaStore y proveedores que la expongan).
     */
    private fun queryContentRealPath(uri: Uri): String? {
        return try {
            @Suppress("DEPRECATION")
            contentResolver.query(
                uri,
                arrayOf(MediaStore.Audio.Media.DATA),
                null,
                null,
                null
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val index = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                if (index < 0) return@use null
                val path = cursor.getString(index)
                if (!path.isNullOrBlank() &&
                    File(path).let { file -> file.isFile && file.canRead() }
                ) {
                    path
                } else {
                    null
                }
            }
        } catch (error: Exception) {
            null
        }
    }

    /**
     * Copia el contenido de un `content://` a un archivo estable en `cacheDir/external_audio`
     * para poder reproducirlo y editarlo aunque el proveedor no exponga una ruta real.
     */
    private fun copyContentUriToCache(uri: Uri): String? {
        return try {
            val mimeType = contentResolver.getType(uri)
            val displayName = queryDisplayName(uri)
                ?: uri.lastPathSegment?.substringAfterLast('/')
                ?: "audio"
            var safeName = displayName
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                .trim('_', '.')
            if (safeName.isBlank()) safeName = "audio"
            if (!safeName.contains('.')) safeName += extensionForMimeType(mimeType)

            val directory = File(cacheDir, EXTERNAL_AUDIO_DIR).apply { mkdirs() }
            val hash = Integer.toHexString(uri.toString().hashCode())
            val destination = File(directory, "${hash}_$safeName")
            if (destination.isFile && destination.length() > 0L) {
                return destination.absolutePath
            }

            val temp = File(directory, "${destination.name}.tmp")
            contentResolver.openInputStream(uri)?.use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
            } ?: return null

            if (destination.exists()) destination.delete()
            if (!temp.renameTo(destination)) {
                temp.copyTo(destination, overwrite = true)
                temp.delete()
            }
            if (destination.isFile && destination.length() > 0L) {
                destination.absolutePath
            } else {
                null
            }
        } catch (error: Exception) {
            Log.w(TAG, "No se pudo copiar el URI externo a caché: $uri", error)
            null
        }
    }

    /** Nombre visible del archivo de un `content://` (columna DISPLAY_NAME). */
    private fun queryDisplayName(uri: Uri): String? {
        return try {
            contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index < 0) null else cursor.getString(index)
            }
        } catch (error: Exception) {
            null
        }
    }

    /** Extensión de archivo coherente con el MIME para que JAudiotagger/ExoPlayer lo reconozcan. */
    private fun extensionForMimeType(mimeType: String?): String =
        when (mimeType?.lowercase(Locale.ROOT)) {
            "audio/mpeg" -> ".mp3"
            "audio/flac", "audio/x-flac" -> ".flac"
            "audio/wav", "audio/x-wav", "audio/wave" -> ".wav"
            "audio/mp4", "audio/x-m4a", "audio/m4a", "application/itunes" -> ".m4a"
            "audio/ogg", "application/ogg", "application/x-ogg", "audio/x-ogg" -> ".ogg"
            "audio/opus" -> ".opus"
            else -> ".mp3"
        }

    private companion object {
        const val TAG = "MainActivity"
        const val EXTERNAL_AUDIO_DIR = "external_audio"
        const val SCREEN_LIBRARY = "library"
        const val SCREEN_PLAYER = "player"
        const val SCREEN_TAG_EDITOR = "tagEditor"
        const val SCREEN_LYRICS = "lyrics"
        const val SCREEN_QUEUE = "queue"
        const val SCREEN_EQUALIZER = "equalizer"
        const val SCREEN_FAVORITES = "favorites"
        const val SCREEN_PLAYLIST_DETAIL = "playlistDetail"
        const val SCREEN_PLAYLIST_IMPORT = "playlistImport"
        const val SCREEN_FLOW_SETUP = "flowSetup"
    }
}
