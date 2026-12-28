package dev.anilbeesetti.nextplayer.feature.player.liquidglass

import android.app.ActivityManager
import android.os.Build
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.Backdrop
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.BackdropEffectScope
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.backdrops.LayerBackdrop
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.backdrops.rememberLayerBackdrop
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.drawBackdrop
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.effects.blur
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.effects.colorControls
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.effects.colorControlsColorFilter
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.effects.lens
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.highlight.Highlight
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.highlight.HighlightStyle
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.internal.ColorFilterEffect
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.isRenderEffectSupported
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.isRuntimeShaderSupported

val LocalLiquidGlassControls = staticCompositionLocalOf { false }

val LocalLiquidGlassBackdrop = staticCompositionLocalOf<Backdrop?> { null }

val LocalLiquidGlassFrozen = staticCompositionLocalOf<() -> Boolean> { { false } }

fun isLiquidGlassControlsSupported(
    sdkInt: Int = Build.VERSION.SDK_INT,
    isLowRamDevice: Boolean = false,
): Boolean = sdkInt >= Build.VERSION_CODES.S && !isLowRamDevice

@Composable
fun rememberLiquidGlassControlsSupported(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        val activityManager = context.getSystemService(ActivityManager::class.java)
        isLiquidGlassControlsSupported(isLowRamDevice = activityManager?.isLowRamDevice == true)
    }
}

@Composable
fun rememberLiquidGlassBackdrop(
    enabled: Boolean,
    frozen: () -> Boolean = { false },
): LayerBackdrop {
    val backdrop = rememberLayerBackdrop()
    val density = LocalDensity.current
    val resolutionScale = GlassResolutionScale
    val blurPx = with(density) { FrostRadiusDp.dp.toPx() } * resolutionScale
    val runtimeShaderSupported = isRuntimeShaderSupported()
    val sharedBlurEffect = remember(
        enabled,
        blurPx,
        runtimeShaderSupported,
    ) {
        if (enabled && isRenderEffectSupported() && blurPx > 0f) {
            val blur = BlurEffect(
                radiusX = blurPx,
                radiusY = blurPx,
                edgeTreatment = TileMode.Clamp,
            )
            if (runtimeShaderSupported) {
                blur
            } else {
                ColorFilterEffect(
                    blur,
                    colorControlsColorFilter(saturation = Saturation),
                )
            }
        } else {
            null
        }
    }

    val syncSharedConfig = {
        if (enabled && isRenderEffectSupported()) {
            backdrop.sharedScale = resolutionScale
            backdrop.sharedRenderEffect = sharedBlurEffect
            backdrop.sharedColorFilter = null
            backdrop.sharedFrozen = frozen
        } else {
            backdrop.sharedScale = 1f
            backdrop.sharedRenderEffect = null
            backdrop.sharedColorFilter = null
            backdrop.sharedFrozen = { false }
        }
    }

    remember(
        backdrop,
        enabled,
        resolutionScale,
        sharedBlurEffect,
    ) {
        syncSharedConfig()
        backdrop
    }

    SideEffect { syncSharedConfig() }

    return backdrop
}

@Composable
fun Modifier.liquidGlassControl(shape: CornerBasedShape): Modifier {
    if (!LocalLiquidGlassControls.current) return this
    val backdrop = LocalLiquidGlassBackdrop.current ?: return this
    if (!isRenderEffectSupported()) return this

    val frozen = LocalLiquidGlassFrozen.current
    val usesSharedBlur = (backdrop as? LayerBackdrop)?.hasSharedBlur == true
    val density = LocalDensity.current
    val resolutionScale = GlassResolutionScale
    val blurPx = with(density) { FrostRadiusDp.dp.toPx() } * resolutionScale
    val lensHeightPx = with(density) { LensHeightDp.dp.toPx() } * resolutionScale
    val lensAmountPx = with(density) { LensAmountDp.dp.toPx() } * resolutionScale
    val rimColor = Color.White.copy(alpha = RimAlpha)

    val shapeBlock: () -> Shape = remember(shape) { { shape } }
    val effectsBlock: BackdropEffectScope.() -> Unit = remember(
        blurPx,
        lensHeightPx,
        lensAmountPx,
        usesSharedBlur,
    ) {
        {
            if (!usesSharedBlur) {
                colorControls(saturation = Saturation)
                blur(blurPx)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                lens(
                    refractionHeight = lensHeightPx,
                    refractionAmount = lensAmountPx,
                    depthEffect = false,
                    chromaticAberration = false,
                    fastCircleMap = true,
                    saturation = if (usesSharedBlur) Saturation else 1f,
                )
            }
        }
    }
    val cachedHighlight = remember(rimColor) {
        Highlight(
            width = RimWidthDp.dp,
            blurRadius = RimBlurDp.dp,
            style = HighlightStyle.Default(
                color = rimColor,
                angle = RimAngleDegrees,
                falloff = RimFalloff,
            ),
        )
    }
    val highlightBlock: () -> Highlight = remember(cachedHighlight) { { cachedHighlight } }
    val surfaceBlock: DrawScope.() -> Unit = remember {
        {
            drawRect(
                color = SurfaceTint,
                size = size,
            )
        }
    }

    return drawBackdrop(
        backdrop = backdrop,
        shape = shapeBlock,
        effects = effectsBlock,
        highlight = highlightBlock,
        shadow = null,
        onDrawSurface = surfaceBlock,
        backdropScale = resolutionScale,
        frozen = frozen,
    )
}

private const val Saturation = 2f
private const val BlurRadiusDp = 2f
private const val BarFrost = 4.5f
private const val FrostRadiusDp = BlurRadiusDp * BarFrost
private const val FullQualityBlurDp = 2.25f
private const val MinGlassResolutionScale = 0.25f
internal val GlassResolutionScale =
    1f - (
        (BlurRadiusDp / FullQualityBlurDp).coerceIn(
            0f,
            1f,
        ) * (1f - MinGlassResolutionScale)
        )
private const val MaxLensDp = 48f
private const val LensHeightDp = 0.60f * MaxLensDp
private const val LensAmountDp = 0.69f * MaxLensDp
private const val RimWidthDp = 0.8f
private const val RimBlurDp = 0.6f
private const val RimAngleDegrees = 40f
private const val RimFalloff = 3f
private const val RimAlpha = 0.32f * (0.33f / 0.55f) * 1.5f
private const val SurfaceTintAlpha = 0.18f * (0.24f * 0.4f)
private val SurfaceTint = Color.Black.copy(alpha = SurfaceTintAlpha)
