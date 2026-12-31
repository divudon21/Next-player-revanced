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
import androidx.media3.ui.compose.state.rememberPreviousButtonState
import dev.anilbeesetti.nextplayer.core.model.PlayerControlsStyle
import dev.anilbeesetti.nextplayer.core.ui.R as coreUiR
import dev.anilbeesetti.nextplayer.core.ui.components.thenIf
import dev.anilbeesetti.nextplayer.feature.player.LocalControlsVisibilityState

@OptIn(UnstableApi::class)
@Composable
internal fun PreviousButton(
    modifier: Modifier = Modifier,
    player: Player?,
    compact: Boolean = false,
) {
    val state = rememberPreviousButtonState(player = player)
    val controlsVisibilityState = LocalControlsVisibilityState.current
    val controlsStyle = rememberEffectiveControlsStyle()
    val isExpressive = controlsStyle == PlayerControlsStyle.MATERIAL_3_EXPRESSIVE
    val isCinema = controlsStyle == PlayerControlsStyle.CINEMA

    PlayerButton(
        modifier = modifier.thenIf(condition = !compact) {
            when {
                isExpressive -> height(height = 52.dp).defaultMinSize(minWidth = 56.dp)
                isCinema -> size(52.dp)
                else -> size(48.dp)
            }
        },
        enabled = state.isEnabled,
        onClick = {
            state.onClick()
            controlsVisibilityState?.showControls()
        },
    ) {
        Icon(
            painter = painterResource(coreUiR.drawable.ic_skip_prev),
            contentDescription = stringResource(coreUiR.string.player_controls_previous),
            modifier = Modifier.size(
                size = when {
                    compact -> 24.dp
                    isExpressive || isCinema -> 26.dp
                    else -> 28.dp
                },
            ),
        )
    }
}
