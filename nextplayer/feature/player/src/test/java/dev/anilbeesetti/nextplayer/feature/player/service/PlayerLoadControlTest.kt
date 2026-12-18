package dev.anilbeesetti.nextplayer.feature.player.service

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.analytics.PlayerId
import dev.anilbeesetti.nextplayer.core.model.PlayerPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@UnstableApi
class PlayerLoadControlTest {

    @Test
    fun defaultBackBufferUsesThirtySecondsAndKeyframeRetention() {
        val loadControl = createPlayerLoadControl(
            backBufferDurationSeconds = PlayerPreferences.DEFAULT_BACK_BUFFER_DURATION,
        )

        assertEquals(
            30_000_000L,
            loadControl.getBackBufferDurationUs(PlayerId.UNSET),
        )
        assertTrue(loadControl.retainBackBufferFromKeyframe(PlayerId.UNSET))
    }

    @Test
    fun zeroBackBufferDisablesBackBufferAndKeyframeRetention() {
        val loadControl = createPlayerLoadControl(backBufferDurationSeconds = 0)

        assertEquals(
            0L,
            loadControl.getBackBufferDurationUs(PlayerId.UNSET),
        )
        assertFalse(loadControl.retainBackBufferFromKeyframe(PlayerId.UNSET))
    }

    @Test
    fun outOfRangeBackBufferValuesAreClampedToSafeBounds() {
        val overMax = createPlayerLoadControl(backBufferDurationSeconds = 999)
        assertEquals(
            PlayerPreferences.MAX_BACK_BUFFER_DURATION * 1_000_000L,
            overMax.getBackBufferDurationUs(PlayerId.UNSET),
        )
        assertTrue(overMax.retainBackBufferFromKeyframe(PlayerId.UNSET))

        val belowMin = createPlayerLoadControl(backBufferDurationSeconds = -10)
        assertEquals(
            0L,
            belowMin.getBackBufferDurationUs(PlayerId.UNSET),
        )
        assertFalse(belowMin.retainBackBufferFromKeyframe(PlayerId.UNSET))
    }
}
