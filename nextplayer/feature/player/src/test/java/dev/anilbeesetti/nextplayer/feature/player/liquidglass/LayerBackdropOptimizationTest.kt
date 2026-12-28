package dev.anilbeesetti.nextplayer.feature.player.liquidglass

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.backdrops.LayerBackdrop
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.backdrops.layerBackdrop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LayerBackdropOptimizationTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `layerBackdrop skips recording when no glass samplers are attached`() {
        var showControls by mutableStateOf(false)
        var capturedBackdrop: LayerBackdrop? = null

        composeRule.setContent {
            val backdrop = rememberLiquidGlassBackdrop(enabled = true)
            capturedBackdrop = backdrop
            CompositionLocalProvider(
                LocalLiquidGlassControls provides true,
                LocalLiquidGlassBackdrop provides backdrop,
            ) {
                Box(modifier = Modifier.size(200.dp)) {
                    Box(
                        modifier = Modifier
                            .size(200.dp)
                            .layerBackdrop(backdrop)
                            .background(Color.Blue),
                    )
                    if (showControls) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .liquidGlassControl(shape = CircleShape),
                        )
                    }
                }
            }
        }

        composeRule.onRoot().captureToImage()
        val backdrop = requireNotNull(capturedBackdrop)
        assertFalse(backdrop.hasAttachedSamplers)
        assertEquals(
            0,
            backdrop.contentVersion,
        )
        assertNull(backdrop.sharedLayer)

        composeRule.runOnIdle { showControls = true }
        composeRule.onRoot().captureToImage()
        assertTrue(backdrop.hasAttachedSamplers)
        assertTrue(backdrop.contentVersion > 0)
        assertNotNull(backdrop.sharedLayer)
        val recordedVersion = backdrop.contentVersion

        composeRule.runOnIdle { showControls = false }
        composeRule.onRoot().captureToImage()
        assertFalse(backdrop.hasAttachedSamplers)
        assertEquals(
            recordedVersion,
            backdrop.contentVersion,
        )
    }

    @Test
    fun `rememberLiquidGlassBackdrop enables shared blur and exposes frozen callback`() {
        var glassEnabled by mutableStateOf(true)
        var controlsVisible by mutableStateOf(true)
        var capturedBackdrop: LayerBackdrop? = null

        composeRule.setContent {
            val frozenState = rememberUpdatedState(newValue = !controlsVisible)
            val frozenBlock = remember { { frozenState.value } }
            val backdrop = rememberLiquidGlassBackdrop(
                enabled = glassEnabled,
                frozen = frozenBlock,
            )
            capturedBackdrop = backdrop
            Box(modifier = Modifier.size(100.dp))
        }

        composeRule.waitForIdle()
        val backdrop = requireNotNull(capturedBackdrop)
        assertTrue(backdrop.hasSharedBlur)
        assertNotNull(backdrop.sharedRenderEffect)
        assertNotNull(backdrop.sharedColorFilter)
        assertFalse(backdrop.sharedFrozen())

        composeRule.runOnIdle { controlsVisible = false }
        composeRule.waitForIdle()
        assertTrue(backdrop.sharedFrozen())

        composeRule.runOnIdle { glassEnabled = false }
        composeRule.waitForIdle()
        assertFalse(backdrop.hasSharedBlur)
        assertNull(backdrop.sharedRenderEffect)
        assertNull(backdrop.sharedColorFilter)
        assertFalse(backdrop.sharedFrozen())
    }
}
