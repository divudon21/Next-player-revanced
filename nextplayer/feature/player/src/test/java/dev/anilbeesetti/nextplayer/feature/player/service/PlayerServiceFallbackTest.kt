package dev.anilbeesetti.nextplayer.feature.player.service

import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.session.MediaSession
import coil3.ImageLoader
import com.google.common.util.concurrent.ListenableFuture
import com.sun.net.httpserver.HttpServer
import dev.anilbeesetti.nextplayer.core.common.di.DiQualifiers
import dev.anilbeesetti.nextplayer.core.data.models.VideoState
import dev.anilbeesetti.nextplayer.core.data.playlist.M3UParser
import dev.anilbeesetti.nextplayer.core.data.repository.MediaRepository
import dev.anilbeesetti.nextplayer.core.data.repository.PlaylistRepository
import dev.anilbeesetti.nextplayer.core.data.repository.PreferencesRepository
import dev.anilbeesetti.nextplayer.core.data.repository.fake.FakeMediaRepository
import dev.anilbeesetti.nextplayer.core.data.repository.fake.FakePreferencesRepository
import dev.anilbeesetti.nextplayer.core.media.network.NetworkClientFactory
import dev.anilbeesetti.nextplayer.core.media.network.NetworkConnectionResolver
import dev.anilbeesetti.nextplayer.core.media.network.datasource.NetworkSessions
import dev.anilbeesetti.nextplayer.core.media.network.datasource.NextDataSourceFactory
import dev.anilbeesetti.nextplayer.core.model.M3UPlaylist
import dev.anilbeesetti.nextplayer.core.model.M3UPlaylistItem
import dev.anilbeesetti.nextplayer.core.model.PlaylistItemRecord
import dev.anilbeesetti.nextplayer.core.model.PlaylistRecord
import dev.anilbeesetti.nextplayer.core.model.PlaylistSummary
import dev.anilbeesetti.nextplayer.core.model.PlaylistType
import dev.anilbeesetti.nextplayer.core.model.Resume
import dev.anilbeesetti.nextplayer.feature.player.extensions.audioDecoderMode
import dev.anilbeesetti.nextplayer.feature.player.extensions.audioDelayMilliseconds
import dev.anilbeesetti.nextplayer.feature.player.extensions.copy
import dev.anilbeesetti.nextplayer.feature.player.extensions.ffmpegExtraction
import dev.anilbeesetti.nextplayer.feature.player.extensions.forceFfmpegExtraction
import dev.anilbeesetti.nextplayer.feature.player.extensions.positionMs
import dev.anilbeesetti.nextplayer.feature.player.extensions.videoDecoderMode
import dev.anilbeesetti.nextplayer.feature.player.extensions.withExternalAudio
import dev.anilbeesetti.nextplayer.feature.player.hdr.ProbedStreamInfo
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderRecoveryStatus
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderTrackType
import dev.anilbeesetti.nextplayer.feature.player.utils.buildStreamMediaItem
import dev.anilbeesetti.nextplayer.feature.player.utils.withPlaylistId
import java.io.EOFException
import java.io.IOException
import java.net.InetSocketAddress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PlayerServiceFallbackTest {
    private val preferences = FakePreferencesRepository()
    private val savedVideoStates = mutableMapOf<String, VideoState>()
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val playlistRepository = FakePlaylistRepository()

    @Before
    fun setUp() {
        startKoin {
            modules(
                modules = module {
                    single<CoroutineScope>(named(DiQualifiers.APPLICATION_SCOPE)) {
                        applicationScope
                    }
                    single<PreferencesRepository> { preferences }
                    single<PlaylistRepository> { playlistRepository }
                    single {
                        M3UParser(
                            context = RuntimeEnvironment.getApplication(),
                            ioDispatcher = Dispatchers.Unconfined,
                        )
                    }
                    single<MediaRepository> {
                        object : MediaRepository by FakeMediaRepository() {
                            override suspend fun getVideoState(uri: String): VideoState? =
                                savedVideoStates[uri]
                        }
                    }
                    single { ImageLoader.Builder(RuntimeEnvironment.getApplication()).build() }
                    single {
                        NextDataSourceFactory(
                            RuntimeEnvironment.getApplication(),
                            sessions = NetworkSessions(
                                resolver = NetworkConnectionResolver { null },
                                clientFactory = NetworkClientFactory {
                                    error(message = "No network playback in this test")
                                },
                            ),
                        )
                    }
                },
            )
        }
    }

    @After
    fun tearDown() {
        applicationScope.cancel()
        stopKoin()
    }

    @Test
    fun containerErrorFallsBackToHwPlusEvenWhenSidecarsAreAttached() =
        withSession { service, player ->
            val videoUri = Uri.parse("file:///storage/emulated/0/Movies/broken.mkv")
            val subUri = Uri.parse("file:///storage/emulated/0/Movies/broken.srt")
            val audioUri = Uri.parse("file:///storage/emulated/0/Movies/broken.mka")
            val item = MediaItem.Builder()
                .setMediaId(videoUri.toString())
                .setUri(videoUri)
                .setSubtitleConfigurations(
                    listOf(
                        MediaItem.SubtitleConfiguration.Builder(subUri)
                            .setMimeType(MimeTypes.APPLICATION_SUBRIP)
                            .build(),
                    ),
                )
                .build()
                .withExternalAudio(uris = listOf(audioUri))

            player.setMediaItem(item)
            shadowOf(Looper.getMainLooper()).idle()

            val cause = ParserException.createForMalformedContainer(
                "bad ebml",
                null,
            )
            analyticsListener(service).onLoadError(
                eventTime(),
                LoadEventInfo(
                    1L,
                    DataSpec(videoUri),
                    0L,
                ),
                MediaLoadData(C.DATA_TYPE_MEDIA),
                cause,
                false,
            )
            playbackListener(service).onPlayerError(
                PlaybackException(
                    "malformed",
                    cause,
                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                ),
            )
            shadowOf(Looper.getMainLooper()).idle()

            val updated = checkNotNull(player.currentMediaItem)
            assertEquals(
                DecoderMode.HW_PLUS,
                updated.mediaMetadata.videoDecoderMode,
            )
            assertTrue(updated.mediaMetadata.ffmpegExtraction)
            assertTrue(updated.usesFfmpegExtractor)
        }

    @Test
    fun sidecarSubtitleAndSidecarAudioErrorsDoNotForceVideoFallback() =
        withSession { service, player ->
            val videoUri = Uri.parse("file:///storage/emulated/0/Movies/healthy.mp4")
            val subUri = Uri.parse("file:///storage/emulated/0/Movies/corrupt.srt")
            val audioUri = Uri.parse("file:///storage/emulated/0/Movies/corrupt.mka")
            val item = MediaItem.Builder()
                .setMediaId(videoUri.toString())
                .setUri(videoUri)
                .setSubtitleConfigurations(
                    listOf(
                        MediaItem.SubtitleConfiguration.Builder(subUri)
                            .setMimeType(MimeTypes.APPLICATION_SUBRIP)
                            .build(),
                    ),
                )
                .build()
                .withExternalAudio(uris = listOf(audioUri))

            player.setMediaItem(item)
            shadowOf(Looper.getMainLooper()).idle()

            val subError = ParserException.createForMalformedContainer(
                "bad srt",
                null,
            )
            analyticsListener(service).onLoadError(
                eventTime(),
                LoadEventInfo(
                    1L,
                    DataSpec(subUri),
                    0L,
                ),
                MediaLoadData(C.DATA_TYPE_MEDIA),
                subError,
                false,
            )
            playbackListener(service).onPlayerError(
                PlaybackException(
                    "sub fail",
                    subError,
                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                ),
            )
            shadowOf(Looper.getMainLooper()).idle()

            assertFalse(checkNotNull(player.currentMediaItem).usesFfmpegExtractor)

            val audioSidecarError = SidecarSourceException(
                uri = audioUri,
                cause = EOFException("truncated external audio"),
            )
            playbackListener(service).onPlayerError(
                ExoPlaybackException.createForSource(
                    audioSidecarError,
                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                ),
            )
            shadowOf(Looper.getMainLooper()).idle()

            assertFalse(checkNotNull(player.currentMediaItem).usesFfmpegExtractor)
        }

    @Test
    fun midPlaybackAndResumeFallbacksPreserveTargetPositionAcrossSourceReload() =
        withSession { service, player ->
            val videoUri = Uri.parse("file:///storage/emulated/0/Movies/midfail.mkv")
            val item = MediaItem.Builder()
                .setMediaId(videoUri.toString())
                .setUri(videoUri)
                .build()
                .copy(positionMs = 1_500L)

            player.setMediaItem(item)
            shadowOf(Looper.getMainLooper()).idle()
            player.seekTo(25_000L)
            shadowOf(Looper.getMainLooper()).idle()

            playbackListener(service).onPlayerError(
                ExoPlaybackException.createForSource(
                    EOFException("truncated index"),
                    PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                ),
            )
            shadowOf(Looper.getMainLooper()).idle()

            assertTrue(checkNotNull(player.currentMediaItem).usesFfmpegExtractor)
            assertEquals(
                25_000L,
                player.currentPosition,
            )

            runBlocking { preferences.updatePlayerPreferences { it.copy(resume = Resume.YES) } }
            val resumeItem = MediaItem.Builder()
                .setMediaId("file:///storage/emulated/0/Movies/resume.mkv")
                .setUri("file:///storage/emulated/0/Movies/resume.mkv")
                .build()
                .copy(positionMs = 2_500L)
            player.setMediaItem(resumeItem)
            shadowOf(Looper.getMainLooper()).idle()
            player.seekTo(2_500L)
            shadowOf(Looper.getMainLooper()).idle()
            setField(
                service,
                "isMediaItemReady",
                false,
            )

            playbackListener(service).onPlayerError(
                PlaybackException(
                    "bad container",
                    null,
                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                ),
            )
            shadowOf(Looper.getMainLooper()).idle()

            assertTrue(checkNotNull(player.currentMediaItem).usesFfmpegExtractor)
            assertEquals(
                2_500L,
                player.currentPosition,
            )
        }

    @Test
    fun misnamedLocalProgressiveEnablesForceFfmpegWhileRemoteManifestStaysStandard() =
        withSession { service, player ->
            val localMisnamed = MediaItem.fromUri(
                "file:///storage/emulated/0/Download/recording.m3u8",
            )
            player.setMediaItem(localMisnamed)
            shadowOf(Looper.getMainLooper()).idle()

            playbackListener(service).onPlayerError(
                PlaybackException(
                    "not actually hls",
                    ParserException.createForMalformedManifest(
                        "invalid header",
                        null,
                    ),
                    PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
                ),
            )
            shadowOf(Looper.getMainLooper()).idle()

            val updatedLocal = checkNotNull(player.currentMediaItem)
            assertTrue(updatedLocal.mediaMetadata.forceFfmpegExtraction)
            assertTrue(updatedLocal.mediaMetadata.ffmpegExtraction)
            assertTrue(updatedLocal.usesFfmpegExtractor)

            val remoteHls = MediaItem.fromUri("https://example.test/live/stream.m3u8")
            player.setMediaItem(remoteHls)
            shadowOf(Looper.getMainLooper()).idle()

            playbackListener(service).onPlayerError(
                PlaybackException(
                    "broken remote hls",
                    ParserException.createForMalformedManifest(
                        "bad playlist",
                        null,
                    ),
                    PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
                ),
            )
            shadowOf(Looper.getMainLooper()).idle()

            val updatedRemote = checkNotNull(player.currentMediaItem)
            assertFalse(updatedRemote.mediaMetadata.forceFfmpegExtraction)
            assertFalse(updatedRemote.usesFfmpegExtractor)
        }

    @Test
    fun audioTrackInitFailureFallsBackToFfmpegSoftwareAudio() = withSession { service, player ->
        player.setMediaItem(
            MediaItem.fromUri("file:///storage/emulated/0/Movies/eac3.mkv"),
        )
        shadowOf(Looper.getMainLooper()).idle()

        playbackListener(service).onPlayerError(
            PlaybackException(
                "audio track init failed",
                null,
                PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
            ),
        )
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(
            DecoderMode.FFMPEG,
            player.currentMediaItem?.mediaMetadata?.audioDecoderMode,
        )
        assertEquals(
            DecoderRecoveryStatus.RECOVERING,
            recoveryManager(service).state.status,
        )
    }

    @Test
    fun silentZeroTrackAndMissingProbedStreamRecoverSdrWhileProtectingHdrAndImages() =
        withSession { service, player ->
            player.setMediaItem(
                MediaItem.fromUri("file:///storage/emulated/0/Movies/silent-zero.mkv"),
            )
            shadowOf(Looper.getMainLooper()).idle()

            assertFalse(
                service.maybeFallbackOnSilentContainerFailure(
                    Tracks.EMPTY,
                    playbackState = Player.STATE_IDLE,
                ),
            )
            assertTrue(
                service.maybeFallbackOnSilentContainerFailure(
                    Tracks.EMPTY,
                    playbackState = Player.STATE_READY,
                ),
            )
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(checkNotNull(player.currentMediaItem).usesFfmpegExtractor)
            assertFalse(
                service.maybeFallbackOnSilentContainerFailure(
                    Tracks.EMPTY,
                    playbackState = Player.STATE_READY,
                ),
            )

            val videoGroup = Tracks.Group(
                TrackGroup(
                    Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H264).build(),
                ),
                false,
                intArrayOf(C.FORMAT_HANDLED),
                booleanArrayOf(true),
            )
            val videoOnlyTracks = Tracks(listOf(videoGroup))

            player.setMediaItem(
                MediaItem.fromUri("file:///storage/emulated/0/Movies/hdr.mp4"),
            )
            shadowOf(Looper.getMainLooper()).idle()
            setField(
                service,
                "probedStreamInfo",
                ProbedStreamInfo(
                    hasVideoStream = true,
                    hasAudioStream = true,
                    colorTransfer = C.COLOR_TRANSFER_ST2084,
                    hasHdrStaticInfo = true,
                ),
            )
            assertFalse(
                service.maybeFallbackOnSilentContainerFailure(
                    videoOnlyTracks,
                    playbackState = Player.STATE_READY,
                ),
            )
            assertFalse(checkNotNull(player.currentMediaItem).usesFfmpegExtractor)

            player.setMediaItem(
                MediaItem.fromUri("file:///storage/emulated/0/Movies/sdr-missing-audio.mp4"),
            )
            shadowOf(Looper.getMainLooper()).idle()
            setField(
                service,
                "probedStreamInfo",
                ProbedStreamInfo(
                    hasVideoStream = true,
                    hasAudioStream = true,
                    colorTransfer = C.COLOR_TRANSFER_SDR,
                ),
            )
            assertTrue(
                service.maybeFallbackOnSilentContainerFailure(
                    videoOnlyTracks,
                    playbackState = Player.STATE_READY,
                ),
            )
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(checkNotNull(player.currentMediaItem).usesFfmpegExtractor)

            val imageGroup = Tracks.Group(
                TrackGroup(
                    Format.Builder().setSampleMimeType(MimeTypes.IMAGE_JPEG).build(),
                ),
                false,
                intArrayOf(C.FORMAT_HANDLED),
                booleanArrayOf(true),
            )
            player.setMediaItem(
                MediaItem.fromUri("file:///storage/emulated/0/Pictures/photo.jpg"),
            )
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(
                service.maybeFallbackOnSilentContainerFailure(
                    Tracks(listOf(imageGroup)),
                    playbackState = Player.STATE_READY,
                ),
            )
        }

    @Test
    fun programStreamDefaultsToFfmpegExtractionOnSetMediaItems() = withSession { service, _ ->
        val vob = MediaItem.fromUri("file:///storage/emulated/0/Movies/VIDEO_TS.VOB")
        val resolved = awaitFuture(
            callback(service).onSetMediaItems(
                session(service),
                controllerInfo(),
                mutableListOf(vob),
                0,
                0L,
            ),
        )
        val resolvedItem = resolved.mediaItems.single()
        assertTrue(resolvedItem.mediaMetadata.ffmpegExtraction)
        assertTrue(resolvedItem.usesFfmpegExtractor)
    }

    @Test
    fun hwPlusHdrRejectionFallsBackToSoftwareWhilePreservingFfmpegReader() =
        withSession { service, player ->
            val videoUri = Uri.parse("file:///storage/emulated/0/Movies/dv-broken.mkv")
            player.setMediaItem(
                MediaItem.Builder()
                    .setMediaId(videoUri.toString())
                    .setUri(videoUri)
                    .build(),
            )
            shadowOf(Looper.getMainLooper()).idle()

            playbackListener(service).onPlayerError(
                ExoPlaybackException.createForRenderer(
                    Exception("hw init failed"),
                    "MediaCodecVideoRenderer",
                    0,
                    Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H265).build(),
                    C.FORMAT_HANDLED,
                    null,
                    false,
                    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                ),
            )
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(
                DecoderMode.HW_PLUS,
                player.currentMediaItem?.mediaMetadata?.videoDecoderMode,
            )

            val hdrCause = ParserException.createForMalformedContainer(
                "FFmpeg could not probe media",
                IOException("HDR metadata is not supported by FFmpeg extraction; use HW"),
            )
            playbackListener(service).onPlayerError(
                PlaybackException(
                    "hdr metadata rejected",
                    hdrCause,
                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                ),
            )
            shadowOf(Looper.getMainLooper()).idle()

            val updated = checkNotNull(player.currentMediaItem)
            assertFalse(
                PlayerService::class.java
                    .getDeclaredField("ffmpegReaderFailed")
                    .apply { isAccessible = true }
                    .getBoolean(service),
            )
            assertEquals(
                DecoderMode.FFMPEG,
                updated.mediaMetadata.videoDecoderMode,
            )
            assertTrue(updated.usesFfmpegExtractor)
        }

    @Test
    fun handleUnsupportedTracksTriggersVideoFallbackWithoutConcurrentAudioFallback() =
        withSession { service, player ->
            player.setMediaItem(
                MediaItem.fromUri("file:///storage/emulated/0/Movies/unsupported-both.mkv"),
            )
            shadowOf(Looper.getMainLooper()).idle()

            val unsupportedVideo = Tracks.Group(
                TrackGroup(
                    Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H265).build(),
                ),
                false,
                intArrayOf(C.FORMAT_UNSUPPORTED_SUBTYPE),
                booleanArrayOf(false),
            )
            val unsupportedAudio = Tracks.Group(
                TrackGroup(
                    Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AC3).build(),
                ),
                false,
                intArrayOf(C.FORMAT_UNSUPPORTED_SUBTYPE),
                booleanArrayOf(false),
            )
            PlayerService::class.java
                .getDeclaredMethod(
                    "handleUnsupportedTracks",
                    Tracks::class.java,
                )
                .apply { isAccessible = true }
                .invoke(
                    service,
                    Tracks(
                        listOf(
                            unsupportedVideo,
                            unsupportedAudio,
                        ),
                    ),
                )
            shadowOf(Looper.getMainLooper()).idle()

            val updated = checkNotNull(player.currentMediaItem)
            assertEquals(
                DecoderMode.HW_PLUS,
                updated.mediaMetadata.videoDecoderMode,
            )
            assertNullAudioMode(updated)
            assertEquals(
                DecoderTrackType.VIDEO,
                recoveryManager(service).state.trackType,
            )
        }

    @Test
    fun softwareSilentContainerFailureReloadsWithFfmpegExtractionWhileKeepingFfmpegMode() =
        withSession { service, player ->
            val mp4 = MediaItem.fromUri("file:///storage/emulated/0/Movies/silent-software.mp4")
                .copy(
                    videoDecoderMode = DecoderMode.FFMPEG,
                    ffmpegExtraction = false,
                )
            player.setMediaItem(mp4)
            shadowOf(Looper.getMainLooper()).idle()

            assertFalse(checkNotNull(player.currentMediaItem).usesFfmpegExtractor)
            assertTrue(
                service.maybeFallbackOnSilentContainerFailure(
                    Tracks.EMPTY,
                    playbackState = Player.STATE_READY,
                ),
            )
            shadowOf(Looper.getMainLooper()).idle()

            val updated = checkNotNull(player.currentMediaItem)
            assertEquals(
                DecoderMode.FFMPEG,
                updated.mediaMetadata.videoDecoderMode,
            )
            assertTrue(updated.mediaMetadata.ffmpegExtraction)
            assertTrue(updated.usesFfmpegExtractor)
            assertFalse(
                service.maybeFallbackOnSilentContainerFailure(
                    Tracks.EMPTY,
                    playbackState = Player.STATE_READY,
                ),
            )
        }

    @Test
    fun audioDelayRestoresFromVideoStateAndSurvivesCustomCommandsAndSourceReload() =
        withSession { service, player ->
            val uri = "file:///storage/emulated/0/Movies/synced.mkv"
            savedVideoStates[uri] = VideoState(
                path = uri,
                position = 0L,
                audioTrackIndex = null,
                subtitleTrackIndex = null,
                externalSubs = emptyList(),
                videoScale = 1f,
                subtitleDelayMilliseconds = 0L,
                subtitleSpeed = 1f,
                audioDelayMilliseconds = 450L,
            )
            val item = MediaItem.Builder()
                .setMediaId(uri)
                .setUri(uri)
                .build()
            val resolved = awaitFuture(
                callback(service).onSetMediaItems(
                    session(service),
                    controllerInfo(),
                    mutableListOf(item),
                    0,
                    0L,
                ),
            )
            val restoredItem = resolved.mediaItems.single()
            assertEquals(
                450L,
                restoredItem.mediaMetadata.audioDelayMilliseconds,
            )

            player.setMediaItem(restoredItem)
            shadowOf(Looper.getMainLooper()).idle()

            val initialDelay = awaitFuture(
                callback(service).onCustomCommand(
                    session(service),
                    controllerInfo(),
                    CustomCommands.GET_AUDIO_DELAY.sessionCommand,
                    Bundle.EMPTY,
                ),
            ).extras.getLong(CustomCommands.AUDIO_DELAY_KEY)
            assertEquals(
                450L,
                initialDelay,
            )

            awaitFuture(
                callback(service).onCustomCommand(
                    session(service),
                    controllerInfo(),
                    CustomCommands.SET_AUDIO_DELAY.sessionCommand,
                    Bundle().apply {
                        putLong(
                            CustomCommands.AUDIO_DELAY_KEY,
                            -600L,
                        )
                    },
                ),
            )
            shadowOf(Looper.getMainLooper()).idle()

            playbackListener(service).onPlayerError(
                PlaybackException(
                    "malformed",
                    ParserException.createForMalformedContainer(
                        "bad ebml",
                        null,
                    ),
                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                ),
            )
            shadowOf(Looper.getMainLooper()).idle()

            assertEquals(
                -600L,
                player.currentMediaItem?.mediaMetadata?.audioDelayMilliseconds,
            )
            val afterReloadDelay = awaitFuture(
                callback(service).onCustomCommand(
                    session(service),
                    controllerInfo(),
                    CustomCommands.GET_AUDIO_DELAY.sessionCommand,
                    Bundle.EMPTY,
                ),
            ).extras.getLong(CustomCommands.AUDIO_DELAY_KEY)
            assertEquals(
                -600L,
                afterReloadDelay,
            )
        }

    @Test
    fun drmDecoderFailureOnHardwareDoesNotFallbackToFfmpeg() = withSession { service, player ->
        val clearKeyUrl = "https://cdn.example.com/live/channel.mpd" +
            "|drmScheme=clearkey" +
            "&drmLicense=00112233445566778899aabbccddeeff:ffeeddccbbaa99887766554433221100"
        val item = buildStreamMediaItem(rawUri = clearKeyUrl)
        player.setMediaItem(item)
        shadowOf(Looper.getMainLooper()).idle()

        playbackListener(service).onPlayerError(
            ExoPlaybackException.createForRenderer(
                IllegalStateException("MediaCodec failed"),
                "MediaCodecVideoRenderer",
                0,
                Format.Builder()
                    .setSampleMimeType(MimeTypes.VIDEO_H264)
                    .setCryptoType(C.CRYPTO_TYPE_FRAMEWORK)
                    .build(),
                C.FORMAT_HANDLED,
                null,
                false,
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            ),
        )
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(
            null,
            player.currentMediaItem?.mediaMetadata?.videoDecoderMode,
        )
        assertEquals(
            DecoderRecoveryStatus.NONE,
            recoveryManager(service).state.status,
        )
    }

    @Test
    fun drmStreamManuallySetToFfmpegStillRecoversToHardware() = withSession { service, player ->
        val clearKeyUrl = "https://cdn.example.com/live/channel.mpd" +
            "|drmScheme=clearkey" +
            "&drmLicense=00112233445566778899aabbccddeeff:ffeeddccbbaa99887766554433221100"
        val item = buildStreamMediaItem(rawUri = clearKeyUrl)
            .copy(videoDecoderMode = DecoderMode.FFMPEG)
        player.setMediaItem(item)
        shadowOf(Looper.getMainLooper()).idle()

        playbackListener(service).onPlayerError(
            ExoPlaybackException.createForRenderer(
                IllegalStateException("FFmpeg rejects DRM"),
                "FfmpegVideoRenderer",
                0,
                Format.Builder()
                    .setSampleMimeType(MimeTypes.VIDEO_H264)
                    .setCryptoType(C.CRYPTO_TYPE_FRAMEWORK)
                    .build(),
                C.FORMAT_UNSUPPORTED_DRM,
                null,
                false,
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            ),
        )
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(
            DecoderMode.HARDWARE,
            player.currentMediaItem?.mediaMetadata?.videoDecoderMode,
        )
    }

    @Test
    fun drmEncryptedUnsupportedAudioDoesNotSwitchToFfmpeg() = withSession { service, player ->
        val clearKeyUrl = "https://cdn.example.com/live/channel.mpd" +
            "|drmScheme=clearkey" +
            "&drmLicense=00112233445566778899aabbccddeeff:ffeeddccbbaa99887766554433221100"
        player.setMediaItem(buildStreamMediaItem(rawUri = clearKeyUrl))
        shadowOf(Looper.getMainLooper()).idle()

        val supportedVideo = Tracks.Group(
            TrackGroup(
                Format.Builder()
                    .setSampleMimeType(MimeTypes.VIDEO_H264)
                    .setCryptoType(C.CRYPTO_TYPE_FRAMEWORK)
                    .build(),
            ),
            false,
            intArrayOf(C.FORMAT_HANDLED),
            booleanArrayOf(true),
        )
        val unsupportedAudio = Tracks.Group(
            TrackGroup(
                Format.Builder()
                    .setSampleMimeType(MimeTypes.AUDIO_E_AC3)
                    .setCryptoType(C.CRYPTO_TYPE_FRAMEWORK)
                    .build(),
            ),
            false,
            intArrayOf(C.FORMAT_UNSUPPORTED_SUBTYPE),
            booleanArrayOf(false),
        )
        PlayerService::class.java
            .getDeclaredMethod(
                "handleUnsupportedTracks",
                Tracks::class.java,
            )
            .apply { isAccessible = true }
            .invoke(
                service,
                Tracks(
                    listOf(
                        supportedVideo,
                        unsupportedAudio,
                    ),
                ),
            )
        shadowOf(Looper.getMainLooper()).idle()

        assertNullAudioMode(checkNotNull(player.currentMediaItem))
        assertEquals(
            DecoderRecoveryStatus.NONE,
            recoveryManager(service).state.status,
        )
    }

    private fun assertNullAudioMode(item: MediaItem) {
        assertEquals(
            null,
            item.mediaMetadata.audioDecoderMode,
        )
    }

    private fun <T> awaitFuture(future: ListenableFuture<T>): T {
        val deadline = System.nanoTime() + 5_000_000_000L
        while (!future.isDone && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        assertTrue(
            "Future did not complete",
            future.isDone,
        )
        return future.get()
    }

    @Test
    fun forbiddenPlaylistStreamRefreshesPlaylistAndReloadsQueue() = withSession { service, player ->
        val staleUri =
            "https://cdn.example/live/index.mpd?__hdnea__=st=1~exp=1000~hmac=stale"
        val freshUri =
            "https://cdn.example/live/index.mpd?__hdnea__=st=1~exp=4102444800~hmac=fresh"
        val server = HttpServer.create(
            InetSocketAddress(
                "127.0.0.1",
                0,
            ),
            0,
        )
        server.createContext("/jtv.m3u") { exchange ->
            val body = buildString {
                appendLine("#EXTM3U")
                appendLine("#EXTINF:-1 tvg-name=\"Star Gold Thrills\",Star Gold Thrills")
                appendLine(freshUri)
            }.toByteArray()
            exchange.sendResponseHeaders(
                200,
                body.size.toLong(),
            )
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            playlistRepository.record = PlaylistRecord(
                id = 7,
                name = "Jio",
                type = PlaylistType.M3U_URL,
                source = "http://127.0.0.1:${server.address.port}/jtv.m3u",
                items = listOf(
                    PlaylistItemRecord(
                        position = 0,
                        uri = staleUri,
                        title = "Star Gold Thrills",
                    ),
                ),
                lastRefreshedAt = 0L,
            )
            val item = buildStreamMediaItem(
                rawUri = staleUri,
                mediaId = staleUri,
                mediaMetadata = MediaMetadata.Builder()
                    .setTitle("Star Gold Thrills")
                    .build(),
                isExplicitPlaylist = true,
            ).withPlaylistId(7)
            player.setMediaItem(item)
            shadowOf(Looper.getMainLooper()).idle()

            val httpError = HttpDataSource.InvalidResponseCodeException(
                403,
                "Forbidden",
                null,
                emptyMap(),
                DataSpec(Uri.parse(staleUri)),
                ByteArray(0),
            )
            playbackListener(service).onPlayerError(
                ExoPlaybackException.createForSource(
                    httpError,
                    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                ),
            )
            shadowOf(Looper.getMainLooper()).idle()

            assertEquals(
                freshUri,
                player.currentMediaItem?.localConfiguration?.uri?.toString(),
            )
            assertEquals(
                freshUri,
                playlistRepository.record?.items?.single()?.uri,
            )
        } finally {
            server.stop(0)
        }
    }

    private fun withSession(check: (PlayerService, Player) -> Unit) {
        val controller = Robolectric.buildService(PlayerService::class.java).create()
        val service = controller.get()
        try {
            check(
                service,
                session(service).player,
            )
        } finally {
            controller.destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun session(service: PlayerService): MediaSession =
        PlayerService::class.java.getDeclaredField("mediaSession")
            .apply { isAccessible = true }.get(service) as MediaSession

    private fun callback(service: PlayerService): MediaSession.Callback =
        PlayerService::class.java.getDeclaredField("mediaSessionCallback")
            .apply { isAccessible = true }.get(service) as MediaSession.Callback

    private fun playbackListener(service: PlayerService): Player.Listener =
        PlayerService::class.java.getDeclaredField("playbackStateListener")
            .apply { isAccessible = true }.get(service) as Player.Listener

    private fun analyticsListener(service: PlayerService): AnalyticsListener =
        PlayerService::class.java.getDeclaredField("decoderAnalyticsListener")
            .apply { isAccessible = true }.get(service) as AnalyticsListener

    private fun recoveryManager(service: PlayerService): DecoderRecoveryManager =
        PlayerService::class.java.getDeclaredField("decoderRecoveryManager")
            .apply { isAccessible = true }.get(service) as DecoderRecoveryManager

    private fun setField(target: Any, name: String, value: Any?) {
        PlayerService::class.java.getDeclaredField(name)
            .apply { isAccessible = true }
            .set(
                target,
                value,
            )
    }

    private fun controllerInfo() = MediaSession.ControllerInfo.createTestOnlyControllerInfo(
        "test",
        0,
        0,
        0,
        0,
        true,
        Bundle.EMPTY,
        true,
    )

    private fun eventTime() = AnalyticsListener.EventTime(
        0L,
        Timeline.EMPTY,
        0,
        null,
        0L,
        Timeline.EMPTY,
        0,
        null,
        0L,
        0L,
    )
}

private class FakePlaylistRepository : PlaylistRepository {
    var record: PlaylistRecord? = null

    override fun observePlaylists(): Flow<List<PlaylistSummary>> = MutableStateFlow(emptyList())

    override fun observePlaylist(playlistId: Long): Flow<PlaylistRecord?> = MutableStateFlow(record)

    override suspend fun getPlaylist(playlistId: Long): PlaylistRecord? = record

    override suspend fun create(name: String, videoUris: List<String>): Long = 0L

    override suspend fun createM3U(
        type: PlaylistType,
        source: String,
        playlist: M3UPlaylist,
    ): Long = 0L

    override suspend fun replaceM3UItems(playlistId: Long, items: List<M3UPlaylistItem>) {
        record = record?.copy(
            items = items.mapIndexed { index, item ->
                PlaylistItemRecord(
                    position = index,
                    uri = item.uri,
                    title = item.title,
                    tvgLogo = item.tvgLogo,
                    duration = item.duration,
                    groupTitle = item.groupTitle,
                )
            },
        )
    }

    override suspend fun updateM3UUrl(
        playlistId: Long,
        name: String,
        source: String,
        items: List<M3UPlaylistItem>,
    ) = Unit

    override suspend fun rename(playlistId: Long, name: String) = Unit

    override suspend fun delete(playlistId: Long) = Unit

    override suspend fun addVideos(playlistId: Long, videoUris: List<String>): Int = 0

    override suspend fun removeVideo(playlistId: Long, videoUri: String) = Unit

    override suspend fun replacePlaylistsOrder(orderedPlaylistIds: List<Long>) = Unit

    override suspend fun replaceOrder(playlistId: Long, orderedUris: List<String>) = Unit

    override suspend fun markVideoPlayed(playlistId: Long, videoUri: String) = Unit

    override suspend fun countFilePlaylistsBySource(source: String): Int = 0
}
