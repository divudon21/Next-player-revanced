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

/**
 * Process-wide cache for [android.graphics.RenderEffect.createRuntimeShaderEffect] shaders.
 * Uniform values are snapshotted immediately into Skia's immutable image filter on the UI thread,
 * so sharing the compiled [RuntimeShader] template across glass controls avoids JNI recompilation
 * whenever control bars mount or unmount.
 */
internal object SharedRuntimeShaderCache : RuntimeShaderCache {

    private val runtimeShaders = HashMap<String, RuntimeShader?>()

    @Synchronized
    override fun obtainRuntimeShader(key: String, string: String): RuntimeShader? {
        if (key !in runtimeShaders) runtimeShaders[key] = RuntimeShader(string)
        return runtimeShaders[key]
    }
}
