package dev.anilbeesetti.nextplayer.feature.player

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.core.net.toUri
import androidx.core.util.Consumer
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import dev.anilbeesetti.nextplayer.core.common.extensions.getInitialDirectoryUri
import dev.anilbeesetti.nextplayer.core.common.extensions.getMediaContentUri
import dev.anilbeesetti.nextplayer.core.common.service.registerForSuspendActivityResult
import dev.anilbeesetti.nextplayer.core.data.playlist.M3UParser
import dev.anilbeesetti.nextplayer.core.data.repository.PlaylistRepository
import dev.anilbeesetti.nextplayer.core.data.repository.PreferencesRepository
import dev.anilbeesetti.nextplayer.core.model.HttpHeaderSanitizer
import dev.anilbeesetti.nextplayer.core.model.PlaylistItemRecord
import dev.anilbeesetti.nextplayer.core.model.PlaylistRecord
import dev.anilbeesetti.nextplayer.core.model.PlaylistType
import dev.anilbeesetti.nextplayer.core.model.StreamUriParser
import dev.anilbeesetti.nextplayer.core.ui.R as coreUiR
import dev.anilbeesetti.nextplayer.core.ui.display.ObserveAndApplyDisplayRefreshRate
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import dev.anilbeesetti.nextplayer.feature.player.extensions.OpenDocumentAtInitialUri
import dev.anilbeesetti.nextplayer.feature.player.extensions.copy
import dev.anilbeesetti.nextplayer.feature.player.extensions.uriToSubtitleConfiguration
import dev.anilbeesetti.nextplayer.feature.player.hdr.HDR_VIDEO_KEY
import dev.anilbeesetti.nextplayer.feature.player.hdr.ShizukuManager
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode
import dev.anilbeesetti.nextplayer.feature.player.service.CustomCommands
import dev.anilbeesetti.nextplayer.feature.player.service.PlayerService
import dev.anilbeesetti.nextplayer.feature.player.service.addAudioTrack
import dev.anilbeesetti.nextplayer.feature.player.service.addSubtitleTrack
import dev.anilbeesetti.nextplayer.feature.player.service.decoderServiceState
import dev.anilbeesetti.nextplayer.feature.player.service.retainPlaybackUriPermissions
import dev.anilbeesetti.nextplayer.feature.player.service.setAudioDecoderMode
import dev.anilbeesetti.nextplayer.feature.player.service.setVideoDecoderMode
import dev.anilbeesetti.nextplayer.feature.player.service.startBackgroundPlayback
import dev.anilbeesetti.nextplayer.feature.player.service.stopPlayerSession
import dev.anilbeesetti.nextplayer.feature.player.service.tryDecoderFallback
import dev.anilbeesetti.nextplayer.feature.player.state.rememberMediaController
import dev.anilbeesetti.nextplayer.feature.player.utils.PlayerApi
import dev.anilbeesetti.nextplayer.feature.player.utils.PlaylistPlaybackContract
import dev.anilbeesetti.nextplayer.feature.player.utils.apiHeaders
import dev.anilbeesetti.nextplayer.feature.player.utils.buildStreamMediaItem
import dev.anilbeesetti.nextplayer.feature.player.utils.findMatchingItem
import dev.anilbeesetti.nextplayer.feature.player.utils.isHttpAuthOrForbiddenError
import dev.anilbeesetti.nextplayer.feature.player.utils.shouldProactivelyRefreshM3U
import dev.anilbeesetti.nextplayer.feature.player.utils.toMediaQueue
import dev.anilbeesetti.nextplayer.feature.player.youtube.YoutubeErrorMapper
import dev.anilbeesetti.nextplayer.feature.player.youtube.YoutubeStreamRepository
import dev.anilbeesetti.nextplayer.feature.player.youtube.YoutubeTarget
import dev.anilbeesetti.nextplayer.feature.player.youtube.YoutubeUrlParser
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.getKoin
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import org.koin.core.parameter.parametersOf

internal fun shouldResumeExistingPlayback(
    returningFromBackground: Boolean,
    isRequestedUriCurrent: Boolean,
    hasExplicitPlaylist: Boolean,
    hasNextMediaItem: Boolean,
): Boolean = returningFromBackground ||
    (isRequestedUriCurrent && !hasExplicitPlaylist && hasNextMediaItem)

@SuppressLint("UnsafeOptInUsageError")
class PlayerActivity : ComponentActivity() {

