package dev.anilbeesetti.nextplayer.feature.player.ui

import androidx.annotation.OptIn
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.feature.player.state.rememberVideoQualityState

@OptIn(UnstableApi::class)
@Composable
fun BoxScope.VideoQualitySelectorView(
    modifier: Modifier = Modifier,
    show: Boolean,
    player: Player,
    onDismiss: () -> Unit,
) {
    val videoQualityState = rememberVideoQualityState(player = player)

    OverlayView(
        modifier = modifier,
        show = show,
        title = stringResource(R.string.select_video_quality),
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(state = rememberScrollState())
                .padding(bottom = 24.dp)
                .padding(horizontal = 24.dp)
                .selectableGroup(),
        ) {
            RadioButtonRow(
                selected = videoQualityState.isAutoSelected,
                text = stringResource(R.string.auto),
                onClick = {
                    videoQualityState.selectAuto()
                    onDismiss()
                },
            )
            videoQualityState.qualities.forEach { option ->
                RadioButtonRow(
                    selected = option.isSelected,
                    text = option.label,
                    onClick = {
                        videoQualityState.selectQuality(option = option)
                        onDismiss()
                    },
                )
            }
            RadioButtonRow(
                selected = videoQualityState.isNoneSelected,
                text = stringResource(R.string.none),
                onClick = {
                    videoQualityState.selectNone()
                    onDismiss()
                },
            )
        }
    }
}
