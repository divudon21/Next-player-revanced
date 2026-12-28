package dev.anilbeesetti.nextplayer.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamAuthTokenTest {

    @Test
    fun mirrorsQueryHdneaTokenIntoCookieWhenMissing() {
        val url = "https://jiotvbpkmob.cdn.jio.com/bpk-tv/Star_Gold_Thrills_MOB/WDVLive/index.mpd" +
            "?__hdnea__=st=1798382966~exp=1798404566~acl=/*~hmac=abc123"
        val resolved = StreamAuthToken.withMirroredQueryAuthCookies(
            streamUri = url,
            headers = mapOf("User-Agent" to "plaYtv/7.1.5"),
        )

        assertEquals(
            "plaYtv/7.1.5",
            resolved["User-Agent"],
        )
        assertEquals(
            "__hdnea__=st=1798382966~exp=1798404566~acl=/*~hmac=abc123",
            resolved["Cookie"],
        )
    }

    @Test
    fun preservesExistingHdneaCookieAndAppendsWhenOnlyOtherCookiesPresent() {
        val url = "https://cdn.example.com/live/index.mpd" +
            "?__hdnea__=st=1798382966~exp=1798404566~acl=/*~hmac=from_url&quality=hd"

        val preserved = StreamAuthToken.withMirroredQueryAuthCookies(
            streamUri = url,
            headers = mapOf("Cookie" to "__hdnea__=from_header; edge=bom"),
        )
        assertEquals(
            "__hdnea__=from_header; edge=bom",
            preserved["Cookie"],
        )

        val appended = StreamAuthToken.withMirroredQueryAuthCookies(
            streamUri = url,
            headers = mapOf("Cookie" to "edge=bom"),
        )
        assertEquals(
            "edge=bom; __hdnea__=st=1798382966~exp=1798404566~acl=/*~hmac=from_url",
            appended["Cookie"],
        )
    }

    @Test
    fun inspectsTokenTimestampsAndChecksRealClockExpiry() {
        val url = "https://jiotvbpkmob.cdn.jio.com/bpk-tv/Channel/index.mpd" +
            "?__hdnea__=st=1798382966~exp=1798404566~acl=/*~hmac=abc123"
        val tokens = StreamAuthToken.inspectTokens(
            streamUri = url,
            headers = mapOf(
                "Cookie" to "__hdnea__=st=1798382966~exp=1798404566~acl=/*~hmac=abc123",
            ),
        )

        assertEquals(
            1,
            tokens.size,
        )
        val token = tokens.single()
        assertEquals(
            "__hdnea__",
            token.name,
        )
        assertEquals(
            1798382966L,
            token.issuedAtEpochSeconds,
        )
        assertEquals(
            1798404566L,
            token.expiresAtEpochSeconds,
        )
        assertEquals(
            "URL + Cookie",
            token.source,
        )
        assertFalse(token.isExpired(nowEpochSeconds = 1798404500L))
        assertTrue(token.isExpired(nowEpochSeconds = 1798404566L))

        val syntheticUrl = "https://cdn.example.com/ch1.mpd|Cookie=__hdnea__=st=1~exp=2~hmac=3"
        assertFalse(StreamAuthToken.hasExpiredToken(syntheticUrl))
    }

    @Test
    fun stripsVolatileTokenParamsWithoutDroppingNonAuthQueryParams() {
        val raw = "https://cdn.example.com/bpk-tv/Channel/index.mpd" +
            "?id=144&__hdnea__=st=1798382966~exp=1798404566~acl=/*~hmac=abc|User-Agent=UA"
        assertEquals(
            "https://cdn.example.com/bpk-tv/Channel/index.mpd?id=144",
            StreamAuthToken.stripVolatileAuthParams(raw),
        )
    }
}
