/*
 * Copyright 2025 Kyant0 (Kyant0/backdrop), Apache License 2.0
 */
@file:Suppress("ktlint:standard:function-naming")

package dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.internal

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asAndroidColorFilter
import androidx.compose.ui.graphics.asComposeRenderEffect
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.RuntimeShader
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.asAndroidRuntimeShader

@RequiresApi(Build.VERSION_CODES.S)
internal fun RenderEffect?.chain(other: RenderEffect): RenderEffect = if (this != null) {
    android.graphics.RenderEffect.createChainEffect(
        other.asAndroidRenderEffect(),
        this.asAndroidRenderEffect(),
    ).asComposeRenderEffect()
} else {
    other
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun RuntimeShaderEffect(
    runtimeShader: RuntimeShader,
    uniformShaderName: String,
): RenderEffect = android.graphics.RenderEffect.createRuntimeShaderEffect(
    runtimeShader.asAndroidRuntimeShader(),
    uniformShaderName,
).asComposeRenderEffect()

@RequiresApi(Build.VERSION_CODES.S)
internal fun ColorFilterEffect(
    renderEffect: RenderEffect?,
    colorFilter: ColorFilter,
): RenderEffect = if (renderEffect != null) {
    android.graphics.RenderEffect.createColorFilterEffect(
        colorFilter.asAndroidColorFilter(),
        renderEffect.asAndroidRenderEffect(),
    ).asComposeRenderEffect()
} else {
    android.graphics.RenderEffect.createColorFilterEffect(
        colorFilter.asAndroidColorFilter(),
    ).asComposeRenderEffect()
}
