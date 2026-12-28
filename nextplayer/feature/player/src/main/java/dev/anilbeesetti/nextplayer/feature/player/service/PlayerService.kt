package dev.anilbeesetti.nextplayer.feature.player.service

import android.app.PendingIntent
import android.content.ContentResolver
import android.content.Intent
import android.hardware.display.DisplayManager
import android.media.MediaCodec
import android.media.MediaDrmException
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.BundleListRetriever
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Player.DISCONTINUITY_REASON_AUTO_TRANSITION
import androidx.media3.common.Player.DISCONTINUITY_REASON_REMOVE
import androidx.media3.common.Player.DISCONTINUITY_REASON_SEEK
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DecoderCounters
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.drm.DrmSession
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.video.VideoFrameMetadataListener
import androidx.media3.session.CommandButton
import androidx.media3.session.CommandButton.ICON_UNDEFINED
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import androidx.media3.session.SizeLimitedBitmapLoader
import coil3.ImageLoader
import coil3.request.ImageRequest
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import dev.anilbeesetti.nextplayer.core.common.Logger
import dev.anilbeesetti.nextplayer.core.common.di.DiQualifiers
import dev.anilbeesetti.nextplayer.core.common.extensions.getFilenameFromUri
import dev.anilbeesetti.nextplayer.core.common.extensions.getLocalSubtitles
import dev.anilbeesetti.nextplayer.core.common.extensions.getPath
import dev.anilbeesetti.nextplayer.core.common.shizuku.ShizukuAuthorization
import dev.anilbeesetti.nextplayer.core.data.playlist.M3UParser
import dev.anilbeesetti.nextplayer.core.data.repository.MediaRepository
import dev.anilbeesetti.nextplayer.core.data.repository.PlaylistRepository
import dev.anilbeesetti.nextplayer.core.data.repository.PreferencesRepository
import dev.anilbeesetti.nextplayer.core.media.network.NetworkUri
import dev.anilbeesetti.nextplayer.core.media.network.datasource.NextDataSourceFactory
import dev.anilbeesetti.nextplayer.core.model.LoopMode
import dev.anilbeesetti.nextplayer.core.model.M3UPlaylistUriMatcher
import dev.anilbeesetti.nextplayer.core.model.PlayerPreferences
import dev.anilbeesetti.nextplayer.core.model.PlaylistType
import dev.anilbeesetti.nextplayer.core.model.Resume
import dev.anilbeesetti.nextplayer.core.ui.R as coreUiR
import dev.anilbeesetti.nextplayer.feature.player.PlayerActivity
import dev.anilbeesetti.nextplayer.feature.player.R
import dev.anilbeesetti.nextplayer.feature.player.extensions.addAdditionalSubtitleConfiguration
import dev.anilbeesetti.nextplayer.feature.player.extensions.audioDecoderMode
import dev.anilbeesetti.nextplayer.feature.player.extensions.audioDelayMilliseconds
import dev.anilbeesetti.nextplayer.feature.player.extensions.audioTrackIndex
import dev.anilbeesetti.nextplayer.feature.player.extensions.copy
import dev.anilbeesetti.nextplayer.feature.player.extensions.externalAudio
import dev.anilbeesetti.nextplayer.feature.player.extensions.externalAudioIndex
import dev.anilbeesetti.nextplayer.feature.player.extensions.ffmpegExtraction
import dev.anilbeesetti.nextplayer.feature.player.extensions.forceFfmpegExtraction
import dev.anilbeesetti.nextplayer.feature.player.extensions.getManuallySelectedTrackIndex
import dev.anilbeesetti.nextplayer.feature.player.extensions.positionMs
import dev.anilbeesetti.nextplayer.feature.player.extensions.reloadCurrentMediaItem
import dev.anilbeesetti.nextplayer.feature.player.extensions.resetVideoQualityToAutoIfNeeded
import dev.anilbeesetti.nextplayer.feature.player.extensions.setExtras
import dev.anilbeesetti.nextplayer.feature.player.extensions.setIsScrubbingModeEnabled
import dev.anilbeesetti.nextplayer.feature.player.extensions.subtitleDelayMilliseconds
import dev.anilbeesetti.nextplayer.feature.player.extensions.subtitleSpeed
import dev.anilbeesetti.nextplayer.feature.player.extensions.subtitleTrackIndex
import dev.anilbeesetti.nextplayer.feature.player.extensions.switchTrack
import dev.anilbeesetti.nextplayer.feature.player.extensions.uriToSubtitleConfiguration
import dev.anilbeesetti.nextplayer.feature.player.extensions.videoDecoderMode
import dev.anilbeesetti.nextplayer.feature.player.extensions.videoZoom
import dev.anilbeesetti.nextplayer.feature.player.extensions.withExternalAudio
import dev.anilbeesetti.nextplayer.feature.player.hdr.ActiveCodecInfo
import dev.anilbeesetti.nextplayer.feature.player.hdr.ActiveStreamInfoResolver
import dev.anilbeesetti.nextplayer.feature.player.hdr.ActiveStreamSignals
import dev.anilbeesetti.nextplayer.feature.player.hdr.AndroidActiveCodecInspector
import dev.anilbeesetti.nextplayer.feature.player.hdr.AndroidDisplayHdrCapabilities
import dev.anilbeesetti.nextplayer.feature.player.hdr.DisplayHdrCapabilities
import dev.anilbeesetti.nextplayer.feature.player.hdr.FrameOutputInfo
import dev.anilbeesetti.nextplayer.feature.player.hdr.HDR_VIDEO_KEY
import dev.anilbeesetti.nextplayer.feature.player.hdr.LocalMediaStreamProbe
import dev.anilbeesetti.nextplayer.feature.player.hdr.ProbedStreamInfo
import dev.anilbeesetti.nextplayer.feature.player.hdr.isHdrVideo
import dev.anilbeesetti.nextplayer.feature.player.model.ActiveHdrFormat
import dev.anilbeesetti.nextplayer.feature.player.model.ActiveStreamInfo
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderTrackType
import dev.anilbeesetti.nextplayer.feature.player.model.playerMode
import dev.anilbeesetti.nextplayer.feature.player.ui.PlaybackErrorDiagnostics
import dev.anilbeesetti.nextplayer.feature.player.utils.hasApiPosition
import dev.anilbeesetti.nextplayer.feature.player.utils.isExplicitPlaylistItem
import dev.anilbeesetti.nextplayer.feature.player.utils.playlistId
import dev.anilbeesetti.nextplayer.feature.player.utils.streamPlaybackSpec
import dev.anilbeesetti.nextplayer.feature.player.utils.toMediaQueue
import dev.anilbeesetti.nextplayer.feature.player.utils.withRestoredStreamConfiguration
import dev.anilbeesetti.nextplayer.feature.player.youtube.ResolvedYoutubePlayback
import dev.anilbeesetti.nextplayer.feature.player.youtube.YoutubeErrorMapper
import dev.anilbeesetti.nextplayer.feature.player.youtube.YoutubeMediaSourceFactory
import dev.anilbeesetti.nextplayer.feature.player.youtube.YoutubeStreamRepository
import dev.anilbeesetti.nextplayer.feature.player.youtube.YoutubeUrlParser
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.DecoderManager
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory
import io.github.anilbeesetti.nextlib.media3ext.renderer.audioDelayMilliseconds
import io.github.anilbeesetti.nextlib.media3ext.renderer.subtitleDelayMilliseconds
import io.github.anilbeesetti.nextlib.media3ext.renderer.subtitleSpeed
import io.github.anilbeesetti.nextlib.mediainfo.MediaInfoBuilder
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.getKoin
import org.koin.android.ext.android.inject
import org.koin.core.qualifier.named

@OptIn(UnstableApi::class)
class PlayerService : MediaSessionService() {

    private val serviceScope: CoroutineScope = CoroutineScope(
        context =
            Dispatchers.Main + SupervisorJob(),
    )
    private val applicationScope: CoroutineScope by inject(named(DiQualifiers.APPLICATION_SCOPE))
    private var mediaSession: MediaSession? = null
    private var artworkLoadJob: Job? = null

    private val preferencesRepository: PreferencesRepository by inject()

    private val dataSourceFactory: NextDataSourceFactory by inject()

    private val mediaRepository: MediaRepository by inject()

    private val playlistRepository: PlaylistRepository by inject()

    private val m3uParser: M3UParser by inject()

    private val imageLoader: ImageLoader by inject()

    private val youtubeStreamRepository: YoutubeStreamRepository by lazy {
        runCatching { getKoin().getOrNull<YoutubeStreamRepository>() }.getOrNull()
            ?: YoutubeStreamRepository.createDefault()
    }

    private val playerPreferences: PlayerPreferences
        get() = preferencesRepository.playerPreferences.value

    private val customCommands = CustomCommands.asSessionCommands()

    private var isMediaItemReady = false
    private var pendingSourceReloadId: String? = null
    private var playbackRequestGeneration = 0L
    private var pendingMediaItemsRequest:
        ListenableFuture<MediaSession.MediaItemsWithStartPosition>? = null
    private var pendingAudioSelection: Pair<String, Uri>? = null

    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var currentVolumeGain: Int = 0

    private lateinit var decoderManager: DecoderManager
    private lateinit var trackSelector: DefaultTrackSelector
    private val decoderRecoveryManager = DecoderRecoveryManager()
    private var videoDecoderSelectionTimeMs: Long? = null
    private var ffmpegReaderFailed = false
    private var silentFallbackAttempted = false
    private var lastFailedLoadError: Pair<IOException, Uri>? = null
    private var youtubeExpiryRefreshAttemptedForMediaId: String? = null
    private var playlistTokenRefreshAttemptedForMediaId: String? = null
    private val youtubeFailedVideoGroupIds = linkedSetOf<String>()
    private val youtubeHdrDisabledMediaIds = hashSetOf<String>()

    private var shizukuAuthHandle: AutoCloseable? = null
    private var displayManager: DisplayManager? = null
    private var displayListener: DisplayManager.DisplayListener? = null
    private var streamProbeJob: Job? = null
    private var currentProbedMediaId: String? = null
    private var activeVideoDecoderName: String? = null
    private var activeCodecInfo: ActiveCodecInfo? = null

    @Volatile
    private var frameOutputInfo: FrameOutputInfo? = null
    private var displayHdrCapabilities: DisplayHdrCapabilities? = null
    private var probedStreamInfo: ProbedStreamInfo? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val publishDecoderStateRunnable = Runnable { publishDecoderState() }
    private val videoFrameMetadataListener = VideoFrameMetadataListener { _, _, _, format ->
        val nextFrameInfo = FrameOutputInfo.fromMediaFormat(format)
        if (nextFrameInfo != frameOutputInfo) {
            frameOutputInfo = nextFrameInfo
            mainHandler.removeCallbacks(publishDecoderStateRunnable)
            mainHandler.post(publishDecoderStateRunnable)
        }
    }

    private val decoderAnalyticsListener = object : AnalyticsListener {
        override fun onEvents(player: Player, events: AnalyticsListener.Events) {
            publishDecoderState()
        }

        override fun onVideoDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long,
        ) {
            activeVideoDecoderName = decoderName
            activeCodecInfo = AndroidActiveCodecInspector.inspect(decoderName)
            frameOutputInfo = null
            Logger.logInfo(
                tag = DECODER_LOG_TAG,
                message = "Video decoder initialized with requested=${decoderManager.videoMode} " +
                    "as ${decoderManager.activeVideoMode}: $decoderName",
            )
        }

