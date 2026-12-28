package dev.anilbeesetti.nextplayer.feature.player

import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.state.ProgressStateWithTickInterval
import dev.anilbeesetti.nextplayer.core.model.ControlButtonsPosition
import dev.anilbeesetti.nextplayer.core.model.PlayerControlLayout
import dev.anilbeesetti.nextplayer.core.model.PlayerPreferences
import dev.anilbeesetti.nextplayer.feature.player.extensions.nameRes
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode
import dev.anilbeesetti.nextplayer.feature.player.state.ChaptersState
import dev.anilbeesetti.nextplayer.feature.player.state.ControlsVisibilityState
import dev.anilbeesetti.nextplayer.feature.player.state.SeekGestureState
import dev.anilbeesetti.nextplayer.feature.player.state.VideoZoomAndContentScaleState
import dev.anilbeesetti.nextplayer.feature.player.state.seekAmountFormatted
import dev.anilbeesetti.nextplayer.feature.player.state.seekToPositionFormated
import dev.anilbeesetti.nextplayer.feature.player.ui.InfoView
import dev.anilbeesetti.nextplayer.feature.player.ui.OverlayView
import dev.anilbeesetti.nextplayer.feature.player.ui.controls.ControlsBottomView
import dev.anilbeesetti.nextplayer.feature.player.ui.controls.ControlsMiddleView
import dev.anilbeesetti.nextplayer.feature.player.ui.controls.ControlsTopView

