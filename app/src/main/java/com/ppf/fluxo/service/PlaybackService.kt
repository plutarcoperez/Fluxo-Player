package com.ppf.fluxo.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.ppf.fluxo.MainActivity
import com.ppf.fluxo.R
import com.ppf.fluxo.data.local.FluxoDatabase
import com.ppf.fluxo.data.local.PlaylistWithCount
import com.ppf.fluxo.data.local.TrackEntity
import com.ppf.fluxo.data.local.toEntity
import com.ppf.fluxo.data.preferences.FlowPreferences
import com.ppf.fluxo.data.repository.FlowRepositoryImpl
import com.ppf.fluxo.domain.model.TimeMoment
import com.ppf.fluxo.util.ContentUriResolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/** Error de reproducción detectado por [PlaybackService]. */
data class PlaybackFailure(
    val errorCodeName: String,
    val message: String?,
    val mediaId: String?
)

/**
 * Servicio de reproducción de Fluxo basado en Media3 (`MediaLibraryService`).
 *
 * Mantiene el reproductor y la sesión multimedia; Media3 se encarga de la notificación
 * con controles y de pasar el servicio a primer plano cuando hay reproducción activa.
 * También expone la biblioteca local a Android Auto mediante el árbol de navegación
 * de [MediaLibrarySession.Callback].
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {

    private lateinit var player: ExoPlayer
    private var mediaSession: MediaLibrarySession? = null

    // Ámbito para resolver consultas de la biblioteca (Room) para Android Auto
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Comandos de reproducción expuestos a los controladores (incluido Android Auto):
     * todos los comandos disponibles más, explícitamente, los de saltar a la siguiente/anterior
     * canción. Media3 construye el PlaybackState con estas acciones (ACTION_SKIP_TO_NEXT y
     * ACTION_SKIP_TO_PREVIOUS) para que los botones de la sesión/Android Auto estén habilitados.
     */
    private val availablePlayerCommands: Player.Commands = Player.Commands.Builder()
        .addAllCommands()
        .add(Player.COMMAND_SEEK_TO_NEXT)
        .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
        .add(Player.COMMAND_SEEK_TO_PREVIOUS)
        .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        .build()

    // Comando personalizado para activar el Modo Flow desde Android Auto
    private val dameFlowCommand = SessionCommand(CUSTOM_COMMAND_DAME_FLOW, Bundle.EMPTY)

    // Botón que Android Auto mostrará en los controles de la sesión
    private val dameFlowButton = CommandButton.Builder(CommandButton.ICON_UNDEFINED)
        .setSessionCommand(dameFlowCommand)
        .setDisplayName("Dame Flow")
        .setCustomIconResId(R.drawable.ic_flow)
        .build()

    // Comandos de sesión/biblioteca + comando personalizado Dame Flow
    private val availableSessionCommands =
        MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
            .add(dameFlowCommand)
            .build()

    // Repositorio del Modo Flow para generar la cola desde el servicio (sin Hilt)
    private val flowRepository: FlowRepositoryImpl by lazy {
        FlowRepositoryImpl(
            FluxoDatabase.getInstance(applicationContext).trackDao(),
            FlowPreferences(applicationContext)
        )
    }

    // Loguea y notifica los errores del reproductor; PlayerViewModel coordina el salto
    private val playbackErrorListener = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            val mediaItem = player.currentMediaItem
            val title = mediaItem?.mediaMetadata?.title?.toString().orEmpty()
                .ifBlank { "canción desconocida" }
            Log.e(
                TAG,
                "Error al reproducir \"$title\" (${error.errorCodeName}): ${error.message}",
                error
            )
            _playbackErrors.tryEmit(
                PlaybackFailure(
                    errorCodeName = error.errorCodeName,
                    message = error.message,
                    mediaId = mediaItem?.mediaId
                )
            )
        }
    }

    override fun onCreate() {
        super.onCreate()

        // Canal de notificación con importancia baja para los controles de reproducción
        createNotificationChannel()

        // Usa el canal de Fluxo y el icono monocromático en la notificación de Media3
        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(PLAYBACK_CHANNEL_ID)
            .setChannelName(R.string.playback_channel_name)
            .build()
            .also { provider -> provider.setSmallIcon(R.drawable.ic_notification) }
        setMediaNotificationProvider(notificationProvider)

        // Reproductor local de ExoPlayer
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(AudioAttributes.DEFAULT, /* handleAudioFocus= */ true)
            .build()
            .apply {
                // La repetición arranca desactivada; el usuario la controla desde el reproductor
                repeatMode = Player.REPEAT_MODE_OFF
            }
        player.addListener(playbackErrorListener)

        mediaSession = MediaLibrarySession.Builder(this, player, createSessionCallback())
            .setSessionActivity(createSessionActivityPendingIntent())
            .setCustomLayout(listOf(dameFlowButton))
            .setMediaButtonPreferences(listOf(dameFlowButton))
            .build()

        instance = this
    }

    /** Callback de la sesión de biblioteca: árbol de navegación para Android Auto. */
    private fun createSessionCallback(): MediaLibrarySession.Callback =
        object : MediaLibrarySession.Callback {

            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo
            ): MediaSession.ConnectionResult {
                // Expone explícitamente todos los comandos de sesión/biblioteca y de
                // reproducción (incluidos siguiente y anterior) para que Android Auto, la
                // notificación y el resto de controles muestren los botones de navegación.
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                    .setAvailableSessionCommands(availableSessionCommands)
                    .setAvailablePlayerCommands(availablePlayerCommands)
                    .setCustomLayout(listOf(dameFlowButton))
                    .setMediaButtonPreferences(listOf(dameFlowButton))
                    .build()
            }

            /**
             * Autoriza explícitamente los comandos de salto pedidos por los controladores
             * (Android Auto, notificación, MediaController, etc.). En Media3 los saltos se
             * ejecutan en el reproductor de la sesión tras devolver RESULT_SUCCESS.
             */
            override fun onPlayerCommandRequest(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                @Player.Command playerCommand: Int
            ): Int {
                when (playerCommand) {
                    Player.COMMAND_SEEK_TO_NEXT,
                    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    Player.COMMAND_SEEK_TO_PREVIOUS,
                    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> {
                        Log.d(TAG, "Salto de pista permitido para ${controller.packageName}")
                    }
                }
                return SessionResult.RESULT_SUCCESS
            }

            /**
             * Equivalente a onSkipToNext/onSkipToPrevious para eventos de botón multimedia
             * (Bluetooth, auriculares, volante o Android Auto): ejecuta el salto directamente
             * sobre el ExoPlayer de la sesión.
             */
            override fun onMediaButtonEvent(
                session: MediaSession,
                controllerInfo: MediaSession.ControllerInfo,
                intent: Intent
            ): Boolean {
                if (intent.action != Intent.ACTION_MEDIA_BUTTON) return false
                @Suppress("DEPRECATION")
                val keyEvent = intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT) as? KeyEvent
                    ?: return false
                if (keyEvent.action != KeyEvent.ACTION_DOWN) return false
                return when (keyEvent.keyCode) {
                    KeyEvent.KEYCODE_MEDIA_NEXT -> {
                        Log.d(TAG, "Botón multimedia NEXT: saltando a la siguiente canción")
                        player.seekToNextMediaItem()
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                        Log.d(TAG, "Botón multimedia PREVIOUS: saltando a la anterior canción")
                        player.seekToPreviousMediaItem()
                        true
                    }
                    else -> false
                }
            }

            /**
             * Maneja el botón personalizado "Dame Flow" pulsado desde Android Auto:
             * genera la cola del Modo Flow del momento actual y la reproduce.
             */
            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle
            ): ListenableFuture<SessionResult> {
                if (customCommand.customAction == CUSTOM_COMMAND_DAME_FLOW) {
                    Log.d(TAG, "Comando Dame Flow recibido de ${controller.packageName}")
                    return coroutineFuture { activateFlowMode() }
                }
                return Futures.immediateFuture(
                    SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED)
                )
            }

            override fun onGetLibraryRoot(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<MediaItem>> {
                // Nodo raíz "Biblioteca Fluxo"
                val rootItem = containerItem(
                    mediaId = ROOT_ID,
                    title = ROOT_TITLE,
                    mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
                )
                return Futures.immediateFuture(LibraryResult.ofItem(rootItem, params))
            }

            override fun onGetItem(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                mediaId: String
            ): ListenableFuture<LibraryResult<MediaItem>> = when {
                mediaId == ROOT_ID -> immediateItem(
                    containerItem(ROOT_ID, ROOT_TITLE, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                )

                mediaId == PLAYLISTS_ID -> immediateItem(
                    containerItem(
                        mediaId = PLAYLISTS_ID,
                        title = "Listas de reproducción",
                        mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS,
                        iconUri = playlistIconUri()
                    )
                )

                mediaId == FAVORITES_ID -> immediateItem(
                    containerItem(
                        mediaId = FAVORITES_ID,
                        title = "Favoritos",
                        mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST,
                        iconUri = favoriteIconUri()
                    )
                )

                mediaId == FOLDERS_ID -> immediateItem(
                    containerItem(
                        mediaId = FOLDERS_ID,
                        title = "Carpetas",
                        mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
                        iconUri = folderIconUri()
                    )
                )

                mediaId.startsWith(PLAYLIST_PREFIX) -> coroutineFuture {
                    val playlistId = mediaId.removePrefix(PLAYLIST_PREFIX).toLongOrNull()
                    val playlist = if (playlistId != null) {
                        loadPlaylists().firstOrNull { row -> row.playlist.id == playlistId }
                    } else {
                        null
                    }
                    if (playlist != null) {
                        LibraryResult.ofItem(
                            containerItem(
                                mediaId = mediaId,
                                title = playlist.playlist.name,
                                mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST,
                                iconUri = playlistIconUri()
                            ),
                            null
                        )
                    } else {
                        LibraryResult.ofError<MediaItem>(LibraryResult.RESULT_ERROR_BAD_VALUE)
                    }
                }

                mediaId.startsWith(FOLDER_PREFIX) -> immediateItem(
                    containerItem(
                        mediaId = mediaId,
                        title = folderTitle(mediaId.removePrefix(FOLDER_PREFIX)),
                        mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
                        iconUri = folderIconUri()
                    )
                )

                mediaId == SONGS_ID -> immediateItem(
                    containerItem(SONGS_ID, "Todas las canciones", MediaMetadata.MEDIA_TYPE_PLAYLIST)
                )

                mediaId == ARTISTS_ID -> immediateItem(
                    containerItem(ARTISTS_ID, "Artistas", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                )

                mediaId == ALBUMS_ID -> immediateItem(
                    containerItem(ALBUMS_ID, "Álbumes", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                )

                mediaId.startsWith(ARTIST_PREFIX) -> immediateItem(
                    containerItem(
                        mediaId = mediaId,
                        title = mediaId.removePrefix(ARTIST_PREFIX),
                        mediaType = MediaMetadata.MEDIA_TYPE_ARTIST
                    )
                )

                mediaId.startsWith(ALBUM_PREFIX) -> immediateItem(
                    containerItem(
                        mediaId = mediaId,
                        title = mediaId.removePrefix(ALBUM_PREFIX),
                        mediaType = MediaMetadata.MEDIA_TYPE_ALBUM
                    )
                )

                else -> coroutineFuture {
                    val trackId = mediaId.toLongOrNull()
                    val track = if (trackId != null) {
                        loadTracks().firstOrNull { it.id == trackId }
                    } else {
                        null
                    }
                    if (track != null) {
                        LibraryResult.ofItem(track.toAutoMediaItem(), null)
                    } else {
                        LibraryResult.ofError<MediaItem>(LibraryResult.RESULT_ERROR_BAD_VALUE)
                    }
                }
            }

            override fun onGetChildren(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                parentId: String,
                page: Int,
                pageSize: Int,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = when (parentId) {
                ROOT_ID -> Futures.immediateFuture(LibraryResult.ofItemList(rootChildren(), params))

                PLAYLISTS_ID -> coroutineFuture {
                    val items = loadPlaylists().map { row ->
                        containerItem(
                            mediaId = PLAYLIST_PREFIX + row.playlist.id,
                            title = row.playlist.name,
                            mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST,
                            iconUri = playlistIconUri()
                        )
                    }
                    LibraryResult.ofItemList(pageSlice(items, page, pageSize), params)
                }

                FAVORITES_ID -> coroutineFuture {
                    val items = loadFavoriteTracks().map { track -> track.toAutoMediaItem() }
                    LibraryResult.ofItemList(pageSlice(items, page, pageSize), params)
                }

                FOLDERS_ID -> coroutineFuture {
                    val items = rootFoldersFromTracks(loadTracks()).map { folderPath ->
                        folderContainerItem(folderPath)
                    }
                    LibraryResult.ofItemList(pageSlice(items, page, pageSize), params)
                }

                SONGS_ID -> coroutineFuture {
                    val items = loadTracks().map { track -> track.toAutoMediaItem() }
                    LibraryResult.ofItemList(pageSlice(items, page, pageSize), params)
                }

                ARTISTS_ID -> coroutineFuture {
                    val items = loadTracks()
                        .map { track -> track.artist }
                        .distinct()
                        .sortedBy { artist -> artist.lowercase(Locale.ROOT) }
                        .map { artist ->
                            containerItem(
                                mediaId = ARTIST_PREFIX + artist,
                                title = artist,
                                mediaType = MediaMetadata.MEDIA_TYPE_ARTIST
                            )
                        }
                    LibraryResult.ofItemList(pageSlice(items, page, pageSize), params)
                }

                ALBUMS_ID -> coroutineFuture {
                    val items = loadTracks()
                        .map { track -> track.album }
                        .distinct()
                        .sortedBy { album -> album.lowercase(Locale.ROOT) }
                        .map { album ->
                            containerItem(
                                mediaId = ALBUM_PREFIX + album,
                                title = album,
                                mediaType = MediaMetadata.MEDIA_TYPE_ALBUM
                            )
                        }
                    LibraryResult.ofItemList(pageSlice(items, page, pageSize), params)
                }

                else -> when {
                    parentId.startsWith(ARTIST_PREFIX) -> coroutineFuture {
                        val artist = parentId.removePrefix(ARTIST_PREFIX)
                        val items = loadTracks()
                            .filter { track -> track.artist == artist }
                            .map { track -> track.toAutoMediaItem() }
                        LibraryResult.ofItemList(pageSlice(items, page, pageSize), params)
                    }

                    parentId.startsWith(ALBUM_PREFIX) -> coroutineFuture {
                        val album = parentId.removePrefix(ALBUM_PREFIX)
                        val items = loadTracks()
                            .filter { track -> track.album == album }
                            .map { track -> track.toAutoMediaItem() }
                        LibraryResult.ofItemList(pageSlice(items, page, pageSize), params)
                    }

                    parentId.startsWith(PLAYLIST_PREFIX) -> coroutineFuture {
                        val playlistId = parentId.removePrefix(PLAYLIST_PREFIX).toLongOrNull()
                        val items = if (playlistId != null) {
                            loadPlaylistTracks(playlistId).map { track -> track.toAutoMediaItem() }
                        } else {
                            emptyList()
                        }
                        LibraryResult.ofItemList(pageSlice(items, page, pageSize), params)
                    }

                    parentId.startsWith(FOLDER_PREFIX) -> coroutineFuture {
                        val folderPath = normalizeFolderPath(parentId.removePrefix(FOLDER_PREFIX))
                        val allTracks = loadTracks()
                        val subfolders = directSubfolders(folderPath, allTracks)
                            .map { childPath -> folderContainerItem(childPath) }
                        val tracksHere = allTracks
                            .filter { track -> track.parentDirectory() == folderPath }
                            .map { track -> track.toAutoMediaItem() }
                        val items = subfolders + tracksHere
                        LibraryResult.ofItemList(pageSlice(items, page, pageSize), params)
                    }

                    else -> Futures.immediateFuture(
                        LibraryResult.ofItemList(ImmutableList.of(), params)
                    )
                }
            }
        }

    /** Hijos principales de la raíz: listas, favoritos, carpetas y vistas de la biblioteca. */
    private fun rootChildren(): ImmutableList<MediaItem> = ImmutableList.of(
        containerItem(
            mediaId = PLAYLISTS_ID,
            title = "Listas de reproducción",
            mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS,
            iconUri = playlistIconUri()
        ),
        containerItem(
            mediaId = FAVORITES_ID,
            title = "Favoritos",
            mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST,
            iconUri = favoriteIconUri()
        ),
        containerItem(
            mediaId = FOLDERS_ID,
            title = "Carpetas",
            mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
            iconUri = folderIconUri()
        ),
        containerItem(SONGS_ID, "Todas las canciones", MediaMetadata.MEDIA_TYPE_PLAYLIST),
        containerItem(ARTISTS_ID, "Artistas", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
        containerItem(ALBUMS_ID, "Álbumes", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
    )

    /** Crea un elemento navegable (carpeta/vista) no reproducible, con icono opcional. */
    private fun containerItem(
        mediaId: String,
        title: String,
        mediaType: Int,
        iconUri: Uri? = null
    ): MediaItem =
        MediaItem.Builder()
            .setMediaId(mediaId)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setMediaType(mediaType)
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .apply { iconUri?.let { uri -> setArtworkUri(uri) } }
                    .build()
            )
            .build()

    /** URIs de recursos locales usadas como icono de las categorías en Android Auto. */
    private fun playlistIconUri(): Uri =
        ContentUriResolver.getUriForResource(this, R.drawable.ic_playlist)

    private fun favoriteIconUri(): Uri =
        ContentUriResolver.getUriForResource(this, R.drawable.ic_favorite)

    private fun folderIconUri(): Uri =
        ContentUriResolver.getUriForResource(this, R.drawable.ic_folder)

    /** Elemento navegable que representa una carpeta del almacenamiento. */
    private fun folderContainerItem(folderPath: String): MediaItem =
        containerItem(
            mediaId = FOLDER_PREFIX + folderPath,
            title = folderTitle(folderPath),
            mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
            iconUri = folderIconUri()
        )

    /** Nombre visible de una carpeta a partir de su ruta completa. */
    private fun folderTitle(folderPath: String): String =
        folderPath.trimEnd('/').substringAfterLast('/').ifBlank { folderPath }

    /** Directorio padre de la pista (cadena vacía si la ruta no tiene separador). */
    private fun TrackEntity.parentDirectory(): String {
        val lastSlash = path.lastIndexOf('/')
        return if (lastSlash > 0) path.substring(0, lastSlash) else ""
    }

    /** Normaliza una ruta de carpeta quitando barras finales (salvo la raíz "/"). */
    private fun normalizeFolderPath(folderPath: String): String {
        val trimmed = folderPath.trimEnd('/')
        return if (trimmed.isEmpty() && folderPath.startsWith("/")) "/" else trimmed
    }

    /**
     * Carpeta raíz de nivel superior para una ruta de directorio: en el almacenamiento
     * principal es el primer segmento tras `/storage/emulated/0/`; en otras unidades
     * (p. ej. tarjeta SD) es `/storage/<volumen>`.
     */
    private fun extractRootFolder(directoryPath: String): String? {
        val normalized = normalizeFolderPath(directoryPath)
        if (normalized.isBlank()) return null
        val primaryRoot = "/storage/emulated/0"
        if (normalized == primaryRoot) return primaryRoot
        if (normalized.startsWith("$primaryRoot/")) {
            val relative = normalized.removePrefix("$primaryRoot/")
            val firstSegment = relative.substringBefore('/')
            return if (firstSegment.isEmpty()) primaryRoot else "$primaryRoot/$firstSegment"
        }
        if (normalized.startsWith("/storage/")) {
            val volume = normalized.removePrefix("/storage/").substringBefore('/')
            return if (volume.isEmpty()) null else "/storage/$volume"
        }
        return null
    }

    /** Carpetas raíz (nivel superior) que contienen al menos una pista, ordenadas por nombre. */
    private fun rootFoldersFromTracks(tracks: List<TrackEntity>): List<String> =
        tracks
            .map { track -> track.parentDirectory() }
            .filter { directory -> directory.isNotBlank() }
            .mapNotNull { directory -> extractRootFolder(directory) }
            .distinct()
            .sortedBy { path -> folderTitle(path).lowercase(Locale.ROOT) }

    /** Subcarpetas directas (un nivel) de [folderPath] que contienen pistas. */
    private fun directSubfolders(folderPath: String, tracks: List<TrackEntity>): List<String> {
        val prefix = if (folderPath == "/") "/" else "$folderPath/"
        return tracks
            .map { track -> track.parentDirectory() }
            .filter { directory -> directory.startsWith(prefix) && directory.length > prefix.length }
            .map { directory -> prefix + directory.removePrefix(prefix).substringBefore('/') }
            .filter { childPath -> childPath.length > prefix.length }
            .distinct()
            .sortedBy { path -> folderTitle(path).lowercase(Locale.ROOT) }
    }

    /** Convierte una pista de Room en un MediaItem reproducible con carátula y metadatos. */
    private fun TrackEntity.toAutoMediaItem(): MediaItem =
        MediaItem.Builder()
            .setMediaId(id.toString())
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setAlbumTitle(album)
                    .setArtworkUri(artworkUri?.let(Uri::parse))
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .build()
            )
            .build()

    private fun immediateItem(item: MediaItem): ListenableFuture<LibraryResult<MediaItem>> =
        Futures.immediateFuture(LibraryResult.ofItem(item, null))

    /** Devuelve una página de la lista; si [pageSize] es 0 o negativo, devuelve todo. */
    private fun pageSlice(items: List<MediaItem>, page: Int, pageSize: Int): ImmutableList<MediaItem> {
        if (pageSize <= 0) return ImmutableList.copyOf(items)
        val safePage = page.coerceAtLeast(0)
        val fromIndex = (safePage * pageSize).coerceAtMost(items.size)
        val toIndex = (fromIndex + pageSize).coerceAtMost(items.size)
        return ImmutableList.copyOf(items.subList(fromIndex, toIndex))
    }

    /** Lee las pistas de la base de datos local (Room) fuera del hilo principal. */
    private suspend fun loadTracks(): List<TrackEntity> =
        FluxoDatabase.getInstance(applicationContext)
            .trackDao()
            .getAllTracks()
            .first()

    /** Lee las listas de reproducción con su número de canciones desde Room. */
    private suspend fun loadPlaylists(): List<PlaylistWithCount> =
        FluxoDatabase.getInstance(applicationContext)
            .playlistDao()
            .getAllPlaylists()
            .first()

    /** Lee las pistas de una lista de reproducción en su orden de inserción. */
    private suspend fun loadPlaylistTracks(playlistId: Long): List<TrackEntity> =
        FluxoDatabase.getInstance(applicationContext)
            .playlistDao()
            .getTracksInPlaylist(playlistId)
            .first()

    /**
     * Genera la cola del Modo Flow correspondiente al momento actual y la reproduce en la
     * sesión (Dame Flow invocado desde Android Auto).
     */
    private suspend fun activateFlowMode(): SessionResult {
        return try {
            val currentMoment = TimeMoment.getCurrent()
            val flowTracks = flowRepository.generateFlowQueue(
                moment = currentMoment,
                limit = FLOW_QUEUE_LIMIT
            )
            if (flowTracks.isEmpty()) {
                Log.w(TAG, "Dame Flow: no hay canciones disponibles para generar la cola")
                return SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED)
            }

            val mediaItems = flowTracks.map { track -> track.toEntity().toAutoMediaItem() }
            withContext(Dispatchers.Main.immediate) {
                player.setMediaItems(mediaItems, 0, 0L)
                player.shuffleModeEnabled = true
                player.prepare()
                player.play()
            }
            Log.d(
                TAG,
                "Dame Flow activado desde Android Auto (${currentMoment.displayName}): " +
                    "${mediaItems.size} canciones"
            )
            SessionResult(SessionResult.RESULT_SUCCESS)
        } catch (error: Exception) {
            Log.w(TAG, "No se pudo activar el Modo Flow desde Android Auto", error)
            SessionResult(SessionResult.RESULT_ERROR_UNKNOWN)
        }
    }

    /** Lee las pistas marcadas como favoritas, ordenadas por título. */
    private suspend fun loadFavoriteTracks(): List<TrackEntity> =
        FluxoDatabase.getInstance(applicationContext)
            .trackDao()
            .getFavoriteTracks()
            .first()

    /** Ejecuta un bloque suspend en segundo plano y lo envuelve en un ListenableFuture. */
    private fun <T> coroutineFuture(block: suspend () -> T): ListenableFuture<T> {
        val future = SettableFuture.create<T>()
        serviceScope.launch {
            try {
                future.set(block())
            } catch (error: Exception) {
                Log.w(TAG, "No se pudo resolver la biblioteca para Android Auto", error)
                future.setException(error)
            }
        }
        return future
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        mediaSession

    /** Expone la sesión de audio del reproductor para inicializar el ecualizador. */
    fun getAudioSessionId(): Int = if (::player.isInitialized) player.audioSessionId else 0

    override fun onDestroy() {
        serviceScope.cancel()
        mediaSession?.release()
        mediaSession = null
        player.release()
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    /** Crea el canal "playback_channel" que usa la notificación de reproducción. */
    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            PLAYBACK_CHANNEL_ID,
            getString(R.string.playback_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.playback_channel_description)
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    /** Abre la app al tocar la notificación de reproducción. */
    private fun createSessionActivityPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val PLAYBACK_CHANNEL_ID = "playback_channel"
        private const val TAG = "PlaybackService"

        /** Acción del comando personalizado "Dame Flow" para Android Auto / MediaController. */
        const val CUSTOM_COMMAND_DAME_FLOW = "com.ppf.fluxo.action.DAME_FLOW"

        // Canciones que genera el Modo Flow al activarse desde el botón de Android Auto
        private const val FLOW_QUEUE_LIMIT = 25

        // Identificadores del árbol de navegación de la biblioteca para Android Auto
        private const val ROOT_ID = "root"
        private const val ROOT_TITLE = "Fluxo"
        private const val SONGS_ID = "songs"
        private const val PLAYLISTS_ID = "playlists"
        private const val FAVORITES_ID = "favorites"
        private const val FOLDERS_ID = "folders"
        private const val ARTISTS_ID = "artists"
        private const val ALBUMS_ID = "albums"
        private const val ARTIST_PREFIX = "artist:"
        private const val ALBUM_PREFIX = "album:"
        private const val PLAYLIST_PREFIX = "playlist_"
        private const val FOLDER_PREFIX = "folder_"

        private val _playbackErrors = MutableSharedFlow<PlaybackFailure>(
            extraBufferCapacity = 8
        )

        /** Errores de reproducción emitidos por el servicio para que la UI pueda observarlos. */
        val playbackErrors: SharedFlow<PlaybackFailure> = _playbackErrors.asSharedFlow()

        @Volatile
        private var instance: PlaybackService? = null

        /** Instancia activa del servicio, si existe. */
        fun getInstance(): PlaybackService? = instance

        /** Sesión multimedia activa para que la UI pueda conectarse. */
        fun getMediaSession(): MediaSession? = instance?.mediaSession
    }
}
