package dev.anilbeesetti.nextplayer.feature.player.utils

import android.net.Uri
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlaybackException
import dev.anilbeesetti.nextplayer.core.model.PlaylistItemRecord
import dev.anilbeesetti.nextplayer.core.model.PlaylistRecord
import dev.anilbeesetti.nextplayer.core.model.PlaylistType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
@UnstableApi
class PlaylistPlaybackContractTest {

    @Test
    fun queueKeepsDatabaseOrderAndSelectsRequestedUri() {
        val queue = playlistRecord().toMediaQueue(selectedUri = "https://example.com/two")

        assertEquals(
            listOf(
                "https://example.com/one",
                "https://example.com/two",
            ),
            queue?.mediaItems?.map { it.mediaId },
        )
        assertEquals(
            1,
            queue?.startIndex,
        )
    }

    @Test
    fun queueAddsParsedTitleAndArtworkMetadata() {
        val queue = playlistRecord().toMediaQueue(selectedUri = "https://example.com/one")

        val item = queue?.mediaItems?.first()
        assertEquals(
            "One",
            item?.mediaMetadata?.title,
        )
        assertEquals(
            "https://example.com/one.png",
            item?.mediaMetadata?.artworkUri?.toString(),
        )
    }

    @Test
    fun missingSelectedEntryReturnsNullForSingleItemFallback() {
        assertNull(playlistRecord().toMediaQueue(selectedUri = "https://example.com/missing"))
    }

    @Test
    fun matchesRefreshedPlaylistItemAcrossRotatedHdneaTokenAndDetectsExpiry() {
        val oldUri = "https://jiotvbpkmob.cdn.jio.com/bpk-tv/Star_Gold_Thrills_MOB/WDVLive/" +
            "index.mpd?__hdnea__=st=1798382966~exp=1798404566~acl=/*~hmac=oldhmac" +
            "|User-Agent=plaYtv/7.1.5"
        val newUri = "https://jiotvbpkmob.cdn.jio.com/bpk-tv/Star_Gold_Thrills_MOB/WDVLive/" +
            "index.mpd?__hdnea__=st=1798404600~exp=1798426200~acl=/*~hmac=newhmac" +
            "|User-Agent=plaYtv/7.1.5"
        val oldItem = PlaylistItemRecord(
            position = 0,
            uri = oldUri,
            title = "Star Gold Thrills",
        )
        val newItem = PlaylistItemRecord(
            position = 2,
            uri = newUri,
            title = "Star Gold Thrills",
        )
        val oldPlaylist = PlaylistRecord(
            id = 9,
            name = "JioTV",
            type = PlaylistType.M3U_URL,
            source = "https://example.com/jtv.m3u",
            items = listOf(oldItem),
            lastRefreshedAt = 100,
        )
        val refreshedPlaylist = oldPlaylist.copy(
            items = listOf(
                PlaylistItemRecord(
                    position = 0,
                    uri = "https://example.com/other.mpd",
                    title = "Other",
                ),
                newItem,
            ),
        )

        assertTrue(
            oldPlaylist.shouldProactivelyRefreshM3U(
                selectedItem = oldItem,
                nowEpochSeconds = 1798404566L,
            ),
        )
        assertFalse(
            oldPlaylist.shouldProactivelyRefreshM3U(
                selectedItem = oldItem,
                nowEpochSeconds = 1798400000L,
            ),
        )
        assertFalse(
            oldPlaylist.copy(type = PlaylistType.M3U_FILE).shouldProactivelyRefreshM3U(
                selectedItem = oldItem,
                nowEpochSeconds = 1798404566L,
            ),
        )

        val matched = refreshedPlaylist.findMatchingItem(
            selectedUri = oldUri,
            anchorItem = oldItem,
        )
        assertEquals(
            newUri,
            matched?.uri,
        )
    }

    @Test
    fun identifiesHttp403And401ErrorsSafely() {
        val forbidden = ExoPlaybackException.createForSource(
            HttpDataSource.InvalidResponseCodeException(
                403,
                "Forbidden",
                null,
                emptyMap(),
                DataSpec(Uri.parse("https://cdn.example.com/live/index.mpd")),
                ByteArray(0),
            ),
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        )
        val notFound = ExoPlaybackException.createForSource(
            HttpDataSource.InvalidResponseCodeException(
                404,
                "Not Found",
                null,
                emptyMap(),
                DataSpec(Uri.parse("https://cdn.example.com/live/index.mpd")),
                ByteArray(0),
            ),
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        )

        assertTrue(forbidden.isHttpAuthOrForbiddenError())
        assertFalse(notFound.isHttpAuthOrForbiddenError())
    }

    private fun playlistRecord() = PlaylistRecord(
        id = 7,
        name = "Channels",
        type = PlaylistType.M3U_URL,
        source = "https://example.com/list.m3u",
        items = listOf(
            PlaylistItemRecord(
                position = 0,
                uri = "https://example.com/one",
                title = "One",
                tvgLogo = "https://example.com/one.png",
            ),
            PlaylistItemRecord(
                position = 1,
                uri = "https://example.com/two",
                title = "Two",
            ),
        ),
        lastRefreshedAt = 123,
    )
}
