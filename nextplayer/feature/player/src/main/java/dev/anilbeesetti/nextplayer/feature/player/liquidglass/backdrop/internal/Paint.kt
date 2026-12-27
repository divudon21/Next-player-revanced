/*
 * Vendored from Kyant0/backdrop v2.0.0 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/backdrop — Copyright 2025 Kyant0, Apache License 2.0
 * Follows the backdrop resolution-scale change in Exhale (ozyern/exhale, GPL-3.0).
 * Android source set only; package renamed for Next Player.
 */
package dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.internal

import android.graphics.BlurMaskFilter
import androidx.compose.ui.graphics.Paint
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.RuntimeShader
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.asAndroidRuntimeShader

internal fun Paint.blur(radius: Float) {
    this.asFrameworkPaint().maskFilter =
        if (radius > 0f) {
            BlurMaskFilter(
                radius,
                BlurMaskFilter.Blur.NORMAL,
            )
        } else {
            null
        }
}

internal fun Paint.setRuntimeShader(runtimeShader: RuntimeShader?) {
    this.asFrameworkPaint().shader = runtimeShader?.asAndroidRuntimeShader()
}
