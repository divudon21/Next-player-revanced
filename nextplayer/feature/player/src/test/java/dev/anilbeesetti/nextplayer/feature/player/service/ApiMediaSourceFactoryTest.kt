package dev.anilbeesetti.nextplayer.feature.player.service

import android.content.Context
import android.media.MediaDrmException
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.drm.DrmSession.DrmSessionException
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaExtractor
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import androidx.media3.exoplayer.source.WrappingMediaSource
import androidx.media3.exoplayer.upstream.Loader
import dev.anilbeesetti.nextplayer.feature.player.extensions.copy
import dev.anilbeesetti.nextplayer.feature.player.extensions.withExternalAudio
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode
import dev.anilbeesetti.nextplayer.feature.player.utils.buildStreamMediaItem
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegMediaSourceFactory
import java.io.EOFException
import java.io.FileNotFoundException
import java.io.IOException
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ApiMediaSourceFactoryTest {
    private val context: Context
        get() = RuntimeEnvironment.getApplication()

    @Test
    fun sidecarParserFailureDoesNotMatchThePrimarySource() {
        val video = Uri.parse("https://example.test/video.mp4")
        val audio = Uri.parse("https://example.test/external.mka")
        val item = MediaItem.fromUri(video)
        assertFalse(
            item.hasPrimaryParserError(
                UnrecognizedInputFormatException(
                    "unsupported",
                    audio,
                ),
            ),
        )
        assertTrue(
            item.hasPrimaryParserError(
                UnrecognizedInputFormatException(
                    "unsupported",
                    video,
                ),
            ),
        )
    }

    @Test
    fun primaryParserErrorStillMatchesWhenSidecarSubtitlesOrExternalAudioExist() {
        val videoUri = Uri.parse("file:///storage/emulated/0/Movies/broken.mkv")
        val subUri = Uri.parse("file:///storage/emulated/0/Movies/broken.srt")
        val audioUri = Uri.parse("file:///storage/emulated/0/Movies/broken.mka")
        val item = MediaItem.Builder()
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

        assertTrue(
            item.hasPrimaryParserError(
                error = ParserException.createForMalformedContainer(
                    "bad ebml",
                    null,
                ),
                failedLoadUri = videoUri,
            ),
        )
        assertFalse(
            item.hasPrimaryParserError(
                error = ParserException.createForMalformedContainer(
                    "bad srt",
                    null,
                ),
                failedLoadUri = subUri,
            ),
        )
        assertFalse(
            item.hasPrimaryParserError(
                error = SidecarSourceException(
                    uri = audioUri,
                    cause = UnrecognizedInputFormatException(
                        "bad sidecar",
                        audioUri,
                    ),
                ),
            ),
        )
    }

    @Test
    fun classifiesDemuxerCrashesEofAndUnexpectedLoaderAsPrimaryErrors() {
        val item = MediaItem.fromUri("file:///storage/emulated/0/Movies/corrupt.avi")
        val malformedContainer = PlaybackException(
            "malformed container",
            null,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        )
        assertTrue(item.hasPrimaryParserError(malformedContainer))

        val unsupportedContainer = PlaybackException(
            "unsupported container",
            null,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        )
        assertTrue(item.hasPrimaryParserError(unsupportedContainer))

        val eofSourceError = ExoPlaybackException.createForSource(
            EOFException("unexpected eof"),
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        )
        assertTrue(item.hasPrimaryParserError(eofSourceError))

        val loaderCrash = ExoPlaybackException.createForSource(
            Loader.UnexpectedLoaderException(IndexOutOfBoundsException("bad box size")),
            PlaybackException.ERROR_CODE_UNSPECIFIED,
        )
        assertTrue(item.hasPrimaryParserError(loaderCrash))
    }

    @Test
    fun excludesNetworkFileNotFoundDrmAndInvalidHttpContentTypeFromFallback() {
        val item = MediaItem.fromUri("https://example.test/stream.mp4")
        val dnsError = ExoPlaybackException.createForSource(
            UnknownHostException("offline"),
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        )
        assertFalse(item.hasPrimaryParserError(dnsError))

        val notFound = ExoPlaybackException.createForSource(
            FileNotFoundException("missing"),
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
        )
        assertFalse(item.hasPrimaryParserError(notFound))

        val drmError = ExoPlaybackException.createForSource(
            DrmSessionException(
                MediaDrmException("drm"),
                PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED,
            ),
            PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED,
        )
        assertFalse(item.hasPrimaryParserError(drmError))

        val invalidHttpType = PlaybackException(
            "text/html",
            HttpDataSource.InvalidContentTypeException(
                "text/html",
                androidx.media3.datasource.DataSpec(Uri.parse("https://example.test/stream.mp4")),
            ),
            PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
        )
        assertFalse(item.hasPrimaryParserError(invalidHttpType))
    }

    @Test
    fun misnamedLocalProgressiveStreamsCanForceFfmpegExtractionWhileRemoteHlsCannot() {
        val localMisnamed = MediaItem.fromUri("file:///storage/emulated/0/Download/clip.m3u8")
        val manifestError = PlaybackException(
            "bad manifest",
            ParserException.createForMalformedManifest(
                "not hls",
                null,
            ),
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
        )
        assertTrue(manifestError.requiresForceFfmpegProgressive(localMisnamed))
        assertTrue(localMisnamed.hasPrimaryParserError(manifestError))
        val forced = localMisnamed.withVideoDecoder(
            mode = DecoderMode.HW_PLUS,
            useFfmpegForSoftware = true,
            forceFfmpegExtraction = true,
        )
        assertTrue(forced.usesFfmpegExtractor)

        val remoteHls = MediaItem.fromUri("https://example.test/live/playlist.m3u8")
        assertFalse(remoteHls.canForceFfmpegProgressiveFallback())
        assertFalse(manifestError.requiresForceFfmpegProgressive(remoteHls))
        assertFalse(remoteHls.hasPrimaryParserError(manifestError))
        val defaultRemoteHwPlus = remoteHls.withVideoDecoder(
            mode = DecoderMode.HW_PLUS,
            useFfmpegForSoftware = true,
        )
        assertFalse(defaultRemoteHwPlus.usesFfmpegExtractor)
    }

    @Test
    fun detectsMpegProgramStreamsAndStandardReaderContainers() {
        val vob = MediaItem.fromUri("file:///movies/VIDEO_TS.VOB")
        val mpg = MediaItem.fromUri("file:///movies/recording.mpg")
        val mp4 = MediaItem.fromUri("file:///movies/movie.mp4")
        val webm = MediaItem.fromUri("file:///movies/clip.webm")
        val mkv = MediaItem.fromUri("file:///movies/clip.mkv")

        assertTrue(vob.isMpegProgramStream(context))
        assertTrue(mpg.isMpegProgramStream(context))
        assertFalse(mp4.isMpegProgramStream(context))

        assertTrue(mp4.requiresStandardReaderForSoftware(context))
        assertTrue(webm.requiresStandardReaderForSoftware(context))
        assertFalse(mkv.requiresStandardReaderForSoftware(context))
    }

    @Test
    fun apiMediaSourceFactoryRespectsFfmpegExtractionAndEmbeddedStylesSetting() {
        var embeddedStyles = true
        val factory = ApiMediaSourceFactory(
            context = context,
            dataSourceFactory = DefaultDataSource.Factory(context),
            applyEmbeddedStyles = { embeddedStyles },
        )
        val item = MediaItem.Builder()
            .setUri("file:///storage/emulated/0/Movies/anime.mkv")
            .setSubtitleConfigurations(
                listOf(
                    MediaItem.SubtitleConfiguration.Builder(
                        Uri.parse("file:///storage/emulated/0/Movies/anime.ass"),
                    ).setMimeType(MimeTypes.TEXT_SSA).build(),
                ),
            )
            .build()

        val styledMediaSource = factory.createMediaSource(item)
        assertTrue(styledMediaSource is WrappingMediaSource)

        embeddedStyles = false
        val plainMediaSource = factory.createMediaSource(item)
        assertTrue(plainMediaSource is WrappingMediaSource)

        val plainItem = MediaItem.fromUri("file:///storage/emulated/0/Movies/plain.mp4")
        val ffmpegPlainSource = factory.createMediaSource(plainItem.copy(ffmpegExtraction = true))
        val expectedPlainFfmpegType = FfmpegMediaSourceFactory(
            DataSource.Factory { DefaultDataSource.Factory(context).createDataSource() },
        ).createMediaSource(plainItem.copy(ffmpegExtraction = true))::class.java
        assertEquals(
            expectedPlainFfmpegType,
            ffmpegPlainSource::class.java,
        )

        val plainProgressive = factory.createMediaSource(plainItem)
        assertTrue(plainProgressive is ProgressiveMediaSource)
    }

    @Test
    fun externalAudioFactoryWrapsSidecarFailuresInSidecarSourceException() {
        val sidecarUri = Uri.parse("file:///storage/emulated/0/Movies/broken.mka")
        val failingFactory = DataSource.Factory {
            object : DataSource by DefaultDataSource.Factory(context).createDataSource() {}
        }
        val wrapped = SidecarSourceException(
            uri = sidecarUri,
            cause = IOException("corrupt sidecar"),
        )
        assertEquals(
            sidecarUri,
            wrapped.uri,
        )
        assertFalse(
            MediaItem.fromUri("file:///storage/emulated/0/Movies/movie.mp4")
                .withExternalAudio(uris = listOf(sidecarUri))
                .hasPrimaryParserError(wrapped),
        )
        val externalFactory = ExternalAudioMediaSourceFactory(
            ApiMediaSourceFactory(
                context = context,
                dataSourceFactory = failingFactory,
            ),
        )
        val merged = externalFactory.createMediaSource(
            MediaItem.fromUri("file:///storage/emulated/0/Movies/movie.mp4")
                .withExternalAudio(uris = listOf(sidecarUri)),
        )
        assertTrue(merged is MergingMediaSource)
    }

    @Test
    fun softwareCanDecodeWithTheStandardReaderAfterFfmpegReaderFailure() {
        val item = MediaItem.fromUri("https://example.test/video.mp4")
            .withVideoDecoder(
                DecoderMode.FFMPEG,
                useFfmpegForSoftware = false,
            )
        assertEquals(
            DecoderMode.FFMPEG,
            item.videoDecoderBackend,
        )
        assertFalse(item.usesFfmpegExtractor)
    }

    @Test
    fun automaticModeUsesTheBackendOfTheCurrentReader() {
        val item = MediaItem.fromUri("https://example.test/video.mp4")
        assertEquals(
            DecoderMode.HARDWARE,
            item.videoDecoderBackend,
        )
        assertEquals(
            DecoderMode.HW_PLUS,
            item.copy(ffmpegExtraction = true).videoDecoderBackend,
        )
    }

    @Test
    fun compatibilityExtractionOnlyAppliesToClearProgressiveMedia() {
        val progressive = MediaItem.fromUri("https://example.test/video.mp4")
            .copy(videoDecoderMode = DecoderMode.HW_PLUS)
        assertTrue(progressive.usesFfmpegExtractor)
        for (uri in listOf(
            "https://example.test/playlist.m3u8",
            "https://example.test/manifest.mpd",
            "rtsp://example.test/video",
        )) {
            assertFalse(
                MediaItem.fromUri(
                    uri,
                ).copy(videoDecoderMode = DecoderMode.HW_PLUS).usesFfmpegExtractor,
            )
        }
        val drmProtected = progressive.buildUpon().setDrmConfiguration(
            MediaItem.DrmConfiguration.Builder(C.WIDEVINE_UUID)
                .setLicenseUri("https://example.test/license").build(),
        ).build()
        assertFalse(drmProtected.usesFfmpegExtractor)
    }

    @Test
    fun apiMediaSourceFactoryRelaxesStrictHdrExtractionForSoftwareFallbackOnly() {
        val factory = ApiMediaSourceFactory(
            context = context,
            dataSourceFactory = DefaultDataSource.Factory(context),
        )
        val baseItem = MediaItem.fromUri("file:///storage/emulated/0/Movies/hdr.mkv")

        val hwPlusSource = factory.createMediaSource(
            baseItem.copy(
                videoDecoderMode = DecoderMode.HW_PLUS,
                ffmpegExtraction = true,
            ),
        )
        assertTrue(extractStrictHdrFlag(hwPlusSource))

        val softwareSource = factory.createMediaSource(
            baseItem.copy(
                videoDecoderMode = DecoderMode.FFMPEG,
                ffmpegExtraction = true,
            ),
        )
        assertFalse(extractStrictHdrFlag(softwareSource))
    }

    @Test
    fun apiMediaSourceFactoryMirrorsQueryHdneaTokenIntoCookieHeader() {
        var capturedHeaders: Map<String, String> = emptyMap()
        val factory = ApiMediaSourceFactory(
            context = context,
            dataSourceFactory = DefaultDataSource.Factory(context),
            httpDataSourceFactoryProvider = { headers ->
                capturedHeaders = headers
                DefaultDataSource.Factory(context)
            },
        )
        val streamUrl = "https://jiotvbpkmob.cdn.jio.com/bpk-tv/Star_Gold_Thrills_MOB/WDVLive/" +
            "index.mpd?__hdnea__=st=1798382966~exp=1798404566~acl=/*~hmac=deadbeef"
        val item = buildStreamMediaItem(
            rawUri = "$streamUrl|User-Agent=plaYtv/7.1.5",
        )

        factory.createMediaSource(item)

        assertEquals(
            "plaYtv/7.1.5",
            capturedHeaders["User-Agent"],
        )
        assertEquals(
            "__hdnea__=st=1798382966~exp=1798404566~acl=/*~hmac=deadbeef",
            capturedHeaders["Cookie"],
        )
    }

    private fun extractStrictHdrFlag(mediaSource: MediaSource): Boolean {
        val progressive = unwrapProgressiveMediaSource(mediaSource)
        val dataSourceFactory = ProgressiveMediaSource::class.java
            .getDeclaredField("dataSourceFactory")
            .apply { isAccessible = true }
            .get(progressive) as DataSource.Factory
        val extractorFactory = ProgressiveMediaSource::class.java
            .getDeclaredField("progressiveMediaExtractorFactory")
            .apply { isAccessible = true }
            .get(progressive) as ProgressiveMediaExtractor.Factory
        dataSourceFactory.createDataSource()
        val extractor = extractorFactory.createProgressiveMediaExtractor(PlayerId.UNSET)
        return extractor.javaClass
            .getDeclaredField("strictHdrExtraction")
            .apply { isAccessible = true }
            .getBoolean(extractor)
    }

    private fun unwrapProgressiveMediaSource(source: MediaSource): ProgressiveMediaSource {
        var current: MediaSource = source
        while (current is WrappingMediaSource) {
            current = WrappingMediaSource::class.java
                .getDeclaredField("mediaSource")
                .apply { isAccessible = true }
                .get(current) as MediaSource
        }
        return current as ProgressiveMediaSource
    }
}
