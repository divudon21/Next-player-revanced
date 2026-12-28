package dev.anilbeesetti.nextplayer.feature.player.service

import android.net.Uri
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlaybackException
import org.junit.Assert.assertFalse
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
class PlaylistTokenRefreshTest {

    @Test
    fun detectsForbiddenAndUnauthorizedHttpResponsesInCauseChain() {
        assertTrue(playbackException(httpError(code = 403)).isPlaylistAuthorizationFailure())
        assertTrue(playbackException(httpError(code = 401)).isPlaylistAuthorizationFailure())
    }

    @Test
    fun ignoresOtherHttpAndNetworkFailures() {
        assertFalse(playbackException(httpError(code = 404)).isPlaylistAuthorizationFailure())
        assertFalse(playbackException(httpError(code = 451)).isPlaylistAuthorizationFailure())
        assertFalse(
            PlaybackException(
                "network",
                IllegalStateException("socket"),
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            ).isPlaylistAuthorizationFailure(),
        )
    }

    private fun httpError(code: Int): HttpDataSource.InvalidResponseCodeException =
        HttpDataSource.InvalidResponseCodeException(
            code,
            "error",
            null,
            emptyMap(),
            DataSpec(Uri.parse("https://cdn.example/live/index.mpd")),
            ByteArray(0),
        )

    private fun playbackException(
        cause: HttpDataSource.InvalidResponseCodeException,
    ): PlaybackException = ExoPlaybackException.createForSource(
        cause,
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
    )
}