    private val playlistRepository: PlaylistRepository by inject()
    private val preferencesRepository: PreferencesRepository by inject()
    private val m3uParser: M3UParser by lazy {
        runCatching { getKoin().getOrNull<M3UParser>() }.getOrNull()
            ?: M3UParser(
                context = applicationContext,
                ioDispatcher = Dispatchers.IO,
            )
    }
    private val youtubeStreamRepository: YoutubeStreamRepository by lazy {
        runCatching { getKoin().getOrNull<YoutubeStreamRepository>() }.getOrNull()
            ?: YoutubeStreamRepository.createDefault()
    }

    private val viewModel: PlayerViewModel by viewModel { parametersOf(playerOutput()) }
    val playerPreferences get() = viewModel.state.value.playerPreferences

    private val onWindowAttributesChangedListener =
        CopyOnWriteArrayList<Consumer<WindowManager.LayoutParams?>>()

    private var shizukuManager: ShizukuManager? = null
    private var hdrWindowActive = false
    private var hdrActivityVisible = false

    private var isPlaybackFinished = false
    private var hasPlaybackStarted = false
    private var playbackFailed = false
    private var lastDuration = C.TIME_UNSET
    private var lastPosition = C.TIME_UNSET
    private var lastMediaUri: Uri? = null
    private var lastDecoder: DecoderMode? = null
    private var playInBackground: Boolean = false
    private var isIntentNew: Boolean = true
    private var backgroundLaunchAccepted = false
    private var activityCreated = false
    private var backgroundControllerFuture: ListenableFuture<MediaController>? = null

