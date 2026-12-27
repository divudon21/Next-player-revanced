package dev.anilbeesetti.nextplayer.feature.player.liquidglass

import android.os.Build
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiquidGlassControlsTest {
    @Test
    fun `glass controls require android 12 render effect support`() {
        assertFalse(
            isLiquidGlassControlsSupported(
                sdkInt = Build.VERSION_CODES.R,
                isLowRamDevice = false,
            ),
        )
        assertTrue(
            isLiquidGlassControlsSupported(
                sdkInt = Build.VERSION_CODES.S,
                isLowRamDevice = false,
            ),
        )
        assertTrue(
            isLiquidGlassControlsSupported(
                sdkInt = Build.VERSION_CODES.TIRAMISU,
                isLowRamDevice = false,
            ),
        )
    }

    @Test
    fun `low ram devices keep material controls`() {
        assertFalse(
            isLiquidGlassControlsSupported(
                sdkInt = Build.VERSION_CODES.TIRAMISU,
                isLowRamDevice = true,
            ),
        )
    }
}
