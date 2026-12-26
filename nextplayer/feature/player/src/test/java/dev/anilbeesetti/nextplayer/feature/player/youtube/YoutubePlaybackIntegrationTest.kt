package dev.anilbeesetti.nextplayer.feature.player.youtube

import android.content.Context
import android.content.Intent
import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.dash.DashMediaSource
import dev.anilbeesetti.nextplayer.core.ui.R as coreUiR
import dev.anilbeesetti.nextplayer.feature.player.extensions.copy
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode
import dev.anilbeesetti.nextplayer.feature.player.resolveSharedPlayableUri
import dev.anilbeesetti.nextplayer.feature.player.service.ApiMediaSourceFactory
import dev.anilbeesetti.nextplayer.feature.player.service.hasPrimaryParserError
import dev.anilbeesetti.nextplayer.feature.player.service.selectYoutubeFallbackVideoGroup
import dev.anilbeesetti.nextplayer.feature.player.service.usesFfmpegExtractor
import dev.anilbeesetti.nextplayer.feature.player.utils.buildStreamMediaItem
import java.io.IOException
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException

@RunWith(RobolectricTestRunner::class)
@UnstableApi
class YoutubePlaybackIntegrationTest {

    private val context: Context
        get() = RuntimeEnvironment.getApplication()

    @Test
    fun okHttpDownloaderPreservesClientUserAgentAndHandles429Recaptcha() {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("{\"ok\":true}"),
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(429)
                    .setBody("rate limited"),
            )

            val downloader = YoutubeOkHttpDownloader.init()
            val url = server.url("/youtubei/v1/player").toString()

            val postRequest = Request.Builder()
                .post(
                    url,
                    null,
                )
                .headers(mapOf("User-Agent" to listOf("CustomInnerTubeAndroid/1.0")))
                .build()
            val response = downloader.execute(postRequest)
            assertEquals(
                200,
                response.responseCode(),
            )
            val recorded = server.takeRequest()
            assertEquals(
                "POST",
                recorded.method,
            )
            assertEquals(
                "CustomInnerTubeAndroid/1.0",
                recorded.getHeader("User-Agent"),
            )

