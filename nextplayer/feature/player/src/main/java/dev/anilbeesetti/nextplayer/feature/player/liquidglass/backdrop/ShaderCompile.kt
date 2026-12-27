/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop

import android.graphics.RuntimeShader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun compileShader(source: String): RuntimeShader? = runCatching { RuntimeShader(source) }
    .onFailure {
        Log.w(
            "LiquidGlass",
            "Shader did not compile on this device",
            it,
        )
    }
    .getOrNull()
