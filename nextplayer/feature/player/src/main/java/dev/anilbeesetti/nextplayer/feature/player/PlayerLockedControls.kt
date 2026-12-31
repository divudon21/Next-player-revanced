package dev.anilbeesetti.nextplayer.feature.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.core.model.PlayerControlsStyle
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.thenIf
import dev.anilbeesetti.nextplayer.feature.player.buttons.PlayerButton
import dev.anilbeesetti.nextplayer.feature.player.buttons.rememberEffectiveControlsStyle

@Composable
fun PlayerLockedControls(
    onUnlockControls: () -> Unit,
    modifier: Modifier = Modifier,
    unlockButtonModifier: Modifier = Modifier,
) {
    val controlsStyle = rememberEffectiveControlsStyle()
    val useLargerTarget = controlsStyle == PlayerControlsStyle.MATERIAL_3_EXPRESSIVE ||
        controlsStyle == PlayerControlsStyle.CINEMA
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(
                top = 24.dp,
                start = if (useLargerTarget) 16.dp else 0.dp,
            ),
    ) {
        PlayerButton(
            modifier = unlockButtonModifier.thenIf(condition = useLargerTarget) {
                defaultMinSize(
                    minWidth = 48.dp,
                    minHeight = 48.dp,
                )
            },
            containerColor = Color.Black.copy(alpha = 0.5f),
            contentPadding = PaddingValues(if (useLargerTarget) 12.dp else 8.dp),
            onClick = onUnlockControls,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_lock),
                contentDescription = stringResource(R.string.controls_unlock),
            )
        }
    }
}
