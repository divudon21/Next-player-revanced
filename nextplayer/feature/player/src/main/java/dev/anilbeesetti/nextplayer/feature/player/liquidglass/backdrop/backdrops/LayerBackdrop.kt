/*
 * Copyright 2025 Kyant0 (Kyant0/backdrop), Apache License 2.0
 */
package dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.backdrops

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.toSize
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.Backdrop
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.BackdropEffectScope
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.PoolLens
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.internal.InverseLayerScope

private val DefaultOnDraw: ContentDrawScope.() -> Unit = { drawContent() }

@Composable
fun rememberLayerBackdrop(
    graphicsLayer: GraphicsLayer = rememberGraphicsLayer(),
    onDraw: ContentDrawScope.() -> Unit = DefaultOnDraw,
): LayerBackdrop = remember(
    graphicsLayer,
    onDraw,
) {
    LayerBackdrop(
        graphicsLayer,
        onDraw,
    )
}

@Stable
class LayerBackdrop internal constructor(
    val graphicsLayer: GraphicsLayer,
    internal val onDraw: ContentDrawScope.() -> Unit,
) : Backdrop {

    override val isCoordinatesDependent: Boolean = true

    internal var layerCoordinates: LayoutCoordinates? by mutableStateOf(null)

    internal var contentVersion: Int = 0
        private set

    internal fun contentRecorded() {
        if (contentVersion == 0) geometryChanged()
        contentVersion++
    }

    internal var geometryVersion: Int = 0
        private set

    internal fun geometryChanged() {
        geometryVersion++
    }

    internal val staticRegions = ArrayList<Rect>()

    internal fun isFullyStatic(rect: Rect): Boolean = staticRegions.any { region ->
        region.left <= rect.left && region.top <= rect.top &&
            region.right >= rect.right && region.bottom >= rect.bottom
    }

    internal val hasRecording: Boolean get() = contentVersion > 0

    internal var sourceScale: Float = 1f

    internal var sourceOrigin: Offset = Offset.Zero

    internal var coverageRequest: ((Rect) -> Unit)? = null

    internal var lensRequest: (
        (key: Any, rect: Rect, lens: PoolLens?, radii: FloatArray?, outline: Outline?) -> Unit
    )? = null

    internal var masksSamplers: Boolean = false

    private var attachedSamplers: Int = 0
    private var captureSkipped: Boolean = false

    internal val hasAttachedSamplers: Boolean
        get() = attachedSamplers > 0

    internal var onSamplersPresenceChanged: (() -> Unit)? = null

    internal fun attachSampler() {
        val wasEmpty = attachedSamplers == 0
        attachedSamplers++
        if (wasEmpty) {
            onSamplersPresenceChanged?.invoke()
        }
    }

    internal fun detachSampler() {
        if (attachedSamplers <= 0) return
        attachedSamplers--
        if (attachedSamplers == 0) {
            onSamplersPresenceChanged?.invoke()
        }
    }

    internal fun markCaptureSkipped() {
        captureSkipped = true
    }

    internal fun consumeCaptureSkipped(): Boolean {
        val wasSkipped = captureSkipped
        captureSkipped = false
        return wasSkipped
    }

    internal var sharedScale: Float = 1f
    internal var sharedRenderEffect: RenderEffect? = null
    internal var sharedColorFilter: ColorFilter? = null
    internal var sharedFrozen: () -> Boolean = { false }
    internal var sharedLayer: GraphicsLayer? = null
    internal var sharedLayerSize: IntSize = IntSize.Zero

    internal val hasSharedBlur: Boolean
        get() = sharedRenderEffect != null || sharedColorFilter != null

    private var inverseLayerScope: InverseLayerScope? = null

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
    ) {
        val coordinates = coordinates ?: return
        val layerCoordinates = layerCoordinates ?: return
        val activeSharedLayer = sharedLayer?.takeIf {
            hasSharedBlur && sharedLayerSize != IntSize.Zero
        }
        val effectiveLayer = activeSharedLayer ?: graphicsLayer
        val effectiveScale = if (activeSharedLayer != null) sharedScale else sourceScale
        val effectiveOrigin = if (activeSharedLayer != null) Offset.Zero else sourceOrigin
        withTransform({
            if (layerBlock != null) {
                with(obtainInverseLayerScope()) {
                    inverseTransform(
                        density,
                        layerBlock,
                    )
                }
            }
            val offset =
                try {
                    layerCoordinates.localPositionOf(coordinates)
                } catch (_: Exception) {
                    coordinates.positionInWindow() - layerCoordinates.positionInWindow()
                }
            val sampled = Rect(
                offset,
                coordinates.size.toSize(),
            )
            coverageRequest?.invoke(sampled)
            lensRequest?.let { request ->
                val scope = density as? BackdropEffectScope
                val lens = scope?.poolLens
                val radii = if (lens != null) scope.cornerRadii() else null
                val outline = scope?.let {
                    it.shape.createOutline(
                        it.size,
                        it.layoutDirection,
                        it,
                    )
                }
                request(
                    scope ?: coordinates,
                    sampled,
                    lens,
                    radii,
                    outline,
                )
            }
            translate(
                effectiveOrigin.x - offset.x,
                effectiveOrigin.y - offset.y,
            )
            if (effectiveScale != 1f) {
                scale(
                    1f / effectiveScale,
                    1f / effectiveScale,
                    Offset.Zero,
                )
            }
        }) {
            drawLayer(effectiveLayer)
        }
    }

    private fun BackdropEffectScope.cornerRadii(): FloatArray {
        val size = size
        val max = size.minDimension / 2f
        val shape = shape as? CornerBasedShape ?: return FloatArray(4) { max }
        val ltr = layoutDirection == LayoutDirection.Ltr
        val ts = shape.topStart.toPx(
            size,
            this,
        ).coerceAtMost(max)
        val te = shape.topEnd.toPx(
            size,
            this,
        ).coerceAtMost(max)
        val be = shape.bottomEnd.toPx(
            size,
            this,
        ).coerceAtMost(max)
        val bs = shape.bottomStart.toPx(
            size,
            this,
        ).coerceAtMost(max)
        return if (ltr) {
            floatArrayOf(
                ts,
                te,
                be,
                bs,
            )
        } else {
            floatArrayOf(
                te,
                ts,
                bs,
                be,
            )
        }
    }

    private fun obtainInverseLayerScope(): InverseLayerScope = inverseLayerScope?.apply { reset() }
        ?: InverseLayerScope().also { inverseLayerScope = it }
}
