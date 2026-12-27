/*
 * Vendored from Kyant0/backdrop v2.0.0 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/backdrop — Copyright 2025 Kyant0, Apache License 2.0
 * Follows the backdrop resolution-scale change in Exhale (ozyern/exhale, GPL-3.0).
 * Android source set only; package renamed for Next Player.
 */
package dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.effects

import androidx.compose.ui.graphics.RenderEffect
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.BackdropEffectScope
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.RuntimeShader
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.internal.RuntimeShaderEffect
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.internal.chain
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.isRenderEffectSupported
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.isRuntimeShaderSupported
import kotlin.contracts.ExperimentalContracts
import org.intellij.lang.annotations.Language

fun BackdropEffectScope.effect(effect: RenderEffect) {
    if (!isRenderEffectSupported()) return

    renderEffect = renderEffect.chain(effect)
}

@OptIn(ExperimentalContracts::class)
fun BackdropEffectScope.runtimeShaderEffect(
    key: String,
    @Language("AGSL") shaderString: String,
    uniformShaderName: String,
    block: RuntimeShader.() -> Unit,
) {
    if (!isRuntimeShaderSupported()) return

    val effect = RuntimeShaderEffect(
        runtimeShader = (
            obtainRuntimeShader(
                key,
                shaderString,
            ) ?: return
            ).apply(block),
        uniformShaderName = uniformShaderName,
    )
    renderEffect = renderEffect.chain(effect)
}
