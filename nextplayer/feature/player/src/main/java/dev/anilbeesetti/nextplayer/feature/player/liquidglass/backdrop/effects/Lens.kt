/*
 * Copyright 2025 Kyant0 (Kyant0/backdrop), Apache License 2.0
 */
package dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.effects

import androidx.annotation.FloatRange
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.fastCoerceAtLeast
import androidx.compose.ui.util.fastCoerceAtMost
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.BackdropEffectScope
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.internal.FastCircleRefractionShaderString
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.internal.FastRoundedRectRefractionShaderString
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.internal.RoundedRectRefractionShaderString
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.internal.RoundedRectRefractionWithDispersionShaderString
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.internal.RuntimeShaderEffect
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.isRuntimeShaderSupported
import kotlin.math.abs

fun BackdropEffectScope.lens(
    @FloatRange(from = 0.0) refractionHeight: Float,
    @FloatRange(from = 0.0) refractionAmount: Float,
    depthEffect: Boolean = false,
    chromaticAberration: Boolean = false,
    fastCircleMap: Boolean = false,
    @FloatRange(
        from = 0.0,
        to = 1.0,
    ) chromaticAberrationAmount: Float =
        if (chromaticAberration) 1f else 0f,
    @FloatRange(from = 0.0) saturation: Float = 1f,
) {
    if (!isRuntimeShaderSupported()) return
    if (refractionHeight <= 0f || refractionAmount <= 0f) return

    if (padding > 0f) {
        padding = (padding - refractionHeight).fastCoerceAtLeast(0f)
    }

    val cornerRadii = cornerRadii
    val effect =
        if (cornerRadii != null) {
            val dispersion = chromaticAberrationAmount.coerceIn(
                0f,
                1f,
            )
            val w = size.width
            val h = size.height
            val halfW = w * 0.5f
            val halfH = h * 0.5f
            val minHalf = minOf(
                w,
                h,
            ) * 0.5f
            val useFastPath = !depthEffect && fastCircleMap && dispersion <= 0f
            val uniformRadius = if (useFastPath) {
                val r0 = cornerRadii[0]
                if (
                    abs(cornerRadii[1] - r0) < 0.01f &&
                    abs(cornerRadii[2] - r0) < 0.01f &&
                    abs(cornerRadii[3] - r0) < 0.01f
                ) {
                    r0
                } else {
                    null
                }
            } else {
                null
            }
            val shader =
                when {
                    uniformRadius != null -> {
                        obtainRuntimeShader(
                            "FastCircleRefraction",
                            FastCircleRefractionShaderString,
                        )?.apply {
                            setFloatUniform(
                                "halfSize",
                                halfW,
                                halfH,
                            )
                            setFloatUniform(
                                "offset",
                                -padding,
                                -padding,
                            )
                            setFloatUniform(
                                "cornerRadius",
                                uniformRadius,
                            )
                            setFloatUniform(
                                "gradRadius",
                                minOf(
                                    uniformRadius * 1.5f,
                                    minHalf,
                                ),
                            )
                            setFloatUniform(
                                "refractionHeight",
                                refractionHeight,
                            )
                            setFloatUniform(
                                "refractionAmount",
                                -refractionAmount,
                            )
                            setFloatUniform(
                                "saturation",
                                saturation,
                            )
                        }
                    }

                    useFastPath -> {
                        obtainRuntimeShader(
                            "FastRoundedRectRefraction",
                            FastRoundedRectRefractionShaderString,
                        )?.apply {
                            setFloatUniform(
                                "halfSize",
                                halfW,
                                halfH,
                            )
                            setFloatUniform(
                                "minHalf",
                                minHalf,
                            )
                            setFloatUniform(
                                "offset",
                                -padding,
                                -padding,
                            )
                            setFloatUniform(
                                "cornerRadii",
                                cornerRadii,
                            )
                            setFloatUniform(
                                "refractionHeight",
                                refractionHeight,
                            )
                            setFloatUniform(
                                "refractionAmount",
                                -refractionAmount,
                            )
                            setFloatUniform(
                                "saturation",
                                saturation,
                            )
                        }
                    }

                    else -> {
                        val baseShader =
                            if (dispersion <= 0f) {
                                obtainRuntimeShader(
                                    "Refraction",
                                    RoundedRectRefractionShaderString,
                                )
                            } else {
                                obtainRuntimeShader(
                                    "RefractionWithDispersion",
                                    RoundedRectRefractionWithDispersionShaderString,
                                )
                            }
                        baseShader?.apply {
                            setFloatUniform(
                                "halfSize",
                                halfW,
                                halfH,
                            )
                            setFloatUniform(
                                "minHalf",
                                minHalf,
                            )
                            setFloatUniform(
                                "offset",
                                -padding,
                                -padding,
                            )
                            setFloatUniform(
                                "cornerRadii",
                                cornerRadii,
                            )
                            setFloatUniform(
                                "refractionHeight",
                                refractionHeight,
                            )
                            setFloatUniform(
                                "refractionAmount",
                                -refractionAmount,
                            )
                            setFloatUniform(
                                "depthEffect",
                                if (depthEffect) 1f else 0f,
                            )
                            setIntUniform(
                                "circleMapMode",
                                if (fastCircleMap) 1 else 0,
                            )
                            setFloatUniform(
                                "saturation",
                                saturation,
                            )
                            if (dispersion > 0f) {
                                setFloatUniform(
                                    "chromaticAberration",
                                    dispersion,
                                )
                            }
                        }
                    }
                } ?: return
            RuntimeShaderEffect(
                shader,
                "content",
            )
        } else {
            throwUnsupportedSDFException()
        }
    effect(effect)
}