            val rateLimitRequest = Request.Builder()
                .get(url)
                .build()
            assertThrows(ReCaptchaException::class.java) {
                downloader.execute(rateLimitRequest)
            }
            val recordedSecond = server.takeRequest()
            assertEquals(
                YoutubeOkHttpDownloader.DEFAULT_USER_AGENT,
                recordedSecond.getHeader("User-Agent"),
            )
        }
    }

    @Test
    fun youtubeStreamHeadersDispatchesAndroidIosWebHeaders() {
        val androidHeaders = YoutubeStreamHeaders.headersForUrl(
            "https://rr1---sn-4g5e6nsz.googlevideo.com/videoplayback?expire=1900000000&c=ANDROID",
        )
        assertTrue(
            androidHeaders["User-Agent"]?.contains(
                "Android",
                ignoreCase = true,
            ) == true,
        )

        val iosHeaders = YoutubeStreamHeaders.headersForUrl(
            "https://rr1---sn-4g5e6nsz.googlevideo.com/videoplayback?expire=1900000000&c=IOS",
        )
        assertTrue(
            iosHeaders["User-Agent"]?.contains(
                "iOS",
                ignoreCase = true,
            ) == true,
        )

        val webHeaders = YoutubeStreamHeaders.headersForUrl(
            "https://rr1---sn-4g5e6nsz.googlevideo.com/videoplayback?expire=1900000000&c=WEB",
        )
        assertEquals(
            "https://www.youtube.com",
            webHeaders["Origin"],
        )
        assertEquals(
            "https://www.youtube.com",
            webHeaders["Referer"],
        )

        val visionOsHeaders = YoutubeStreamHeaders.headersForUrl(
            "https://rr1---sn-4g5e6nsz.googlevideo.com/videoplayback?expire=1900000000&c=VISIONOS",
        )
        assertTrue(
            visionOsHeaders["User-Agent"]?.contains(
                "visionOS",
                ignoreCase = true,
            ) == true,
        )

        val tvSamsungHeaders = YoutubeStreamHeaders.headersForUrl(
            "https://rr1---sn-4g5e6nsz.googlevideo.com/videoplayback?expire=1900000000&c=TVHTML5",
        )
        assertTrue(
            tvSamsungHeaders["User-Agent"]?.contains(
                "Tizen",
                ignoreCase = true,
            ) == true,
        )
        assertEquals(
            "https://www.youtube.com/tv",
            tvSamsungHeaders["Referer"],
        )
    }

    @Test
    fun apiMediaSourceFactoryRoutesYoutubeItemsAndBypassesFfmpegExtractor() {
        val item = buildStreamMediaItem(
            rawUri = "https://youtu.be/dQw4w9WgXcQ?t=30",
        ).copy(
            videoDecoderMode = DecoderMode.HW_PLUS,
            ffmpegExtraction = true,
            forceFfmpegExtraction = true,
        )

        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            item.mediaId,
        )
        assertFalse(item.usesFfmpegExtractor)
        assertFalse(
            item.hasPrimaryParserError(
                RuntimeException("test"),
            ),
        )

        val factory = ApiMediaSourceFactory(
            context = context,
            dataSourceFactory = DefaultDataSource.Factory(context),
            youtubeMediaSourceFactory = YoutubeMediaSourceFactory(
                context = context,
                repository = YoutubeStreamRepository.createDefault(),
            ),
        )
        val source = factory.createMediaSource(item)
        assertTrue(source is YoutubeDeferredMediaSource)
    }

    @Test
    fun errorMapperMapsNewPipeAndHttpExpiryErrors() {
        val cases = listOf(
            AgeRestrictedContentException("age") to coreUiR.string.youtube_error_age_restricted,
            PrivateContentException("private") to coreUiR.string.youtube_error_private,
            SignInConfirmNotBotException("bot") to coreUiR.string.youtube_error_bot_check,
            ReCaptchaException(
                "429",
                "https://youtube.com",
            ) to coreUiR.string.youtube_error_rate_limited,
            PaidContentException("paid") to coreUiR.string.youtube_error_premium_or_paid,
            GeographicRestrictionException("geo") to coreUiR.string.youtube_error_geo_blocked,
            ContentNotAvailableException("deleted") to coreUiR.string.youtube_error_unavailable,
            IOException("timeout") to coreUiR.string.youtube_error_network,
        )

        cases.forEach { (error, expectedRes) ->
            val mapped = YoutubeErrorMapper.map(error)
            assertEquals(
                expectedRes,
                mapped.messageRes,
            )
        }

        val forbidden = HttpDataSource.InvalidResponseCodeException(
            403,
            "Forbidden",
            null,
            emptyMap(),
            DataSpec.Builder().setUri("https://rr1.googlevideo.com/v").build(),
            ByteArray(0),
        )
        assertTrue(YoutubeErrorMapper.isExpiredStreamError(forbidden))
    }

    @Test
    @Config(manifest = Config.NONE)
    fun resolvesSharedYoutubeUrlFromActionSendIntent() {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(
                Intent.EXTRA_TEXT,
                "Watch https://youtu.be/dQw4w9WgXcQ?t=25",
            )
        }
        assertEquals(
            "https://youtu.be/dQw4w9WgXcQ?t=25",
            sendIntent.resolveSharedPlayableUri()?.toString(),
        )

        val emptySendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(
                Intent.EXTRA_TEXT,
                "no url here",
            )
        }
        val controller = Robolectric.buildActivity(
            dev.anilbeesetti.nextplayer.feature.player.PlayerActivity::class.java,
            emptySendIntent,
        )
        val activity = controller.create().get()
        assertTrue(activity.isFinishing)
    }

    @Test
    fun wrappedYoutubeHeaderFactoryCreatesDataSourceForCanonicalMediaItem() {
        val dummyFactory = DataSource.Factory {
            DefaultDataSource.Factory(context).createDataSource()
        }
        val wrapped = YoutubeHeaderDataSourceFactory(dummyFactory)
        wrapped.createDataSource()
        val mediaItem = MediaItem.fromUri("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        assertFalse(mediaItem.usesFfmpegExtractor)
    }

    @Test
    fun capturesVisionOsInnerTubePostResponsesWithoutLeakingAcrossCalls() {
        MockWebServer().use { server ->
            val visionOsPayload = """
                {
                  "videoDetails": { "videoId": "dQw4w9WgXcQ" },
                  "streamingData": { "adaptiveFormats": [] }
                }
            """.trimIndent()
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(visionOsPayload),
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(visionOsPayload),
            )

            val downloader = YoutubeOkHttpDownloader.init()
            val url = server.url("/youtubei/v1/player?prettyPrint=false").toString()
            val requestBody = """
                {
                  "context": {
                    "client": {
                      "clientName": "VISIONOS",
                      "clientVersion": "1.04"
                    }
                  },
                  "videoId": "dQw4w9WgXcQ",
                  "cpn": "cpnTest999"
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)

            val result = YoutubeOkHttpDownloader.withInnerTubeCapture {
                downloader.execute(
                    Request.Builder()
                        .post(
                            url,
                            requestBody,
                        )
                        .build(),
                )
            }
            val captured = result.second
            assertEquals(
                1,
                captured.size,
            )
            assertEquals(
                "VISIONOS",
                captured[0].clientName,
            )
            assertEquals(
                "cpnTest999",
                captured[0].cpn,
            )

            // Outside capture block nothing is recorded or leaked
            downloader.execute(
                Request.Builder()
                    .post(
                        url,
                        requestBody,
                    )
                    .build(),
            )
            assertEquals(
                1,
                captured.size,
            )
        }
    }

    @Test
    fun fetchesVisionOsTvSamsungAndIosSupplementalResponsesWithVisitorData() {
        MockWebServer().use { server ->
            val okPayload = """
                {
                  "videoDetails": { "videoId": "dQw4w9WgXcQ" },
                  "streamingData": { "adaptiveFormats": [] }
                }
            """.trimIndent()
            repeat(3) {
                server.enqueue(
                    MockResponse()
                        .setResponseCode(200)
                        .setBody(okPayload),
                )
            }

            val downloader = YoutubeOkHttpDownloader.init()
            val endpoint = server.url("/youtubei/v1/player?prettyPrint=false").toString()

            val visionOs = downloader.fetchVisionOsFallbackResponse(
                videoId = "dQw4w9WgXcQ",
                visitorData = "visitorVision123",
                playerEndpointUrl = endpoint,
            )
            assertEquals(
                "VISIONOS",
                visionOs?.clientName,
            )
            val visionReq = server.takeRequest()
            val visionBody = visionReq.body.readUtf8()
            assertTrue(visionBody.contains("visitorVision123"))

            val tvSamsung = downloader.fetchTvSamsungPlayerResponse(
                videoId = "dQw4w9WgXcQ",
                signatureTimestamp = 20500,
                visitorData = "visitorTv123",
                playerEndpointUrl = endpoint,
            )
            assertEquals(
                "TVHTML5",
                tvSamsung?.clientName,
            )
            val tvReq = server.takeRequest()
            val tvBody = tvReq.body.readUtf8()
            assertEquals(
                "7",
                tvReq.getHeader("X-YouTube-Client-Name"),
            )
            assertTrue(tvBody.contains("\"signatureTimestamp\":20500"))
            assertTrue(tvBody.contains("visitorTv123"))

            val ios = downloader.fetchIosPlayerResponse(
                videoId = "dQw4w9WgXcQ",
                visitorData = "visitorIos123",
                playerEndpointUrl = endpoint,
            )
            assertEquals(
                "IOS",
                ios?.clientName,
            )
            val iosReq = server.takeRequest()
            assertEquals(
                "5",
                iosReq.getHeader("X-YouTube-Client-Name"),
            )
            assertTrue(iosReq.body.readUtf8().contains("visitorIos123"))
        }
    }

    @Test
    fun youtubeMediaSourceFactoryFiltersHdrWhenDisabledAndSelectsHardwareFallbackGroups() {
        val hdrTrack = YoutubeVideoTrack(
            id = "337",
            itag = 337,
            url = "https://rr1.googlevideo.com/v?itag=337",
            mimeType = "video/webm",
            codec = "vp09.02.51.10.01.09.16.09.00",
            width = 3840,
            height = 2160,
            fps = 60,
            bitrate = 24_000_000,
            initStart = 0,
            initEnd = 700,
            indexStart = 701,
            indexEnd = 1400,
            approxDurationMs = 120_000L,
            isUrl = true,
            dynamicRange = YoutubeDynamicRange.HDR10,
            colorInfo = YoutubeColorInfo(
                primaries = "COLOR_PRIMARIES_BT2020",
                transferCharacteristics = "COLOR_TRANSFER_CHARACTERISTICS_SMPTEST2084",
                matrixCoefficients = "COLOR_MATRIX_COEFFICIENTS_BT2020_NCL",
            ),
        )
        val sdrTrack = hdrTrack.copy(
            id = "248",
            itag = 248,
            url = "https://rr1.googlevideo.com/v?itag=248",
            codec = "vp9",
            width = 1920,
            height = 1080,
            bitrate = 4_000_000,
            dynamicRange = YoutubeDynamicRange.SDR,
            colorInfo = null,
        )
        val audioTrack = YoutubeAudioTrack(
            id = "140",
            itag = 140,
            url = "https://rr1.googlevideo.com/a",
            mimeType = "audio/mp4",
            codec = "mp4a.40.2",
            bitrate = 128_000,
            sampleRate = 44_100,
            audioChannels = 2,
            initStart = 0,
            initEnd = 500,
            indexStart = 501,
            indexEnd = 800,
            approxDurationMs = 120_000L,
            isUrl = true,
        )
        val resolved = YoutubeStreamSelection.select(
            metadata = YoutubeStreamMetadata(
                videoId = "dQw4w9WgXcQ",
                canonicalUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                title = "HDR Test",
                durationMs = 120_000L,
                isLive = false,
            ),
            videoOnlyStreams = listOf(
                hdrTrack,
                sdrTrack,
            ),
            muxedVideoStreams = emptyList(),
            audioStreams = listOf(audioTrack),
            subtitles = emptyList(),
            dashMpdUrl = null,
            hlsUrl = null,
        )

        var allowHdr = true
        val factory = YoutubeMediaSourceFactory(
            context = context,
            repository = YoutubeStreamRepository.createDefault(),
            hdrCapabilityCheckerProvider = { YoutubeHdrCapabilityChecker.ALLOW_ALL },
            allowHdrProvider = { allowHdr },
        )
        val mediaItem = MediaItem.fromUri("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        val hdrSource = factory.buildChildSource(
            mediaItem = mediaItem,
            resolved = resolved,
            baseHeaders = emptyMap(),
        )
        assertTrue(hdrSource is DashMediaSource)

        allowHdr = false
        val sdrFallbackSource = factory.buildChildSource(
            mediaItem = mediaItem,
            resolved = resolved,
            baseHeaders = emptyMap(),
        )
        assertTrue(sdrFallbackSource is DashMediaSource)

        // Verify PlayerService runtime fallback prefers another HDR group first, then SDR
        val av1Hdr = Format.Builder()
            .setId("701")
            .setSampleMimeType(MimeTypes.VIDEO_AV1)
            .setCodecs("av01.0.13M.10")
            .setWidth(3840)
            .setHeight(2160)
            .setPeakBitrate(18_000_000)
            .setColorInfo(
                ColorInfo.Builder()
                    .setColorSpace(C.COLOR_SPACE_BT2020)
                    .setColorTransfer(C.COLOR_TRANSFER_ST2084)
                    .build(),
            )
            .build()
        val vp9Hdr = Format.Builder()
            .setId("337")
            .setSampleMimeType(MimeTypes.VIDEO_VP9)
            .setCodecs("vp09.02.51.10.01.09.16.09.00")
            .setWidth(3840)
            .setHeight(2160)
            .setPeakBitrate(24_000_000)
            .setColorInfo(
                ColorInfo.Builder()
                    .setColorSpace(C.COLOR_SPACE_BT2020)
                    .setColorTransfer(C.COLOR_TRANSFER_ST2084)
                    .build(),
            )
            .build()
        val vp9Sdr = Format.Builder()
            .setId("248")
            .setSampleMimeType(MimeTypes.VIDEO_VP9)
            .setCodecs("vp9")
            .setWidth(1920)
            .setHeight(1080)
            .setPeakBitrate(4_000_000)
            .build()

        val av1Group = TrackGroup(
            "av1-hdr",
            av1Hdr,
        )
        val vp9HdrGroup = TrackGroup(
            "vp9-hdr",
            vp9Hdr,
        )
        val sdrGroup = TrackGroup(
            "vp9-sdr",
            vp9Sdr,
        )

        val tracks = Tracks(
            listOf(
                Tracks.Group(
                    av1Group,
                    false,
                    intArrayOf(C.FORMAT_HANDLED),
                    booleanArrayOf(true),
                ),
                Tracks.Group(
                    vp9HdrGroup,
                    false,
                    intArrayOf(C.FORMAT_HANDLED),
                    booleanArrayOf(false),
                ),
                Tracks.Group(
                    sdrGroup,
                    false,
                    intArrayOf(C.FORMAT_HANDLED),
                    booleanArrayOf(false),
                ),
            ),
        )

        val firstFallback = selectYoutubeFallbackVideoGroup(
            tracks = tracks,
            failedGroupIds = emptySet(),
            failedFormat = av1Hdr,
        )
        assertEquals(
            "av1-hdr",
            firstFallback?.failedGroupId,
        )
        assertEquals(
            "vp9-hdr",
            firstFallback?.nextGroup?.mediaTrackGroup?.id,
        )

        val secondFallback = selectYoutubeFallbackVideoGroup(
            tracks = tracks,
            failedGroupIds = setOf(
                "av1-hdr",
                "vp9-hdr",
            ),
            failedFormat = vp9Hdr,
        )
        assertEquals(
            "vp9-sdr",
            secondFallback?.nextGroup?.mediaTrackGroup?.id,
        )

        val exhausted = selectYoutubeFallbackVideoGroup(
            tracks = tracks,
            failedGroupIds = setOf(
                "av1-hdr",
                "vp9-hdr",
                "vp9-sdr",
            ),
            failedFormat = vp9Sdr,
        )
        assertEquals(
            null,
            exhausted,
        )
    }

    @Test
    fun repositoryRecoversFromExpiredUrlByInvalidatingAndReextracting() {
        val canonicalUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"
        var resolveCalls = 0
        val fakeResolver = object : YoutubeMediaResolver {
            override suspend fun resolveStream(
                target: YoutubeTarget.Video,
            ): ResolvedYoutubePlayback {
                resolveCalls++
                val token = if (resolveCalls == 1) "expired" else "fresh"
                return ResolvedYoutubePlayback(
                    metadata = YoutubeStreamMetadata(
                        videoId = target.videoId,
                        canonicalUrl = target.canonicalUrl,
                        title = "Recovery Test",
                        durationMs = 120_000L,
                    ),
                    mode = YoutubeStreamMode.PROGRESSIVE,
                    primaryVideoUrl = "https://rr1.googlevideo.com/v?token=$token",
                    expiresAtEpochMs = System.currentTimeMillis() + 3_600_000L,
                )
            }

            override suspend fun resolvePlaylist(
                target: YoutubeTarget.Playlist,
            ): ResolvedYoutubePlaylist = error("unused")
        }

        val repo = YoutubeStreamRepository.createForTest(resolver = fakeResolver)
        kotlinx.coroutines.runBlocking {
            val first = repo.resolve(canonicalUrl)
            assertTrue(first.primaryVideoUrl!!.contains("token=expired"))
            assertEquals(
                1,
                resolveCalls,
            )

            // Cached hit avoids re-extraction before expiration
            val cached = repo.resolve(canonicalUrl)
            assertEquals(
                1,
                resolveCalls,
            )
            assertEquals(
                first.primaryVideoUrl,
                cached.primaryVideoUrl,
            )

            val expiredError = HttpDataSource.InvalidResponseCodeException(
                403,
                "Forbidden",
                null,
                emptyMap(),
                DataSpec.Builder().setUri(first.primaryVideoUrl!!).build(),
                ByteArray(0),
            )
            assertTrue(YoutubeErrorMapper.isExpiredStreamError(expiredError))

            repo.invalidate(canonicalUrl)
            val refreshed = repo.resolve(
                rawUrl = canonicalUrl,
                forceRefresh = true,
            )
            assertEquals(
                2,
                resolveCalls,
            )
            assertTrue(refreshed.primaryVideoUrl!!.contains("token=fresh"))
        }
    }
}