@OptIn(UnstableApi::class)
@Composable
fun PlayerControls(
    player: Player?,
    title: String,
    playerPreferences: PlayerPreferences,
    videoDecoderMode: DecoderMode?,
    controlsVisibilityState: ControlsVisibilityState,
    seekGestureState: SeekGestureState,
    videoZoomAndContentScaleState: VideoZoomAndContentScaleState,
    progressState: ProgressStateWithTickInterval,
    chaptersState: ChaptersState,
    isPipSupported: Boolean,
    onShowOverlay: (OverlayView) -> Unit,
    onBackClick: () -> Unit,
    onPlayInBackgroundClick: () -> Unit,
    onToggleTimeDisplay: () -> Unit,
    onPictureInPictureClick: () -> Unit,
    modifier: Modifier = Modifier,
    middleControlsModifier: Modifier = Modifier,
) {
    val controlLayout = remember(
        playerPreferences.topControlButtons,
        playerPreferences.middleControlButtons,
        playerPreferences.seekbarTopEndControlButtons,
        playerPreferences.bottomControlButtons,
    ) {
        PlayerControlLayout.from(preferences = playerPreferences)
    }
    val onDecoderClick = remember(onShowOverlay) { { onShowOverlay(OverlayView.DECODER_SELECTOR) } }
    val onVideoQualityClick =
        remember(onShowOverlay) { { onShowOverlay(OverlayView.VIDEO_QUALITY_SELECTOR) } }
    val onAudioClick = remember(onShowOverlay) { { onShowOverlay(OverlayView.AUDIO_SELECTOR) } }
    val onSubtitleClick =
        remember(onShowOverlay) { { onShowOverlay(OverlayView.SUBTITLE_SELECTOR) } }
    val onPlaylistClick = remember(onShowOverlay) { { onShowOverlay(OverlayView.PLAYLIST) } }
    val onPlaybackSpeedClick =
        remember(onShowOverlay) { { onShowOverlay(OverlayView.PLAYBACK_SPEED) } }
    val onChaptersClick = remember(onShowOverlay) { { onShowOverlay(OverlayView.CHAPTERS) } }
    val onInfoClick = remember(onShowOverlay) { { onShowOverlay(OverlayView.MEDIA_INFO) } }
    val onLockControlsClick = remember(controlsVisibilityState) {
        {
            controlsVisibilityState.showControls()
            controlsVisibilityState.lockControls()
        }
    }
    val onVideoContentScaleClick = remember(
        controlsVisibilityState,
        videoZoomAndContentScaleState,
    ) {
        {
            controlsVisibilityState.showControls()
            videoZoomAndContentScaleState.switchToNextVideoContentScale()
        }
    }
    val onVideoContentScaleLongClick =
        remember(onShowOverlay) { { onShowOverlay(OverlayView.VIDEO_CONTENT_SCALE) } }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column {
            AnimatedVisibility(
                visible = controlsVisibilityState.controlsVisible,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                ControlsTopView(
                    title = title,
                    videoDecoderMode = videoDecoderMode,
                    buttons = controlLayout.topButtons,
                    player = player,
                    videoContentScale = videoZoomAndContentScaleState.videoContentScale,
                    isPipSupported = isPipSupported,
                    onDecoderClick = onDecoderClick,
                    onVideoQualityClick = onVideoQualityClick,
                    onAudioClick = onAudioClick,
                    onSubtitleClick = onSubtitleClick,
                    onPlaylistClick = onPlaylistClick,
                    onLockControlsClick = onLockControlsClick,
                    onVideoContentScaleClick = onVideoContentScaleClick,
                    onVideoContentScaleLongClick = onVideoContentScaleLongClick,
                    onPictureInPictureClick = onPictureInPictureClick,
                    onPlayInBackgroundClick = onPlayInBackgroundClick,
                    onPlaybackSpeedClick = onPlaybackSpeedClick,
                    onInfoClick = onInfoClick,
                    onBackClick = onBackClick,
                )
            }
            Spacer(modifier = Modifier.weight(weight = 1f))
            AnimatedVisibility(
                visible =
                    controlsVisibilityState.controlsVisible &&
                        !controlsVisibilityState.controlsLocked,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                ControlsBottomView(
                    player = player,
                    progressState = progressState,
                    chaptersState = chaptersState,
                    onChaptersClick = onChaptersClick,
                    controlsAlignment = when (playerPreferences.controlButtonsPosition) {
                        ControlButtonsPosition.LEFT -> Alignment.Start
                        ControlButtonsPosition.RIGHT -> Alignment.End
                    },
                    videoContentScale = videoZoomAndContentScaleState.videoContentScale,
                    isPipSupported = isPipSupported,
                    showRemainingTime = playerPreferences.showRemainingTime,
                    onToggleTimeDisplay = onToggleTimeDisplay,
                    onSeek = seekGestureState::onSeek,
                    onSeekEnd = seekGestureState::onSeekEnd,
                    onPlaybackSpeedClick = onPlaybackSpeedClick,
                    onPlayInBackgroundClick = onPlayInBackgroundClick,
                    onLockControlsClick = onLockControlsClick,
                    onVideoContentScaleClick = onVideoContentScaleClick,
                    onVideoContentScaleLongClick = onVideoContentScaleLongClick,
                    onPictureInPictureClick = onPictureInPictureClick,
                    seekbarTopEndButtons = controlLayout.seekbarTopEndButtons,
                    buttons = controlLayout.bottomButtons,
                    videoDecoderMode = videoDecoderMode,
                    onDecoderClick = onDecoderClick,
                    onVideoQualityClick = onVideoQualityClick,
                    onPlaylistClick = onPlaylistClick,
                    onAudioClick = onAudioClick,
                    onSubtitleClick = onSubtitleClick,
                    onInfoClick = onInfoClick,
                )
            }
        }
        when {
            seekGestureState.seekAmount != null -> InfoView(
                info =
                    "${seekGestureState.seekAmountFormatted}\n" +
                        "[${seekGestureState.seekToPositionFormated}]",
            )

            videoZoomAndContentScaleState.isZooming -> InfoView(
                info = "${(videoZoomAndContentScaleState.zoom * 100).toInt()}%",
            )

            videoZoomAndContentScaleState.showContentScaleIndicator -> InfoView(
                info = stringResource(videoZoomAndContentScaleState.videoContentScale.nameRes()),
            )

            controlsVisibilityState.controlsVisible -> ControlsMiddleView(
                player = player,
                modifier = middleControlsModifier,
                buttons = controlLayout.middleButtons,
                videoDecoderMode = videoDecoderMode,
                videoContentScale = videoZoomAndContentScaleState.videoContentScale,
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
        }
    }
}
