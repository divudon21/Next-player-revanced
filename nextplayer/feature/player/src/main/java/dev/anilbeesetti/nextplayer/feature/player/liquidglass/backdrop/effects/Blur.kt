/*
 * Copyright 2025 Kyant0 (Kyant0/backdrop), Apache License 2.0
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
