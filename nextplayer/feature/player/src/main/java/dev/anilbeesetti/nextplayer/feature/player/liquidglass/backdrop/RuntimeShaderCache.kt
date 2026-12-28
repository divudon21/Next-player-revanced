/*
 * Copyright 2025 Kyant0 (Kyant0/backdrop), Apache License 2.0
 */
package dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop

import org.intellij.lang.annotations.Language

sealed interface RuntimeShaderCache {

    fun obtainRuntimeShader(key: String, @Language("AGSL") string: String): RuntimeShader?
}

internal class RuntimeShaderCacheImpl : RuntimeShaderCache {

    private val runtimeShaders = mutableMapOf<String, RuntimeShader?>()

    override fun obtainRuntimeShader(key: String, string: String): RuntimeShader? {
        if (key !in runtimeShaders) runtimeShaders[key] = RuntimeShader(string)
        return runtimeShaders[key]
    }

    fun clear() {
        runtimeShaders.clear()
    }
}
