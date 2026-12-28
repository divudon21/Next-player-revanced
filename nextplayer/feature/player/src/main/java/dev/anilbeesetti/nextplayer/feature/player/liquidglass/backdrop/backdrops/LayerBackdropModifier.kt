/*
 * Vendored from Kyant0/backdrop v2.0.0 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/backdrop — Copyright 2025 Kyant0, Apache License 2.0
 * Follows the backdrop resolution-scale change in Exhale (ozyern/exhale, GPL-3.0).
 * Android source set only; package renamed for Next Player.
 */
package dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.backdrops

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.IntSize
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.internal.recordLayer
import kotlin.math.roundToInt

/**
 * @param frozen no longer read by the source (see [LayerBackdropNode.draw]); kept so
 *   callers need not change. Samplers still take their own `frozen`.
 */
fun Modifier.layerBackdrop(backdrop: LayerBackdrop, frozen: () -> Boolean = { false }): Modifier =
    this then LayerBackdropElement(
        backdrop,
        frozen,
    )

private class LayerBackdropElement(val backdrop: LayerBackdrop, val frozen: () -> Boolean) :
    ModifierNodeElement<LayerBackdropNode>() {

    override fun create(): LayerBackdropNode = LayerBackdropNode(
        backdrop,
        frozen,
    )

    override fun update(node: LayerBackdropNode) {
        if (node.backdrop != backdrop) {
            node.releaseSharedLayer()
            node.backdrop.onSamplersPresenceChanged = null
            node.backdrop.layerCoordinates = null
            node.backdrop = backdrop
            backdrop.onSamplersPresenceChanged = {
                if (node.isAttached) {
                    node.invalidateDraw()
                }
            }
        }
        node.frozen = frozen
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "layerBackdrop"
        properties["backdrop"] = backdrop
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LayerBackdropElement) return false

        if (backdrop != other.backdrop) return false
        if (frozen != other.frozen) return false

        return true
    }

    override fun hashCode(): Int = 31 * backdrop.hashCode() + frozen.hashCode()
}

private class LayerBackdropNode(var backdrop: LayerBackdrop, var frozen: () -> Boolean) :
    Modifier.Node(),
    DrawModifierNode,
    GlobalPositionAwareModifierNode {

    internal fun releaseSharedLayer() {
        val layer = backdrop.sharedLayer ?: return
        backdrop.sharedLayer = null
        backdrop.sharedLayerSize = IntSize.Zero
        if (isAttached) {
            requireGraphicsContext().releaseGraphicsLayer(layer)
        }
    }

    override fun ContentDrawScope.draw() {
        // Cleared every generation, before children (backdropStaticRegion among
        // them) redraw and repopulate it below — see LayerBackdrop.staticRegions.
        backdrop.staticRegions.clear()

        // Skip offscreen capture completely when no glass sampler is attached on screen.
        if (!backdrop.hasAttachedSamplers) {
            backdrop.markCaptureSkipped()
            backdrop.onDraw(this)
            return
        }

        val resumedAfterSkip = backdrop.consumeCaptureSkipped()

        // Record once and composite to the screen; glass samplers reuse this layer.
        recordLayer(
            this@LayerBackdropNode,
            backdrop.graphicsLayer,
        ) { backdrop.onDraw(this@draw) }
        drawLayer(backdrop.graphicsLayer)

        var sharedLayerSwapped = false
        if (backdrop.hasSharedBlur) {
            val scale = backdrop.sharedScale.coerceIn(
                0.05f,
                1f,
            )
            val scaledSize = IntSize(
                (size.width * scale).roundToInt().coerceAtLeast(1),
                (size.height * scale).roundToInt().coerceAtLeast(1),
            )
            val targetShared = backdrop.sharedLayer ?: requireGraphicsContext()
                .createGraphicsLayer()
                .also { layer ->
                    layer.compositingStrategy = CompositingStrategy.Offscreen
                    backdrop.sharedLayer = layer
                    sharedLayerSwapped = true
                }
            targetShared.renderEffect = backdrop.sharedRenderEffect
            targetShared.colorFilter = backdrop.sharedColorFilter
            val sizeChanged = backdrop.sharedLayerSize != scaledSize
            if (sizeChanged || !backdrop.sharedFrozen()) {
                recordLayer(
                    this@LayerBackdropNode,
                    targetShared,
                    size = scaledSize,
                ) {
                    if (scale != 1f) {
                        scale(
                            scaleX = scale,
                            scaleY = scale,
                            pivot = Offset.Zero,
                        ) {
                            drawLayer(backdrop.graphicsLayer)
                        }
                    } else {
                        drawLayer(backdrop.graphicsLayer)
                    }
                }
                backdrop.sharedLayerSize = scaledSize
            }
        } else {
            releaseSharedLayer()
        }

        if (resumedAfterSkip || sharedLayerSwapped) {
            backdrop.geometryChanged()
        }
        // Notify sampling glass surfaces that the source pixels changed, so they
        // re-record their own layers. When the source is static they skip it.
        backdrop.contentRecorded()
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            if (backdrop.layerCoordinates !== coordinates) backdrop.geometryChanged()
            backdrop.layerCoordinates = coordinates
        }
    }

    override fun onAttach() {
        backdrop.onSamplersPresenceChanged = {
            if (isAttached) {
                invalidateDraw()
            }
        }
    }

    override fun onDetach() {
        backdrop.onSamplersPresenceChanged = null
        releaseSharedLayer()
        backdrop.layerCoordinates = null
    }
}
