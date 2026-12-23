package dev.anilbeesetti.nextplayer

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [30],
    manifest = Config.NONE,
)
class VideoThumbnailDecoderFallbackTest {
    @Test
    fun `frame at percentage falls back to frame zero when seek timestamp fails`() {
        val frameZero = Bitmap.createBitmap(
            16,
            16,
            Bitmap.Config.ARGB_8888,
        ).apply { eraseColor(Color.RED) }
        val requestedTimes = mutableListOf<Long>()

        val result = selectThumbnailFrame(
            strategy = ThumbnailStrategy.FrameAtPercentage(percentage = 0.5f),
            videoDurationMs = 10_000L,
            isSolidFrame = { false },
            frameAtTimeUs = { timeUs ->
                requestedTimes += timeUs
                if (timeUs == 0L) frameZero else null
            },
        )

        assertSame(
            frameZero,
            result,
        )
        assertEquals(
            listOf(
                5_000_000L,
                0L,
            ),
            requestedTimes,
        )
    }

    @Test
    fun `hybrid falls back to solid first frame when percentage seek returns null`() {
        val solidFirst = Bitmap.createBitmap(
            16,
            16,
            Bitmap.Config.ARGB_8888,
        ).apply { eraseColor(Color.BLACK) }

        val result = selectThumbnailFrame(
            strategy = ThumbnailStrategy.Hybrid(percentage = 0.33f),
            videoDurationMs = 10_000L,
            isSolidFrame = { true },
            frameAtTimeUs = { timeUs -> if (timeUs == 0L) solidFirst else null },
        )

        assertSame(
            solidFirst,
            result,
        )
        assertTrue(!solidFirst.isRecycled)
    }

    @Test
    fun `hybrid prefers percentage frame over solid first frame when available`() {
        val solidFirst = Bitmap.createBitmap(
            16,
            16,
            Bitmap.Config.ARGB_8888,
        ).apply { eraseColor(Color.BLACK) }
        val midFrame = Bitmap.createBitmap(
            16,
            16,
            Bitmap.Config.ARGB_8888,
        ).apply { eraseColor(Color.BLUE) }

        val result = selectThumbnailFrame(
            strategy = ThumbnailStrategy.Hybrid(percentage = 0.33f),
            videoDurationMs = 10_000L,
            isSolidFrame = { true },
            frameAtTimeUs = { timeUs -> if (timeUs == 0L) solidFirst else midFrame },
        )

        assertSame(
            midFrame,
            result,
        )
        assertTrue(solidFirst.isRecycled)
    }

    @Test
    fun `hybrid returns null when both first frame and percentage seek fail`() {
        val result = selectThumbnailFrame(
            strategy = ThumbnailStrategy.Hybrid(percentage = 0.33f),
            videoDurationMs = 10_000L,
            isSolidFrame = { false },
            frameAtTimeUs = { null },
        )

        assertNull(result)
    }
}
