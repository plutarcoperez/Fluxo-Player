package com.ppf.fluxo.ui.player

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionError
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.ppf.fluxo.data.repository.FlowRepository
import com.ppf.fluxo.data.repository.MusicRepository
import com.ppf.fluxo.data.repository.PlaylistRepository
import com.ppf.fluxo.domain.model.Playlist
import com.ppf.fluxo.domain.model.TimeMoment
import com.ppf.fluxo.domain.model.Track
import com.ppf.fluxo.service.PlaybackService
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale

/** Origen desde el que se inició la reproducción actual (contexto para el botón atrás). */
enum class PlaybackOrigin {
    LIBRARY,
    PLAYLIST,
    FOLDER,
    FAVORITES
}

/** Modos de repetición del reproductor. */
enum class RepeatMode {
    OFF,
    ONE,
    ALL
}

/**
 * ViewModel del reproductor: se conecta a [PlaybackService] mediante un [MediaController]
 * de Media3 y expone el estado de reproducción a la UI.
 */
class PlayerViewModel(
    private val repository: MusicRepository,
    private val playlistRepository: PlaylistRepository,
    private val flowRepository: FlowRepository
) : ViewModel() {

    private var appContext: Context? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _shuffleEnabled = MutableStateFlow(false)

    /** Indica si la reproducción aleatoria está activada. */
    val shuffleEnabled: StateFlow<Boolean> = _shuffleEnabled.asStateFlow()

    private val _repeatMode = MutableStateFlow(RepeatMode.OFF)

    /** Modo de repetición actual: OFF, ONE o ALL. */
    val repeatMode: StateFlow<RepeatMode> = _repeatMode.asStateFlow()

    private val _currentTrack = MutableStateFlow<Track?>(null)
    val currentTrack: StateFlow<Track?> = _currentTrack.asStateFlow()

    private val _queue = MutableStateFlow<List<Track>>(emptyList())

    /** Cola de reproducción actual en el orden real del reproductor. */
    val queue: StateFlow<List<Track>> = _queue.asStateFlow()

    private val _currentIndex = MutableStateFlow(0)

    /** Índice (0-based) de la canción actual dentro de [queue]. */
    val currentIndex: StateFlow<Int> = _currentIndex.asStateFlow()

    private val _isCurrentTrackFavorite = MutableStateFlow(false)

    /** Indica si la canción actual está marcada como favorita (sincronizado con Room). */
    val isCurrentTrackFavorite: StateFlow<Boolean> = _isCurrentTrackFavorite.asStateFlow()

    private val _playbackOrigin = MutableStateFlow(PlaybackOrigin.LIBRARY)

    /** Pantalla desde la que se inició la reproducción actual. */
    val playbackOrigin: StateFlow<PlaybackOrigin> = _playbackOrigin.asStateFlow()

    private val _originId = MutableStateFlow<Long?>(null)

    /** Id de contexto del origen (por ejemplo, el id de la playlist), si aplica. */
    val originId: StateFlow<Long?> = _originId.asStateFlow()

    private val _originPath = MutableStateFlow<String?>(null)

    /** Ruta de contexto del origen cuando se reproduce desde una carpeta; `null` en otros casos. */
    val originPath: StateFlow<String?> = _originPath.asStateFlow()

    private val _sourceName = MutableStateFlow(DEFAULT_SOURCE_NAME)

    /** Nombre legible de la fuente desde donde se reproduce (biblioteca, lista, carpeta...). */
    val sourceName: StateFlow<String> = _sourceName.asStateFlow()

    private val _trackFolderName = MutableStateFlow<String?>(null)

    /** Carpeta real del archivo actual como breadcrumb legible (p. ej. "Music > Musica"). */
    val trackFolderName: StateFlow<String?> = _trackFolderName.asStateFlow()

    private val _trackFullPath = MutableStateFlow<String?>(null)

    /** Ruta completa del archivo de la canción actual. */
    val trackFullPath: StateFlow<String?> = _trackFullPath.asStateFlow()

    private val _playlistsContainingTrack = MutableStateFlow<List<Playlist>>(emptyList())

    /** Listas de reproducción que contienen la canción actual (observadas de Room). */
    val playlistsContainingTrack: StateFlow<List<Playlist>> =
        _playlistsContainingTrack.asStateFlow()

    private val _toastMessage = MutableSharedFlow<String>()

    /** Mensajes temporales para mostrar al usuario (por ejemplo, cambios de aleatorio o repetir). */
    val toastMessage: SharedFlow<String> = _toastMessage.asSharedFlow()

    private val _currentPosition = MutableStateFlow(0L)
    val currentPosition: StateFlow<Long> = _currentPosition.asStateFlow()

    private val _duration = MutableStateFlow(0L)
    val duration: StateFlow<Long> = _duration.asStateFlow()

    private val _playbackError = MutableStateFlow<String?>(null)

    /** Mensaje de error de reproducción visible para el usuario; `null` si no hay error. */
    val playbackError: StateFlow<String?> = _playbackError.asStateFlow()

    private val _volume = MutableStateFlow(DEFAULT_VOLUME)

    /** Volumen actual del reproductor, de 0.0 a 1.0 (inicia en 1.0 = 100 %). */
    val volume: StateFlow<Float> = _volume.asStateFlow()

    private val _dynamicColors = MutableStateFlow<PaletteColors?>(null)

    /** Colores dominantes de la carátula de la pista actual para el skin dinámico. */
    val dynamicColors: StateFlow<PaletteColors?> = _dynamicColors.asStateFlow()

    private val _sleepTimerMinutes = MutableStateFlow<Int?>(null)

    /** Minutos elegidos en el temporizador para dormir; `null` si está inactivo. */
    val sleepTimerMinutes: StateFlow<Int?> = _sleepTimerMinutes.asStateFlow()

    private val _sleepTimerRemainingSeconds = MutableStateFlow<Long?>(null)

    /** Segundos restantes del temporizador para dormir; `null` si está inactivo. */
    val sleepTimerRemainingSeconds: StateFlow<Long?> = _sleepTimerRemainingSeconds.asStateFlow()

    private val _smoothTransitionEnabled = MutableStateFlow(true)

    /** Indica si la transición suave (fade out / fade in) entre canciones está activada. */
    val smoothTransitionEnabled: StateFlow<Boolean> = _smoothTransitionEnabled.asStateFlow()

    private val _isMiniPlayerVisible = MutableStateFlow(true)

    /** Indica si el mini reproductor está visible; el usuario puede ocultarlo con la X. */
    val isMiniPlayerVisible: StateFlow<Boolean> = _isMiniPlayerVisible.asStateFlow()

    // Trabajo de extracción de paleta y clave de la pista para no repetir el trabajo
    private var paletteJob: Job? = null
    private var paletteTrackKey: String? = null

    // Trabajo de cuenta atrás del temporizador para dormir
    private var sleepTimerJob: Job? = null

    // Pistas conocidas de la cola actual, indexadas por su id de MediaStore
    private var knownTracksById: Map<Long, Track> = emptyMap()

    // Cola pendiente por aplicar si setQueue() se llama antes de terminar la conexión
    private var pendingQueue: Pair<List<Track>, Int>? = null

    // Modo aleatorio pendiente por aplicar al conectar el controlador: null = sin cambios
    private var pendingShuffle: Boolean? = null

    // Trabajo que salta a la siguiente canción después de mostrar un error
    private var errorSkipJob: Job? = null

    // Trabajo que decide qué reproducir al terminar la cola (Flow o aleatorio global)
    private var autoContinueJob: Job? = null

    // Trabajo que reconstruye la cola desde la timeline del MediaController
    private var queueSyncJob: Job? = null

    // Trabajo que observa las listas de reproducción que contienen la canción actual
    private var playlistsForTrackJob: Job? = null

    // Trabajo de vigilancia del final de pista y del fade out
    private var fadeJob: Job? = null

    // Trabajo del fade in al comenzar la siguiente canción
    private var fadeInJob: Job? = null

    // Fase actual de la transición suave de volumen entre canciones
    private var fadePhase = FadePhase.NONE

    // Volumen elegido por el usuario que se restaura al terminar el fade out
    private var fadeTargetVolume: Float? = null

    /** Fases de la transición suave de volumen entre canciones. */
    private enum class FadePhase { NONE, MONITORING, FADING_OUT, FADED_OUT, FADING_IN }

    /** `true` mientras hay un fade en curso (el volumen del controlador no es el del usuario). */
    private val isFadeActive: Boolean
        get() = fadePhase == FadePhase.FADING_OUT ||
            fadePhase == FadePhase.FADED_OUT ||
            fadePhase == FadePhase.FADING_IN

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            refreshState(player)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // Mantiene currentTrack e índice sincronizados cuando cambia la canción actual
            controller?.let { mediaController ->
                _currentIndex.value = mediaController.currentMediaItemIndex.coerceAtLeast(0)
                refreshState(mediaController)

                if (!_smoothTransitionEnabled.value) return@let
                when (reason) {
                    // La pista anterior terminó (o se repite): fade in de la nueva canción
                    Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,
                    Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> startFadeIn()
                    else -> if (fadePhase != FadePhase.NONE) {
                        // Cambio manual (siguiente/anterior/buscar/nueva cola): restaurar el
                        // volumen del usuario y volver a vigilar el final de la pista actual
                        restoreVolumeAfterFade()
                        if (mediaController.isPlaying) {
                            monitorTrackEnd()
                        }
                    }
                }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!_smoothTransitionEnabled.value) return
            if (isPlaying) {
                when (fadePhase) {
                    // Se reanuda la reproducción tras el fade out (p. ej. repetir la misma
                    // canción o volver a pulsar play tras el final de la pista)
                    FadePhase.FADED_OUT -> startFadeIn()
                    // Reproducción normal: vigilar el final de la pista para el fade out
                    FadePhase.NONE -> monitorTrackEnd()
                    else -> Unit
                }
            } else {
                when (fadePhase) {
                    FadePhase.MONITORING -> {
                        fadeJob?.cancel()
                        fadeJob = null
                        fadePhase = FadePhase.NONE
                    }
                    // Pausa del usuario durante el fade out: restaurar el volumen elegido.
                    // Si es un cambio de pista, onMediaItemTransition hará el fade in.
                    FadePhase.FADING_OUT -> restoreVolumeAfterFade()
                    // FADING_IN / FADED_OUT: no se cancela; entre pistas también se pasa por
                    // isPlaying = false mientras el reproductor almacena en búfer la siguiente
                    else -> Unit
                }
            }
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            // La cola cambió (nueva cola, quitar/mover/limpiar): reconstruirla desde el controlador
            syncQueueFromController()
        }

        override fun onVolumeChanged(volume: Float) {
            // Sincroniza el volumen si cambia desde el sistema o la notificación. Durante un
            // fade no se pisa el volumen elegido por el usuario (se restaura al terminar).
            if (!isFadeActive) {
                _volume.value = volume.coerceIn(0f, 1f)
            }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            // Sincroniza el modo aleatorio si cambia desde la sesión o la notificación
            _shuffleEnabled.value = shuffleModeEnabled
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            // Sincroniza el modo de repetición si cambia desde la sesión o la notificación
            _repeatMode.value = repeatMode.toRepeatMode()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            // Al terminar la cola (sin repetición activa) decidir entre Flow o aleatorio global
            if (playbackState == Player.STATE_ENDED) {
                handleEndOfQueue()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            // Los errores del reproductor llegan al controlador como Player.Listener.onPlayerError
            handlePlaybackError(
                errorCodeName = error.errorCodeName,
                rawMessage = error.toRawErrorMessage()
            )
        }
    }

    private val controllerListener = object : MediaController.Listener {
        override fun onError(controller: MediaController, sessionError: SessionError) {
            // Errores de sesión/comando notificados por MediaController
            handlePlaybackError(
                errorCodeName = SessionError.getErrorCodeName(sessionError.code),
                rawMessage = sessionError.message
            )
        }
    }

    init {
        // Mantiene el corazón del reproductor sincronizado con la canción actual y con Room:
        // se actualiza al cambiar de pista y cuando el favorito cambia desde cualquier pantalla
        viewModelScope.launch {
            combine(_currentTrack, repository.getFavoriteTracks()) { track, favorites ->
                val currentId = track?.id ?: return@combine false
                favorites.any { favorite -> favorite.id == currentId }
            }.collect { isFavorite -> _isCurrentTrackFavorite.value = isFavorite }
        }

        // Contexto de la canción actual: carpeta física (breadcrumb + ruta completa) y las
        // listas de reproducción en las que aparece (observadas en vivo desde Room)
        viewModelScope.launch {
            _currentTrack.collect { track ->
                playlistsForTrackJob?.cancel()
                playlistsForTrackJob = null
                if (track == null) {
                    _trackFullPath.value = null
                    _trackFolderName.value = null
                    _playlistsContainingTrack.value = emptyList()
                    return@collect
                }
                _trackFullPath.value = track.path
                _trackFolderName.value = extractFolderName(track.path)
                playlistsForTrackJob = launch {
                    playlistRepository.getPlaylistsContainingTrack(track.id)
                        .collect { playlists ->
                            _playlistsContainingTrack.value = playlists
                        }
                }
            }
        }
    }

    /**
     * Convierte la ruta de un archivo en la ruta legible de su carpeta:
     * `/storage/emulated/0/Music/Rock/Exitos/cancion.mp3` -> `"Music > Rock > Exitos"`.
     */
    private fun extractFolderName(path: String): String {
        if (path.isBlank()) return ""
        val prefix = "/storage/emulated/0/"
        val relativePath = if (path.startsWith(prefix)) {
            path.removePrefix(prefix)
        } else {
            path.trimStart('/')
        }
        val lastSlash = relativePath.lastIndexOf('/')
        val folderPath = if (lastSlash > 0) relativePath.substring(0, lastSlash) else ""
        return folderPath.replace("/", " > ")
    }

    /** Conecta el controlador con [PlaybackService] usando su [SessionToken]. */
    fun connect(context: Context) {
        if (controller != null || controllerFuture != null) return

        val applicationContext = context.applicationContext
        appContext = applicationContext

        val sessionToken = SessionToken(
            applicationContext,
            ComponentName(applicationContext, PlaybackService::class.java)
        )
        val future = MediaController.Builder(applicationContext, sessionToken)
            .setListener(controllerListener)
            .buildAsync()
        controllerFuture = future

        future.addListener(
            {
                if (future.isCancelled) return@addListener

                val mediaController = try {
                    future.get()
                } catch (error: Exception) {
                    if (controllerFuture === future) {
                        controllerFuture = null
                    }
                    return@addListener
                }

                // Si se llamó a disconnect() mientras se conectaba, no se usa el controlador
                if (controllerFuture !== future) return@addListener

                controller = mediaController
                // Volumen inicial del 100 % (1.0f) cada vez que se conecta el reproductor
                mediaController.volume = DEFAULT_VOLUME
                _volume.value = DEFAULT_VOLUME
                mediaController.addListener(playerListener)

                // El modo aleatorio se aplica antes que la cola para que ExoPlayer lo tenga en
                // cuenta al preparar la reproducción (incluido el índice inicial)
                pendingShuffle?.let { enableShuffle ->
                    pendingShuffle = null
                    mediaController.shuffleModeEnabled = enableShuffle
                    _shuffleEnabled.value = enableShuffle
                }
                pendingQueue?.let { (tracks, startIndex) ->
                    pendingQueue = null
                    applyQueue(mediaController, tracks, startIndex)
                }
                refreshState(mediaController)
                // Si el servicio ya tenía una cola activa, reflejarla en la UI
                syncQueueFromController()
            },
            MoreExecutors.directExecutor()
        )
    }

    /** Libera el controlador y la conexión con el servicio. */
    fun disconnect() {
        controller?.removeListener(playerListener)
        controller?.release()
        controller = null

        val future = controllerFuture
        controllerFuture = null
        if (future != null && !future.isDone) {
            // Garantiza liberar el controlador aunque la conexión termine más tarde
            MediaController.releaseFuture(future)
        }

        errorSkipJob?.cancel()
        errorSkipJob = null
        autoContinueJob?.cancel()
        autoContinueJob = null
        paletteJob?.cancel()
        paletteJob = null
        paletteTrackKey = null
        _dynamicColors.value = null
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _sleepTimerMinutes.value = null
        _sleepTimerRemainingSeconds.value = null
        fadeJob?.cancel()
        fadeJob = null
        fadeInJob?.cancel()
        fadeInJob = null
        fadePhase = FadePhase.NONE
        fadeTargetVolume = null
        queueSyncJob?.cancel()
        queueSyncJob = null
        playlistsForTrackJob?.cancel()
        playlistsForTrackJob = null
        _trackFullPath.value = null
        _trackFolderName.value = null
        _playlistsContainingTrack.value = emptyList()
        pendingQueue = null
        pendingShuffle = null
        _queue.value = emptyList()
        _currentIndex.value = 0
        _isPlaying.value = false
        _currentPosition.value = 0L
        _playbackError.value = null
        _playbackOrigin.value = PlaybackOrigin.LIBRARY
        _originId.value = null
        _originPath.value = null
        _sourceName.value = DEFAULT_SOURCE_NAME
        _shuffleEnabled.value = false
        _repeatMode.value = RepeatMode.OFF
    }

    /** Inicia o reanuda la reproducción actual. */
    fun play() {
        val mediaController = controller ?: return
        when (mediaController.playbackState) {
            Player.STATE_IDLE -> mediaController.prepare()
            Player.STATE_ENDED -> mediaController.seekTo(0L)
        }
        mediaController.play()
    }

    /** Pausa la reproducción actual. */
    fun pause() {
        controller?.pause()
    }

    /** Alterna entre reproducir y pausar. */
    fun playPause() {
        val mediaController = controller ?: return
        if (mediaController.isPlaying) {
            pause()
        } else {
            play()
        }
    }

    /** Salta a la siguiente canción de la cola. */
    fun next() {
        val mediaController = controller ?: return
        mediaController.seekToNextMediaItem()
        resumeIfIdle(mediaController)
    }

    /** Salta a la canción anterior de la cola. */
    fun previous() {
        val mediaController = controller ?: return
        mediaController.seekToPreviousMediaItem()
        resumeIfIdle(mediaController)
    }

    /** Limpia el mensaje de error de reproducción. */
    fun clearError() {
        _playbackError.value = null
    }

    /** Ajusta el volumen del reproductor (0.0 a 1.0). */
    fun setVolume(level: Float) {
        val clamped = level.coerceIn(0f, 1f)
        _volume.value = clamped
        if (isFadeActive) {
            // Durante un fade solo se actualiza el volumen objetivo; la animación converge a él
            fadeTargetVolume = clamped
            return
        }
        controller?.volume = clamped
    }

    /**
     * Relee desde Room la pista actual (p. ej. tras editarla en el editor de etiquetas) y
     * refresca título, artista, álbum y carátula en pantalla sin reiniciar la reproducción.
     */
    fun refreshCurrentTrackMetadata() {
        viewModelScope.launch {
            val currentId = _currentTrack.value?.id ?: return@launch
            val updatedTrack = repository.getTrackById(currentId) ?: return@launch
            // Mantiene sincronizada la caché de la cola: así refreshState no revierte los
            // datos nuevos y la pantalla de cola muestra los metadatos actualizados
            knownTracksById = knownTracksById + (updatedTrack.id to updatedTrack)
            _queue.value = _queue.value.map { queued ->
                if (queued.id == updatedTrack.id) updatedTrack else queued
            }
            if (_currentTrack.value?.id == updatedTrack.id) {
                // Actualiza _currentTrack y, si cambió artista o carátula, la paleta del skin
                updateCurrentTrack(updatedTrack)
            }
        }
    }

    /**
     * Decide qué hacer al terminar la última canción de la cola:
     * - Con repetición ONE o ALL activa, ExoPlayer ya repite la canción o la cola; no se toca.
     * - Sin repetición, si el aleatorio global está activo se mezcla toda la biblioteca.
     * - Si no hay ningún modo activo, se inicia automáticamente el Modo Flow del momento actual.
     */
    private fun handleEndOfQueue() {
        val mediaController = controller ?: return
        if (mediaController.mediaItemCount <= 0) return

        when (mediaController.repeatMode) {
            Player.REPEAT_MODE_ONE,
            Player.REPEAT_MODE_ALL -> return
        }

        if (autoContinueJob?.isActive == true) return
        autoContinueJob = viewModelScope.launch {
            if (_shuffleEnabled.value) {
                startLibraryShuffleAutomatically()
            } else {
                startFlowAutomatically()
            }
        }
    }

    /** Genera y reproduce la cola del Modo Flow del momento actual como continuación automática. */
    private suspend fun startFlowAutomatically() {
        try {
            val currentMoment = TimeMoment.getCurrent()
            val flowTracks = flowRepository.generateFlowQueue(currentMoment, limit = AUTO_FLOW_LIMIT)
            if (flowTracks.isEmpty()) return

            val mediaController = controller ?: return
            // Si el usuario reactivó la reproducción o la repetición mientras se generaba, no pisar
            if (mediaController.repeatMode != Player.REPEAT_MODE_OFF ||
                mediaController.playbackState != Player.STATE_ENDED
            ) {
                return
            }

            Log.d(TAG, "Fin de cola: iniciando Flow automático (${currentMoment.displayName})")
            cancelFadeAndRestoreVolume()
            _playbackError.value = null
            _playbackOrigin.value = PlaybackOrigin.LIBRARY
            _originId.value = null
            _originPath.value = null
            _sourceName.value = "🌊 Flow ${currentMoment.displayName} (automático)"
            knownTracksById = flowTracks.associateBy { track -> track.id }
            _queue.value = flowTracks
            _currentIndex.value = 0
            updateCurrentTrack(flowTracks.first())
            _currentPosition.value = 0L
            _duration.value = flowTracks.first().duration

            mediaController.setMediaItems(flowTracks.map { track -> track.toMediaItem() }, 0, 0L)
            mediaController.prepare()
            mediaController.play()
        } catch (error: Exception) {
            Log.w(TAG, "No se pudo iniciar el Flow automático al terminar la cola", error)
        }
    }

    /**
     * Reproduce toda la biblioteca en orden aleatorio como continuación automática cuando el
     * modo aleatorio global está activo y la cola terminó sin repetición.
     */
    private suspend fun startLibraryShuffleAutomatically() {
        try {
            val allTracks = repository.getAllTracks().first()
            if (allTracks.isEmpty()) {
                startFlowAutomatically()
                return
            }

            val mediaController = controller ?: return
            if (mediaController.repeatMode != Player.REPEAT_MODE_OFF ||
                mediaController.playbackState != Player.STATE_ENDED
            ) {
                return
            }

            val shuffledTracks = allTracks.shuffled()
            Log.d(TAG, "Fin de cola: mezclando toda la biblioteca (${shuffledTracks.size} canciones)")
            cancelFadeAndRestoreVolume()
            _playbackError.value = null
            _playbackOrigin.value = PlaybackOrigin.LIBRARY
            _originId.value = null
            _originPath.value = null
            _sourceName.value = "🔀 Biblioteca en aleatorio (automático)"
            knownTracksById = shuffledTracks.associateBy { track -> track.id }
            _queue.value = shuffledTracks
            _currentIndex.value = 0
            updateCurrentTrack(shuffledTracks.first())
            _currentPosition.value = 0L
            _duration.value = shuffledTracks.first().duration

            mediaController.setMediaItems(shuffledTracks.map { track -> track.toMediaItem() }, 0, 0L)
            mediaController.shuffleModeEnabled = true
            _shuffleEnabled.value = true
            mediaController.prepare()
            mediaController.play()
        } catch (error: Exception) {
            Log.w(TAG, "No se pudo mezclar la biblioteca al terminar la cola", error)
        }
    }

    /** Activa o desactiva la transición suave de volumen (fade out / fade in) entre pistas. */
    fun toggleSmoothTransition() {
        val enabled = !_smoothTransitionEnabled.value
        _smoothTransitionEnabled.value = enabled
        if (enabled) {
            if (fadePhase == FadePhase.NONE && controller?.isPlaying == true) {
                monitorTrackEnd()
            }
        } else {
            cancelFadeAndRestoreVolume()
        }
        viewModelScope.launch {
            _toastMessage.emit(
                if (enabled) "Transición suave activada" else "Transición suave desactivada"
            )
        }
    }

    /** Muestra u oculta el mini reproductor sin detener ni afectar a la reproducción. */
    fun toggleMiniPlayerVisibility() {
        _isMiniPlayerVisible.value = !_isMiniPlayerVisible.value
    }

    /** Vuelve a mostrar el mini reproductor (p. ej. desde el botón flotante). */
    fun showMiniPlayer() {
        _isMiniPlayerVisible.value = true
    }

    /** Id de la sesión de audio del reproductor, usado por el ecualizador. */
    fun getAudioSessionId(): Int = controller?.audioSessionId ?: 0

    /** Marca o desmarca la canción actual como favorita (persiste en Room). */
    fun toggleCurrentTrackFavorite() {
        viewModelScope.launch {
            val currentTrack = _currentTrack.value ?: return@launch
            repository.toggleFavorite(currentTrack.id)
            _isCurrentTrackFavorite.value = repository.isFavorite(currentTrack.id)
        }
    }

    /** Activa el modo aleatorio (sin alternarlo), p. ej. al iniciar el Modo Flujo. */
    fun enableShuffle() {
        val mediaController = controller
        if (mediaController != null) {
            mediaController.shuffleModeEnabled = true
        } else {
            pendingShuffle = true
        }
        _shuffleEnabled.value = true
    }

    /** Activa o desactiva la reproducción aleatoria y avisa con un mensaje temporal. */
    fun toggleShuffle() {
        val mediaController = controller ?: return
        val newValue = !mediaController.shuffleModeEnabled
        mediaController.shuffleModeEnabled = newValue
        _shuffleEnabled.value = newValue
        viewModelScope.launch {
            _toastMessage.emit(
                if (newValue) {
                    "Reproducción aleatoria activada"
                } else {
                    "Reproducción aleatoria desactivada"
                }
            )
        }
    }

    /** Cicla el modo de repetición (OFF → ALL → ONE → OFF) y avisa con un mensaje temporal. */
    fun cycleRepeatMode() {
        val mediaController = controller ?: return
        val newMode = when (_repeatMode.value) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        mediaController.repeatMode = when (newMode) {
            RepeatMode.OFF -> Player.REPEAT_MODE_OFF
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
        }
        _repeatMode.value = newMode
        viewModelScope.launch {
            val message = when (newMode) {
                RepeatMode.OFF -> "Repetición desactivada"
                RepeatMode.ALL -> "Repetir todas las canciones"
                RepeatMode.ONE -> "Repetir canción actual"
            }
            _toastMessage.emit(message)
        }
    }

    /**
     * Inicia el temporizador para dormir: cuenta atrás de [minutes] minutos y, al terminar,
     * pausa la reproducción automáticamente. Si ya había un temporizador, lo reemplaza.
     */
    fun startSleepTimer(minutes: Int) {
        if (minutes <= 0) return

        // Cancelar timer anterior si existe
        sleepTimerJob?.cancel()
        sleepTimerJob = null

        _sleepTimerMinutes.value = minutes
        _sleepTimerRemainingSeconds.value = minutes * 60L

        viewModelScope.launch {
            _toastMessage.emit("Temporizador para dormir: $minutes minutos")
        }

        sleepTimerJob = viewModelScope.launch {
            var remainingSeconds = minutes * 60L
            while (remainingSeconds > 0) {
                delay(1_000L)
                remainingSeconds--
                _sleepTimerRemainingSeconds.value = remainingSeconds
            }

            // Tiempo terminado: pausar la reproducción automáticamente
            controller?.pause()
            _sleepTimerMinutes.value = null
            _sleepTimerRemainingSeconds.value = null
            sleepTimerJob = null
            _toastMessage.emit("Reproducción detenida por temporizador")
        }
    }

    /** Cancela el temporizador para dormir si está activo. */
    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _sleepTimerMinutes.value = null
        _sleepTimerRemainingSeconds.value = null
        viewModelScope.launch {
            _toastMessage.emit("Temporizador cancelado")
        }
    }

    /** Salta a una posición concreta de la canción actual (en milisegundos). */
    fun seekTo(positionMs: Long) {
        val mediaController = controller ?: return
        val total = mediaController.duration
        val target = if (total != C.TIME_UNSET && total > 0L) {
            positionMs.coerceIn(0L, total)
        } else {
            positionMs.coerceAtLeast(0L)
        }
        mediaController.seekTo(target)
        _currentPosition.value = target
        // Una búsqueda manual durante una transición suave la cancela y restaura el volumen
        if (_smoothTransitionEnabled.value && fadePhase != FadePhase.NONE) {
            restoreVolumeAfterFade()
            if (mediaController.isPlaying) {
                monitorTrackEnd()
            }
        }
    }

    /**
     * Actualiza la posición actual y la duración desde el controlador.
     * La pantalla la invoca periódicamente mientras hay reproducción.
     */
    fun refreshPosition() {
        val mediaController = controller ?: return
        val total = mediaController.duration
        if (total != C.TIME_UNSET && total > 0L) {
            _duration.value = total
        }
        _currentPosition.value = mediaController.currentPosition.coerceAtLeast(0L)
    }

    /**
     * Establece la cola de reproducción y empieza a reproducir desde [startIndex].
     * Guarda el origen ([origin], [originId], [originPath] y [sourceName]) para que el botón
     * atrás vuelva a la pantalla correcta y el reproductor muestre la fuente actual.
     */
    fun setQueue(
        tracks: List<Track>,
        startIndex: Int,
        origin: PlaybackOrigin = PlaybackOrigin.LIBRARY,
        originId: Long? = null,
        originPath: String? = null,
        sourceName: String = DEFAULT_SOURCE_NAME,
        shuffleMode: Boolean? = null
    ) {
        if (tracks.isEmpty()) return

        // Modo aleatorio explícito (true/false) antes de cargar la cola; null conserva el actual
        if (shuffleMode != null) {
            val mediaController = controller
            if (mediaController != null) {
                mediaController.shuffleModeEnabled = shuffleMode
                pendingShuffle = null
            } else {
                pendingShuffle = shuffleMode
            }
            _shuffleEnabled.value = shuffleMode
        } else {
            pendingShuffle = null
        }
        _playbackOrigin.value = origin
        _originId.value = originId
        _originPath.value = originPath
        _sourceName.value = sourceName.ifBlank { defaultSourceName(origin) }

        // Una nueva selección manual descarta cualquier error o salto pendiente
        errorSkipJob?.cancel()
        errorSkipJob = null
        _playbackError.value = null

        val safeIndex = startIndex.coerceIn(0, tracks.lastIndex)
        knownTracksById = tracks.associateBy { it.id }
        _queue.value = tracks
        _currentIndex.value = safeIndex
        updateCurrentTrack(tracks[safeIndex])
        _currentPosition.value = 0L
        _duration.value = tracks[safeIndex].duration

        val mediaController = controller
        if (mediaController != null) {
            applyQueue(mediaController, tracks, safeIndex)
        } else {
            pendingQueue = tracks to safeIndex
        }
    }

    /**
     * Carga [tracks] como cola y empieza a reproducir. Si [enableShuffle] es true, elige un
     * índice inicial completamente aleatorio y activa el modo aleatorio en el reproductor
     * antes de aplicar la cola; si es false, empieza en [startIndex] y lo desactiva.
     */
    fun playTracks(
        tracks: List<Track>,
        startIndex: Int = 0,
        enableShuffle: Boolean = false,
        origin: PlaybackOrigin = PlaybackOrigin.LIBRARY,
        originId: Long? = null,
        originPath: String? = null,
        sourceName: String = DEFAULT_SOURCE_NAME
    ) {
        if (tracks.isEmpty()) return

        val initialIndex = if (enableShuffle && tracks.size > 1) {
            // True Shuffle: canción inicial aleatoria desde el primer segundo
            tracks.indices.random()
        } else {
            startIndex.coerceIn(0, tracks.lastIndex)
        }
        Log.d(
            TAG,
            "playTracks: ${tracks.size} canciones, enableShuffle=$enableShuffle, " +
                "índice inicial=$initialIndex"
        )

        setQueue(
            tracks = tracks,
            startIndex = initialIndex,
            origin = origin,
            originId = originId,
            originPath = originPath,
            sourceName = sourceName,
            shuffleMode = enableShuffle
        )
    }

    /**
     * Inicia la reproducción en orden de [tracks] desde la primera canción, desactivando el
     * modo aleatorio para que las siguientes canciones sigan el orden de la lista.
     * Guarda el origen y la fuente igual que [setQueue].
     */
    fun playInOrder(
        tracks: List<Track>,
        origin: PlaybackOrigin = PlaybackOrigin.LIBRARY,
        originId: Long? = null,
        originPath: String? = null,
        sourceName: String = DEFAULT_SOURCE_NAME
    ) {
        playTracks(
            tracks = tracks,
            startIndex = 0,
            enableShuffle = false,
            origin = origin,
            originId = originId,
            originPath = originPath,
            sourceName = sourceName
        )
    }

    /**
     * Inicia la reproducción aleatoria de [tracks]: elige una canción al azar como punto de
     * partida y activa el modo aleatorio del reproductor (el icono de shuffle se pone Primary).
     * Guarda el origen y la fuente igual que [setQueue].
     */
    fun playShuffled(
        tracks: List<Track>,
        origin: PlaybackOrigin = PlaybackOrigin.LIBRARY,
        originId: Long? = null,
        originPath: String? = null,
        sourceName: String = DEFAULT_SOURCE_NAME
    ) {
        playTracks(
            tracks = tracks,
            startIndex = 0,
            enableShuffle = true,
            origin = origin,
            originId = originId,
            originPath = originPath,
            sourceName = sourceName
        )
    }

    /**
     * Reemplaza la cola actual por [newTracks] manteniendo la canción actual en reproducción
     * y sin perder su posición. Si la canción actual no está en la nueva lista, no cambia nada.
     *
     * Cuando la cola del reproductor contiene la canción actual (caso normal tras reproducir
     * desde una lista filtrada), solo se reemplazan las canciones anteriores y posteriores a
     * ella, de modo que el elemento en reproducción no se recarga ni se interrumpe.
     */
    fun replaceQueueKeepingCurrent(newTracks: List<Track>) {
        if (newTracks.isEmpty()) return

        val current = _currentTrack.value ?: return
        val newIndex = newTracks.indexOfFirst { track -> track.id == current.id }
        // Si la canción actual no está en la nueva lista, se mantiene la cola actual
        if (newIndex == -1) return

        val mediaController = controller ?: return
        val oldIndex = mediaController.currentMediaItemIndex
        val oldCount = mediaController.mediaItemCount
        val currentMediaId = mediaController.currentMediaItem?.mediaId
        val canReplaceInPlace = currentMediaId == current.id.toString() &&
            oldIndex in 0 until oldCount

        knownTracksById = newTracks.associateBy { track -> track.id }

        if (canReplaceInPlace) {
            val newPrefix = newTracks.take(newIndex).map { track -> track.toMediaItem() }
            val newSuffix = newTracks.drop(newIndex + 1).map { track -> track.toMediaItem() }
            val oldSuffixCount = oldCount - oldIndex - 1

            // Reemplaza el prefijo y el sufijo alrededor de la canción actual sin tocarla
            mediaController.replaceMediaItems(0, oldIndex, newPrefix)
            mediaController.replaceMediaItems(
                newIndex + 1,
                newIndex + 1 + oldSuffixCount,
                newSuffix
            )
        } else {
            // Respaldo: reconstruye la cola con la canción actual y su posición actual
            val position = mediaController.currentPosition.coerceAtLeast(0L)
            mediaController.setMediaItems(
                newTracks.map { track -> track.toMediaItem() },
                newIndex,
                position
            )
            mediaController.prepare()
            mediaController.play()
        }
    }

    /**
     * Elimina de la cola la canción en [index]. No se permite quitar la canción actual
     * (la cola debe conservar siempre la pista en reproducción).
     */
    fun removeFromQueue(index: Int) {
        val mediaController = controller ?: return
        if (index !in 0 until mediaController.mediaItemCount) return
        if (index == mediaController.currentMediaItemIndex) return
        mediaController.removeMediaItems(index, index + 1)
    }

    /**
     * Limpia la cola dejando solo la canción actual, conservando su posición de reproducción
     * y su estado (si estaba sonando, sigue sonando).
     */
    fun clearQueue() {
        val mediaController = controller ?: return
        val currentIndex = mediaController.currentMediaItemIndex
        if (currentIndex !in 0 until mediaController.mediaItemCount) return
        if (mediaController.mediaItemCount <= 1) return

        val currentItem = mediaController.getMediaItemAt(currentIndex)
        val position = mediaController.currentPosition.coerceAtLeast(0L)
        val shouldKeepPlaying = mediaController.playWhenReady || mediaController.isPlaying

        _currentTrack.value?.let { current -> _queue.value = listOf(current) }
        _currentIndex.value = 0

        mediaController.setMediaItems(listOf(currentItem), 0, position)
        mediaController.prepare()
        if (shouldKeepPlaying) {
            mediaController.play()
        }
    }

    /**
     * Mueve la canción de [fromIndex] a [toIndex] dentro de la cola. No se permite mover la
     * canción actual ni colocar otra canción en su posición.
     */
    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val mediaController = controller ?: return
        val count = mediaController.mediaItemCount
        if (fromIndex !in 0 until count || toIndex !in 0 until count) return
        if (fromIndex == toIndex) return
        val current = mediaController.currentMediaItemIndex
        if (fromIndex == current || toIndex == current) return
        mediaController.moveMediaItems(fromIndex, fromIndex + 1, toIndex)
    }

    /** Salta a la canción en [index] de la cola y la reproduce. */
    fun playFromQueue(index: Int) {
        val mediaController = controller ?: return
        if (index !in 0 until mediaController.mediaItemCount) return
        mediaController.seekTo(index, 0L)
        mediaController.play()
        resumeIfIdle(mediaController)
    }

    /**
     * Reconstruye [_queue] y [_currentIndex] a partir de la timeline del MediaController.
     * Usa la caché de pistas conocidas y, si alguna no está cacheada, la pide al repositorio.
     */
    private fun syncQueueFromController() {
        val mediaController = controller ?: return
        val itemCount = mediaController.mediaItemCount
        _currentIndex.value = mediaController.currentMediaItemIndex.coerceAtLeast(0)

        queueSyncJob?.cancel()
        if (itemCount == 0) {
            _queue.value = emptyList()
            queueSyncJob = null
            return
        }

        val items = (0 until itemCount).map { index -> mediaController.getMediaItemAt(index) }
        queueSyncJob = viewModelScope.launch {
            val rebuilt = mutableListOf<Track>()
            val resolved = mutableMapOf<Long, Track>()
            for (item in items) {
                val trackId = item.mediaId.toLongOrNull() ?: continue
                val track = knownTracksById[trackId]
                    ?: resolved[trackId]
                    ?: repository.getTrackById(trackId)
                    ?: item.toFallbackTrack(trackId)
                resolved[trackId] = track
                rebuilt += track
            }
            if (resolved.isNotEmpty()) {
                knownTracksById = knownTracksById + resolved
            }
            _queue.value = rebuilt
            // El índice pudo cambiar mientras se resolvían las pistas
            controller?.let { current ->
                _currentIndex.value = current.currentMediaItemIndex.coerceAtLeast(0)
            }
            queueSyncJob = null
        }
    }

    /** Convierte las pistas a MediaItem, arranca el servicio y comienza la reproducción. */
    private fun applyQueue(mediaController: MediaController, tracks: List<Track>, startIndex: Int) {
        appContext?.let { context ->
            // El servicio pasa a primer plano justo cuando empieza la reproducción;
            // Media3 llamará a startForeground al reproducirse la primera pista.
            // Si el sistema bloquea el arranque (app en segundo plano), no debe romper la app.
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, PlaybackService::class.java)
                )
            } catch (error: IllegalStateException) {
                Log.w(TAG, "No se pudo iniciar PlaybackService en primer plano", error)
            }
        }

        mediaController.setMediaItems(
            tracks.map { track -> track.toMediaItem() },
            startIndex,
            0L
        )
        mediaController.prepare()
        mediaController.play()
    }

    /**
     * Gestiona un error de reproducción: muestra un mensaje amigable y, si hay más
     * canciones en la cola, salta automáticamente a la siguiente tras 2 segundos.
     */
    private fun handlePlaybackError(errorCodeName: String, rawMessage: String?) {
        val friendlyMessage = friendlyPlaybackMessage(errorCodeName, rawMessage)
        Log.w(TAG, "Error de reproducción ($errorCodeName): ${rawMessage.orEmpty()}")

        val mediaController = controller
        val failingMediaId = mediaController?.currentMediaItem?.mediaId
        val hasNextTrack = (mediaController?.mediaItemCount ?: 0) > 1

        _playbackError.value = if (hasNextTrack) {
            "$friendlyMessage. Saltando a la siguiente canción..."
        } else {
            friendlyMessage
        }

        // Programa el salto a la siguiente canción 2 segundos después del error
        errorSkipJob?.cancel()
        errorSkipJob = null
        if (hasNextTrack && mediaController != null) {
            errorSkipJob = viewModelScope.launch {
                delay(ERROR_SKIP_DELAY_MS)
                val currentController = controller
                // Solo salta si el reproductor sigue en la pista que falló
                if (currentController != null &&
                    currentController.currentMediaItem?.mediaId == failingMediaId
                ) {
                    clearError()
                    next()
                }
            }
        }
    }

    /** Tras un error el reproductor queda en STATE_IDLE; hay que prepararlo de nuevo. */
    private fun resumeIfIdle(mediaController: MediaController) {
        if (mediaController.currentMediaItem != null &&
            mediaController.playbackState == Player.STATE_IDLE
        ) {
            mediaController.prepare()
            mediaController.play()
        }
    }

    /**
     * Vigila la posición de la pista actual y, cuando faltan [FADE_OUT_WINDOW_MS] para el
     * final, inicia el fade out. Solo actúa con la transición suave activada.
     */
    private fun monitorTrackEnd() {
        if (!_smoothTransitionEnabled.value) return
        val mediaController = controller ?: return
        if (fadePhase != FadePhase.NONE) return

        fadeJob?.cancel()
        fadePhase = FadePhase.MONITORING
        fadeJob = viewModelScope.launch {
            while (mediaController.isPlaying &&
                _smoothTransitionEnabled.value &&
                fadePhase == FadePhase.MONITORING
            ) {
                val duration = mediaController.duration
                val position = mediaController.currentPosition
                if (duration != C.TIME_UNSET && duration > 0L &&
                    duration - position <= FADE_OUT_WINDOW_MS
                ) {
                    fadePhase = FadePhase.FADING_OUT
                    fadeTargetVolume = _volume.value.coerceIn(0f, 1f)
                    Log.d(TAG, "Transición suave: fade out (restan ${duration - position} ms)")
                    performFadeOut(mediaController)
                    return@launch
                }
                delay(FADE_MONITOR_INTERVAL_MS)
            }
            if (fadePhase == FadePhase.MONITORING) {
                fadePhase = FadePhase.NONE
            }
        }
    }

    /** Baja gradualmente el volumen del controlador hasta 0 durante el final de la pista. */
    private suspend fun performFadeOut(mediaController: MediaController) {
        val steps = FADE_STEPS
        val volumeStep = mediaController.volume.coerceIn(0f, 1f) / steps
        for (i in 1..steps) {
            if (fadePhase != FadePhase.FADING_OUT || controller !== mediaController) break
            mediaController.volume = (mediaController.volume - volumeStep).coerceAtLeast(0f)
            delay(FADE_STEP_DELAY_MS)
        }
        if (fadePhase == FadePhase.FADING_OUT && controller === mediaController) {
            mediaController.volume = 0f
            fadePhase = FadePhase.FADED_OUT
        }
    }

    /**
     * Sube gradualmente el volumen desde 0 hasta el 100 % (1.0f) al comenzar la siguiente
     * canción, para que la transición suave sea consistente con el volumen por defecto.
     */
    private fun startFadeIn() {
        val mediaController = controller ?: return
        fadeJob?.cancel()
        fadeJob = null
        fadeInJob?.cancel()
        fadeInJob = null

        // Volumen objetivo del fade in: 1.0f (100 %), igual que el volumen por defecto
        val targetVolume = DEFAULT_VOLUME
        mediaController.volume = 0f
        fadePhase = FadePhase.FADING_IN
        Log.d(TAG, "Transición suave: fade in hacia volumen $targetVolume")
        fadeInJob = viewModelScope.launch {
            val steps = FADE_STEPS
            val volumeStep = targetVolume / steps
            for (i in 1..steps) {
                if (controller !== mediaController) break
                mediaController.volume = (mediaController.volume + volumeStep)
                    .coerceAtMost(targetVolume)
                delay(FADE_STEP_DELAY_MS)
            }
            val finished = controller === mediaController && fadePhase == FadePhase.FADING_IN
            if (finished) {
                mediaController.volume = targetVolume
                _volume.value = targetVolume
                fadePhase = FadePhase.NONE
                fadeTargetVolume = null
                Log.d(TAG, "Transición suave: fade in completado (volumen $targetVolume)")
                // Seguir vigilando el final de la nueva pista para el próximo fade out
                if (_smoothTransitionEnabled.value && mediaController.isPlaying) {
                    monitorTrackEnd()
                }
            }
        }
    }

    /** Restaura el volumen elegido por el usuario si había un fade en curso. */
    private fun restoreVolumeAfterFade() {
        fadeJob?.cancel()
        fadeJob = null
        fadeInJob?.cancel()
        fadeInJob = null
        val target = fadeTargetVolume
        if (target != null) {
            val clamped = target.coerceIn(0f, 1f)
            controller?.volume = clamped
            _volume.value = clamped
        }
        fadePhase = FadePhase.NONE
        fadeTargetVolume = null
    }

    /** Cancela cualquier fade en curso al desactivar la transición suave y restaura el volumen. */
    private fun cancelFadeAndRestoreVolume() {
        fadeJob?.cancel()
        fadeJob = null
        fadeInJob?.cancel()
        fadeInJob = null
        if (isFadeActive) {
            val target = (fadeTargetVolume ?: _volume.value).coerceIn(0f, 1f)
            controller?.volume = target
            _volume.value = target
        }
        fadePhase = FadePhase.NONE
        fadeTargetVolume = null
    }

    /** Sincroniza los StateFlow con el estado actual del reproductor. */
    private fun refreshState(player: Player) {
        _isPlaying.value = player.isPlaying
        // Durante un fade el volumen del controlador es solo la envolvente temporal: el
        // volumen visible (y objetivo) sigue siendo el elegido por el usuario
        if (!isFadeActive) {
            _volume.value = player.volume.coerceIn(0f, 1f)
        }
        _shuffleEnabled.value = player.shuffleModeEnabled
        _repeatMode.value = player.repeatMode.toRepeatMode()
        _currentIndex.value = player.currentMediaItemIndex.coerceAtLeast(0)

        val currentItem = player.currentMediaItem
        if (currentItem == null) {
            updateCurrentTrack(null)
            _currentPosition.value = 0L
            _duration.value = 0L
            return
        }

        val total = player.duration
        val validDuration = if (total != C.TIME_UNSET && total > 0L) total else 0L
        if (validDuration > 0L) {
            _duration.value = validDuration
        }
        _currentPosition.value = player.currentPosition.coerceAtLeast(0L)
        updateCurrentTrack(currentItem.toTrackOrNull(validDuration))
    }

    /**
     * Actualiza la pista actual y, si cambia la pista (o su carátula), extrae en segundo
     * plano su paleta de colores para animar el skin del reproductor.
     */
    private fun updateCurrentTrack(track: Track?) {
        _currentTrack.value = track

        val key = track?.let { "${it.id}|${it.artworkUri}|${it.artist}" }
        if (key == paletteTrackKey) return
        paletteTrackKey = key

        paletteJob?.cancel()
        paletteJob = null

        if (track == null) {
            _dynamicColors.value = null
            return
        }

        paletteJob = viewModelScope.launch {
            _dynamicColors.value = PaletteExtractor.extractColors(track.artworkUri, track.artist)
        }
    }

    /** Convierte una pista de dominio en un MediaItem con metadatos para la notificación. */
    private fun Track.toMediaItem(): MediaItem =
        MediaItem.Builder()
            .setMediaId(id.toString())
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setAlbumTitle(album)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .build()
            )
            .build()

    /** Reconstruye la pista actual a partir del MediaItem que reproduce el controlador. */
    private fun MediaItem.toTrackOrNull(durationMs: Long): Track? {
        val trackId = mediaId.toLongOrNull() ?: return null

        val cached = knownTracksById[trackId]
        if (cached != null) {
            return if (durationMs > 0L) cached.copy(duration = durationMs) else cached
        }

        return toFallbackTrack(trackId, durationMs)
    }

    /** Pista de respaldo con los metadatos del MediaItem cuando no está en la caché ni en Room. */
    private fun MediaItem.toFallbackTrack(trackId: Long, durationMs: Long = 0L): Track =
        Track(
            id = trackId,
            title = mediaMetadata.title?.toString().orEmpty().ifBlank { UNKNOWN_TITLE },
            artist = mediaMetadata.artist?.toString().orEmpty().ifBlank { UNKNOWN_ARTIST },
            album = mediaMetadata.albumTitle?.toString().orEmpty().ifBlank { UNKNOWN_ALBUM },
            duration = durationMs,
            uri = localConfiguration?.uri?.toString().orEmpty()
        )

    /** Incluye el mensaje de la excepción y la cadena de causas para clasificar el error. */
    private fun PlaybackException.toRawErrorMessage(): String = buildString {
        append(errorCodeName)
        message?.let { append(' ').append(it) }
        var currentCause: Throwable? = cause
        while (currentCause != null) {
            currentCause.message?.let { append(' ').append(it) }
            currentCause = currentCause.cause
        }
    }

    override fun onCleared() {
        disconnect()
        super.onCleared()
    }

    private companion object {
        const val TAG = "PlayerViewModel"
        const val DEFAULT_SOURCE_NAME = "Mi biblioteca"
        // Volumen por defecto del reproductor y objetivo del fade in: 1.0f = 100 %
        const val DEFAULT_VOLUME = 1.0f
        const val ERROR_SKIP_DELAY_MS = 2_000L
        const val AUTO_FLOW_LIMIT = 25
        // Transición suave: ventana final vigilada, pasos y duración de cada paso del fade
        const val FADE_OUT_WINDOW_MS = 3_000L
        const val FADE_MONITOR_INTERVAL_MS = 250L
        const val FADE_STEPS = 10
        const val FADE_STEP_DELAY_MS = 300L
        const val UNKNOWN_TITLE = "Sin título"
        const val UNKNOWN_ARTIST = "Artista desconocido"
        const val UNKNOWN_ALBUM = "Álbum desconocido"
    }
}

