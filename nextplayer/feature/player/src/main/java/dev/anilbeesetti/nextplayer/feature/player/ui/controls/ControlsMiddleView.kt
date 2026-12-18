package dev.anilbeesetti.nextplayer.feature.player.ui.controls

import androidx.annotation.OptIn
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dev.anilbeesetti.nextplayer.core.model.PlayerControlButton
import dev.anilbeesetti.nextplayer.core.model.PlayerControlLayout
import dev.anilbeesetti.nextplayer.core.model.PlayerLayoutRegion
import dev.anilbeesetti.nextplayer.core.model.VideoContentScale
import dev.anilbeesetti.nextplayer.core.ui.components.thenIf
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode
import dev.anilbeesetti.nextplayer.feature.player.ui.preview.rememberPreviewPlayer

@kotlin.OptIn(ExperimentalLayoutApi::class)
@OptIn(UnstableApi::class)
@Composable
fun ControlsMiddleView(
    modifier: Modifier = Modifier,
    player: Player?,
    buttons: List<PlayerControlButton> = PlayerControlLayout.DEFAULT_MIDDLE_BUTTONS,
    videoDecoderMode: DecoderMode? = null,
    videoContentScale: VideoContentScale = VideoContentScale.BEST_FIT,
    isPipSupported: Boolean = false,
    onDecoderClick: () -> Unit = {},
    onVideoQualityClick: () -> Unit = {},
    onPlaylistClick: () -> Unit = {},
    onAudioClick: () -> Unit = {},
    onSubtitleClick: () -> Unit = {},
    onLockControlsClick: () -> Unit = {},
    onVideoContentScaleClick: () -> Unit = {},
    onVideoContentScaleLongClick: () -> Unit = {},
    onPictureInPictureClick: () -> Unit = {},
    onPlayInBackgroundClick: () -> Unit = {},
    onPlaybackSpeedClick: () -> Unit = {},
    onInfoClick: () -> Unit = {},
) {
    val visibleButtons = remember(
        buttons,
        isPipSupported,
    ) {
        buttons.filter { it != PlayerControlButton.PIP || isPipSupported }
    }
    val focusTargetIndex = remember(visibleButtons) {
        val playPauseIndex = visibleButtons.indexOf(PlayerControlButton.PLAY_PAUSE)
        when {
            playPauseIndex >= 0 -> playPauseIndex
            visibleButtons.isNotEmpty() -> 0
            else -> -1
        }
    }
    val playPauseFocusRequester = remember { FocusRequester() }
    val actions = PlayerControlActions(
        player = player,
        videoDecoderMode = videoDecoderMode,
        videoContentScale = videoContentScale,
        isPipSupported = isPipSupported,
        onDecoderClick = onDecoderClick,
        onVideoQualityClick = onVideoQualityClick,
        onPlaylistClick = onPlaylistClick,
        onAudioClick = onAudioClick,
        onSubtitleClick = onSubtitleClick,
        onLockControlsClick = onLockControlsClick,
        onVideoContentScaleClick = onVideoContentScaleClick,
        onVideoContentScaleLongClick = onVideoContentScaleLongClick,
        onPictureInPictureClick = onPictureInPictureClick,
        onPlayInBackgroundClick = onPlayInBackgroundClick,
        onPlaybackSpeedClick = onPlaybackSpeedClick,
        onInfoClick = onInfoClick,
    )
    val horizontalSpacing = when {
        visibleButtons.size <= 3 -> 40.dp
        visibleButtons.size <= 5 -> 20.dp
        else -> 12.dp
    }
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .thenIf(condition = focusTargetIndex >= 0) {
                focusProperties { onEnter = { playPauseFocusRequester.requestFocus() } }
            }
            .focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(
            horizontalSpacing,
            alignment = Alignment.CenterHorizontally,
        ),
        verticalArrangement = Arrangement.spacedBy(
            space = 12.dp,
            alignment = Alignment.CenterVertically,
        ),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        visibleButtons.forEachIndexed { index, button ->
            PlayerControlButtonItem(
                button = button,
                region = PlayerLayoutRegion.MIDDLE,
                actions = actions,
                modifier = Modifier.thenIf(condition = index == focusTargetIndex) {
                    focusRequester(focusRequester = playPauseFocusRequester)
                },
            )
        }
    }
}

@OptIn(UnstableApi::class)
@Preview
@Composable
private fun ControlsMiddleViewPreview() {
    NextPlayerTheme(darkTheme = true) {
        Surface {
            ControlsMiddleView(
                player = rememberPreviewPlayer(),
            )
        }
    }
}
