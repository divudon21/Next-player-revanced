package dev.anilbeesetti.nextplayer.feature.player.ui

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.drm.DrmSession
import androidx.media3.exoplayer.mediacodec.MediaCodecRenderer
import dev.anilbeesetti.nextplayer.core.ui.R as coreUiR
import dev.anilbeesetti.nextplayer.feature.player.youtube.YoutubeSourceIOException
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [36],
    manifest = Config.NONE,
)
@UnstableApi
class PlaybackErrorDiagnosticsTest {

    @Test
    fun httpStatusErrorIncludesCodeUrlAndClipboardMetadata() {
        val url = "https://cdn.example.com/bpk-tv/Channel/index.mpd"
        val httpError = HttpDataSource.InvalidResponseCodeException(
            403,
            "Forbidden",
            null,
            emptyMap(),
            DataSpec(Uri.parse(url)),
            ByteArray(0),
        )
        val error = ExoPlaybackException.createForSource(
            httpError,
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        )

        val formatted = PlaybackErrorDiagnostics.format(
            error = error,
            mediaUri = url,
            appVersion = "1.0.19",
            androidVersion = "15 (SDK 35)",
            deviceModel = "Pixel 9",
        )

        assertNotNull(formatted)
        assertEquals(
            "HTTP 403 Forbidden",
            formatted!!.summary,
        )
        assertTrue(formatted.technicalDetails.contains("ERROR_CODE_IO_BAD_HTTP_STATUS (2004)"))
        assertTrue(formatted.technicalDetails.contains("Type: SOURCE"))
        assertTrue(formatted.technicalDetails.contains("HTTP 403 Forbidden @ $url"))
        assertTrue(formatted.clipboardReport.contains("App: 1.0.19"))
        assertTrue(formatted.clipboardReport.contains("Android: 15 (SDK 35)"))
        assertTrue(formatted.clipboardReport.contains("Device: Pixel 9"))
    }

    @Test
    fun drmSessionErrorExposesDrmCodeAndCauseChain() {
        val inner = IllegalStateException("ClearKey missing key id")
        val drmError = DrmSession.DrmSessionException(
            inner,
            PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED,
        )
        val error = ExoPlaybackException.createForRenderer(
            drmError,
            "MediaCodecVideoRenderer",
            0,
            Format.Builder()
                .setSampleMimeType(MimeTypes.VIDEO_H264)
                .setWidth(1920)
                .setHeight(1080)
                .setCryptoType(C.CRYPTO_TYPE_FRAMEWORK)
                .build(),
            C.FORMAT_HANDLED,
            null,
            false,
            PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED,
        )

        val formatted = PlaybackErrorDiagnostics.format(error = error)!!
        assertTrue(formatted.summary.contains("ClearKey missing key id"))
        assertTrue(
            formatted.technicalDetails.contains(
                "Renderer: MediaCodecVideoRenderer (index=0)",
            ),
        )
        assertTrue(
            formatted.technicalDetails.contains("Format: video/avc 1920x1080 cryptoType=2"),
        )
        assertTrue(
            formatted.technicalDetails.contains(
                "drmCode=ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED",
            ),
        )
    }

    @Test
    fun decoderInitializationErrorIncludesMimeAndSecureFlag() {
        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H265)
            .build()
        val initError = MediaCodecRenderer.DecoderInitializationException(
            format,
            IllegalStateException("codec failed"),
            true,
            -49999,
        )
        val error = ExoPlaybackException.createForRenderer(
            initError,
            "MediaCodecVideoRenderer",
            0,
            format,
            C.FORMAT_HANDLED,
            null,
            false,
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        )

        val formatted = PlaybackErrorDiagnostics.format(error = error)!!
        assertEquals(
            "Decoder init failed for video/hevc",
            formatted.summary,
        )
        assertTrue(formatted.technicalDetails.contains("mime=video/hevc, secure=true"))
    }

    @Test
    fun youtubeFriendlyErrorPreservesUserMessage() {
        val youtubeError = YoutubeSourceIOException(
            userMessage = "YouTube requested sign-in or bot verification.",
            messageRes = coreUiR.string.youtube_error_bot_check,
            cause = IOException("403"),
        )
        val error = ExoPlaybackException.createForSource(
            youtubeError,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        )

        val formatted = PlaybackErrorDiagnostics.format(error = error)!!
        assertEquals(
            "YouTube requested sign-in or bot verification.",
            formatted.summary,
        )
        assertTrue(formatted.technicalDetails.contains("YoutubeSourceIOException"))
    }

    @Test
    fun circularCauseChainTerminatesSafely() {
        val a = RuntimeException("outer")
        val b = RuntimeException(
            "inner",
            a,
        )
        a.initCause(b)
        val error = PlaybackException(
            "Unexpected runtime error",
            a,
            PlaybackException.ERROR_CODE_UNSPECIFIED,
        )

        val formatted = PlaybackErrorDiagnostics.format(error = error)!!
        assertTrue(formatted.technicalDetails.contains("RuntimeException: inner"))
    }

    @Test
    fun httpStatusErrorExposesRequestHeadersTokenExpiryAndServerMetadata() {
        val url = "https://jiotvbpkmob.cdn.jio.com/bpk-tv/Star_Gold_Thrills_MOB/WDVLive/index.mpd" +
            "?__hdnea__=st=1798382966~exp=1798404566~acl=/*~hmac=deadbeef"
        val httpError = HttpDataSource.InvalidResponseCodeException(
            403,
            "Forbidden",
            null,
            mapOf(
                "Server" to listOf("AkamaiGHost"),
                "Date" to listOf("Sun, 27 Dec 2026 21:00:00 GMT"),
                "Set-Cookie" to listOf("secret=should_not_appear"),
            ),
            DataSpec(Uri.parse(url)),
            "<HTML><BODY>Access Denied</BODY></HTML>".toByteArray(Charsets.UTF_8),
        )
        val error = ExoPlaybackException.createForSource(
            httpError,
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        )

        val formatted = PlaybackErrorDiagnostics.format(
            error = error,
            mediaUri = url,
            requestHeaders = mapOf("User-Agent" to "plaYtv/7.1.5"),
            nowEpochSeconds = 1798405166L,
        )!!

        assertTrue(formatted.technicalDetails.contains("Request User-Agent: plaYtv/7.1.5"))
        assertTrue(formatted.technicalDetails.contains("Request Cookies: __hdnea__ (present)"))
        assertTrue(
            formatted.technicalDetails.contains(
                "Auth token [__hdnea__ via URL + Cookie]: " +
                    "st=2026-12-27T14:49:26Z, exp=2026-12-27T20:49:26Z (expired 10m 0s ago)",
            ),
        )
        assertTrue(
            formatted.technicalDetails.contains(
                "Response headers: Server=AkamaiGHost, Date=Sun, 27 Dec 2026 21:00:00 GMT",
            ),
        )
        assertTrue(formatted.technicalDetails.contains("Response body: Access Denied"))
        assertTrue(!formatted.technicalDetails.contains("should_not_appear"))
    }
}
