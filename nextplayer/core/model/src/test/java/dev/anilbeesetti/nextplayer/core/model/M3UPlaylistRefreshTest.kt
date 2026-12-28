package dev.anilbeesetti.nextplayer.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class M3UPlaylistRefreshTest {
    private val expiredUri =
        "https://jiotvbpkmob.cdn.jio.com/bpk-tv/Star_Gold_Thrills_MOB/WDVLive/index.mpd" +
            "?__hdnea__=st=1798382966~exp=1798404566~acl=/*~hmac=d8123304"
    private val freshUri =
        "https://jiotvbpkmob.cdn.jio.com/bpk-tv/Star_Gold_Thrills_MOB/WDVLive/index.mpd" +
            "?__hdnea__=st=1798414463~exp=1798436063~acl=/*~hmac=72443842"

    @Test
    fun parsesTokenExpiryFromRawAndEncodedUris() {
        assertEquals(
            1798404566L,
            StreamTokenExpiry.expiryEpochSeconds(expiredUri),
        )
        assertEquals(
            1798436063L,
            StreamTokenExpiry.expiryEpochSeconds(
                "https://example.com/live.m3u8|Cookie=__hdnea__%3Dst%3D1%7Eexp%3D1798436063%7Eacl",
            ),
        )
        assertNull(StreamTokenExpiry.expiryEpochSeconds("https://example.com/live.m3u8"))
        val millisUri = "https://example.com/live.m3u8?__hdnea__=st=1~exp=1798404566000~acl=/*"
        assertEquals(
            1798404566000L,
            StreamTokenExpiry.expiryMillis(millisUri),
        )
        assertNull(StreamTokenExpiry.expiryEpochSeconds(millisUri))
    }

    @Test
    fun treatsTokenAsExpiringWithinMarginOnly() {
        val expiryMillis = 1798404566L * 1000L
        assertTrue(
            StreamTokenExpiry.isExpiring(
                expiredUri,
                nowMillis = expiryMillis - 60_000L,
            ),
        )
        assertFalse(
            StreamTokenExpiry.isExpiring(
                expiredUri,
                nowMillis = expiryMillis - 20 * 60_000L,
            ),
        )
        assertFalse(
            StreamTokenExpiry.isExpiring(
                freshUri,
                nowMillis = 1798414463L * 1000L,
            ),
        )
        assertFalse(
            StreamTokenExpiry.isExpiring(
                "https://example.com/live.m3u8",
                nowMillis = Long.MAX_VALUE,
            ),
        )
    }

    @Test
    fun refreshesRemotePlaylistWhenTokenExpiredOrStale() {
        val now = 1798414463L * 1000L
        assertTrue(
            M3UPlaylistRefreshPolicy.shouldRefresh(
                type = PlaylistType.M3U_URL,
                lastRefreshedAt = now - 2 * 60 * 60 * 1000L,
                streamUris = sequenceOf(expiredUri),
                nowMillis = now,
            ),
        )
        assertFalse(
            M3UPlaylistRefreshPolicy.shouldRefresh(
                type = PlaylistType.M3U_URL,
                lastRefreshedAt = now - 2 * 60 * 60 * 1000L,
                streamUris = sequenceOf(freshUri),
                nowMillis = now,
            ),
        )
        assertFalse(
            M3UPlaylistRefreshPolicy.shouldRefresh(
                type = PlaylistType.M3U_FILE,
                lastRefreshedAt = null,
                streamUris = sequenceOf(expiredUri),
                nowMillis = now,
            ),
        )
        assertTrue(
            M3UPlaylistRefreshPolicy.shouldRefresh(
                type = PlaylistType.M3U_URL,
                lastRefreshedAt = now - 7 * 60 * 60 * 1000L,
                streamUris = sequenceOf("https://example.com/live.m3u8"),
                nowMillis = now,
            ),
        )
    }

    @Test
    fun doesNotRefreshAgainWithinMinimumInterval() {
        val now = 1798414463L * 1000L
        assertFalse(
            M3UPlaylistRefreshPolicy.shouldRefresh(
                type = PlaylistType.M3U_URL,
                lastRefreshedAt = now - 5_000L,
                streamUris = sequenceOf(expiredUri),
                nowMillis = now,
            ),
        )
    }

    @Test
    fun matchesRefreshedUriByStreamPathBeforeQuery() {
        val refreshed = listOf(
            M3UPlaylistItem(
                uri = "https://times-live-jio.vgcdn.net/mnxhd_wv_drm/index.mpd?__hdnea__=fresh",
                title = "MNX HD",
                tvgLogo = null,
                groupTitle = "Movies",
            ),
            M3UPlaylistItem(
                uri = "https://jiotvbpkmob.cdn.jio.com/bpk-tv/" +
                    "Star_Gold_Thrills_MOB/WDVLive/index.mpd?__hdnea__=fresh",
                title = "Star Gold Thrills",
                tvgLogo = null,
                groupTitle = "Movies",
            ),
        )

        assertEquals(
            refreshed[1].uri,
            M3UPlaylistUriMatcher.findRefreshedUri(
                items = refreshed,
                previousUri = "$expiredUri|User-Agent=plaYtv",
                previousPosition = 1,
                previousTitle = "Star Gold Thrills",
            ),
        )
    }

    @Test
    fun fallsBackToPositionThenTitleWhenStreamPathChanges() {
        val refreshed = listOf(
            M3UPlaylistItem(
                uri = "https://new.example/two.m3u8",
                title = "Second",
                tvgLogo = null,
                groupTitle = null,
            ),
            M3UPlaylistItem(
                uri = "https://new.example/one.m3u8",
                title = "First",
                tvgLogo = null,
                groupTitle = null,
            ),
        )

        assertEquals(
            "https://new.example/one.m3u8",
            M3UPlaylistUriMatcher.findRefreshedUri(
                items = refreshed,
                previousUri = "https://old.example/gone.m3u8",
                previousPosition = 1,
            ),
        )
        assertEquals(
            "https://new.example/two.m3u8",
            M3UPlaylistUriMatcher.findRefreshedUri(
                items = refreshed,
                previousUri = "https://old.example/gone.m3u8",
                previousTitle = "Second",
            ),
        )
        assertNull(
            M3UPlaylistUriMatcher.findRefreshedUri(
                items = refreshed,
                previousUri = "https://old.example/gone.m3u8",
                previousTitle = "Missing",
            ),
        )
    }
}
