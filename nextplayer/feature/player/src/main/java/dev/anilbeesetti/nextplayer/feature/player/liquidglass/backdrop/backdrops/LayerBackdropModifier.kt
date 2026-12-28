/*
 * Copyright 2025 Kyant0 (Kyant0/backdrop), Apache License 2.0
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
        backdrop.staticRegions.clear()

        if (!backdrop.hasAttachedSamplers) {
            backdrop.markCaptureSkipped()
            backdrop.onDraw(this)
            return
        }

        val resumedAfterSkip = backdrop.consumeCaptureSkipped()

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