    private var mediaController by mutableStateOf<MediaController?>(null)
    private var playerApi by mutableStateOf(PlayerApi(Intent()))
    private var playbackRequestJob: Job? = null
    private var playlistRefreshJob: Job? = null
    private val autoRefreshedPlaylistUris = mutableSetOf<String>()
    private var pendingGrantItems: List<MediaItem> = emptyList()
    private val playbackStateListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            updateHardwareHdr()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            intent.data = mediaItem?.localConfiguration?.uri
            isPlaybackFinished = false
            playbackFailed = false
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            updateKeepScreenOnFlag()
        }

        override fun onPlayerError(error: PlaybackException) {
            playbackFailed = true
            if (playerApi.suppressErrorMessage) {
                val controller = mediaController ?: return
                if (controller.hasNextMediaItem()) {
                    controller.seekToNextMediaItem()
                    controller.prepare()
                } else {
                    finishAndStopPlayerSession()
                }
                return
            }
            val playlistId = intent.playlistIdOrNull()
            val failingUri = mediaController?.currentMediaItem?.mediaId ?: intent.data?.toString()
            if (playlistId != null &&
                failingUri != null &&
                error.isHttpAuthOrForbiddenError() &&
                autoRefreshedPlaylistUris.add(failingUri)
            ) {
                triggerPlaylistErrorRecovery(
                    playlistId = playlistId,
                    failingUri = failingUri,
                    requireChangedUri = true,
                )
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
                hasPlaybackStarted = true
                if (pendingGrantItems.isNotEmpty()) {
                    runCatching {
                        retainPlaybackUriPermissions(
                            intent,
                            pendingGrantItems,
                        )
                    }
                        .onSuccess { pendingGrantItems = emptyList() }
                        .onFailure {
                            Log.w(
                                "PlayerActivity",
                                "Unable to retain playback URI permissions",
                                it,
                            )
                        }
                }
            }
            if (playbackState == Player.STATE_ENDED) {
                isPlaybackFinished = mediaController?.playbackState == Player.STATE_ENDED
                finishAndStopPlayerSession()
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM &&
                mediaController?.repeatMode == Player.REPEAT_MODE_OFF
            ) {
                isPlaybackFinished = true
                finishAndStopPlayerSession()
            }
        }
    }

    private val audioFileSuspendLauncher =
        registerForSuspendActivityResult(contract = OpenDocumentAtInitialUri())

    private val subtitleFileSuspendLauncher =
        registerForSuspendActivityResult(contract = OpenDocumentAtInitialUri())

    override fun onCreate(savedInstanceState: Bundle?) {
        val request = PlayerApi(intent)
        if (request.launchInBackground) setTheme(R.style.NextPlayer_Background)
        super.onCreate(savedInstanceState)
        if (!normalizePlayableIntent(intent) && intent.action == Intent.ACTION_SEND) {
            return
        }
        shizukuManager = ShizukuManager(applicationContext)
        activityCreated = true
        playerApi = request
        if (request.launchInBackground && intent.data == null) {
            playbackFailed = true
            finish()
            return
        }
        isIntentNew = savedInstanceState?.getBoolean(
            "isIntentNew",
            true,
        ) ?: true
        hasPlaybackStarted = savedInstanceState?.getBoolean("hasPlaybackStarted") ?: false
        playbackFailed = savedInstanceState?.getBoolean("playbackFailed") ?: false
        lastDuration = savedInstanceState?.getLong(
            "lastDuration",
            C.TIME_UNSET,
        ) ?: C.TIME_UNSET
        lastPosition = savedInstanceState?.getLong(
            "lastPosition",
            C.TIME_UNSET,
        ) ?: C.TIME_UNSET
        lastMediaUri = savedInstanceState?.getString("lastMediaUri")?.let(Uri::parse)
        lastDecoder = savedInstanceState?.getString("lastDecoder")?.let { name ->
            DecoderMode.entries.find { it.name == name }
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )

        viewModel.output = playerOutput()
        playerApi = PlayerApi(intent)
        if (playerApi.launchInBackground) {
            connectBackgroundController()
            return
        }
        setContent {
            val player = rememberMediaController(
                onBeforeRelease = ::onControllerStopped,
                onExtrasChanged = { extras ->
                    updateHardwareHdr(
                        extras.getBoolean(
                            HDR_VIDEO_KEY,
                            false,
                        ),
                    )
                    viewModel.onAction(
                        PlayerAction.UpdateDecoderServiceState(extras.decoderServiceState()),
                    )
                },
            )
            LaunchedEffect(key1 = player) {
                if (player == null || !player.isConnected) return@LaunchedEffect
                mediaController = player
                viewModel.onAction(
                    PlayerAction.UpdateDecoderServiceState(
                        player.sessionExtras.decoderServiceState(),
                    ),
                )
                if (!playerApi.launchInBackground) player.addListener(playbackStateListener)
                updateKeepScreenOnFlag()
                updateHardwareHdr()
                startPlayback()
            }

            if (!playerApi.launchInBackground) {
                val preferences by preferencesRepository.applicationPreferences
                    .collectAsStateWithLifecycle()
                ObserveAndApplyDisplayRefreshRate(refreshRate = preferences.displayRefreshRate)
                NextPlayerTheme(
                    darkTheme = true,
                    highContrastDarkTheme = preferences.useHighContrastDarkTheme,
                    appThemeColor = preferences.appThemeColor,
                ) {
                    MediaPlayerScreen(
                        viewModel = viewModel,
                        player = player,
                        api = playerApi,
                    )
                }
            }
        }
    }

    private fun connectBackgroundController() {
        val future = MediaController.Builder(
            applicationContext,
            SessionToken(
                applicationContext,
                ComponentName(
                    applicationContext,
                    PlayerService::class.java,
                ),
            ),
        ).buildAsync()
        backgroundControllerFuture = future
        lifecycleScope.launch {
            try {
                mediaController = future.await()
                startPlayback()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                playbackFailed = true
                finish()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        hdrActivityVisible = true
        updateHardwareHdr()
    }

    override fun onStop() {
        hdrActivityVisible = false
        enableHardwareHDR(false)
        super.onStop()
    }

    override fun onDestroy() {
        playlistRefreshJob?.cancel()
        mediaController?.removeListener(playbackStateListener)
        enableHardwareHDR(false)
        shizukuManager?.close()
        shizukuManager = null
        backgroundControllerFuture?.let {
            MediaController.releaseFuture(it)
            mediaController = null
        }
        backgroundControllerFuture = null
        super.onDestroy()
    }

    private fun playerOutput() = PlayerViewModel.Output(
        navigateUp = ::finishAndStopPlayerSession,
        selectSubtitle = ::selectSubtitle,
        selectAudio = ::selectAudio,
        playInBackground = {
            playInBackground = true
            finish()
        },
        setVideoDecoderMode = { mode ->
            lifecycleScope.launch { mediaController?.setVideoDecoderMode(mode = mode) }
        },
        setAudioDecoderMode = { mode ->
            lifecycleScope.launch { mediaController?.setAudioDecoderMode(mode = mode) }
        },
        tryDecoderFallback = { lifecycleScope.launch { mediaController?.tryDecoderFallback() } },
        retryYoutubePlaylistLoad = {
            val currentData = intent.data
            if (currentData != null && mediaController != null) {
                playbackRequestJob?.cancel()
                playbackRequestJob = lifecycleScope.launch {
                    playVideo(
                        uri = currentData,
                        playlistId = intent.playlistIdOrNull(),
                    )
                }
            }
        },
        refreshPlaylistAndRetry = {
            val playlistId = intent.playlistIdOrNull()
            val failingUri = mediaController?.currentMediaItem?.mediaId ?: intent.data?.toString()
            if (playlistId != null && failingUri != null && mediaController != null) {
                triggerPlaylistErrorRecovery(
                    playlistId = playlistId,
                    failingUri = failingUri,
                    requireChangedUri = false,
                )
            }
        },
    )

    private suspend fun currentMediaDirectory(): Uri? {
        val uri = mediaController?.currentMediaItem?.localConfiguration?.uri ?: return null
        return withContext(Dispatchers.IO) { getInitialDirectoryUri(fileUri = uri) }
    }

    private fun selectSubtitle() {
        lifecycleScope.launch {
            val uri = subtitleFileSuspendLauncher.launch(
                OpenDocumentAtInitialUri.Input(
                    mimeTypes = arrayOf(
                        MimeTypes.APPLICATION_SUBRIP,
                        MimeTypes.APPLICATION_TTML,
                        MimeTypes.TEXT_VTT,
                        MimeTypes.TEXT_SSA,
                        MimeTypes.BASE_TYPE_APPLICATION + "/octet-stream",
                        MimeTypes.BASE_TYPE_TEXT + "/*",
                    ),
                    initialUri = currentMediaDirectory(),
                ),
            ) ?: return@launch
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
            snapshotFlow { mediaController }.filterNotNull().first().addSubtitleTrack(uri = uri)
        }
    }

    private fun selectAudio() {
        lifecycleScope.launch {
            val uri = audioFileSuspendLauncher.launch(
                OpenDocumentAtInitialUri.Input(
                    mimeTypes = arrayOf(
                        "audio/*",
                        "application/ogg",
                    ),
                    initialUri = currentMediaDirectory(),
                ),
            ) ?: return@launch
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
                val controller = snapshotFlow { mediaController }.filterNotNull().first()
                if (!controller.addAudioTrack(uri = uri)) {
                    Toast.makeText(
                        this@PlayerActivity,
                        coreUiR.string.error_opening_audio,
                        Toast.LENGTH_LONG,
                    ).show()
                }
            } catch (_: SecurityException) {
                Toast.makeText(
                    this@PlayerActivity,
                    coreUiR.string.error_opening_audio,
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    private fun onControllerStopped() {
        enableHardwareHDR(false)
        playbackRequestJob?.cancel()
        playlistRefreshJob?.cancel()
        mediaController?.run {
            lastDuration = duration
            lastPosition = currentPosition
            lastMediaUri = currentMediaItem?.localConfiguration?.uri
            lastDecoder = sessionExtras.decoderServiceState().videoMode
            viewModel.onAction(PlayerAction.UpdatePlayWhenReady(playWhenReady))
            removeListener(playbackStateListener)
            val shouldPlayInBackground =
                playInBackground || (playerApi.sticky ?: playerPreferences.autoBackgroundPlay)
            if (subtitleFileSuspendLauncher.isAwaitingResult ||
                audioFileSuspendLauncher.isAwaitingResult ||
                !shouldPlayInBackground
            ) {
                pause()
            }
            if (isInPictureInPictureMode) {
                finish()
                if (!shouldPlayInBackground) stopPlayerSession()
            }
        }
        mediaController = null
        updateKeepScreenOnFlag()
    }

    private fun startPlayback() {
        val controller = mediaController ?: return
        if (!isIntentNew &&
            (controller.currentMediaItem == null || controller.playbackState == Player.STATE_ENDED)
        ) {
            isPlaybackFinished = true
            finishAndStopPlayerSession()
            return
        }
        val uri = intent.data ?: return

        val returningFromBackground = !isIntentNew
        val currentUri = controller.currentMediaItem?.localConfiguration?.uri
        val hasExplicitPlaylist =
            playerApi.isApiAccess || intent.hasExtra(PlayerApi.API_PLAYLIST) ||
                intent.hasExtra(PlaylistPlaybackContract.EXTRA_PLAYLIST_ID)
        isIntentNew = false

        val strippedRequestUri = StreamUriParser.stripOptions(uri.toString())
        val canonicalYoutubeUri =
            (YoutubeUrlParser.parse(strippedRequestUri) as? YoutubeTarget.Video)?.canonicalUrl
        val isRequestedUriCurrent = currentUri.toString() == strippedRequestUri ||
            controller.currentMediaItem?.mediaId == uri.toString() ||
            (
                canonicalYoutubeUri != null &&
                    controller.currentMediaItem?.mediaId == canonicalYoutubeUri
                )

        if (shouldResumeExistingPlayback(
                returningFromBackground = returningFromBackground,
                isRequestedUriCurrent = isRequestedUriCurrent,
                hasExplicitPlaylist = hasExplicitPlaylist,
                hasNextMediaItem = controller.hasNextMediaItem(),
            )
        ) {
            controller.prepare()
            controller.playWhenReady = viewModel.state.value.playWhenReady
            return
        }

        playbackRequestJob?.cancel()
        playbackRequestJob = lifecycleScope.launch {
            playVideo(
                uri = uri,
                playlistId = intent.playlistIdOrNull(),
            )
        }
    }

    private suspend fun playVideo(uri: Uri, playlistId: Long?) = withContext(Dispatchers.Default) {
        val request = playerApi
        if (playlistId != null) {
            var playlist = playlistRepository.getPlaylist(playlistId = playlistId)
            val canRefresh = playlist?.type == PlaylistType.M3U_URL &&
                !playlist.source.isNullOrBlank()
            withContext(Dispatchers.Main) {
                viewModel.onAction(
                    PlayerAction.UpdatePlaylistRefreshState(
                        isRefreshing = false,
                        canRefresh = canRefresh,
                    ),
                )
            }
            var selectedUri = uri.toString()
            if (playlist != null) {
                val selectedItem = playlist.findMatchingItem(selectedUri = selectedUri)
                if (selectedItem != null &&
                    playlist.shouldProactivelyRefreshM3U(selectedItem = selectedItem)
                ) {
                    withContext(Dispatchers.Main) {
                        viewModel.onAction(
                            PlayerAction.UpdatePlaylistRefreshState(
                                isRefreshing = true,
                                canRefresh = true,
                            ),
                        )
                    }
                    try {
                        val refreshed = refreshLinkedM3UPlaylist(
                            playlist = playlist,
                            anchorItem = selectedItem,
                            selectedUri = selectedUri,
                        )
                        if (refreshed != null) {
                            playlist = refreshed.playlist
                            refreshed.matchedUri?.let { updatedUri ->
                                selectedUri = updatedUri
                                autoRefreshedPlaylistUris += updatedUri
                                withContext(Dispatchers.Main) {
                                    intent.data = updatedUri.toUri()
                                }
                            }
                        }
                    } finally {
                        withContext(Dispatchers.Main + NonCancellable) {
                            viewModel.onAction(
                                PlayerAction.UpdatePlaylistRefreshState(isRefreshing = false),
                            )
                        }
                    }
                }
            }
            val savedQueue = playlist?.toMediaQueue(selectedUri = selectedUri)
            val mediaItems = savedQueue?.mediaItems ?: listOf(
                buildStreamMediaItem(
                    rawUri = selectedUri,
                    mediaId = selectedUri,
                    isExplicitPlaylist = true,
                ),
            )
            val startIndex = savedQueue?.startIndex ?: 0
            ensureActive()
            withContext(Dispatchers.Main) {
                startQueue(
                    request,
                    mediaItems,
                    startIndex,
                    C.TIME_UNSET,
                )
            }
            return@withContext
        }

        withContext(Dispatchers.Main) {
            viewModel.onAction(
                PlayerAction.UpdatePlaylistRefreshState(
                    isRefreshing = false,
                    canRefresh = false,
                ),
            )
        }

        val apiSubs = request.getSubs().map { subtitle ->
            uriToSubtitleConfiguration(
                uri = subtitle.uri,
                subtitleEncoding = playerPreferences.subtitleTextEncoding,
                isSelected = subtitle.isSelected,
                label = subtitle.name,
                filename = subtitle.filename,
                useMediaSourceForNetwork = true,
            )
        }

        val mediaContentUri = if (request.isApiAccess) null else getMediaContentUri(uri)
        val explicitPlaylist = request.getPlaylist()
        val youtubeTarget = if (explicitPlaylist.isEmpty()) {
            YoutubeUrlParser.parse(uri.toString())
        } else {
            null
        }

        if (youtubeTarget is YoutubeTarget.Playlist) {
            withContext(Dispatchers.Main) {
                viewModel.onAction(
                    PlayerAction.UpdateYoutubePlaylistLoadState(
                        isLoading = true,
                        errorMessage = null,
                    ),
                )
            }
            val resolvedPlaylist = try {
                youtubeStreamRepository.resolvePlaylist(youtubeTarget)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                val mapped = YoutubeErrorMapper.map(error) { resId -> getString(resId) }
                withContext(Dispatchers.Main) {
                    viewModel.onAction(
                        PlayerAction.UpdateYoutubePlaylistLoadState(
                            isLoading = false,
                            errorMessage = mapped.userMessage,
                        ),
                    )
                }
                return@withContext
            }
            withContext(Dispatchers.Main) {
                viewModel.onAction(
                    PlayerAction.UpdateYoutubePlaylistLoadState(
                        isLoading = false,
                        errorMessage = null,
                    ),
                )
            }
            val startEntry = resolvedPlaylist.entries.getOrNull(resolvedPlaylist.startIndex)
            if (startEntry != null) {
                youtubeStreamRepository.prefetch(startEntry.canonicalUrl)
            }
            val mediaItems = resolvedPlaylist.entries.mapIndexed { index, entry ->
                buildStreamMediaItem(
                    rawUri = entry.canonicalUrl,
                    mediaId = entry.canonicalUrl,
                    mediaMetadata = MediaMetadata.Builder()
                        .setTitle(entry.title ?: resolvedPlaylist.title)
                        .setArtworkUri(entry.thumbnailUrl?.toUri())
                        .setDurationMs(entry.durationMs)
                        .build(),
                    subtitleConfigurations = apiSubs.takeIf {
                        index == resolvedPlaylist.startIndex
                    }.orEmpty(),
                    hasApiPosition = index == resolvedPlaylist.startIndex &&
                        (request.hasPosition || resolvedPlaylist.startPositionMs != null),
                    isExplicitPlaylist = true,
                )
            }
            val startPosition = request.position?.toLong()
                ?: resolvedPlaylist.startPositionMs
                ?: C.TIME_UNSET
            ensureActive()
            withContext(Dispatchers.Main) {
                startQueue(
                    request,
                    mediaItems,
                    resolvedPlaylist.startIndex,
                    startPosition,
                )
            }
            return@withContext
        }

        if (youtubeTarget is YoutubeTarget.Video) {
            val baseSpecHeaders = StreamUriParser.parse(uri.toString()).headers
            val startPosition = request.position?.toLong()
                ?: youtubeTarget.startPositionMs
                ?: C.TIME_UNSET
            val baseItem = request.createMediaItems(
                listOf(youtubeTarget.canonicalUrl),
                0,
                apiSubs,
            ).first()
            val itemWithPosition = if (startPosition != C.TIME_UNSET) {
                baseItem.copy(positionMs = startPosition)
            } else {
                baseItem
            }
            val mergedHeaders = HttpHeaderSanitizer.mergeHeaders(
                itemWithPosition.apiHeaders,
                baseSpecHeaders,
            )
            val mediaItems = listOf(
                buildStreamMediaItem(
                    rawUri = youtubeTarget.canonicalUrl,
                    mediaId = youtubeTarget.canonicalUrl,
                    mediaMetadata = itemWithPosition.mediaMetadata,
                    subtitleConfigurations = apiSubs,
                    extraHeaders = mergedHeaders,
                    hasApiPosition = request.hasPosition ||
                        youtubeTarget.startPositionMs != null,
                ),
            )
            ensureActive()
            withContext(Dispatchers.Main) {
                startQueue(
                    request,
                    mediaItems,
                    0,
                    startPosition,
                )
            }
            return@withContext
        }

        val playlist = explicitPlaylist.takeIf { it.isNotEmpty() }
            ?: mediaContentUri?.let { mediaUri ->
                viewModel.getPlaylistFromUri(uri = mediaUri)
                    .map { it.uriString }
                    .toMutableList()
                    .apply {
                        if (!contains(mediaUri.toString())) {
                            add(
                                index = 0,
                                element = mediaUri.toString(),
                            )
                        }
                    }
            } ?: listOf(uri.toString())

        val mediaItemIndexToPlay = playlist.indexOfFirst {
            it == (mediaContentUri ?: uri).toString()
        }.takeIf { it >= 0 } ?: 0

        val mediaItems = request.createMediaItems(
            playlist,
            mediaItemIndexToPlay,
            apiSubs,
        )
        ensureActive()

        withContext(Dispatchers.Main) {
            startQueue(
                request,
                mediaItems,
                mediaItemIndexToPlay,
                request.position?.toLong() ?: C.TIME_UNSET,
            )
        }
    }

    private data class RefreshedPlaylistResult(
        val playlist: PlaylistRecord,
        val matchedUri: String?,
    )

    private fun triggerPlaylistErrorRecovery(
        playlistId: Long,
        failingUri: String,
        requireChangedUri: Boolean,
    ) {
        playlistRefreshJob?.cancel()
        playlistRefreshJob = lifecycleScope.launch {
            viewModel.onAction(
                PlayerAction.UpdatePlaylistRefreshState(
                    isRefreshing = true,
                    canRefresh = true,
                ),
            )
            try {
                val currentPlaylist = withContext(Dispatchers.IO) {
                    playlistRepository.getPlaylist(playlistId = playlistId)
                } ?: return@launch
                if (currentPlaylist.type != PlaylistType.M3U_URL ||
                    currentPlaylist.source.isNullOrBlank()
                ) {
                    return@launch
                }
                val anchorItem = currentPlaylist.findMatchingItem(selectedUri = failingUri)
                val refreshed = withContext(Dispatchers.IO) {
                    refreshLinkedM3UPlaylist(
                        playlist = currentPlaylist,
                        anchorItem = anchorItem,
                        selectedUri = failingUri,
                    )
                }
                if (refreshed == null) {
                    if (!requireChangedUri) {
                        Toast.makeText(
                            this@PlayerActivity,
                            coreUiR.string.playlist_refresh_failed,
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                    return@launch
                }
                val targetUri = refreshed.matchedUri ?: failingUri
                if (requireChangedUri && targetUri == failingUri) {
                    return@launch
                }
                val updatedQueue = refreshed.playlist.toMediaQueue(selectedUri = targetUri)
                    ?: return@launch
                autoRefreshedPlaylistUris += targetUri
                intent.data = targetUri.toUri()
                startQueue(
                    request = playerApi,
                    items = updatedQueue.mediaItems,
                    index = updatedQueue.startIndex,
                    position = C.TIME_UNSET,
                )
            } finally {
                withContext(Dispatchers.Main + NonCancellable) {
                    viewModel.onAction(
                        PlayerAction.UpdatePlaylistRefreshState(isRefreshing = false),
                    )
                }
            }
        }
    }

    private suspend fun refreshLinkedM3UPlaylist(
        playlist: PlaylistRecord,
        anchorItem: PlaylistItemRecord?,
        selectedUri: String,
    ): RefreshedPlaylistResult? {
        val source = playlist.source?.takeIf { it.isNotBlank() } ?: return null
        val parsed = m3uParser.parseUrl(url = source).getOrElse { error ->
            if (error is CancellationException) throw error
            return null
        }
        playlistRepository.replaceM3UItems(
            playlistId = playlist.id,
            items = parsed.items,
        )
        val updatedPlaylist = playlistRepository.getPlaylist(playlistId = playlist.id)
            ?: return null
        val matchedItem = updatedPlaylist.findMatchingItem(
            selectedUri = selectedUri,
            anchorItem = anchorItem,
        )
        return RefreshedPlaylistResult(
            playlist = updatedPlaylist,
            matchedUri = matchedItem?.uri,
        )
    }

    private suspend fun startQueue(
        request: PlayerApi,
        items: List<MediaItem>,
        index: Int,
        position: Long,
    ) {
        val controller = mediaController ?: return
        if (!request.launchInBackground) {
            playbackFailed = false
            pendingGrantItems = items
            controller.setMediaItems(
                items,
                index,
                position,
            )
            request.applyPlaybackSpeed(controller)
            controller.playWhenReady = viewModel.state.value.playWhenReady
            controller.prepare()
            return
        }
        playInBackground = true
        try {
            val result = controller.startBackgroundPlayback(
                items,
                index,
                position,
                request.playbackSpeed,
            )
            currentCoroutineContext().ensureActive()
            if (request !== playerApi) return
            if (result.resultCode == SessionResult.RESULT_SUCCESS) {
                try {
                    retainPlaybackUriPermissions(
                        intent,
                        items,
                    )
                } catch (error: Exception) {
                    controller.stopPlayerSession()
                    throw error
                }
                backgroundLaunchAccepted = true
                playbackFailed = false
                lastMediaUri = result.extras.getString(
                    CustomCommands.BACKGROUND_MEDIA_URI_KEY,
                )?.let(Uri::parse)
                lastPosition = result.extras.getLong(
                    CustomCommands.BACKGROUND_POSITION_KEY,
                    C.TIME_UNSET,
                )
                lastDuration = result.extras.getLong(
                    CustomCommands.BACKGROUND_DURATION_KEY,
                    C.TIME_UNSET,
                )
            } else {
                playbackFailed = true
            }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            playbackFailed = true
        }
        finish()
    }

    private fun Intent.playlistIdOrNull(): Long? = getLongExtra(
        PlaylistPlaybackContract.EXTRA_PLAYLIST_ID,
        Long.MIN_VALUE,
    ).takeUnless { it == Long.MIN_VALUE }

    override fun finish() {
        if (playerApi.shouldReturnResult) {
            val result = playerApi.getResult(
                isPlaybackFinished = isPlaybackFinished,
                duration = if (playerApi.launchInBackground) {
                    lastDuration
                } else {
                    mediaController?.duration
                        ?: lastDuration
                },
                position = if (playerApi.launchInBackground) {
                    lastPosition
                } else {
                    mediaController?.currentPosition
                        ?: lastPosition
                },
                uri = if (playerApi.launchInBackground) {
                    lastMediaUri ?: intent.data
                } else {
                    mediaController?.currentMediaItem?.localConfiguration?.uri ?: lastMediaUri
                        ?: intent.data
                },
                usedDecoder =
                    if (playerApi.launchInBackground) {
                        null
                    } else {
                        mediaController?.sessionExtras?.decoderServiceState()?.videoMode
                            ?: lastDecoder
                    },
            )
            setResult(
                when {
                    playbackFailed -> RESULT_FIRST_USER
                    backgroundLaunchAccepted -> RESULT_OK
                    mediaController?.playerError != null -> RESULT_FIRST_USER
                    hasPlaybackStarted || isPlaybackFinished -> RESULT_OK
                    else -> RESULT_CANCELED
                },
                result,
            )
        }
        super.finish()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        normalizePlayableIntent(intent)
        if (intent.data != null) {
            val previousBackgroundMode = playerApi.launchInBackground
            playbackRequestJob?.cancel()
            playlistRefreshJob?.cancel()
            autoRefreshedPlaylistUris.clear()
            setIntent(intent)
            playerApi = PlayerApi(intent)
            if (playerApi.launchInBackground) {
                enableHardwareHDR(false)
                mediaController?.removeListener(playbackStateListener)
            }
            isPlaybackFinished = false
            hasPlaybackStarted = false
            playbackFailed = false
            lastDuration = C.TIME_UNSET
            lastPosition = C.TIME_UNSET
            lastMediaUri = null
            lastDecoder = null
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            playInBackground = false
            backgroundLaunchAccepted = false
            isIntentNew = true
            if (activityCreated && previousBackgroundMode != playerApi.launchInBackground) {
                recreate()
            } else {
                startPlayback()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(
            "isIntentNew",
            isIntentNew,
        )
        outState.putBoolean(
            "hasPlaybackStarted",
            hasPlaybackStarted,
        )
        outState.putBoolean(
            "playbackFailed",
            playbackFailed,
        )
        outState.putLong(
            "lastDuration",
            mediaController?.duration ?: lastDuration,
        )
        outState.putLong(
            "lastPosition",
            mediaController?.currentPosition ?: lastPosition,
        )
        outState.putString(
            "lastMediaUri",
            (
                mediaController?.currentMediaItem?.localConfiguration?.uri
                    ?: lastMediaUri
                )?.toString(),
        )
        outState.putString(
            "lastDecoder",
            (
                mediaController?.sessionExtras?.decoderServiceState()?.videoMode
                    ?: lastDecoder
                )?.name,
        )
        super.onSaveInstanceState(outState)
    }

    private fun updateHardwareHdr(
        hdr: Boolean = mediaController?.sessionExtras?.getBoolean(
            HDR_VIDEO_KEY,
            false,
        ) == true,
    ) {
        enableHardwareHDR(
            hdrActivityVisible && !playerApi.launchInBackground &&
                mediaController?.isPlaying == true &&
                hdr,
        )
    }

    private fun enableHardwareHDR(enable: Boolean) {
        if (hdrWindowActive != enable) {
            hdrWindowActive = enable
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                window.colorMode =
                    if (enable) ActivityInfo.COLOR_MODE_HDR else ActivityInfo.COLOR_MODE_DEFAULT
            }
            if (Build.VERSION.SDK_INT >= 35) {
                window.setDesiredHdrHeadroom(if (enable) 10.0f else 0.0f)
            }
        }
        shizukuManager?.enableHardwareHDR(enable)
    }

    private fun updateKeepScreenOnFlag() {
        if (!playerApi.launchInBackground && mediaController?.isPlaying == true) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun finishAndStopPlayerSession() {
        finish()
        mediaController?.stopPlayerSession()
    }

    override fun onWindowAttributesChanged(params: WindowManager.LayoutParams?) {
        super.onWindowAttributesChanged(params)
        for (listener in onWindowAttributesChangedListener) {
            listener.accept(value = params)
        }
    }

    fun addOnWindowAttributesChangedListener(listener: Consumer<WindowManager.LayoutParams?>) {
        onWindowAttributesChangedListener.add(listener)
    }

    fun removeOnWindowAttributesChangedListener(listener: Consumer<WindowManager.LayoutParams?>) {
        onWindowAttributesChangedListener.remove(listener)
    }

    private fun normalizePlayableIntent(targetIntent: Intent): Boolean {
        if (targetIntent.data != null) return true
        if (targetIntent.action == Intent.ACTION_SEND) {
            val extracted = targetIntent.resolveSharedPlayableUri()
            if (extracted != null) {
                targetIntent.data = extracted
                return true
            }
            Toast.makeText(
                this,
                coreUiR.string.youtube_error_parsing,
                Toast.LENGTH_LONG,
            ).show()
            playbackFailed = true
            finish()
        }
        return false
    }
}

internal fun Intent.resolveSharedPlayableUri(): Uri? {
    data?.let { return it }
    if (action == Intent.ACTION_SEND) {
        val sharedText = getStringExtra(Intent.EXTRA_TEXT)
            ?: getStringExtra(Intent.EXTRA_SUBJECT)
        val extracted = YoutubeUrlParser.extractPlayableUrlFromSharedText(sharedText)
        if (extracted != null) return extracted.toUri()
    }
    return null
}