        override fun onVideoInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: DecoderReuseEvaluation?,
        ) {
            frameOutputInfo = null
        }

        override fun onVideoDisabled(
            eventTime: AnalyticsListener.EventTime,
            decoderCounters: DecoderCounters,
        ) {
            activeVideoDecoderName = null
            activeCodecInfo = null
            frameOutputInfo = null
        }

        override fun onAudioDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long,
        ) {
            Logger.logInfo(
                tag = DECODER_LOG_TAG,
                message = "Audio decoder initialized with requested=${decoderManager.audioMode} " +
                    "as ${decoderManager.activeAudioMode}: $decoderName",
            )
            decoderRecoveryManager.onDecoderInitialized(DecoderTrackType.AUDIO)
        }

        override fun onTracksChanged(eventTime: AnalyticsListener.EventTime, tracks: Tracks) {
            val videoTracks = tracks.groups
                .filter { it.type == C.TRACK_TYPE_VIDEO }
                .joinToString { group ->
                    val mimeType = group.mediaTrackGroup.getFormat(0).sampleMimeType
                    "$mimeType(supported=${group.isSupported(true)}, selected=${group.isSelected})"
                }
            Logger.logInfo(
                tag = DECODER_LOG_TAG,
                message = "Video tracks: ${videoTracks.ifEmpty { "none" }}, " +
                    "unmapped=${trackSelector.unmappedTrackCount(C.TRACK_TYPE_VIDEO)}",
            )
        }

        override fun onRenderedFirstFrame(
            eventTime: AnalyticsListener.EventTime,
            output: Any,
            renderTimeMs: Long,
        ) {
            Logger.logInfo(
                tag = DECODER_LOG_TAG,
                message = "Rendered first frame with video=${decoderManager.activeVideoMode}",
            )
            val player = mediaSession?.player ?: return
            val mode = player.currentMediaItem?.videoDecoderBackend ?: return
            val activeMode = decoderManager.activeVideoMode?.playerMode()
            if (eventTime.timeline == player.currentTimeline &&
                eventTime.windowIndex == player.currentMediaItemIndex &&
                renderTimeMs >= (videoDecoderSelectionTimeMs ?: 0L) &&
                (activeMode == DecoderMode.FFMPEG) == (mode == DecoderMode.FFMPEG)
            ) {
                decoderRecoveryManager.onVideoReady(mode)
            }
        }

        override fun onLoadError(
            eventTime: AnalyticsListener.EventTime,
            loadEventInfo: LoadEventInfo,
            mediaLoadData: MediaLoadData,
            error: IOException,
            wasCanceled: Boolean,
        ) {
            if (!wasCanceled) {
                lastFailedLoadError = error to loadEventInfo.uri
            }
        }

        override fun onPlayerError(
            eventTime: AnalyticsListener.EventTime,
            error: PlaybackException,
        ) {
            Logger.logError(
                tag = DECODER_LOG_TAG,
                message = "Player error with requestedVideo=${decoderManager.videoMode}, " +
                    "activeVideo=${decoderManager.activeVideoMode}, " +
                    "requestedAudio=${decoderManager.audioMode}, " +
                    "activeAudio=${decoderManager.activeAudioMode}: ${error.message}",
            )
        }
    }

    private val playbackStateListener = object : Player.Listener {
        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            val player = mediaSession?.player as? ExoPlayer ?: return
            // Autoplay controls the implicit folder queue; explicitly chosen playlists play in full.
            player.pauseAtEndOfMediaItems = !playerPreferences.autoplay &&
                player.currentMediaItem?.isExplicitPlaylistItem != true
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            super.onMediaItemTransition(
                mediaItem,
                reason,
            )
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) return
            val sourceReload =
                mediaItem?.mediaId == pendingSourceReloadId && pendingSourceReloadId != null
            if (sourceReload) {
                pendingSourceReloadId = null
            } else {
                pendingSourceReloadId = null
                decoderRecoveryManager.onMediaItemChanged(
                    audioMode = mediaItem?.mediaMetadata?.audioDecoderMode ?: DecoderMode.AUTO,
                )
                videoDecoderSelectionTimeMs = null
                ffmpegReaderFailed = false
                silentFallbackAttempted = false
                lastFailedLoadError = null
                youtubeExpiryRefreshAttemptedForMediaId = null
                youtubeFailedVideoGroupIds.clear()
                youtubeHdrDisabledMediaIds.clear()
                activeVideoDecoderName = null
                activeCodecInfo = null
                frameOutputInfo = null
                mediaSession?.player?.resetVideoQualityToAutoIfNeeded()
            }
            mediaSession?.player?.let(::prefetchNextYoutubeItem)
            if (mediaItem?.mediaId != currentProbedMediaId) {
                probeStreamForMediaItem(mediaItem)
            }
            restoreDecoderChoices(mediaItem)
            isMediaItemReady = false
            loadArtworkForCurrentMediaItem()
            mediaItem?.mediaMetadata?.let { metadata ->
                mediaSession?.player?.run {
                    playerSpecificAudioDelayMilliseconds =
                        metadata.audioDelayMilliseconds ?: 0L
                    playerSpecificSubtitleDelayMilliseconds =
                        metadata.subtitleDelayMilliseconds ?: 0L
                    playerSpecificSubtitleSpeed = metadata.subtitleSpeed ?: 1f
                }

                if (!sourceReload) {
                    metadata.positionMs?.takeIf {
                        mediaItem.hasApiPosition ||
                            playerPreferences.resume == Resume.YES
                    }?.let {
                        mediaSession?.player?.seekTo(it)
                    }
                }
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            super.onPositionDiscontinuity(
                oldPosition,
                newPosition,
                reason,
            )
            val oldMediaItem = oldPosition.mediaItem ?: return

            when (reason) {
                DISCONTINUITY_REASON_SEEK,
                DISCONTINUITY_REASON_AUTO_TRANSITION,
                -> {
                    if (newPosition.mediaItem == null || oldMediaItem == newPosition.mediaItem) {
                        return
                    }

                    val updatedPosition =
                        oldPosition.positionMs.takeIf { reason == DISCONTINUITY_REASON_SEEK }
                            ?: C.TIME_UNSET
                    mediaSession?.player?.replaceMediaItem(
                        oldPosition.mediaItemIndex,
                        oldMediaItem.copy(positionMs = updatedPosition),
                    )
                    serviceScope.launch {
                        mediaRepository.updateMediumPosition(
                            uri = oldMediaItem.mediaId,
                            position = updatedPosition,
                        )
                    }
                }

                DISCONTINUITY_REASON_REMOVE -> {
                    serviceScope.launch {
                        val durationMs = oldMediaItem.mediaMetadata.durationMs
                        val isAtEnd =
                            durationMs != null && oldPosition.positionMs >= durationMs - 1000
                        mediaRepository.updateMediumPosition(
                            uri = oldMediaItem.mediaId,
                            position = if (isAtEnd) C.TIME_UNSET else oldPosition.positionMs,
                        )
                    }
                }

                else -> return
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            super.onTracksChanged(tracks)
            serviceScope.launch {
                val activePlayer = mediaSession?.player ?: return@launch
                if (activePlayer.playerError == null) {
                    activePlayer.currentTracks.let(block = ::handleUnsupportedTracks)
                }
            }
            if (!isMediaItemReady && tracks.groups.isNotEmpty()) {
                isMediaItemReady = true

                val player = mediaSession?.player ?: return
                val pending = pendingAudioSelection
                pendingAudioSelection = null
                if (pending != null && pending.first == player.currentMediaItem?.mediaId) {
                    val audioIndex =
                        player.currentMediaItem?.mediaMetadata?.externalAudio.orEmpty().indexOf(
                            pending.second,
                        )
                    val trackIndex = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
                        .indexOfFirst { it.mediaTrackGroup.externalAudioIndex == audioIndex }
                    if (audioIndex >= 0 && trackIndex >= 0) {
                        player.switchTrack(
                            C.TRACK_TYPE_AUDIO,
                            trackIndex = trackIndex,
                        )
                    }
                }
                if (!playerPreferences.rememberSelections) return
                mediaSession?.player?.mediaMetadata?.audioTrackIndex?.takeIf {
                    pending == null
                }?.let {
                    mediaSession?.player?.switchTrack(
                        C.TRACK_TYPE_AUDIO,
                        trackIndex = it,
                    )
                }
                mediaSession?.player?.mediaMetadata?.subtitleTrackIndex?.let {
                    mediaSession?.player?.switchTrack(
                        C.TRACK_TYPE_TEXT,
                        trackIndex = it,
                    )
                }
            }
        }

        override fun onTrackSelectionParametersChanged(parameters: TrackSelectionParameters) {
            super.onTrackSelectionParametersChanged(parameters)
            val player = mediaSession?.player ?: return
            val currentMediaItem = player.currentMediaItem ?: return

            val audioTrackIndex = player.getManuallySelectedTrackIndex(C.TRACK_TYPE_AUDIO)
            val subtitleTrackIndex = player.getManuallySelectedTrackIndex(C.TRACK_TYPE_TEXT)

            if (audioTrackIndex != null) {
                serviceScope.launch {
                    mediaRepository.updateMediumAudioTrack(
                        uri = currentMediaItem.mediaId,
                        audioTrackIndex = audioTrackIndex,
                    )
                }
            }

            if (subtitleTrackIndex != null) {
                serviceScope.launch {
                    mediaRepository.updateMediumSubtitleTrack(
                        uri = currentMediaItem.mediaId,
                        subtitleTrackIndex = subtitleTrackIndex,
                    )
                }
            }

            player.replaceMediaItem(
                player.currentMediaItemIndex,
                currentMediaItem.copy(
                    audioTrackIndex = audioTrackIndex,
                    subtitleTrackIndex = subtitleTrackIndex,
                ),
            )
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            super.onPlaybackStateChanged(playbackState)

            val player = mediaSession?.player
            val shouldResetTrackSelectionParameters = playbackState == Player.STATE_ENDED ||
                (
                    playbackState == Player.STATE_IDLE &&
                        player?.mediaItemCount == 0
                    )
            if (playbackState == Player.STATE_READY) {
                lastFailedLoadError = null
                youtubeExpiryRefreshAttemptedForMediaId = null
                playlistTokenRefreshAttemptedForMediaId = null
                val triggeredFallback = player?.currentTracks?.let { tracks ->
                    maybeFallbackOnSilentContainerFailure(tracks)
                } == true
                if (!triggeredFallback) {
                    decoderRecoveryManager.onDecoderInitialized(DecoderTrackType.VIDEO)
                }
            } else if (playbackState == Player.STATE_ENDED && !isMediaItemReady) {
                player?.currentTracks?.let { tracks ->
                    maybeFallbackOnSilentContainerFailure(tracks)
                }
            }
            if (shouldResetTrackSelectionParameters) {
                mediaSession?.player?.trackSelectionParameters = TrackSelectionParameters.DEFAULT
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val player = mediaSession?.player
            val item = player?.currentMediaItem
            Logger.logError(
                tag = DECODER_LOG_TAG,
                message = PlaybackErrorDiagnostics.formatLogMessage(
                    error = error,
                    mediaUri = item?.localConfiguration?.uri?.toString(),
                ),
            )
            if (player != null &&
                item != null &&
                YoutubeUrlParser.isYoutubeUrl(item.mediaId) &&
                YoutubeErrorMapper.isExpiredStreamError(error) &&
                youtubeExpiryRefreshAttemptedForMediaId != item.mediaId
            ) {
                youtubeExpiryRefreshAttemptedForMediaId = item.mediaId
                youtubeStreamRepository.invalidate(item.mediaId)
                val targetPositionMs = resolveFallbackPositionMs(
                    player = player,
                    item = item,
                )
                if (player.playbackState != Player.STATE_IDLE) {
                    player.stop()
                }
                reloadSource(
                    item = item,
                    positionOverrideMs = targetPositionMs,
                )
                player.prepare()
                return
            }
            if (player != null &&
                item != null &&
                playlistTokenRefreshAttemptedForMediaId != item.mediaId &&
                error.isPlaylistAuthorizationFailure()
            ) {
                val playlistId = item.playlistId
                if (playlistId != null) {
                    playlistTokenRefreshAttemptedForMediaId = item.mediaId
                    refreshPlaylistAndRetry(
                        player = player,
                        item = item,
                        playlistId = playlistId,
                    )
                    return
                }
            }
            val causes = generateSequence<Throwable>(error) { it.cause }.toList()
            val failedLoadUri = lastFailedLoadError?.let { (loadError, uri) ->
                uri.takeIf { causes.any { cause -> cause === loadError } }
            }
            val forceProgressive = item != null &&
                !item.usesFfmpegExtractor &&
                error.requiresForceFfmpegProgressive(item)
            val candidateForceProgressive =
                forceProgressive || item?.mediaMetadata?.forceFfmpegExtraction == true
            val primaryParserError = item != null &&
                item.withVideoDecoder(
                    mode = DecoderMode.HW_PLUS,
                    useFfmpegForSoftware = !ffmpegReaderFailed,
                    forceFfmpegExtraction = candidateForceProgressive,
                ).usesFfmpegExtractor &&
                item.hasPrimaryParserError(
                    error = error,
                    failedLoadUri = failedLoadUri,
                )
            if (primaryParserError && item != null && !item.usesFfmpegExtractor &&
                !ffmpegReaderFailed && item.mediaMetadata.videoDecoderMode == DecoderMode.FFMPEG
            ) {
                val targetPositionMs = resolveFallbackPositionMs(
                    player = player,
                    item = item,
                )
                if (player.playbackState != Player.STATE_IDLE) {
                    player.stop()
                }
                reloadSource(
                    item = item.copy(
                        ffmpegExtraction = true,
                        forceFfmpegExtraction = candidateForceProgressive,
                    ),
                    positionOverrideMs = targetPositionMs,
                )
                player.prepare()
                return
            }
            val trackType = when {
                error.isDecoderFailure -> error.decoderTrackType()
                primaryParserError -> DecoderTrackType.VIDEO
                else -> null
            }
            val rejectedFfmpegReader = primaryParserError && item?.usesFfmpegExtractor == true
            val hwPlusHdrRejected = rejectedFfmpegReader &&
                item?.videoDecoderBackend == DecoderMode.HW_PLUS &&
                causes.any {
                    it.message?.contains(FFMPEG_HDR_REJECTION_MESSAGE) == true
                }
            if (rejectedFfmpegReader && !hwPlusHdrRejected) ffmpegReaderFailed = true
            val skipDrmFfmpegFallback = trackType != null &&
                item != null &&
                error.isDecoderFailure &&
                item.blocksFfmpegFallbackForDrm(
                    trackType = trackType,
                    error = error,
                    tracks = player?.currentTracks,
                )
            if (trackType == null || skipDrmFfmpegFallback) {
                decoderRecoveryManager.onNonDecoderError()
                publishDecoderState()
                return
            }
            if (item != null &&
                trackType == DecoderTrackType.VIDEO &&
                error.isDecoderFailure &&
                YoutubeUrlParser.isYoutubeUrl(item.mediaId) &&
                tryFallbackYoutubeHdrVideo(
                    player = player,
                    item = item,
                    error = error,
                )
            ) {
                return
            }
            handleDecoderFailure(
                trackType = trackType,
                retrySoftwareReader =
                    rejectedFfmpegReader && item?.videoDecoderBackend == DecoderMode.FFMPEG,
                initializing =
                    error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                        !isMediaItemReady,
                forceFfmpegExtraction = candidateForceProgressive,
            )
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            super.onPlayWhenReadyChanged(
                playWhenReady,
                reason,
            )

            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                if (mediaSession?.player?.repeatMode != Player.REPEAT_MODE_OFF) {
                    mediaSession?.player?.seekTo(0)
                    mediaSession?.player?.play()
                    return
                }
                mediaSession?.run {
                    player.clearMediaItems()
                    player.stop()
                }
                stopSelf()
            }
        }

        override fun onEvents(player: Player, events: Player.Events) {
            // Consecutive items can reuse the renderer without another first-frame callback.
            if (player.playbackState != Player.STATE_READY ||
                !events.containsAny(
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_PLAYBACK_STATE_CHANGED,
                )
            ) {
                return
            }
            val currentMediaItem = player.currentMediaItem ?: return
            val duration = player.duration.validDurationOrNull()
            // Update the media metadata duration so that it will be used later in position discontinuity handling
            player.replaceMediaItem(
                player.currentMediaItemIndex,
                currentMediaItem.copy(durationMs = duration ?: 0),
            )

            serviceScope.launch {
                mediaRepository.updateMediumLastPlayedTime(
                    uri = currentMediaItem.mediaId,
                    lastPlayedTime = System.currentTimeMillis(),
                    duration = duration,
                )
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            super.onIsPlayingChanged(isPlaying)
            mediaSession?.run {
                serviceScope.launch {
                    mediaRepository.updateMediumPosition(
                        uri = player.currentMediaItem?.mediaId ?: return@launch,
                        position = player.currentPosition,
                    )
                }
            }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            super.onRepeatModeChanged(repeatMode)
            serviceScope.launch {
                preferencesRepository.updatePlayerPreferences {
                    it.copy(
                        loopMode = when (repeatMode) {
                            Player.REPEAT_MODE_OFF -> LoopMode.OFF
                            Player.REPEAT_MODE_ONE -> LoopMode.ONE
                            Player.REPEAT_MODE_ALL -> LoopMode.ALL
                            else -> LoopMode.OFF
                        },
                    )
                }
            }
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            super.onAudioSessionIdChanged(audioSessionId)
            if (!playerPreferences.enableVolumeBoost) return
            if (audioSessionId == C.AUDIO_SESSION_ID_UNSET) return
            try {
                loudnessEnhancer?.release()
                loudnessEnhancer = LoudnessEnhancer(audioSessionId)
                if (currentVolumeGain > 0) {
                    setEnhancerTargetGain(gain = currentVolumeGain)
                }
            } catch (e: Exception) {
                e.printStackTrace()
                loudnessEnhancer = null
            }
        }
    }

    private fun setEnhancerTargetGain(gain: Int) {
        val enhancer = loudnessEnhancer ?: return

        try {
            enhancer.setTargetGain(gain)
            enhancer.enabled = gain > 0
            currentVolumeGain = enhancer.targetGain.toInt()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private val mediaSessionCallback = object : MediaSession.Callback {
        override fun onConnectAsync(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.ConnectionResult> = Futures.immediateFuture(
            MediaSession.ConnectionResult.accept(
                MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                    .buildUpon()
                    .addSessionCommands(customCommands)
                    .build(),
                MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS,
            ),
        )

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            cancelPendingMediaItems()
            playbackRequestGeneration++
            playlistTokenRefreshAttemptedForMediaId = null
            val request = serviceScope.future {
                val updatedMediaItems = withContext(Dispatchers.Default) {
                    updatedMediaItemsWithMetadata(mediaItems = mediaItems)
                }
                MediaSession.MediaItemsWithStartPosition(
                    updatedMediaItems,
                    startIndex,
                    startPositionMs,
                )
            }
            pendingMediaItemsRequest = request
            request.addListener(
                {
                    if (pendingMediaItemsRequest === request) pendingMediaItemsRequest = null
                },
                MoreExecutors.directExecutor(),
            )
            return request
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> = serviceScope.future(Dispatchers.Default) {
            val updatedMediaItems = updatedMediaItemsWithMetadata(mediaItems = mediaItems)
            return@future updatedMediaItems.toMutableList()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> = serviceScope.future {
            val command = CustomCommands.fromSessionCommand(sessionCommand = customCommand)
                ?: return@future SessionResult(SessionError.ERROR_BAD_VALUE)

            when (command) {
                CustomCommands.ADD_SUBTITLE_TRACK -> {
                    val subtitleUri = args.getString(CustomCommands.SUBTITLE_TRACK_URI_KEY)?.toUri()
                        ?: return@future SessionResult(SessionError.ERROR_BAD_VALUE)

                    val newSubConfiguration = uriToSubtitleConfiguration(
                        uri = subtitleUri,
                        subtitleEncoding = playerPreferences.subtitleTextEncoding,
                    )
                    mediaSession?.player?.let { player ->
                        val currentMediaItem = player.currentMediaItem ?: return@let
                        val textTracks = player.currentTracks.groups.filter {
                            it.type == C.TRACK_TYPE_TEXT && it.isSupported
                        }

                        mediaRepository.updateMediumPosition(
                            uri = currentMediaItem.mediaId,
                            position = player.currentPosition,
                        )
                        mediaRepository.updateMediumSubtitleTrack(
                            uri = currentMediaItem.mediaId,
                            subtitleTrackIndex = textTracks.size,
                        )
                        mediaRepository.addExternalSubtitleToMedium(
                            uri = currentMediaItem.mediaId,
                            subtitleUri = subtitleUri,
                        )
                        val existingSubConfigurations =
                            currentMediaItem.localConfiguration?.subtitleConfigurations.orEmpty()
                        if (existingSubConfigurations.none { it.id == newSubConfiguration.id }) {
                            pendingSourceReloadId = currentMediaItem.mediaId
                        }
                        player.addAdditionalSubtitleConfiguration(subtitle = newSubConfiguration)
                    }
                    return@future SessionResult(SessionResult.RESULT_SUCCESS)
                }

                CustomCommands.ADD_AUDIO_TRACK -> {
                    val uri = args.getString(CustomCommands.AUDIO_TRACK_URI_KEY)?.toUri()
                        ?.takeIf {
                            it.scheme == ContentResolver.SCHEME_CONTENT ||
                                it.scheme == ContentResolver.SCHEME_FILE
                        }
                        ?: return@future SessionResult(SessionError.ERROR_BAD_VALUE)
                    val player = session.player
                    val mediaItem = player.currentMediaItem
                        ?: return@future SessionResult(SessionError.ERROR_INVALID_STATE)
                    val hasAudio = withContext(Dispatchers.IO) {
                        runCatching {
                            contentResolver.openFileDescriptor(
                                uri,
                                "r",
                            )?.use { descriptor ->
                                MediaInfoBuilder().from(
                                    descriptor = descriptor,
                                ).build()?.let { info ->
                                    try {
                                        info.audioStreams.isNotEmpty()
                                    } finally {
                                        info.release()
                                    }
                                }
                            } == true
                        }.getOrDefault(defaultValue = false)
                    }
                    if (!hasAudio) return@future SessionResult(SessionError.ERROR_BAD_VALUE)
                    if (player.currentMediaItem?.mediaId != mediaItem.mediaId) {
                        return@future SessionResult(SessionError.ERROR_INVALID_STATE)
                    }
                    mediaRepository.addExternalAudioToMedium(
                        mediaItem.mediaId,
                        audioUri = uri,
                    )
                    val currentItem =
                        player.currentMediaItem?.takeIf { it.mediaId == mediaItem.mediaId }
                            ?: return@future SessionResult(SessionError.ERROR_INVALID_STATE)
                    val audio = (currentItem.mediaMetadata.externalAudio + uri).distinct()
                    pendingAudioSelection = currentItem.mediaId to uri
                    val updatedItem = currentItem.withExternalAudio(
                        uris = audio,
                    ).copy(positionMs = player.currentPosition)
                    val index = player.currentMediaItemIndex
                    pendingSourceReloadId = currentItem.mediaId
                    player.addMediaItem(
                        index + 1,
                        updatedItem,
                    )
                    player.seekTo(
                        index + 1,
                        player.currentPosition,
                    )
                    player.removeMediaItem(index)
                    return@future SessionResult(SessionResult.RESULT_SUCCESS)
                }

                CustomCommands.SET_SKIP_SILENCE_ENABLED -> {
                    val enabled = args.getBoolean(CustomCommands.SKIP_SILENCE_ENABLED_KEY)
                    mediaSession?.player?.playerSpecificSkipSilenceEnabled = enabled
                    mediaSession?.sessionExtras =
                        Bundle(mediaSession?.sessionExtras ?: Bundle.EMPTY).apply {
                            putBoolean(
                                CustomCommands.SKIP_SILENCE_ENABLED_KEY,
                                enabled,
                            )
                        }
                    return@future SessionResult(SessionResult.RESULT_SUCCESS)
                }

                CustomCommands.GET_SKIP_SILENCE_ENABLED -> {
                    val enabled = mediaSession?.player?.playerSpecificSkipSilenceEnabled ?: false
                    return@future SessionResult(
                        SessionResult.RESULT_SUCCESS,
                        Bundle().apply {
                            putBoolean(
                                CustomCommands.SKIP_SILENCE_ENABLED_KEY,
                                enabled,
                            )
                        },
                    )
                }

                CustomCommands.SET_IS_SCRUBBING_MODE_ENABLED -> {
                    val enabled = args.getBoolean(CustomCommands.IS_SCRUBBING_MODE_ENABLED_KEY)
                    mediaSession?.player?.setIsScrubbingModeEnabled(enabled = enabled)
                    return@future SessionResult(SessionResult.RESULT_SUCCESS)
                }

                CustomCommands.IS_LOUDNESS_GAIN_SUPPORTED -> {
                    val isSupported = loudnessEnhancer != null
                    return@future SessionResult(
                        SessionResult.RESULT_SUCCESS,
                        Bundle().apply {
                            putBoolean(
                                CustomCommands.IS_LOUDNESS_GAIN_SUPPORTED_KEY,
                                isSupported,
                            )
                        },
                    )
                }

                CustomCommands.SET_LOUDNESS_GAIN -> {
                    val gain = args.getInt(
                        CustomCommands.LOUDNESS_GAIN_KEY,
                        0,
                    )
                    setEnhancerTargetGain(gain = gain)
                    return@future SessionResult(SessionResult.RESULT_SUCCESS)
                }

                CustomCommands.GET_LOUDNESS_GAIN -> {
                    return@future SessionResult(
                        SessionResult.RESULT_SUCCESS,
                        Bundle().apply {
                            putInt(
                                CustomCommands.LOUDNESS_GAIN_KEY,
                                currentVolumeGain,
                            )
                        },
                    )
                }

                CustomCommands.SET_VIDEO_DECODER_MODE -> {
                    val mode = args.decoderMode(CustomCommands.VIDEO_DECODER_MODE_KEY)
                        ?: return@future SessionResult(SessionResult.RESULT_ERROR_BAD_VALUE)
                    val player = mediaSession?.player as? ExoPlayer
                        ?: return@future SessionResult(SessionResult.RESULT_ERROR_INVALID_STATE)
                    decoderRecoveryManager.onUserSelection(
                        DecoderTrackType.VIDEO,
                        mode = mode,
                        effectiveMode = player.currentMediaItem?.withServiceVideoDecoder(mode)
                            ?.videoDecoderBackend ?: mode,
                    )
                    videoDecoderSelectionTimeMs = SystemClock.elapsedRealtime()
                    val shouldPrepare = player.playerError != null
                    selectDecoder(
                        DecoderTrackType.VIDEO,
                        mode = mode,
                    )
                    if (shouldPrepare) player.prepare()
                    serviceScope.launch {
                        handleUnsupportedTrack(
                            player.currentTracks,
                            DecoderTrackType.VIDEO,
                        )
                    }
                    return@future SessionResult(SessionResult.RESULT_SUCCESS)
                }

                CustomCommands.SET_AUDIO_DECODER_MODE -> {
                    val mode = args.decoderMode(CustomCommands.AUDIO_DECODER_MODE_KEY)
                        ?: return@future SessionResult(SessionResult.RESULT_ERROR_BAD_VALUE)
                    val player = mediaSession?.player as? ExoPlayer
                        ?: return@future SessionResult(SessionResult.RESULT_ERROR_INVALID_STATE)
                    decoderRecoveryManager.onUserSelection(
                        DecoderTrackType.AUDIO,
                        mode = mode,
                    )
                    val shouldPrepare = player.playerError != null
                    selectDecoder(
                        DecoderTrackType.AUDIO,
                        mode = mode,
                    )
                    if (shouldPrepare) player.prepare()
                    serviceScope.launch {
                        handleUnsupportedTrack(
                            player.currentTracks,
                            DecoderTrackType.AUDIO,
                        )
                    }
                    return@future SessionResult(SessionResult.RESULT_SUCCESS)
                }

                CustomCommands.TRY_DECODER_FALLBACK -> {
                    val retry = decoderRecoveryManager.confirmFallback()
                        ?: return@future SessionResult(SessionResult.RESULT_ERROR_INVALID_STATE)
                    if (!retryDecoderWith(retry)) {
                        return@future SessionResult(SessionResult.RESULT_ERROR_INVALID_STATE)
                    }
                    return@future SessionResult(SessionResult.RESULT_SUCCESS)
                }

                CustomCommands.GET_SUBTITLE_DELAY -> {
                    val subtitleDelay =
                        mediaSession?.player?.playerSpecificSubtitleDelayMilliseconds ?: 0
                    return@future SessionResult(
                        SessionResult.RESULT_SUCCESS,
                        Bundle().apply {
                            putLong(
                                CustomCommands.SUBTITLE_DELAY_KEY,
                                subtitleDelay,
                            )
                        },
                    )
                }

                CustomCommands.SET_SUBTITLE_DELAY -> {
                    val subtitleDelay = args.getLong(CustomCommands.SUBTITLE_DELAY_KEY)
                    mediaSession?.player?.playerSpecificSubtitleDelayMilliseconds = subtitleDelay
                    return@future SessionResult(SessionResult.RESULT_SUCCESS)
                }

                CustomCommands.GET_SUBTITLE_SPEED -> {
                    val subtitleSpeed = mediaSession?.player?.playerSpecificSubtitleSpeed ?: 0f
                    return@future SessionResult(
                        SessionResult.RESULT_SUCCESS,
                        Bundle().apply {
                            putFloat(
                                CustomCommands.SUBTITLE_SPEED_KEY,
                                subtitleSpeed,
                            )
                        },
                    )
                }

                CustomCommands.SET_SUBTITLE_SPEED -> {
                    val subtitleSpeed = args.getFloat(CustomCommands.SUBTITLE_SPEED_KEY)
                    mediaSession?.player?.playerSpecificSubtitleSpeed = subtitleSpeed
                    return@future SessionResult(SessionResult.RESULT_SUCCESS)
                }

                CustomCommands.GET_AUDIO_DELAY -> {
                    val audioDelay =
                        mediaSession?.player?.playerSpecificAudioDelayMilliseconds ?: 0L
                    return@future SessionResult(
                        SessionResult.RESULT_SUCCESS,
                        Bundle().apply {
                            putLong(
                                CustomCommands.AUDIO_DELAY_KEY,
                                audioDelay,
                            )
                        },
                    )
                }

                CustomCommands.SET_AUDIO_DELAY -> {
                    val audioDelay = args.getLong(CustomCommands.AUDIO_DELAY_KEY)
                    mediaSession?.player?.run {
                        playerSpecificAudioDelayMilliseconds = audioDelay
                        currentMediaItem?.let { item ->
                            if (item.mediaMetadata.audioDelayMilliseconds != audioDelay) {
                                replaceMediaItem(
                                    currentMediaItemIndex,
                                    item.copy(audioDelayMilliseconds = audioDelay),
                                )
                            }
                        }
                    }
                    return@future SessionResult(SessionResult.RESULT_SUCCESS)
                }

                CustomCommands.START_BACKGROUND_PLAYBACK -> {
                    return@future startBackgroundPlayback(
                        session,
                        args,
                    )
                }

                CustomCommands.STOP_PLAYER_SESSION -> {
                    savePositionAndStopSession()
                    return@future SessionResult(SessionResult.RESULT_SUCCESS)
                }
            }
        }
    }

    private suspend fun startBackgroundPlayback(
        session: MediaSession,
        args: Bundle,
    ): SessionResult {
        val requestGeneration = ++playbackRequestGeneration
        val items = try {
            val binder = args.getBinder(CustomCommands.BACKGROUND_MEDIA_ITEMS_KEY)
                ?: return SessionResult(SessionError.ERROR_BAD_VALUE)
            withContext(Dispatchers.Default) {
                BundleListRetriever.getList(binder).map { MediaItem.fromBundle(it) }
            }
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            return SessionResult(SessionError.ERROR_BAD_VALUE)
        }
        val index = args.getInt(
            CustomCommands.BACKGROUND_START_INDEX_KEY,
            0,
        )
        val position = args.getLong(
            CustomCommands.BACKGROUND_START_POSITION_KEY,
            C.TIME_UNSET,
        )

        @Suppress("DEPRECATION")
        val speed = (args.get(CustomCommands.PLAYBACK_SPEED_KEY) as? Number)?.toFloat()
        if (items.isEmpty() || index !in items.indices ||
            items.any { it.localConfiguration?.uri == null } ||
            (position < 0 && position != C.TIME_UNSET) ||
            (
                args.containsKey(CustomCommands.PLAYBACK_SPEED_KEY) &&
                    (speed == null || !speed.isFinite() || speed <= 0)
                )
        ) {
            return SessionResult(SessionError.ERROR_BAD_VALUE)
        }
        if (requestGeneration != playbackRequestGeneration || mediaSession !== session) {
            return SessionResult(SessionError.ERROR_INVALID_STATE)
        }
        cancelPendingMediaItems()
        val generation = ++playbackRequestGeneration
        val updatedItems = withContext(Dispatchers.Default) {
            updatedMediaItemsWithMetadata(items)
        }
        if (generation != playbackRequestGeneration || mediaSession !== session) {
            return SessionResult(SessionError.ERROR_INVALID_STATE)
        }
        return session.player.run {
            setMediaItems(
                updatedItems,
                index,
                position,
            )
            speed?.let(::setPlaybackSpeed)
            prepare()
            play()
            SessionResult(
                SessionResult.RESULT_SUCCESS,
                Bundle().apply {
                    putString(
                        CustomCommands.BACKGROUND_MEDIA_URI_KEY,
                        currentMediaItem?.localConfiguration?.uri?.toString(),
                    )
                    putLong(
                        CustomCommands.BACKGROUND_POSITION_KEY,
                        currentPosition,
                    )
                    putLong(
                        CustomCommands.BACKGROUND_DURATION_KEY,
                        duration,
                    )
                },
            )
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_RETAIN_PLAYBACK_GRANTS) {
            // A stop may arrive between the handoff acknowledgement and grant delivery.
            if (mediaSession?.player?.currentMediaItem == null) stopSelf(startId)
            // Keep the grant-bearing start record until stop so Android can revoke its grants.
            return START_REDELIVER_INTENT
        }
        return super.onStartCommand(
            intent,
            flags,
            startId,
        )
    }

    override fun onCreate() {
        super.onCreate()
        shizukuAuthHandle = ShizukuAuthorization.acquire(requestAtStartup = false) {}
        ShizukuAuthorization.refresh()
        displayHdrCapabilities = AndroidDisplayHdrCapabilities.read(applicationContext)
        displayManager = getSystemService(DisplayManager::class.java)?.also { manager ->
            val listener = object : DisplayManager.DisplayListener {
                override fun onDisplayAdded(displayId: Int) = refreshDisplayHdrCapabilities()

                override fun onDisplayRemoved(displayId: Int) = refreshDisplayHdrCapabilities()

                override fun onDisplayChanged(displayId: Int) = refreshDisplayHdrCapabilities()
            }
            displayListener = listener
            manager.registerDisplayListener(
                listener,
                mainHandler,
            )
        }

        decoderManager = DecoderManager()
        val renderersFactory = NextRenderersFactory(
            context = applicationContext,
        ).setDecoderManager(decoderManager = decoderManager)

        val tunnelingEnabled = playerPreferences.enableTunneledPlayback &&
            ShizukuAuthorization.status.value.isPermissionGranted
        trackSelector = DefaultTrackSelector(applicationContext).apply {
            setParameters(
                buildUponParameters()
                    .setTunnelingEnabled(tunnelingEnabled)
                    .setPreferredAudioLanguage(playerPreferences.preferredAudioLanguage)
                    .setPreferredTextLanguage(playerPreferences.preferredSubtitleLanguage),
            )
        }

        val player = ExoPlayer.Builder(applicationContext)
            .setRenderersFactory(renderersFactory)
            .setTrackSelector(trackSelector)
            .setLoadControl(
                createPlayerLoadControl(
                    backBufferDurationSeconds = playerPreferences.backBufferDuration,
                ),
            )
            .setMediaSourceFactory(
                ExternalAudioMediaSourceFactory(
                    ApiMediaSourceFactory(
                        context = applicationContext,
                        dataSourceFactory = dataSourceFactory,
                        youtubeMediaSourceFactory = YoutubeMediaSourceFactory(
                            context = applicationContext,
                            repository = youtubeStreamRepository,
                            allowHdrProvider = { item ->
                                item.mediaId !in youtubeHdrDisabledMediaIds
                            },
                            onResolvedMetadata = { _, resolved ->
                                enrichYoutubeMediaItemMetadata(resolved)
                            },
                        ),
                        applyEmbeddedStyles = { playerPreferences.applyEmbeddedStyles },
                    ),
                ),
            )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                playerPreferences.requireAudioFocus,
            )
            .setHandleAudioBecomingNoisy(playerPreferences.pauseOnHeadsetDisconnect)
            .build()
            .also {
                it.setPlaybackSpeed(playerPreferences.defaultPlaybackSpeed)
                it.addListener(playbackStateListener)
                it.addVideoFrameMetadataListener(videoFrameMetadataListener)
                it.pauseAtEndOfMediaItems = !playerPreferences.autoplay
                it.repeatMode = when (playerPreferences.loopMode) {
                    LoopMode.OFF -> Player.REPEAT_MODE_OFF
                    LoopMode.ONE -> Player.REPEAT_MODE_ONE
                    LoopMode.ALL -> Player.REPEAT_MODE_ALL
                }
            }

        decoderManager.attach(player = player)
        player.addAnalyticsListener(decoderAnalyticsListener)

        serviceScope.launch {
            ShizukuAuthorization.status.collect { status ->
                val shouldTunnel = playerPreferences.enableTunneledPlayback &&
                    status.isPermissionGranted
                if (trackSelector.parameters.tunnelingEnabled != shouldTunnel) {
                    trackSelector.setParameters(
                        trackSelector.buildUponParameters()
                            .setTunnelingEnabled(shouldTunnel),
                    )
                }
                if (status.isBinderAlive &&
                    !status.isPermissionGranted &&
                    playerPreferences.enableTunneledPlayback
                ) {
                    preferencesRepository.updatePlayerPreferences {
                        it.copy(enableTunneledPlayback = false)
                    }
                }
            }
        }

        try {
            mediaSession = MediaSession.Builder(
                this,
                player,
            ).apply {
                setBitmapLoader(
                    SizeLimitedBitmapLoader(
                        DataSourceBitmapLoader.Builder(this@PlayerService)
                            .setMaximumOutputDimension(MAX_SESSION_ARTWORK_SIZE * 2 - 1)
                            .build(),
                        MAX_SESSION_ARTWORK_SIZE,
                        false,
                    ),
                )
                setSessionActivity(
                    PendingIntent.getActivity(
                        this@PlayerService,
                        0,
                        Intent(
                            this@PlayerService,
                            PlayerActivity::class.java,
                        ),
                        PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
                setCallback(mediaSessionCallback)
                setCustomLayout(
                    listOf(
                        CommandButton.Builder(ICON_UNDEFINED)
                            .setCustomIconResId(coreUiR.drawable.ic_close)
                            .setDisplayName(getString(coreUiR.string.stop_player_session))
                            .setSessionCommand(CustomCommands.STOP_PLAYER_SESSION.sessionCommand)
                            .setEnabled(true)
                            .build(),
                    ),
                )
            }.build()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player ?: return
        if (!player.playWhenReady || player.mediaItemCount == 0 ||
            player.playbackState == Player.STATE_ENDED
        ) {
            serviceScope.launch { savePositionAndStopSession() }
        }
    }

    private suspend fun savePositionAndStopSession() {
        cancelPendingMediaItems()
        val generation = ++playbackRequestGeneration
        mediaSession?.run {
            val mediaItem = player.currentMediaItem
            val position = player.currentPosition
            player.clearMediaItems()
            player.stop()
            mediaItem?.let {
                mediaRepository.updateMediumPosition(
                    uri = mediaItem.mediaId,
                    position = position,
                )
            }
        }
        if (generation == playbackRequestGeneration) stopSelf()
    }

    private fun cancelPendingMediaItems() {
        // Cancelling drains Media3's queued commands, which may submit another queue.
        while (true) {
            val request = pendingMediaItemsRequest ?: return
            pendingMediaItemsRequest = null
            request.cancel(false)
        }
    }

    override fun onDestroy() {
        cancelPendingMediaItems()
        super.onDestroy()
        artworkLoadJob?.cancel()
        streamProbeJob?.cancel()
        mainHandler.removeCallbacks(publishDecoderStateRunnable)
        displayListener?.let { displayManager?.unregisterDisplayListener(it) }
        displayListener = null
        shizukuAuthHandle?.close()
        shizukuAuthHandle = null
        loudnessEnhancer?.release()
        loudnessEnhancer = null
        mediaSession?.run {
            player.clearMediaItems()
            player.stop()
            player.removeListener(playbackStateListener)
            (player as? ExoPlayer)?.removeVideoFrameMetadataListener(videoFrameMetadataListener)
            decoderManager.detach()
            player.release()
            release()
            mediaSession = null
        }
        // Queue release before a new service can open another connection.
        applicationScope.launch(start = CoroutineStart.UNDISPATCHED) { dataSourceFactory.release() }
        serviceScope.cancel()
    }

    private fun Long.validDurationOrNull(): Long? = takeIf { it != C.TIME_UNSET && it >= 0 }

    private suspend fun updatedMediaItemsWithMetadata(
        mediaItems: List<MediaItem>,
    ): List<MediaItem> = supervisorScope {
        val restoredItems = mediaItems.map { it.withRestoredStreamConfiguration() }
        val videoStatesByUri = if (restoredItems.size <= 1) {
            emptyMap()
        } else {
            mediaRepository.getVideoStates(uris = restoredItems.map { it.mediaId })
        }
        val defaultArtworkUri = getDefaultArtworkUri()
        restoredItems.map { mediaItem ->
            async {
                val uri = mediaItem.localConfiguration?.uri ?: mediaItem.mediaId.toUri()
                val isNetwork = mediaItem.isNetworkMediaItem()
                val isYoutube = YoutubeUrlParser.isYoutubeUrl(uri.toString()) ||
                    YoutubeUrlParser.isYoutubeUrl(mediaItem.mediaId)
                val cachedYoutube = if (isYoutube) {
                    youtubeStreamRepository.getCached(mediaItem.mediaId)?.metadata
                } else {
                    null
                }

                val video = if (isNetwork) {
                    null
                } else {
                    mediaRepository.getVideoByUri(
                        uri = mediaItem.mediaId,
                    )
                }
                val videoState = if (restoredItems.size <= 1) {
                    mediaRepository.getVideoState(uri = mediaItem.mediaId)
                } else {
                    videoStatesByUri[mediaItem.mediaId]
                }

                val externalSubs = videoState?.externalSubs ?: emptyList()
                val savedAudio = videoState?.externalAudio.orEmpty()
                val externalAudio = if (savedAudio.isEmpty()) {
                    emptyList()
                } else {
                    withContext(Dispatchers.IO) {
                        savedAudio.filter { audioUri ->
                            runCatching {
                                contentResolver.openAssetFileDescriptor(
                                    audioUri,
                                    "r",
                                )?.use { true } == true
                            }
                                .getOrDefault(defaultValue = false)
                        }
                    }
                }
                val localSubs = if (!isNetwork) {
                    (videoState?.path ?: getPath(uri = uri))?.let {
                        File(it).getLocalSubtitles(
                            context = this@PlayerService,
                            excludeSubsList = externalSubs,
                        )
                    } ?: emptyList()
                } else {
                    emptyList()
                }

                val existingSubConfigurations =
                    mediaItem.localConfiguration?.subtitleConfigurations ?: emptyList()
                val subConfigurations = if (localSubs.isEmpty() && externalSubs.isEmpty()) {
                    emptyList()
                } else {
                    (localSubs + externalSubs).map { subtitleUri ->
                        uriToSubtitleConfiguration(
                            uri = subtitleUri,
                            subtitleEncoding = playerPreferences.subtitleTextEncoding,
                        )
                    }
                }

                // Local items get a placeholder now and their real artwork in the background;
                // network items have no thumbnail to extract, so keep any supplied artwork.
                val artworkUri = if (isYoutube) {
                    mediaItem.mediaMetadata.artworkUri
                        ?: cachedYoutube?.thumbnailUrl?.toUri()
                        ?: defaultArtworkUri
                } else if (isNetwork) {
                    mediaItem.mediaMetadata.artworkUri ?: defaultArtworkUri
                } else {
                    defaultArtworkUri
                }

                val title = if (isYoutube) {
                    mediaItem.mediaMetadata.title?.takeIf { it.isNotBlank() }
                        ?: cachedYoutube?.title
                } else {
                    mediaItem.mediaMetadata.title ?: video?.nameWithExtension
                        ?: getFilenameFromUri(uri = uri)
                }
                val artist = mediaItem.mediaMetadata.artist ?: cachedYoutube?.uploaderName
                val durationMs = mediaItem.mediaMetadata.durationMs
                    ?: cachedYoutube?.durationMs?.takeIf { it > 0L }
                val positionMs = mediaItem.mediaMetadata.positionMs ?: videoState?.position
                val videoScale = mediaItem.mediaMetadata.videoZoom ?: videoState?.videoScale
                val audioTrackIndex =
                    mediaItem.mediaMetadata.audioTrackIndex ?: videoState?.audioTrackIndex
                val subtitleTrackIndex =
                    mediaItem.mediaMetadata.subtitleTrackIndex ?: videoState?.subtitleTrackIndex
                val subtitleDelay =
                    mediaItem.mediaMetadata.subtitleDelayMilliseconds
                        ?: videoState?.subtitleDelayMilliseconds
                val subtitleSpeed =
                    mediaItem.mediaMetadata.subtitleSpeed ?: videoState?.subtitleSpeed
                val audioDelay =
                    mediaItem.mediaMetadata.audioDelayMilliseconds
                        ?: videoState?.audioDelayMilliseconds
                val preferProgramStreamReader = mediaItem.prefersProgramStreamReader()

                mediaItem.buildUpon().apply {
                    if (existingSubConfigurations.isNotEmpty() || subConfigurations.isNotEmpty()) {
                        setSubtitleConfigurations(existingSubConfigurations + subConfigurations)
                    }
                    setMediaMetadata(
                        MediaMetadata.Builder().apply {
                            setTitle(title)
                            setArtist(artist)
                            setDurationMs(durationMs)
                            setArtworkUri(artworkUri)
                            setExtras(
                                positionMs = positionMs,
                                videoScale = videoScale,
                                audioTrackIndex = audioTrackIndex.takeIf {
                                    externalAudio == savedAudio
                                },
                                subtitleTrackIndex = subtitleTrackIndex,
                                subtitleDelayMilliseconds = subtitleDelay,
                                subtitleSpeed = subtitleSpeed,
                                audioDelayMilliseconds = audioDelay,
                                videoDecoderMode = mediaItem.mediaMetadata.videoDecoderMode,
                                audioDecoderMode = mediaItem.mediaMetadata.audioDecoderMode,
                                ffmpegExtraction = mediaItem.mediaMetadata.ffmpegExtraction ||
                                    preferProgramStreamReader,
                                forceFfmpegExtraction =
                                    mediaItem.mediaMetadata.forceFfmpegExtraction,
                            )
                        }.build(),
                    )
                }.build().let { updated ->
                    if (externalAudio.isEmpty()) {
                        updated
                    } else {
                        updated.withExternalAudio(uris = externalAudio)
                    }
                }
            }
        }.awaitAll()
    }

    private fun publishDecoderState() {
        val session = mediaSession ?: return
        val recoveryState = decoderRecoveryManager.state
        val exoPlayer = session.player as? ExoPlayer
        val activeStreamInfo = resolveActiveStreamInfo(session.player)
        val hasActiveHdr = when (activeStreamInfo.hdrFormat) {
            null -> isHdrVideo(exoPlayer?.videoFormat)
            ActiveHdrFormat.SDR -> false
            else -> true
        }
        session.sessionExtras = Bundle(session.sessionExtras).apply {
            putBoolean(
                HDR_VIDEO_KEY,
                hasActiveHdr,
            )
            putString(
                CustomCommands.VIDEO_DECODER_MODE_KEY,
                decoderManager.activeVideoMode?.playerMode()?.let {
                    if (it == DecoderMode.HARDWARE &&
                        session.player.currentMediaItem?.usesFfmpegExtractor == true
                    ) {
                        DecoderMode.HW_PLUS
                    } else {
                        it
                    }
                }?.name,
            )
            putString(
                CustomCommands.AUDIO_DECODER_MODE_KEY,
                decoderManager.activeAudioMode?.playerMode()?.name,
            )
            putString(
                CustomCommands.DECODER_RECOVERY_STATUS_KEY,
                recoveryState.status.name,
            )
            putString(
                CustomCommands.DECODER_RECOVERY_TRACK_TYPE_KEY,
                recoveryState.trackType?.name,
            )
            putString(
                CustomCommands.UNSUPPORTED_DECODER_MODE_KEY,
                recoveryState.unsupportedMode?.name,
            )
            putString(
                CustomCommands.ACTIVE_STREAM_HDR_FORMAT_KEY,
                activeStreamInfo.hdrFormat?.name,
            )
            putString(
                CustomCommands.ACTIVE_STREAM_CODEC_NAME_KEY,
                activeStreamInfo.codecName,
            )
            putLong(
                CustomCommands.ACTIVE_STREAM_BITRATE_BPS_KEY,
                activeStreamInfo.bitrateBps ?: -1L,
            )
        }
    }

    private fun resolveActiveStreamInfo(player: Player): ActiveStreamInfo {
        val exoPlayer = player as? ExoPlayer
        return ActiveStreamInfoResolver.resolve(
            ActiveStreamSignals(
                activeVideoMode = decoderManager.activeVideoMode?.playerMode(),
                decoderName = activeVideoDecoderName,
                playerVideoFormat = exoPlayer?.videoFormat,
                selectedTrackFormat = player.selectedVideoTrackFormat(),
                frameOutputInfo = frameOutputInfo,
                codecInfo = activeCodecInfo,
                displayHdrCapabilities = displayHdrCapabilities,
                probedStreamInfo = probedStreamInfo,
            ),
        )
    }

    private fun Player.selectedVideoTrackFormat(): Format? {
        for (group in currentTracks.groups) {
            if (group.type != C.TRACK_TYPE_VIDEO || !group.isSelected) continue
            for (trackIndex in 0 until group.length) {
                if (group.isTrackSelected(trackIndex)) {
                    return group.getTrackFormat(trackIndex)
                }
            }
        }
        return null
    }

    private fun refreshDisplayHdrCapabilities() {
        val updated = AndroidDisplayHdrCapabilities.read(applicationContext)
        if (updated != displayHdrCapabilities) {
            displayHdrCapabilities = updated
            publishDecoderState()
        }
    }

    private fun probeStreamForMediaItem(mediaItem: MediaItem?) {
        streamProbeJob?.cancel()
        probedStreamInfo = null
        currentProbedMediaId = mediaItem?.mediaId
        val uri = mediaItem?.localConfiguration?.uri ?: return
        if (mediaItem.isNetworkMediaItem()) return
        val targetMediaId = mediaItem.mediaId
        streamProbeJob = serviceScope.launch {
            val result = LocalMediaStreamProbe.probe(
                context = applicationContext,
                uri = uri,
            )
            val player = mediaSession?.player
            if (player?.currentMediaItem?.mediaId == targetMediaId) {
                probedStreamInfo = result
                publishDecoderState()
                maybeFallbackOnSilentContainerFailure(player.currentTracks)
            }
        }
    }

    private fun retryDecoderWith(retry: DecoderRetry): Boolean {
        val player = mediaSession?.player as? ExoPlayer ?: return false
        val currentItem = player.currentMediaItem ?: return false
        if (!decoderRecoveryManager.takeRetry(retry)) return false
        val shouldPrepare = player.playerError != null
        // An in-place seek can interrupt the FFmpeg reader during decoder recovery.
        val restartFfmpegReader = retry.trackType == DecoderTrackType.VIDEO &&
            retry.mode == DecoderMode.FFMPEG &&
            currentItem.usesFfmpegExtractor &&
            !ffmpegReaderFailed
        val keepInitialResumePosition = !isMediaItemReady &&
            (currentItem.hasApiPosition || playerPreferences.resume == Resume.YES) &&
            (currentItem.mediaMetadata.positionMs ?: 0L) > 0L
        if (retry.trackType == DecoderTrackType.VIDEO &&
            !restartFfmpegReader &&
            !keepInitialResumePosition &&
            player.currentPosition in 1L until DECODER_RESTART_WINDOW_MS
        ) {
            player.seekTo(0)
        }
        val preservedPositionMs = resolveFallbackPositionMs(
            player = player,
            item = currentItem,
        )
        selectDecoder(
            trackType = retry.trackType,
            mode = retry.mode,
            reloadReader = restartFfmpegReader,
            forceFfmpegExtraction = retry.forceFfmpegExtraction,
            positionOverrideMs = preservedPositionMs,
        )
        if (shouldPrepare && player.mediaItemCount > 0) {
            player.prepare()
        }
        return true
    }

    private fun handleUnsupportedTracks(tracks: Tracks) {
        if (handleUnsupportedTrack(
                tracks = tracks,
                trackType = DecoderTrackType.VIDEO,
            )
        ) {
            return
        }
        if (handleUnsupportedTrack(
                tracks = tracks,
                trackType = DecoderTrackType.AUDIO,
            )
        ) {
            return
        }
        maybeFallbackOnSilentContainerFailure(tracks)
    }

    internal fun maybeFallbackOnSilentContainerFailure(
        tracks: Tracks,
        playbackState: Int = mediaSession?.player?.playbackState ?: Player.STATE_IDLE,
    ): Boolean {
        val player = mediaSession?.player ?: return false
        val item = player.currentMediaItem ?: return false
        if (silentFallbackAttempted || ffmpegReaderFailed || item.usesFfmpegExtractor) return false
        if (item.videoDecoderBackend != DecoderMode.HARDWARE &&
            item.videoDecoderBackend != DecoderMode.FFMPEG
        ) {
            return false
        }
        if (!item.copy(videoDecoderMode = DecoderMode.HW_PLUS).usesFfmpegExtractor) return false
        if (item.isTextOrImageOnlyMediaItem(tracks)) return false

        if (playbackState != Player.STATE_READY && playbackState != Player.STATE_ENDED) return false

        val videoGroups = tracks.groups.count { it.type == C.TRACK_TYPE_VIDEO }
        val audioGroups = tracks.groups.count { it.type == C.TRACK_TYPE_AUDIO }
        val unmappedVideo = trackSelector.unmappedTrackCount(C.TRACK_TYPE_VIDEO)
        val unmappedAudio = trackSelector.unmappedTrackCount(C.TRACK_TYPE_AUDIO)

        val zeroMediaTracks =
            videoGroups == 0 && audioGroups == 0 && unmappedVideo == 0 && unmappedAudio == 0

        val probe = probedStreamInfo
        val allowMissingProbedFallback = item.videoDecoderBackend == DecoderMode.FFMPEG ||
            (
                (item.mediaMetadata.videoDecoderMode ?: DecoderMode.AUTO) == DecoderMode.AUTO &&
                    !isActiveHdrVideo(player)
                )
        val missingProbedStream = playbackState == Player.STATE_READY &&
            allowMissingProbedFallback &&
            item.mediaMetadata.externalAudio.isEmpty() &&
            probe != null &&
            (
                (probe.hasAudioStream && audioGroups == 0 && unmappedAudio == 0) ||
                    (probe.hasVideoStream && videoGroups == 0 && unmappedVideo == 0)
                )

        if (!zeroMediaTracks && !missingProbedStream) return false
        silentFallbackAttempted = true
        Logger.logInfo(
            tag = DECODER_LOG_TAG,
            message = "Triggering FFmpeg fallback for silent container mismatch " +
                "(zeroMediaTracks=$zeroMediaTracks, missingProbedStream=$missingProbedStream)",
        )
        if (item.videoDecoderBackend == DecoderMode.FFMPEG) {
            val targetPositionMs = resolveFallbackPositionMs(
                player = player,
                item = item,
            )
            if (player.playbackState != Player.STATE_IDLE) {
                player.stop()
            }
            reloadSource(
                item = item.copy(ffmpegExtraction = true),
                positionOverrideMs = targetPositionMs,
            )
            player.prepare()
            publishDecoderState()
        } else {
            handleDecoderFailure(
                trackType = DecoderTrackType.VIDEO,
                initializing = !isMediaItemReady,
            )
        }
        return true
    }

    private fun tryFallbackYoutubeHdrVideo(
        player: Player?,
        item: MediaItem,
        error: PlaybackException,
    ): Boolean {
        if (player == null || item.videoDecoderBackend != DecoderMode.HARDWARE) return false
        val exoPlayer = player as? ExoPlayer
        val rendererFormat = (error as? ExoPlaybackException)?.rendererFormat
        val selectedFormat = player.selectedVideoTrackFormat()
        val failedIsHdr = isHdrVideo(rendererFormat) ||
            isHdrVideo(exoPlayer?.videoFormat) ||
            isHdrVideo(selectedFormat)
        if (!failedIsHdr) return false

        val fallback = selectYoutubeFallbackVideoGroup(
            tracks = player.currentTracks,
            failedGroupIds = youtubeFailedVideoGroupIds,
            failedFormat = rendererFormat ?: exoPlayer?.videoFormat ?: selectedFormat,
        )
        if (fallback != null) {
            val (failedGroupId, nextGroup, supportedIndices) = fallback
            if (failedGroupId != null) {
                youtubeFailedVideoGroupIds += failedGroupId
            }
            val targetPositionMs = resolveFallbackPositionMs(
                player = player,
                item = item,
            )
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .setOverrideForType(
                    TrackSelectionOverride(
                        nextGroup.mediaTrackGroup,
                        supportedIndices,
                    ),
                )
                .build()
            if (targetPositionMs > 0L) {
                player.seekTo(targetPositionMs)
            }
            decoderRecoveryManager.onNonDecoderError()
            publishDecoderState()
            player.prepare()
            return true
        }

        if (youtubeHdrDisabledMediaIds.add(item.mediaId)) {
            val targetPositionMs = resolveFallbackPositionMs(
                player = player,
                item = item,
            )
            if (player.playbackState != Player.STATE_IDLE) {
                player.stop()
            }
            decoderRecoveryManager.onNonDecoderError()
            reloadSource(
                item = item,
                positionOverrideMs = targetPositionMs,
            )
            publishDecoderState()
            player.prepare()
            return true
        }

        return false
    }

    private fun isActiveHdrVideo(player: Player): Boolean {
        val exoPlayer = player as? ExoPlayer
        if (isHdrVideo(exoPlayer?.videoFormat)) return true
        val probe = probedStreamInfo ?: return false
        return probe.colorTransfer == C.COLOR_TRANSFER_ST2084 ||
            probe.colorTransfer == C.COLOR_TRANSFER_HLG ||
            probe.hasHdrStaticInfo ||
            probe.hasHdr10Plus
    }

    private fun MediaItem.isTextOrImageOnlyMediaItem(tracks: Tracks): Boolean {
        if (tracks.groups.any { it.type == C.TRACK_TYPE_IMAGE }) return true
        val mimeType = localConfiguration?.mimeType?.lowercase() ?: return false
        return mimeType.startsWith("text/") ||
            mimeType.startsWith("image/") ||
            mimeType == MimeTypes.APPLICATION_SUBRIP ||
            mimeType == MimeTypes.APPLICATION_TTML
    }

    private fun handleUnsupportedTrack(tracks: Tracks, trackType: DecoderTrackType): Boolean {
        val player = mediaSession?.player
        if (player?.playerError != null) return false
        val item = player?.currentMediaItem
        val mediaTrackType = trackType.mediaTrackType
        val groups = tracks.groups.filter { it.type == mediaTrackType }
        val hasTrack =
            groups.isNotEmpty() || trackSelector.unmappedTrackCount(trackType = mediaTrackType) > 0
        if (!hasTrack || groups.any { it.isSupported(true) }) return false
        if (trackType == DecoderTrackType.AUDIO &&
            item != null &&
            item.blocksFfmpegFallbackForDrm(
                trackType = trackType,
                tracks = tracks,
            )
        ) {
            return false
        }

        handleDecoderFailure(trackType = trackType)
        return true
    }

    private fun MediaItem.blocksFfmpegFallbackForDrm(
        trackType: DecoderTrackType,
        error: PlaybackException? = null,
        tracks: Tracks? = null,
    ): Boolean {
        val currentMode = when (trackType) {
            DecoderTrackType.VIDEO -> videoDecoderBackend
            DecoderTrackType.AUDIO -> mediaMetadata.audioDecoderMode ?: DecoderMode.AUTO
        }
        if (currentMode == DecoderMode.FFMPEG) return false
        return hasDrmContext(
            trackType = trackType,
            error = error,
            tracks = tracks,
        )
    }

    private fun MediaItem.hasDrmContext(
        trackType: DecoderTrackType,
        error: PlaybackException? = null,
        tracks: Tracks? = null,
    ): Boolean {
        if (localConfiguration?.drmConfiguration != null) return true
        if (streamPlaybackSpec?.effectiveDrmScheme != null) return true
        val playbackError = error as? ExoPlaybackException
        if (playbackError?.rendererFormat?.cryptoType?.let { it != C.CRYPTO_TYPE_NONE } == true) {
            return true
        }
        if (error != null &&
            generateSequence<Throwable>(error) { it.cause }.take(16).any {
                it is MediaDrmException ||
                    it is MediaCodec.CryptoException ||
                    it is DrmSession.DrmSessionException
            }
        ) {
            return true
        }
        val mediaTrackType = trackType.mediaTrackType
        return tracks?.groups?.any { group ->
            group.type == mediaTrackType &&
                (0 until group.length).any { index ->
                    group.getTrackFormat(index).cryptoType != C.CRYPTO_TYPE_NONE ||
                        group.getTrackSupport(index) == C.FORMAT_UNSUPPORTED_DRM
                }
        } == true
    }

    private fun handleDecoderFailure(
        trackType: DecoderTrackType,
        initializing: Boolean = false,
        retrySoftwareReader: Boolean = false,
        forceFfmpegExtraction: Boolean = false,
    ) {
        val item = mediaSession?.player?.currentMediaItem ?: return
        val mode = when (trackType) {
            DecoderTrackType.VIDEO -> item.videoDecoderBackend
            DecoderTrackType.AUDIO -> item.mediaMetadata.audioDecoderMode ?: DecoderMode.AUTO
        }
        val recentVideoSelection = videoDecoderSelectionTimeMs?.let {
            SystemClock.elapsedRealtime() - it < DECODER_RESTART_WINDOW_MS
        } == true
        val candidateForceProgressive =
            forceFfmpegExtraction || item.mediaMetadata.forceFfmpegExtraction
        val retry = decoderRecoveryManager.onDecoderFailure(
            trackType = trackType,
            mode = mode,
            requestedMode = if (trackType == DecoderTrackType.VIDEO) {
                item.mediaMetadata.videoDecoderMode ?: mode
            } else {
                mode
            },
            retrySoftwareReader = retrySoftwareReader,
            preferSoftware = trackType == DecoderTrackType.VIDEO && mode == DecoderMode.HW_PLUS &&
                !ffmpegReaderFailed && item.prefersProgramStreamReader(),
            forceFfmpegExtraction = candidateForceProgressive,
            canTryHwPlus = trackType == DecoderTrackType.VIDEO && !ffmpegReaderFailed &&
                item.withVideoDecoder(
                    mode = DecoderMode.HW_PLUS,
                    useFfmpegForSoftware = true,
                    forceFfmpegExtraction = candidateForceProgressive,
                ).usesFfmpegExtractor,
            showConfirmation =
                trackType == DecoderTrackType.AUDIO || initializing || recentVideoSelection,
        )
        publishDecoderState()
        if (retry == null) return
        retryDecoderWith(retry)
    }

    private fun selectDecoder(
        trackType: DecoderTrackType,
        mode: DecoderMode,
        reloadReader: Boolean = false,
        forceFfmpegExtraction: Boolean = false,
        positionOverrideMs: Long? = null,
    ) {
        val player = mediaSession?.player
        val mediaItem = player?.currentMediaItem
        val updatedItem = mediaItem?.let {
            when (trackType) {
                DecoderTrackType.VIDEO -> it.withServiceVideoDecoder(
                    mode = mode,
                    forceFfmpegExtraction = forceFfmpegExtraction,
                )

                DecoderTrackType.AUDIO -> it.copy(audioDecoderMode = mode)
            }
        }
        val shouldReloadSource = trackType == DecoderTrackType.VIDEO &&
            mediaItem != null && updatedItem != null &&
            (reloadReader || mediaItem.usesFfmpegExtractor != updatedItem.usesFfmpegExtractor)
        val capturedPositionMs = if (shouldReloadSource && player != null && mediaItem != null) {
            positionOverrideMs ?: resolveFallbackPositionMs(
                player = player,
                item = mediaItem,
            )
        } else {
            null
        }
        // Release the old source before the new renderer can select its tracks.
        val restartPlayer = shouldReloadSource && player != null &&
            player.playbackState != Player.STATE_IDLE
        if (restartPlayer) player.stop()

        when (trackType) {
            DecoderTrackType.VIDEO -> decoderManager.selectVideoDecoder(
                mode = (
                    if (mode == DecoderMode.AUTO) {
                        DecoderMode.HARDWARE
                    } else {
                        mode
                    }
                    ).systemDecoderMode,
            )

            DecoderTrackType.AUDIO -> decoderManager.selectAudioDecoder(
                mode = mode.systemDecoderMode,
            )
        }
        if (player != null && mediaItem != null && updatedItem != null) {
            if (shouldReloadSource) {
                reloadSource(
                    item = updatedItem,
                    positionOverrideMs = capturedPositionMs,
                )
                if (restartPlayer) player.prepare()
            } else if (!updatedItem.matchesDecoderConfig(mediaItem)) {
                player.replaceMediaItem(
                    player.currentMediaItemIndex,
                    updatedItem,
                )
            }
        }
        publishDecoderState()
    }

    private fun MediaItem.matchesDecoderConfig(other: MediaItem): Boolean = this == other &&
        mediaMetadata.videoDecoderMode == other.mediaMetadata.videoDecoderMode &&
        mediaMetadata.audioDecoderMode == other.mediaMetadata.audioDecoderMode &&
        mediaMetadata.ffmpegExtraction == other.mediaMetadata.ffmpegExtraction &&
        mediaMetadata.forceFfmpegExtraction == other.mediaMetadata.forceFfmpegExtraction

    private fun refreshPlaylistAndRetry(player: Player, item: MediaItem, playlistId: Long) {
        val failedUri = item.localConfiguration?.uri?.toString() ?: item.mediaId
        val failedMediaId = item.mediaId
        val title = item.mediaMetadata.title?.toString()
        val targetPositionMs = resolveFallbackPositionMs(
            player = player,
            item = item,
        )
        val resumePlayback = player.playWhenReady
        serviceScope.launch {
            val refreshedPlaylist = runCatching {
                val playlist = playlistRepository.getPlaylist(playlistId) ?: return@runCatching null
                if (playlist.type != PlaylistType.M3U_URL) return@runCatching null
                val source = playlist.source
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: return@runCatching null
                m3uParser.parseUrl(source).getOrThrow()
            }.getOrNull()
            val refreshedUri = refreshedPlaylist?.let { parsed ->
                M3UPlaylistUriMatcher.findRefreshedUri(
                    items = parsed.items,
                    previousUri = failedUri,
                    previousTitle = title,
                )
            }
            if (refreshedPlaylist == null || refreshedUri == null || refreshedUri == failedUri) {
                onPlaylistRefreshNotApplied()
                return@launch
            }
            runCatching {
                playlistRepository.replaceM3UItems(
                    playlistId,
                    refreshedPlaylist.items,
                )
            }
            if (player.currentMediaItem?.mediaId != failedMediaId) return@launch
            val queue = runCatching {
                playlistRepository.getPlaylist(playlistId)
                    ?.toMediaQueue(
                        selectedUri = refreshedUri,
                        playlistId = playlistId,
                    )
            }.getOrNull()
            if (queue == null) {
                onPlaylistRefreshNotApplied()
                return@launch
            }
            if (player.playbackState != Player.STATE_IDLE) {
                player.stop()
            }
            player.setMediaItems(
                queue.mediaItems,
                queue.startIndex,
                targetPositionMs,
            )
            player.prepare()
            if (resumePlayback) {
                player.play()
            }
        }
    }

    private fun onPlaylistRefreshNotApplied() {
        decoderRecoveryManager.onNonDecoderError()
        publishDecoderState()
    }

    private fun resolveFallbackPositionMs(player: Player, item: MediaItem): Long {
        val current = player.currentPosition.takeIf { it > 0L }
        if (current != null) return current
        val saved = item.mediaMetadata.positionMs?.takeIf {
            it > 0L && (item.hasApiPosition || playerPreferences.resume == Resume.YES)
        }
        return saved ?: 0L
    }

    private fun MediaItem.prefersProgramStreamReader(): Boolean =
        (mediaMetadata.videoDecoderMode ?: DecoderMode.AUTO) == DecoderMode.AUTO &&
            isMpegProgramStream(this@PlayerService)

    private fun MediaItem.withServiceVideoDecoder(
        mode: DecoderMode,
        forceFfmpegExtraction: Boolean = false,
    ): MediaItem = withVideoDecoder(
        mode = mode,
        useFfmpegForSoftware = !ffmpegReaderFailed &&
            (usesFfmpegExtractor || !requiresStandardReaderForSoftware(this@PlayerService)),
        // The standard PS reader can misidentify DVD LPCM as AC-3.
        useFfmpegForAuto = !ffmpegReaderFailed &&
            (mediaMetadata.ffmpegExtraction || isMpegProgramStream(this@PlayerService)),
        forceFfmpegExtraction = forceFfmpegExtraction || mediaMetadata.forceFfmpegExtraction,
    )

    private fun reloadSource(item: MediaItem, positionOverrideMs: Long? = null) {
        val player = mediaSession?.player ?: return
        pendingSourceReloadId = item.mediaId
        player.reloadCurrentMediaItem(
            item = item,
            positionOverrideMs = positionOverrideMs,
        )
    }

    private fun restoreDecoderChoices(mediaItem: MediaItem?) {
        val explicitVideoMode = mediaItem?.mediaMetadata?.videoDecoderMode
        val explicitAudioMode = mediaItem?.mediaMetadata?.audioDecoderMode
        if (explicitVideoMode != null) {
            selectDecoder(
                DecoderTrackType.VIDEO,
                mode = explicitVideoMode,
            )
        } else {
            decoderManager.selectVideoDecoder(mode = DecoderMode.HARDWARE.systemDecoderMode)
            publishDecoderState()
        }
        if (explicitAudioMode != null) {
            selectDecoder(
                DecoderTrackType.AUDIO,
                mode = explicitAudioMode,
            )
        } else {
            decoderManager.selectAudioDecoder(mode = DecoderMode.AUTO.systemDecoderMode)
            publishDecoderState()
        }
    }

    private fun DefaultTrackSelector.unmappedTrackCount(trackType: Int): Int {
        val trackGroups = currentMappedTrackInfo?.unmappedTrackGroups ?: return 0
        return (0 until trackGroups.length).count { index -> trackGroups[index].type == trackType }
    }

    private fun PlaybackException.decoderTrackType(): DecoderTrackType? {
        if (isAudioSinkFailure) return DecoderTrackType.AUDIO
        val playbackError = this as? ExoPlaybackException ?: return null
        val formatTrackType = MimeTypes.getTrackType(playbackError.rendererFormat?.sampleMimeType)
        val mediaTrackType = formatTrackType.takeIf {
            it == C.TRACK_TYPE_VIDEO || it == C.TRACK_TYPE_AUDIO
        } ?: trackSelector.currentMappedTrackInfo
            ?.takeIf { playbackError.rendererIndex in 0 until it.rendererCount }
            ?.getRendererType(playbackError.rendererIndex)

        return when (mediaTrackType) {
            C.TRACK_TYPE_VIDEO -> DecoderTrackType.VIDEO
            C.TRACK_TYPE_AUDIO -> DecoderTrackType.AUDIO
            else -> null
        }
    }

    private fun getDefaultArtworkUri(): Uri = Uri.Builder().apply {
        val defaultArtwork = R.drawable.artwork_default
        scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
        authority(resources.getResourcePackageName(defaultArtwork))
        appendPath(resources.getResourceTypeName(defaultArtwork))
        appendPath(resources.getResourceEntryName(defaultArtwork))
    }.build()

    private fun loadArtworkForCurrentMediaItem() {
        artworkLoadJob?.cancel()
        artworkLoadJob = serviceScope.launch(Dispatchers.Main) {
            val player = mediaSession?.player ?: return@launch
            val currentMediaItem = player.currentMediaItem ?: return@launch
            if (currentMediaItem.mediaMetadata.artworkData != null) return@launch

            val artworkUri = loadArtworkForMediaItem(mediaItem = currentMediaItem)
                ?: getDefaultArtworkUri()

            val updatedPlayer = mediaSession?.player ?: return@launch
            val updatedMediaItem = updatedPlayer.currentMediaItem ?: return@launch
            if (updatedMediaItem.mediaId != currentMediaItem.mediaId) return@launch

            updatedPlayer.replaceMediaItem(
                updatedPlayer.currentMediaItemIndex,
                updatedMediaItem.withArtwork(uri = artworkUri),
            )
        }
    }
    private suspend fun loadArtworkForMediaItem(mediaItem: MediaItem): Uri? =
        withContext(Dispatchers.IO) {
            val defaultArtwork = getDefaultArtworkUri()
            val uri = mediaItem.mediaMetadata.artworkUri
                ?.takeUnless { it == defaultArtwork }
                ?: if (mediaItem.isNetworkMediaItem()) {
                    return@withContext null
                } else {
                    mediaItem.mediaId.toUri()
                }
            return@withContext try {
                val request = ImageRequest.Builder(context = this@PlayerService)
                    .data(data = uri)
                    .size(
                        width = 512,
                        height = 512,
                    )
                    .build()
                imageLoader.execute(request = request)
                val diskCache = imageLoader.diskCache ?: return@withContext null
                return@withContext diskCache.openSnapshot(uri.toString())?.use { snapshot ->
                    snapshot.data.toFile().toUri()
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                null
            }
        }

    private fun MediaItem.isNetworkMediaItem(): Boolean {
        val uri = localConfiguration?.uri ?: return false
        return uri.scheme?.lowercase() in REMOTE_SCHEMES || NetworkUri.isNetworkUri(uri = uri)
    }

    private fun MediaItem.withArtwork(uri: Uri): MediaItem = buildUpon()
        .setMediaMetadata(
            mediaMetadata.buildUpon()
                .setArtworkUri(uri)
                .build(),
        )
        .build()

    private fun prefetchNextYoutubeItem(player: Player) {
        val nextIndex = player.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET || nextIndex !in 0 until player.mediaItemCount) return
        val nextItem = player.getMediaItemAt(nextIndex)
        val nextUrl = nextItem.localConfiguration?.uri?.toString() ?: nextItem.mediaId
        if (YoutubeUrlParser.isYoutubeUrl(nextUrl)) {
            youtubeStreamRepository.prefetch(nextUrl)
        }
    }

    private fun enrichYoutubeMediaItemMetadata(resolved: ResolvedYoutubePlayback) {
        val player = mediaSession?.player ?: return
        val targetMediaId = resolved.metadata.canonicalUrl
        val defaultArtwork = getDefaultArtworkUri()
        for (index in 0 until player.mediaItemCount) {
            val existing = player.getMediaItemAt(index)
            if (existing.mediaId != targetMediaId) continue

            val currentMeta = existing.mediaMetadata
            val newTitle = currentMeta.title?.takeIf { it.isNotBlank() }
                ?: resolved.metadata.title
            val newArtist = currentMeta.artist?.takeIf { it.isNotBlank() }
                ?: resolved.metadata.uploaderName
            val existingArtwork = currentMeta.artworkUri?.takeUnless { it == defaultArtwork }
            val newArtwork = existingArtwork
                ?: resolved.metadata.thumbnailUrl?.toUri()
                ?: currentMeta.artworkUri
            val newDuration = currentMeta.durationMs
                ?: resolved.metadata.durationMs.takeIf { it > 0L }

            if (newTitle == currentMeta.title &&
                newArtist == currentMeta.artist &&
                newArtwork == currentMeta.artworkUri &&
                newDuration == currentMeta.durationMs
            ) {
                continue
            }

            val updated = existing.buildUpon()
                .setMediaMetadata(
                    currentMeta.buildUpon()
                        .setTitle(newTitle)
                        .setArtist(newArtist)
                        .setArtworkUri(newArtwork)
                        .setDurationMs(newDuration)
                        .build(),
                )
                .build()
            player.replaceMediaItem(
                index,
                updated,
            )
            if (index == player.currentMediaItemIndex &&
                newArtwork != null &&
                newArtwork != defaultArtwork
            ) {
                loadArtworkForCurrentMediaItem()
            }
        }
    }
}

internal fun PlaybackException.isPlaylistAuthorizationFailure(): Boolean =
    generateSequence<Throwable>(this) { it.cause }
        .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
        .any { it.responseCode == 401 || it.responseCode == 403 }

internal val PlaybackException.isAudioSinkFailure: Boolean
    get() = when (errorCode) {
        PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
        PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED,
        PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_INIT_FAILED,
        PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_WRITE_FAILED,
        -> true

        else -> false
    }

internal val PlaybackException.isDecoderFailure: Boolean
    get() = isAudioSinkFailure || when (errorCode) {
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED,
        -> true

        else -> false
    }

private val DecoderTrackType.mediaTrackType: Int
    get() = when (this) {
        DecoderTrackType.VIDEO -> C.TRACK_TYPE_VIDEO
        DecoderTrackType.AUDIO -> C.TRACK_TYPE_AUDIO
    }

@UnstableApi
internal fun createPlayerLoadControl(backBufferDurationSeconds: Int): DefaultLoadControl {
    val clampedSeconds = backBufferDurationSeconds.coerceIn(
        PlayerPreferences.MIN_BACK_BUFFER_DURATION,
        PlayerPreferences.MAX_BACK_BUFFER_DURATION,
    )
    val backBufferDurationMs = clampedSeconds * MILLIS_PER_SECOND
    return DefaultLoadControl.Builder()
        .setBackBuffer(
            backBufferDurationMs,
            backBufferDurationMs > 0,
        )
        .build()
}

@UnstableApi
internal data class YoutubeVideoFallbackSelection(
    val failedGroupId: String?,
    val nextGroup: Tracks.Group,
    val supportedTrackIndices: List<Int>,
)

@UnstableApi
private data class YoutubeVideoFallbackCandidate(
    val group: Tracks.Group,
    val supportedTrackIndices: List<Int>,
    val formats: List<Format>,
)

@UnstableApi
internal fun selectYoutubeFallbackVideoGroup(
    tracks: Tracks,
    failedGroupIds: Set<String>,
    failedFormat: Format?,
): YoutubeVideoFallbackSelection? {
    val videoGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
    if (videoGroups.isEmpty()) return null

    val failedGroup = videoGroups.firstOrNull { it.isSelected }
        ?: videoGroups.firstOrNull { group ->
            failedFormat?.id != null &&
                (0 until group.length).any { group.getTrackFormat(it).id == failedFormat.id }
        }
        ?: videoGroups.firstOrNull { group ->
            failedFormat != null &&
                (0 until group.length).any { index ->
                    val candidate = group.getTrackFormat(index)
                    candidate.sampleMimeType == failedFormat.sampleMimeType &&
                        candidate.codecs == failedFormat.codecs &&
                        isHdrVideo(candidate) == isHdrVideo(failedFormat)
                }
        }
    val failedGroupId = failedGroup?.mediaTrackGroup?.id
    val excludedIds = failedGroupIds + listOfNotNull(failedGroupId)

    val candidateGroups = videoGroups.mapNotNull { group ->
        if (group === failedGroup) return@mapNotNull null
        if (group.mediaTrackGroup.id in excludedIds) return@mapNotNull null
        val supportedIndices = (0 until group.length).filter { group.isTrackSupported(it) }
        if (supportedIndices.isEmpty()) return@mapNotNull null
        val formats = supportedIndices.map { group.getTrackFormat(it) }
        YoutubeVideoFallbackCandidate(
            group = group,
            supportedTrackIndices = supportedIndices,
            formats = formats,
        )
    }

    val bestCandidate = candidateGroups.maxWithOrNull(
        compareBy<YoutubeVideoFallbackCandidate> { candidate ->
            candidate.formats.any { isHdrVideo(it) }
        }.thenBy { candidate ->
            candidate.formats.maxOfOrNull { format ->
                format.width.coerceAtLeast(0) * format.height.coerceAtLeast(0)
            } ?: 0
        }.thenBy { candidate ->
            candidate.formats.maxOfOrNull { format -> format.bitrate.coerceAtLeast(0) } ?: 0
        },
    ) ?: return null

    return YoutubeVideoFallbackSelection(
        failedGroupId = failedGroupId,
        nextGroup = bestCandidate.group,
        supportedTrackIndices = bestCandidate.supportedTrackIndices,
    )
}

private const val MILLIS_PER_SECOND = 1_000
private const val DECODER_RESTART_WINDOW_MS = 5_000L
private const val DECODER_LOG_TAG = "Decoder"
private const val FFMPEG_HDR_REJECTION_MESSAGE =
    "HDR metadata is not supported by FFmpeg extraction; use HW"
private const val MAX_SESSION_ARTWORK_SIZE = 500

@get:UnstableApi
@set:UnstableApi
private var Player.playerSpecificSkipSilenceEnabled: Boolean
    @OptIn(UnstableApi::class)
    get() = when (this) {
        is ExoPlayer -> this.skipSilenceEnabled
        else -> false
    }
    set(value) {
        when (this) {
            is ExoPlayer -> this.skipSilenceEnabled = value
        }
    }

@get:UnstableApi
@set:UnstableApi
private var Player.playerSpecificAudioDelayMilliseconds: Long
    @OptIn(UnstableApi::class)
    get() = when (this) {
        is ExoPlayer -> this.audioDelayMilliseconds
        else -> 0L
    }
    set(value) {
        when (this) {
            is ExoPlayer -> this.audioDelayMilliseconds = value
        }
    }

@get:UnstableApi
@set:UnstableApi
private var Player.playerSpecificSubtitleDelayMilliseconds: Long
    @OptIn(UnstableApi::class)
    get() = when (this) {
        is ExoPlayer -> this.subtitleDelayMilliseconds
        else -> 0L
    }
    set(value) {
        when (this) {
            is ExoPlayer -> this.subtitleDelayMilliseconds = value
        }
    }

@get:UnstableApi
@set:UnstableApi
private var Player.playerSpecificSubtitleSpeed: Float
    @OptIn(UnstableApi::class)
    get() = when (this) {
        is ExoPlayer -> this.subtitleSpeed
        else -> 0f
    }
    set(value) {
        when (this) {
            is ExoPlayer -> this.subtitleSpeed = value
        }
    }

/** Schemes Media3 streams over the network itself, as opposed to reading from local storage. */
private val REMOTE_SCHEMES = setOf(
    "http",
    "https",
    "rtsp",
)