private val BackdropEffectScope.cornerRadii: FloatArray?
    get() = when (val shape = shape) {
        is AbsoluteRoundedCornerShape -> {
            val size = size
            val maxRadius = size.minDimension / 2f
            val topLeft = shape.topStart.toPx(
                size,
                this,
            )
            val topRight = shape.topEnd.toPx(
                size,
                this,
            )
            val bottomRight = shape.bottomEnd.toPx(
                size,
                this,
            )
            val bottomLeft = shape.bottomStart.toPx(
                size,
                this,
            )
            floatArrayOf(
                topLeft.fastCoerceAtMost(maxRadius),
                topRight.fastCoerceAtMost(maxRadius),
                bottomRight.fastCoerceAtMost(maxRadius),
                bottomLeft.fastCoerceAtMost(maxRadius),
            )
        }

        is CornerBasedShape -> {
            val size = size
            val maxRadius = size.minDimension / 2f
            val isLtr = layoutDirection == LayoutDirection.Ltr
            val topLeft =
                if (isLtr) {
                    shape.topStart.toPx(
                        size,
                        this,
                    )
                } else {
                    shape.topEnd.toPx(
                        size,
                        this,
                    )
                }
            val topRight =
                if (isLtr) {
                    shape.topEnd.toPx(
                        size,
                        this,
                    )
                } else {
                    shape.topStart.toPx(
                        size,
                        this,
                    )
                }
            val bottomRight =
                if (isLtr) {
                    shape.bottomEnd.toPx(
                        size,
                        this,
                    )
                } else {
                    shape.bottomStart.toPx(
                        size,
                        this,
                    )
                }
            val bottomLeft =
                if (isLtr) {
                    shape.bottomStart.toPx(
                        size,
                        this,
                    )
                } else {
                    shape.bottomEnd.toPx(
                        size,
                        this,
                    )
                }
            floatArrayOf(
                topLeft.fastCoerceAtMost(maxRadius),
                topRight.fastCoerceAtMost(maxRadius),
                bottomRight.fastCoerceAtMost(maxRadius),
                bottomLeft.fastCoerceAtMost(maxRadius),
            )
        }

        else -> null
    }

private fun throwUnsupportedSDFException(): Nothing = throw UnsupportedOperationException(
    "Only RoundedRectangularShape or CornerBasedShape is supported in lens effects.",
)
