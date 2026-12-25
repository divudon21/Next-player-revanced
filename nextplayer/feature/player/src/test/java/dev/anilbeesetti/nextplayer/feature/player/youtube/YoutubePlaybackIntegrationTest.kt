package dev.anilbeesetti.nextplayer.feature.player.youtube

import android.content.Context
import android.content.Intent
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import dev.anilbeesetti.nextplayer.core.ui.R as coreUiR
import dev.anilbeesetti.nextplayer.feature.player.extensions.copy
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode
import dev.anilbeesetti.nextplayer.feature.player.resolveSharedPlayableUri
import dev.anilbeesetti.nextplayer.feature.player.service.ApiMediaSourceFactory
import dev.anilbeesetti.nextplayer.feature.player.service.hasPrimaryParserError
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
}
