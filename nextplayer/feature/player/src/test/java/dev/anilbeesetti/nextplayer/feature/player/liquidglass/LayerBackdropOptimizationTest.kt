package dev.anilbeesetti.nextplayer.feature.player.liquidglass

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.backdrops.LayerBackdrop
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.backdrops.layerBackdrop
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.internal.ShapeProvider
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
        assertNull(backdrop.sharedColorFilter)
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

    @Test
    fun `frozen shared backdrop skips full-screen graphicsLayer recording`() {
        var frozen by mutableStateOf(false)
        var frameTick by mutableIntStateOf(0)
        var capturedBackdrop: LayerBackdrop? = null

        composeRule.setContent {
            val frozenState = rememberUpdatedState(newValue = frozen)
            val frozenBlock = remember { { frozenState.value } }
            val backdrop = rememberLiquidGlassBackdrop(
                enabled = true,
                frozen = frozenBlock,
            )
            capturedBackdrop = backdrop
            val bgColor = if (frameTick % 2 == 0) Color.Blue else Color.Red
            CompositionLocalProvider(
                LocalLiquidGlassControls provides true,
                LocalLiquidGlassBackdrop provides backdrop,
            ) {
                Box(modifier = Modifier.size(200.dp)) {
                    Box(
                        modifier = Modifier
                            .size(200.dp)
                            .layerBackdrop(backdrop)
                            .background(bgColor),
                    )
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .liquidGlassControl(shape = CircleShape),
                    )
                }
            }
        }

        // First two draws establish sampler bounds and stabilize compact sharedLayerSize.
        composeRule.onRoot().captureToImage()
        composeRule.runOnIdle { frameTick++ }
        composeRule.onRoot().captureToImage()

        val backdrop = requireNotNull(capturedBackdrop)
        val versionBeforeFreeze = backdrop.contentVersion
        assertTrue(versionBeforeFreeze > 0)
        assertNotNull(backdrop.sharedLayer)

        composeRule.runOnIdle {
            frozen = true
            frameTick++
        }
        composeRule.onRoot().captureToImage()
        assertEquals(
            versionBeforeFreeze,
            backdrop.contentVersion,
        )

        composeRule.runOnIdle {
            frozen = false
            frameTick++
        }
        composeRule.onRoot().captureToImage()
        assertTrue(backdrop.contentVersion > versionBeforeFreeze)
    }

    @Test
    fun `compact control uses bounded shared blur region and ShapeProvider compares shapeBlock`() {
        var frameTick by mutableIntStateOf(0)
        var capturedBackdrop: LayerBackdrop? = null

        composeRule.setContent {
            val backdrop = rememberLiquidGlassBackdrop(enabled = true)
            capturedBackdrop = backdrop
            val bgColor = if (frameTick % 2 == 0) Color.Blue else Color.Cyan
            CompositionLocalProvider(
                LocalLiquidGlassControls provides true,
                LocalLiquidGlassBackdrop provides backdrop,
            ) {
                Box(modifier = Modifier.size(500.dp)) {
                    Box(
                        modifier = Modifier
                            .size(500.dp)
                            .layerBackdrop(backdrop)
                            .background(bgColor),
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(16.dp)
                            .size(48.dp)
                            .liquidGlassControl(shape = CircleShape),
                    )
                }
            }
        }

        composeRule.onRoot().captureToImage()
        composeRule.runOnIdle { frameTick++ }
        composeRule.onRoot().captureToImage()

        val backdrop = requireNotNull(capturedBackdrop)
        val fullWidthPx = 500f * composeRule.density.density
        val fullScaledWidth = (fullWidthPx * backdrop.sharedScale).roundToInt()
        assertNotEquals(
            Offset.Zero,
            backdrop.sharedOrigin,
        )
        assertTrue(backdrop.sharedLayerSize.width < fullScaledWidth)

        val shapeBlock: () -> androidx.compose.ui.graphics.Shape = { CircleShape }
        assertEquals(
            ShapeProvider(shapeBlock),
            ShapeProvider(shapeBlock),
        )
    }

    @Test
    fun `externalDraw skips full-screen recording and blurs only on external updates`() {
        var uiTick by mutableIntStateOf(0)
        var externalDraws = 0
        var capturedBackdrop: LayerBackdrop? = null

        composeRule.setContent {
            val backdrop = rememberLiquidGlassBackdrop(enabled = true)
            capturedBackdrop = backdrop
            remember(backdrop) {
                backdrop.externalDraw = {
                    externalDraws++
                    drawRect(color = Color.Black)
                }
                backdrop
            }
            val uiAccent = if (uiTick % 2 == 0) Color.White else Color.Gray
            CompositionLocalProvider(
                LocalLiquidGlassControls provides true,
                LocalLiquidGlassBackdrop provides backdrop,
            ) {
                Box(modifier = Modifier.size(200.dp)) {
                    Box(
                        modifier = Modifier
                            .size(200.dp)
                            .layerBackdrop(backdrop)
                            .background(uiAccent),
                    )
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .liquidGlassControl(shape = CircleShape),
                    )
                }
            }
        }

        composeRule.onRoot().captureToImage()
        val backdrop = requireNotNull(capturedBackdrop)
        assertEquals(
            0,
            backdrop.fullScreenRecordCount,
        )
        assertTrue(backdrop.contentVersion > 0)
        assertTrue(externalDraws > 0)

        // Stabilize sampler bounds across one layout/draw pass.
        composeRule.runOnIdle { uiTick++ }
        composeRule.onRoot().captureToImage()
        val drawsAfterSettle = externalDraws
        val versionAfterSettle = backdrop.contentVersion

        // UI-only redraw without new PixelCopy frame must NOT re-record shared blur layer.
        composeRule.runOnIdle { uiTick++ }
        composeRule.onRoot().captureToImage()
        assertEquals(
            0,
            backdrop.fullScreenRecordCount,
        )
        assertEquals(
            drawsAfterSettle,
            externalDraws,
        )
        assertEquals(
            versionAfterSettle,
            backdrop.contentVersion,
        )

        // New external frame invalidation records shared blur layer exactly once.
        composeRule.runOnIdle { backdrop.invalidateExternalContent() }
        composeRule.onRoot().captureToImage()
        assertEquals(
            drawsAfterSettle + 1,
            externalDraws,
        )
        assertEquals(
            versionAfterSettle + 1,
            backdrop.contentVersion,
        )
    }

    @Test
    fun `computeSharedBands splits top and bottom control clusters instead of full-height union`() {
        var capturedBackdrop: LayerBackdrop? = null

        composeRule.setContent {
            capturedBackdrop = rememberLiquidGlassBackdrop(enabled = true)
        }
        composeRule.waitForIdle()
        val backdrop = requireNotNull(capturedBackdrop)

        backdrop.attachSampler()
        backdrop.updateSamplerBounds(
            "top",
            Rect(
                0f,
                0f,
                1000f,
                120f,
            ),
        )
        backdrop.attachSampler()
        backdrop.updateSamplerBounds(
            "bottom",
            Rect(
                0f,
                900f,
                1000f,
                1080f,
            ),
        )

        val bands = backdrop.computeSharedBands(
            fullWidth = 1000f,
            fullHeight = 1080f,
            padPx = 64f,
        )
        assertEquals(
            2,
            bands.size,
        )
        assertTrue(bands.all { it.height < 1080f })
        val totalArea = bands.sumOf { band -> (band.width * band.height).toDouble() }
        assertTrue(totalArea < 1000.0 * 1080.0 * 0.60)
        assertTrue(bands.any { it.top == 0f && it.bottom >= 120f })
        assertTrue(bands.any { it.bottom == 1080f && it.top <= 900f })

        backdrop.attachSampler()
        backdrop.updateSamplerBounds(
            "middle",
            Rect(
                0f,
                500f,
                1000f,
                580f,
            ),
        )
        assertEquals(
            listOf(
                Rect(
                    0f,
                    0f,
                    1000f,
                    1080f,
                ),
            ),
            backdrop.computeSharedBands(
                fullWidth = 1000f,
                fullHeight = 1080f,
                padPx = 64f,
            ),
        )
    }

    @Test
    fun `computeSharedBands falls back to full screen when sampler bounds are incomplete`() {
        var capturedBackdrop: LayerBackdrop? = null

        composeRule.setContent {
            capturedBackdrop = rememberLiquidGlassBackdrop(enabled = true)
        }
        composeRule.waitForIdle()
        val backdrop = requireNotNull(capturedBackdrop)

        assertEquals(
            listOf(
                Rect(
                    0f,
                    0f,
                    500f,
                    800f,
                ),
            ),
            backdrop.computeSharedBands(
                fullWidth = 500f,
                fullHeight = 800f,
                padPx = 64f,
            ),
        )

        backdrop.attachSampler()
        assertEquals(
            listOf(
                Rect(
                    0f,
                    0f,
                    500f,
                    800f,
                ),
            ),
            backdrop.computeSharedBands(
                fullWidth = 500f,
                fullHeight = 800f,
                padPx = 64f,
            ),
        )
    }

    @Test
    fun `computeBackdropBitmapSize scales down and preserves aspect ratio within cap`() {
        val landscape1080p = computeBackdropBitmapSize(
            surfaceWidth = 1920,
            surfaceHeight = 1080,
            scale = 0.3333f,
            maxDimension = 448,
        )
        assertEquals(
            448,
            landscape1080p.width,
        )
        assertEquals(
            252,
            landscape1080p.height,
        )

        val portrait = computeBackdropBitmapSize(
            surfaceWidth = 1080,
            surfaceHeight = 1920,
            scale = 0.3333f,
            maxDimension = 448,
        )
        assertEquals(
            252,
            portrait.width,
        )
        assertEquals(
            448,
            portrait.height,
        )

        val smallVideo = computeBackdropBitmapSize(
            surfaceWidth = 640,
            surfaceHeight = 360,
            scale = 0.3333f,
            maxDimension = 448,
        )
        assertEquals(
            213,
            smallVideo.width,
        )
        assertEquals(
            120,
            smallVideo.height,
        )

        val invalid = computeBackdropBitmapSize(
            surfaceWidth = 0,
            surfaceHeight = 1080,
        )
        assertEquals(
            0,
            invalid.width,
        )
        assertEquals(
            0,
            invalid.height,
        )

        val defaultCapped = computeBackdropBitmapSize(
            surfaceWidth = 1920,
            surfaceHeight = 1080,
        )
        assertEquals(
            224,
            defaultCapped.width,
        )
        assertEquals(
            126,
            defaultCapped.height,
        )
    }
}
