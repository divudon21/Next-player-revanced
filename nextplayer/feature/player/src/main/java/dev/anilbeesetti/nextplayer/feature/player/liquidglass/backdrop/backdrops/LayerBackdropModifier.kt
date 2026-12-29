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
        lastExternalVersion = -1
        val bands = backdrop.sharedBands
        if (bands.isEmpty()) return
        val layers = bands.mapNotNull { it.layer }
        bands.clear()
        if (isAttached) {
            val graphicsContext = requireGraphicsContext()
            layers.forEach { graphicsContext.releaseGraphicsLayer(it) }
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
            val bands = backdrop.computeSharedBands(
                fullWidth = size.width,
                fullHeight = size.height,
                padPx = padPx,
            )
            val bandsChanged = bands.size != backdrop.sharedBands.size ||
                bands.indices.any { index ->
                    backdrop.sharedBands[index].rect != bands[index]
                }
            val isFrozen = backdrop.sharedFrozen()

            if (!resumedAfterSkip &&
                backdrop.sharedLayer != null &&
                !bandsChanged &&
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

            val graphicsContext = requireGraphicsContext()
            val staleBands = backdrop.sharedBands.filter { existing ->
                bands.none { band -> band == existing.rect }
            }
            if (staleBands.isNotEmpty()) {
                backdrop.sharedBands.removeAll(staleBands)
                staleBands.forEach { stale ->
                    stale.layer?.let { graphicsContext.releaseGraphicsLayer(it) }
                }
            }

            var recordedAny = false
            var createdAny = false
            var sizeChangedAny = false
            for (band in bands) {
                val scaledSize = IntSize(
                    (band.width * scale).roundToInt().coerceAtLeast(1),
                    (band.height * scale).roundToInt().coerceAtLeast(1),
                )
                val existingSlot = backdrop.sharedBands.firstOrNull { it.rect == band }
                val createdBand = existingSlot == null
                val slot = existingSlot ?: SharedBand(band).also {
                    backdrop.sharedBands.add(it)
                    createdAny = true
                }
                if (slot.layer == null) {
                    slot.layer = graphicsContext.createGraphicsLayer().also { layer ->
                        layer.compositingStrategy = CompositingStrategy.Offscreen
                    }
                    createdAny = true
                }
                val targetLayer = slot.layer ?: continue
                targetLayer.renderEffect = backdrop.sharedRenderEffect
                targetLayer.colorFilter = backdrop.sharedColorFilter
                val sizeChanged = slot.scaledSize != scaledSize
                if (sizeChanged) sizeChangedAny = true
                val shouldRecord = if (extDraw != null) {
                    createdBand || sizeChanged || extChanged || resumedAfterSkip
                } else {
                    createdBand || sizeChanged || !isFrozen
                }
                if (shouldRecord) {
                    recordLayer(
                        this@LayerBackdropNode,
                        targetLayer,
                        size = scaledSize,
                    ) {
                        if (extDraw != null) {
                            drawScaledTranslated(
                                scale = scale,
                                origin = band.topLeft,
                                content = extDraw,
                            )
                        } else {
                            drawScaledTranslated(
                                scale = scale,
                                origin = band.topLeft,
                            ) {
                                drawLayer(backdrop.graphicsLayer)
                            }
                        }
                    }
                    slot.scaledSize = scaledSize
                    recordedAny = true
                }
            }
            if (extDraw != null && recordedAny) {
                lastExternalVersion = extVersion
            }
            val geometryNotify = resumedAfterSkip ||
                createdAny ||
                staleBands.isNotEmpty() ||
                (extDraw != null && sizeChangedAny)
            if (geometryNotify) {
                backdrop.geometryChanged()
            }
            if (recordedAny) {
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
