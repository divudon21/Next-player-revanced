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
import java.util.IdentityHashMap
import kotlin.math.ceil
import kotlin.math.floor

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

    internal var externalDraw: (DrawScope.() -> Unit)? = null

    internal var externalContentVersion: Int = 0
        private set

    internal var fullScreenRecordCount: Int = 0
        private set

    internal fun markFullScreenRecorded() {
        fullScreenRecordCount++
    }

    internal fun invalidateExternalContent() {
        externalContentVersion++
        onSamplersPresenceChanged?.invoke()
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
    private val samplerBounds = IdentityHashMap<Any, Rect>()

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
            samplerBounds.clear()
            onSamplersPresenceChanged?.invoke()
        }
    }

    internal fun updateSamplerBounds(key: Any, rect: Rect) {
        if (rect.width > 0f && rect.height > 0f) {
            samplerBounds[key] = rect
        }
    }

    internal fun removeSamplerBounds(key: Any) {
        samplerBounds.remove(key)
    }

    internal fun computeSharedBands(
        fullWidth: Float,
        fullHeight: Float,
        padPx: Float,
    ): List<Rect> {
        val fullRect = Rect(
            0f,
            0f,
            fullWidth,
            fullHeight,
        )
        if (
            fullWidth <= 0f ||
            fullHeight <= 0f ||
            attachedSamplers <= 0 ||
            samplerBounds.size != attachedSamplers
        ) {
            return listOf(fullRect)
        }
        val sorted = samplerBounds.values
            .filter { it.width > 0f && it.height > 0f }
            .sortedBy { it.top }
        if (sorted.isEmpty()) return listOf(fullRect)

        // Group samplers that belong to the same control cluster (for example the
        // top bar and the bottom bar) so each cluster records its own band instead
        // of one union box that spans the whole screen height.
        val clusters = ArrayList<Rect>()
        var cluster = sorted.first()
        for (index in 1 until sorted.size) {
            val rect = sorted[index]
            if (rect.top <= cluster.bottom + padPx) {
                cluster = Rect(
                    minOf(
                        cluster.left,
                        rect.left,
                    ),
                    minOf(
                        cluster.top,
                        rect.top,
                    ),
                    maxOf(
                        cluster.right,
                        rect.right,
                    ),
                    maxOf(
                        cluster.bottom,
                        rect.bottom,
                    ),
                )
            } else {
                clusters.add(cluster)
                cluster = rect
            }
        }
        clusters.add(cluster)

        val grid = SharedBandGridPx
        val paddedBands = clusters
            .map { clusterRect ->
                val bandLeft = (floor((clusterRect.left - padPx) / grid) * grid).coerceIn(
                    0f,
                    fullWidth,
                )
                val bandTop = (floor((clusterRect.top - padPx) / grid) * grid).coerceIn(
                    0f,
                    fullHeight,
                )
                val bandRight = (ceil((clusterRect.right + padPx) / grid) * grid).coerceIn(
                    bandLeft,
                    fullWidth,
                )
                val bandBottom = (ceil((clusterRect.bottom + padPx) / grid) * grid).coerceIn(
                    bandTop,
                    fullHeight,
                )
                Rect(
                    bandLeft,
                    bandTop,
                    bandRight,
                    bandBottom,
                )
            }
            .filter { it.width > 0f && it.height > 0f }
        if (paddedBands.isEmpty()) return listOf(fullRect)

        val bands = mergeOverlappingBands(paddedBands)
        val bandArea = bands.fold(0f) { total, band -> total + band.width * band.height }
        val fullArea = fullWidth * fullHeight
        if (bandArea <= 0f || bandArea >= fullArea * CompactBandMaxAreaFraction) {
            return listOf(fullRect)
        }
        return bands
    }

    private fun mergeOverlappingBands(bands: List<Rect>): List<Rect> {
        val result = bands.toMutableList()
        var index = 0
        while (index < result.size) {
            val current = result[index]
            var mergedIndex = -1
            for (otherIndex in index + 1 until result.size) {
                val other = result[otherIndex]
                val overlaps = current.left < other.right &&
                    other.left < current.right &&
                    current.top < other.bottom &&
                    other.top < current.bottom
                if (overlaps) {
                    mergedIndex = otherIndex
                    break
                }
            }
            if (mergedIndex >= 0) {
                val other = result.removeAt(mergedIndex)
                result[index] = Rect(
                    minOf(
                        current.left,
                        other.left,
                    ),
                    minOf(
                        current.top,
                        other.top,
                    ),
                    maxOf(
                        current.right,
                        other.right,
                    ),
                    maxOf(
                        current.bottom,
                        other.bottom,
                    ),
                )
            } else {
                index++
            }
        }
        return result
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
    internal val sharedBands = ArrayList<SharedBand>()

    internal val sharedLayer: GraphicsLayer?
        get() = sharedBands.firstOrNull { it.layer != null }?.layer

    internal val sharedOrigin: Offset
        get() = sharedBands.firstOrNull { it.layer != null }?.rect?.topLeft ?: Offset.Zero

    internal val sharedLayerSize: IntSize
        get() = sharedBands.firstOrNull { it.layer != null }?.scaledSize ?: IntSize.Zero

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
        var effectiveLayer = graphicsLayer
        var effectiveScale = sourceScale
        var effectiveOrigin = sourceOrigin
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
            if (hasSharedBlur) {
                val band = findSharedBand(sampled)
                if (band != null) {
                    effectiveLayer = band.layer ?: graphicsLayer
                    effectiveScale = sharedScale
                    effectiveOrigin = band.rect.topLeft
                }
            }
            (density as? BackdropEffectScope)?.let { scope ->
                updateSamplerBounds(
                    scope,
                    sampled,
                )
            }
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

    private fun findSharedBand(sampled: Rect): SharedBand? {
        var best: SharedBand? = null
        var bestOverlap = 0f
        for (band in sharedBands) {
            if (band.layer == null || band.scaledSize == IntSize.Zero) continue
            val bandRect = band.rect
            val overlapWidth =
                minOf(
                    bandRect.right,
                    sampled.right,
                ) - maxOf(
                    bandRect.left,
                    sampled.left,
                )
            val overlapHeight =
                minOf(
                    bandRect.bottom,
                    sampled.bottom,
                ) - maxOf(
                    bandRect.top,
                    sampled.top,
                )
            if (overlapWidth <= 0f || overlapHeight <= 0f) continue
            val overlap = overlapWidth * overlapHeight
            if (overlap > bestOverlap) {
                bestOverlap = overlap
                best = band
            }
        }
        return best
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

internal class SharedBand(val rect: Rect) {
    var layer: GraphicsLayer? = null
    var scaledSize: IntSize = IntSize.Zero
}

private const val SharedBandGridPx = 32f
private const val CompactBandMaxAreaFraction = 0.60f
