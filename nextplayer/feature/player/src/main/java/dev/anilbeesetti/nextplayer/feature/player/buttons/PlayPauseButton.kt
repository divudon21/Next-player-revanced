package dev.anilbeesetti.nextplayer.feature.player.buttons

import androidx.annotation.OptIn
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.state.rememberPlayPauseButtonState
import dev.anilbeesetti.nextplayer.core.model.PlayerControlsStyle
import dev.anilbeesetti.nextplayer.core.ui.R as coreUiR
import dev.anilbeesetti.nextplayer.core.ui.components.thenIf

@OptIn(UnstableApi::class)
@Composable
fun PlayPauseButton(modifier: Modifier = Modifier, player: Player?, compact: Boolean = false) {
    val state = rememberPlayPauseButtonState(player = player)
    val controlsStyle = rememberEffectiveControlsStyle()
    val isExpressive = controlsStyle == PlayerControlsStyle.MATERIAL_3_EXPRESSIVE
    val isCinema = controlsStyle == PlayerControlsStyle.CINEMA
    val icon = when (state.showPlay) {
        true -> painterResource(coreUiR.drawable.ic_play)
        false -> painterResource(coreUiR.drawable.ic_pause)
    }
    val contentDescription = when (state.showPlay) {
        true -> stringResource(coreUiR.string.play_pause)
        false -> stringResource(coreUiR.string.play_pause)
    }

    PlayerButton(
        modifier = modifier.thenIf(condition = !compact) {
            when {
                isExpressive -> height(height = 64.dp).defaultMinSize(minWidth = 84.dp)
                isCinema -> size(72.dp)
                else -> size(64.dp)
            }
        },
        enabled = state.isEnabled,
        onClick = state::onClick,
        isActive = if (isCinema && compact) false else !state.showPlay,
        isHero = !compact,
    ) {
        Icon(
            painter = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(
                size = when {
                    compact -> 24.dp
                    isExpressive || isCinema -> 34.dp
                    else -> 48.dp
                },
            ),
        )
    }
}