/** Fábrica para construir [PlayerViewModel] con los repositorios de música y listas. */
class PlayerViewModelFactory(
    private val repository: MusicRepository,
    private val playlistRepository: PlaylistRepository,
    private val flowRepository: FlowRepository
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(PlayerViewModel::class.java)) {
            return PlayerViewModel(repository, playlistRepository, flowRepository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}

/** Nombre de fuente por defecto para cada origen si no se proporciona uno legible. */
private fun defaultSourceName(origin: PlaybackOrigin): String = when (origin) {
    PlaybackOrigin.LIBRARY -> "Mi biblioteca"
    PlaybackOrigin.PLAYLIST -> "Lista de reproducción"
    PlaybackOrigin.FOLDER -> "Carpeta"
    PlaybackOrigin.FAVORITES -> "Favoritos"
}

/** Convierte el código de repetición de Media3 en un [RepeatMode] de Fluxo. */
private fun Int.toRepeatMode(): RepeatMode = when (this) {
    Player.REPEAT_MODE_ONE -> RepeatMode.ONE
    Player.REPEAT_MODE_ALL -> RepeatMode.ALL
    else -> RepeatMode.OFF
}

/**
 * Traduce un error técnico de Media3 a un mensaje amigable para el usuario.
 *
 * - SOURCE / IO -> archivo no encontrado o corrupto.
 * - DECODER / FORMAT -> formato no soportado.
 * - Cualquier otro -> error genérico de reproducción.
 */
internal fun friendlyPlaybackMessage(errorCodeName: String, rawMessage: String?): String {
    val technicalText = "$errorCodeName ${rawMessage.orEmpty()}".uppercase(Locale.ROOT)
    val mentionsSource = technicalText.contains("SOURCE") && !technicalText.contains("RESOURCE")
    val mentionsIo = IO_TOKEN_PATTERN.containsMatchIn(technicalText)
    return when {
        mentionsSource || mentionsIo ->
            "Archivo no encontrado o corrupto"
        technicalText.contains("DECODER") || technicalText.contains("FORMAT") ->
            "Formato no soportado"
        else -> "Error al reproducir"
    }
}

// "IO" como palabra o token (IO, ERROR_CODE_IO_*), sin confundirlo con "EXCEPTION"
private val IO_TOKEN_PATTERN = Regex("(^|[^A-Z])IO([^A-Z]|$)")
