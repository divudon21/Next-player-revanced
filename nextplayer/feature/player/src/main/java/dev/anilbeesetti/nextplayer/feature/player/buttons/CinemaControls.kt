package dev.anilbeesetti.nextplayer.feature.player.buttons

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.LocalLiquidGlassControls

internal val CinemaObsidianSurface = Color(color = 0xFF0E1015).copy(alpha = 0.78f)
internal val CinemaObsidianBorder = Color.White.copy(alpha = 0.16f)
internal val CinemaHeroContainer = Color.White
internal val CinemaHeroDisabledContainer = Color.White.copy(alpha = 0.34f)
internal val CinemaHeroContent = Color(color = 0xFF0B0D11)
internal val CinemaHeroBorder = Color.White.copy(alpha = 0.36f)

internal val LocalInCinemaDock = compositionLocalOf { false }

@Composable
internal fun CinemaDock(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val liquidGlass = LocalLiquidGlassControls.current
    if (liquidGlass) {
        Box(modifier = modifier) {
            CompositionLocalProvider(value = LocalInCinemaDock provides true) {
                content()
            }
        }
        return
    }
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = CinemaObsidianSurface,
        border = BorderStroke(
            width = 1.dp,
            color = CinemaObsidianBorder,
        ),
    ) {
        CompositionLocalProvider(value = LocalInCinemaDock provides true) {
            Box(
                modifier = Modifier.padding(
                    horizontal = 4.dp,
                    vertical = 2.dp,
                ),
            ) {
                content()
            }
        }
    }
}
