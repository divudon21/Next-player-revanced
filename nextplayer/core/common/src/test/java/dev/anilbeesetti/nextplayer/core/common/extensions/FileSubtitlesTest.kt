package dev.anilbeesetti.nextplayer.core.common.extensions

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileSubtitlesTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun discoversReadableSiblingSubtitlesAndSkipsDirectoriesAndUnmatchedFiles() = runBlocking {
        val dir = tempFolder.newFolder("movies")
        val video = File(
            dir,
            "episode.mkv",
        ).apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val srt = File(
            dir,
            "episode.srt",
        ).apply { writeText("1\n00:00:00,000 --> 00:00:01,000\nHello\n") }
        val ass = File(
            dir,
            "episode.ass",
        ).apply { writeText("[Script Info]\nTitle: Test\n") }
        File(
            dir,
            "episode.vtt",
        ).mkdir()
        File(
            dir,
            "other.srt",
        ).apply { writeText("ignored") }

        val discovered = video.getSubtitles().map { it.name }.toSet()
        assertEquals(
            setOf(
                srt.name,
                ass.name,
            ),
            discovered,
        )
    }

    @Test
    fun skipsUnreadableSiblingSubtitlesInsteadOfFailing() = runBlocking {
        val dir = tempFolder.newFolder("restricted")
        val video = File(
            dir,
            "movie.mp4",
        ).apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val readableSub = File(
            dir,
            "movie.srt",
        ).apply { writeText("1\n00:00:00,000 --> 00:00:01,000\nLine\n") }
        val restrictedSub = File(
            dir,
            "movie.ass",
        ).apply { writeText("[Script Info]\nTitle: Locked\n") }

        restrictedSub.setReadable(
            false,
            false,
        )
        try {
            val streamBlocked = runCatching { restrictedSub.inputStream().use { false } }
                .getOrDefault(true)
            val discovered = video.getSubtitles().map { it.name }
            assertTrue(readableSub.name in discovered)
            if (streamBlocked) {
                assertFalse(restrictedSub.name in discovered)
            }
        } finally {
            restrictedSub.setReadable(
                true,
                false,
            )
        }
    }
}
