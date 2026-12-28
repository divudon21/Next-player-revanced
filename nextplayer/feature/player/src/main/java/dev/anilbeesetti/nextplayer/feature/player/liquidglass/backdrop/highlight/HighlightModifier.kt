/*
 * Copyright 2025 Kyant0 (Kyant0/backdrop), Apache License 2.0
 */
package dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.highlight

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.fastCoerceAtMost
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.RuntimeShaderCacheImpl
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.internal.ShapeProvider
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.internal.blur
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.internal.clipOutline
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.internal.setRuntimeShader
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.isRuntimeShaderSupported
import kotlin.math.ceil

internal class HighlightElement(val shapeProvider: ShapeProvider, val highlight: () -> Highlight?) :
    ModifierNodeElement<HighlightNode>() {

    override fun create(): HighlightNode = HighlightNode(
        shapeProvider,
        highlight,
    )

    override fun update(node: HighlightNode) {
        node.shapeProvider = shapeProvider
        node.highlight = highlight
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "highlight"
        properties["shapeProvider"] = shapeProvider
        properties["highlight"] = highlight
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is HighlightElement) return false

        if (shapeProvider != other.shapeProvider) return false
        if (highlight != other.highlight) return false

        return true
    }

    override fun hashCode(): Int {
        var result = shapeProvider.hashCode()
        result = 31 * result + highlight.hashCode()
        return result
    }
}

internal class HighlightNode(var shapeProvider: ShapeProvider, var highlight: () -> Highlight?) :
    Modifier.Node(),
    DrawModifierNode {

    override val shouldAutoInvalidate: Boolean = false

    private var highlightLayer: GraphicsLayer? = null

    private val paint = Paint().apply {
        style = PaintingStyle.Stroke
    }
    private var clipPath: Path? = null

    private val runtimeShaderCache = RuntimeShaderCacheImpl()

    private var recordedHighlight: Highlight? = null
    private var recordedSize = IntSize.Zero
    private var recordedOutline: Outline? = null
    private var recordedDensity = Float.NaN
    private var recordedAlpha = Float.NaN
    private var recordedBlendMode: BlendMode? = null

    override fun ContentDrawScope.draw() {
        val highlight = highlight()
        if (highlight == null || highlight.width.value <= 0f) {
            return drawContent()
        }

        drawContent()

        val highlightLayer = highlightLayer
        if (highlightLayer != null) {
            val size = size
            val density: Density = this
            val layoutDirection = layoutDirection

            val safeSize = IntSize(
                ceil(size.width).toInt() + 2,
                ceil(size.height).toInt() + 2,
            )

            val outline = shapeProvider.shape.createOutline(
                size,
                layoutDirection,
                density,
            )
            val clipPath =
                if (outline is Outline.Rounded) {
                    clipPath ?: Path().also { clipPath = it }
                } else {
                    null
                }

            if (recordedAlpha != highlight.alpha) {
                highlightLayer.alpha = highlight.alpha
                recordedAlpha = highlight.alpha
            }
            if (recordedBlendMode != highlight.style.blendMode) {
                highlightLayer.blendMode = highlight.style.blendMode
                recordedBlendMode = highlight.style.blendMode
            }
            val prev = recordedHighlight
            if (prev == null || prev.width != highlight.width ||
                prev.blurRadius != highlight.blurRadius || prev.style != highlight.style ||
                safeSize != recordedSize ||
                outline != recordedOutline || density.density != recordedDensity
            ) {
                configurePaint(highlight)
                highlightLayer.record(safeSize) {
                    translate(
                        1f,
                        1f,
                    ) {
                        val canvas = drawContext.canvas
                        canvas.save()
                        canvas.clipOutline(
                            outline,
                            clipPath,
                        )
                        canvas.drawOutline(
                            outline,
                            paint,
                        )
                        canvas.restore()
                    }
                }
                recordedHighlight = highlight
                recordedSize = safeSize
                recordedOutline = outline
                recordedDensity = density.density
            }

            translate(
                -1f,
                -1f,
            ) {
                drawLayer(highlightLayer)
            }
        }
    }

    override fun onAttach() {
        val graphicsContext = requireGraphicsContext()
        highlightLayer = graphicsContext.createGraphicsLayer()
    }

    override fun onDetach() {
        val graphicsContext = requireGraphicsContext()
        highlightLayer?.let { layer ->
            graphicsContext.releaseGraphicsLayer(layer)
            highlightLayer = null
        }
        clipPath = null
        runtimeShaderCache.clear()
        recordedHighlight = null
        recordedSize = IntSize.Zero
        recordedOutline = null
        recordedDensity = Float.NaN
        recordedAlpha = Float.NaN
        recordedBlendMode = null
    }

    private fun DrawScope.configurePaint(highlight: Highlight) {
        paint.color = highlight.style.color
        paint.strokeWidth =
            ceil(highlight.width.toPx().fastCoerceAtMost(size.minDimension / 2f)) * 2f
        paint.blur(highlight.blurRadius.toPx())
        if (isRuntimeShaderSupported()) {
            val shader = with(highlight.style) {
                createShader(
                    shape = shapeProvider.shape,
                    runtimeShaderCache = runtimeShaderCache,
                )
            }
            paint.setRuntimeShader(shader)
        }
    }
}
