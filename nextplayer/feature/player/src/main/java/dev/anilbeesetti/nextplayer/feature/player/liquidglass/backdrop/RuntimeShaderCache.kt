/*
 * Vendored from Kyant0/backdrop v2.0.0 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/backdrop — Copyright 2025 Kyant0, Apache License 2.0
 * Follows the backdrop resolution-scale change in Exhale (ozyern/exhale, GPL-3.0).
 * Android source set only; package renamed for Next Player.
 */
package dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop

import org.intellij.lang.annotations.Language

sealed interface RuntimeShaderCache {

    /** Null where the shader does not compile; the effect is then left out. */
    fun obtainRuntimeShader(key: String, @Language("AGSL") string: String): RuntimeShader?
}

internal class RuntimeShaderCacheImpl : RuntimeShaderCache {

    private val runtimeShaders = mutableMapOf<String, RuntimeShader?>()

    override fun obtainRuntimeShader(key: String, string: String): RuntimeShader? {
        // A refusal is remembered too, so it is not compiled again every frame.
        if (key !in runtimeShaders) runtimeShaders[key] = RuntimeShader(string)
        return runtimeShaders[key]
    }

    fun clear() {
        runtimeShaders.clear()
    }
}
