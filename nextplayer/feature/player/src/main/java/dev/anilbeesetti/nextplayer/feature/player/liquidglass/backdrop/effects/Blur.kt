/*
 * Vendored from Kyant0/backdrop v2.0.0 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/backdrop — Copyright 2025 Kyant0, Apache License 2.0
 * Follows the backdrop resolution-scale change in Exhale (ozyern/exhale, GPL-3.0).
 * Android source set only; package renamed for Next Player.
 */
package dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.effects

import androidx.annotation.FloatRange
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.BackdropEffectScope
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.isRenderEffectSupported

fun BackdropEffectScope.blur(
    @FloatRange(from = 0.0) radius: Float,
    edgeTreatment: TileMode = TileMode.Clamp,
) {
    if (!isRenderEffectSupported()) return
    if (radius <= 0f) return

    if (edgeTreatment != TileMode.Clamp || renderEffect != null) {
        if (radius > padding) {
            padding = radius
        }
    }

    renderEffect = BlurEffect(
        renderEffect,
        radius,
        radius,
        edgeTreatment,
    )
}
