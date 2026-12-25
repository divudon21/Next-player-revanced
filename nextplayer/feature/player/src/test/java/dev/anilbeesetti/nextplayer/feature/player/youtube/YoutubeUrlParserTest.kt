package dev.anilbeesetti.nextplayer.feature.player.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YoutubeUrlParserTest {

    @Test
    fun parsesStandardAndVariantWatchUrlsToCanonicalId() {
        val variants = listOf(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://m.youtube.com/watch?v=dQw4w9WgXcQ&feature=share",
            "https://music.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://youtube-nocookie.com/embed/dQw4w9WgXcQ",
            "https://youtu.be/dQw4w9WgXcQ",
            "https://y2u.be/dQw4w9WgXcQ",
            "https://www.youtube.com/shorts/dQw4w9WgXcQ",
            "https://www.youtube.com/live/dQw4w9WgXcQ",
            "https://www.youtube.com/watch/dQw4w9WgXcQ",
            "https://www.youtube.com/v/dQw4w9WgXcQ",
            "https://www.youtube.com/w/dQw4w9WgXcQ",
            "youtu.be/dQw4w9WgXcQ",
            "youtube.com/watch?v=dQw4w9WgXcQ",
            "vnd.youtube:dQw4w9WgXcQ",
            "vnd.youtube.launch:dQw4w9WgXcQ",
            "vnd.youtube://www.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://www.youtube.com/attribution_link?u=%2Fwatch%3Fv%3DdQw4w9WgXcQ",
        )

        variants.forEach { raw ->
            val target = YoutubeUrlParser.parse(raw) as? YoutubeTarget.Video
            assertEquals(
                "Expected Video target for $raw",
                "dQw4w9WgXcQ",
                target?.videoId,
            )
            assertEquals(
                "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                target?.canonicalUrl,
            )
        }
    }

    @Test
    fun parsesTimestampsAcrossSupportedFormats() {
        val cases = listOf(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=90" to 90_000L,
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=90s" to 90_000L,
            "https://youtu.be/dQw4w9WgXcQ?t=1m30s" to 90_000L,
            "https://youtu.be/dQw4w9WgXcQ?t=1h2m3s" to 3_723_000L,
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ&start=45" to 45_000L,
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ&time_continue=12" to 12_000L,
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ#t=75s" to 75_000L,
            "vnd.youtube:dQw4w9WgXcQ?t=30" to 30_000L,
        )

        cases.forEach { (url, expectedMs) ->
            val target = YoutubeUrlParser.parse(url) as? YoutubeTarget.Video
            assertEquals(
                "Timestamp mismatch for $url",
                expectedMs,
                target?.startPositionMs,
            )
        }
    }

    @Test
    fun parsesPlaylistAndSeedVideoUrls() {
        val playlistOnly = YoutubeUrlParser.parse(
            "https://www.youtube.com/playlist?list=PLrAXtmErZgOeiKm4sgNOknGvNjby9efdf",
        ) as? YoutubeTarget.Playlist
        assertEquals(
            "PLrAXtmErZgOeiKm4sgNOknGvNjby9efdf",
            playlistOnly?.listId,
        )
        assertNull(playlistOnly?.seedVideoId)

        val watchWithList = YoutubeUrlParser.parse(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PL123456&t=20",
        ) as? YoutubeTarget.Playlist
        assertEquals(
            "PL123456",
            watchWithList?.listId,
        )
        assertEquals(
            "dQw4w9WgXcQ",
            watchWithList?.seedVideoId,
        )
        assertEquals(
            20_000L,
            watchWithList?.startPositionMs,
        )

        val shortWithList = YoutubeUrlParser.parse(
            "https://youtu.be/dQw4w9WgXcQ?list=PL999",
        ) as? YoutubeTarget.Playlist
        assertEquals(
            "PL999",
            shortWithList?.listId,
        )
        assertEquals(
            "dQw4w9WgXcQ",
            shortWithList?.seedVideoId,
        )
    }

    @Test
    fun stripsNextPlayerStreamOptionsBeforeParsing() {
        val raw = "https://youtu.be/dQw4w9WgXcQ?t=15|User-Agent=CustomAgent"
        val target = YoutubeUrlParser.parse(raw) as? YoutubeTarget.Video
        assertEquals(
            "dQw4w9WgXcQ",
            target?.videoId,
        )
        assertEquals(
            15_000L,
            target?.startPositionMs,
        )
    }

    @Test
    fun rejectsNonYoutubeOrChannelUrls() {
        assertFalse(YoutubeUrlParser.isYoutubeUrl("https://example.com/watch?v=dQw4w9WgXcQ"))
        assertFalse(YoutubeUrlParser.isYoutubeUrl("https://notyoutube.com/watch?v=dQw4w9WgXcQ"))
        assertFalse(YoutubeUrlParser.isYoutubeUrl("https://www.youtube.com/@creator"))
        assertFalse(YoutubeUrlParser.isYoutubeUrl("file:///sdcard/video.mp4"))
        assertTrue(YoutubeUrlParser.isYoutubeUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
    }

    @Test
    fun extractsPlayableUrlFromSharedText() {
        assertEquals(
            "https://youtu.be/dQw4w9WgXcQ?si=xyz",
            YoutubeUrlParser.extractPlayableUrlFromSharedText(
                "Check out this video! https://youtu.be/dQw4w9WgXcQ?si=xyz.",
            ),
        )
        assertEquals(
            "https://youtube.com/watch?v=dQw4w9WgXcQ",
            YoutubeUrlParser.extractPlayableUrlFromSharedText(
                "Watch youtube.com/watch?v=dQw4w9WgXcQ now!",
            ),
        )
        assertEquals(
            "https://media.example.org/stream.m3u8",
            YoutubeUrlParser.extractPlayableUrlFromSharedText(
                "Stream: https://media.example.org/stream.m3u8",
            ),
        )
        assertNull(
            YoutubeUrlParser.extractPlayableUrlFromSharedText("Just some notes without a link"),
        )
    }
}
