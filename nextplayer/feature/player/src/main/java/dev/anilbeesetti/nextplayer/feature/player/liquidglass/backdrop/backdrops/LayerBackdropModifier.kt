/*
 * Copyright 2025 Kyant0 (Kyant0/backdrop), Apache License 2.0
 */
package dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.backdrops

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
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

    private var lastExternalVersion: Int = -1

    internal fun releaseSharedLayer() {
        val layer = backdrop.sharedLayer ?: return
        backdrop.sharedLayer = null
        backdrop.sharedOrigin = Offset.Zero
        backdrop.sharedLayerSize = IntSize.Zero
        lastExternalVersion = -1
        if (isAttached) {
            requireGraphicsContext().releaseGraphicsLayer(layer)
        }
    }

    private fun DrawScope.drawScaledTranslated(
        scale: Float,
        origin: Offset,
        content: DrawScope.() -> Unit,
    ) {
        if (scale != 1f) {
            scale(
                scaleX = scale,
                scaleY = scale,
                pivot = Offset.Zero,
            ) {
                if (origin != Offset.Zero) {
                    translate(
                        left = -origin.x,
                        top = -origin.y,
                    ) {
                        content()
                    }
                } else {
                    content()
                }
            }
        } else if (origin != Offset.Zero) {
            translate(
                left = -origin.x,
                top = -origin.y,
            ) {
                content()
            }
        } else {
            content()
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
        val extDraw = backdrop.externalDraw
        val extVersion = backdrop.externalContentVersion
        val extChanged = extDraw != null && extVersion != lastExternalVersion

        if (backdrop.hasSharedBlur) {
            val scale = backdrop.sharedScale.coerceIn(
                0.05f,
                1f,
            )
            val padPx = (SharedBandPadDp * density).coerceAtLeast(SharedBandMinPadPx)
            val band = backdrop.computeSharedBand(
                fullWidth = size.width,
                fullHeight = size.height,
                padPx = padPx,
            )
            val scaledSize = IntSize(
                (band.width * scale).roundToInt().coerceAtLeast(1),
                (band.height * scale).roundToInt().coerceAtLeast(1),
            )
            val newOrigin = band.topLeft
            val sizeChanged = backdrop.sharedLayerSize != scaledSize
            val originChanged = backdrop.sharedOrigin != newOrigin
            val isFrozen = backdrop.sharedFrozen()

            if (!resumedAfterSkip &&
                backdrop.sharedLayer != null &&
                !sizeChanged &&
                !originChanged &&
                isFrozen
            ) {
                backdrop.onDraw(this)
                return
            }

            if (extDraw != null) {
                backdrop.onDraw(this)
            } else {
                recordLayer(
                    this@LayerBackdropNode,
                    backdrop.graphicsLayer,
                ) { backdrop.onDraw(this@draw) }
                backdrop.markFullScreenRecorded()
                drawLayer(backdrop.graphicsLayer)
            }

            var sharedLayerSwapped = false
            val targetShared = backdrop.sharedLayer ?: requireGraphicsContext()
                .createGraphicsLayer()
                .also { layer ->
                    layer.compositingStrategy = CompositingStrategy.Offscreen
                    backdrop.sharedLayer = layer
                    sharedLayerSwapped = true
                }
            targetShared.renderEffect = backdrop.sharedRenderEffect
            targetShared.colorFilter = backdrop.sharedColorFilter
            val shouldRecordShared = if (extDraw != null) {
                sharedLayerSwapped || sizeChanged || originChanged || extChanged || resumedAfterSkip
            } else {
                sizeChanged || originChanged || !isFrozen
            }
            if (shouldRecordShared) {
                backdrop.sharedOrigin = newOrigin
                recordLayer(
                    this@LayerBackdropNode,
                    targetShared,
                    size = scaledSize,
                ) {
                    if (extDraw != null) {
                        drawScaledTranslated(
                            scale = scale,
                            origin = newOrigin,
                            content = extDraw,
                        )
                    } else {
                        drawScaledTranslated(
                            scale = scale,
                            origin = newOrigin,
                        ) {
                            drawLayer(backdrop.graphicsLayer)
                        }
                    }
                }
                backdrop.sharedLayerSize = scaledSize
                if (extDraw != null) {
                    lastExternalVersion = extVersion
                }
            }
            val geometryNotify = resumedAfterSkip ||
                sharedLayerSwapped ||
                originChanged ||
                (extDraw != null && sizeChanged)
            if (geometryNotify) {
                backdrop.geometryChanged()
            }
            if (shouldRecordShared) {
                backdrop.contentRecorded()
            }
        } else {
            if (extDraw != null) {
                backdrop.onDraw(this)
                if (extChanged || resumedAfterSkip || !backdrop.hasRecording) {
                    recordLayer(
                        this@LayerBackdropNode,
                        backdrop.graphicsLayer,
                    ) { extDraw() }
                    lastExternalVersion = extVersion
                    backdrop.contentRecorded()
                }
            } else {
                recordLayer(
                    this@LayerBackdropNode,
                    backdrop.graphicsLayer,
                ) { backdrop.onDraw(this@draw) }
                backdrop.markFullScreenRecorded()
                drawLayer(backdrop.graphicsLayer)
                backdrop.contentRecorded()
            }
            releaseSharedLayer()
            if (resumedAfterSkip) {
                backdrop.geometryChanged()
            }
        }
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

private const val SharedBandPadDp = 48f
private const val SharedBandMinPadPx = 64f
