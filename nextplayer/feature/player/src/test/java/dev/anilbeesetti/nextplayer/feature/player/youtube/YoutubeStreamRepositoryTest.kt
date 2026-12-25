package dev.anilbeesetti.nextplayer.feature.player.youtube

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class YoutubeStreamRepositoryTest {

    @Test
    fun deduplicatesConcurrentRequestsAndSharesCacheAcrossUrlVariants() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val calls = AtomicInteger(0)
        var elapsedNowMs = 1_000L
        val epochNowMs = 1_700_000_000_000L

        val fakeResolver = object : YoutubeMediaResolver {
            override suspend fun resolveStream(
                target: YoutubeTarget.Video,
            ): ResolvedYoutubePlayback {
                calls.incrementAndGet()
                delay(50)
                return ResolvedYoutubePlayback(
                    metadata = YoutubeStreamMetadata(
                        videoId = target.videoId,
                        canonicalUrl = target.canonicalUrl,
                        title = "Demo Title",
                        durationMs = 120_000L,
                    ),
                    mode = YoutubeStreamMode.HLS,
                    manifestUrl = "https://manifest.googlevideo.com/hls",
                    expiresAtEpochMs = epochNowMs + 3_600_000L,
                    extractedAtElapsedMs = elapsedNowMs,
                )
            }

            override suspend fun resolvePlaylist(
                target: YoutubeTarget.Playlist,
            ): ResolvedYoutubePlaylist = error("unused")
        }

        val repository = YoutubeStreamRepository.createForTest(
            resolver = fakeResolver,
            ioDispatcher = dispatcher,
            elapsedClockMs = { elapsedNowMs },
            epochClockMs = { epochNowMs },
        )

        val concurrent = listOf(
            async { repository.resolve("https://www.youtube.com/watch?v=dQw4w9WgXcQ") },
            async { repository.resolve("https://youtu.be/dQw4w9WgXcQ") },
            async { repository.resolve("https://m.youtube.com/watch?v=dQw4w9WgXcQ&t=45") },
        ).awaitAll()

        assertEquals(
            1,
            calls.get(),
        )
        assertEquals(
            45_000L,
            concurrent[2].startTimestampMs,
        )
        assertNotNull(repository.getCached("vnd.youtube:dQw4w9WgXcQ"))

        repository.resolve("https://youtu.be/dQw4w9WgXcQ")
        assertEquals(
            1,
            calls.get(),
        )

        elapsedNowMs += 3_100_000L
        assertNull(repository.getCached("https://youtu.be/dQw4w9WgXcQ"))

        repository.resolve("https://youtu.be/dQw4w9WgXcQ")
        assertEquals(
            2,
            calls.get(),
        )

        repository.resolve(
            rawUrl = "https://youtu.be/dQw4w9WgXcQ",
            forceRefresh = true,
        )
        assertEquals(
            3,
            calls.get(),
        )
    }
}
