package dev.anilbeesetti.nextplayer.feature.player.ui.controls

import androidx.annotation.OptIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dev.anilbeesetti.nextplayer.core.model.PlayerControlButton
import dev.anilbeesetti.nextplayer.core.model.PlayerControlsStyle
import dev.anilbeesetti.nextplayer.core.model.PlayerLayoutRegion
import dev.anilbeesetti.nextplayer.core.model.VideoContentScale
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.feature.player.buttons.LoopButton
import dev.anilbeesetti.nextplayer.feature.player.buttons.NextButton
import dev.anilbeesetti.nextplayer.feature.player.buttons.PlayPauseButton
import dev.anilbeesetti.nextplayer.feature.player.buttons.PlaybackSpeedButton
import dev.anilbeesetti.nextplayer.feature.player.buttons.PlayerButton
import dev.anilbeesetti.nextplayer.feature.player.buttons.PreviousButton
import dev.anilbeesetti.nextplayer.feature.player.buttons.RotateButton
import dev.anilbeesetti.nextplayer.feature.player.buttons.ShuffleButton
import dev.anilbeesetti.nextplayer.feature.player.buttons.rememberEffectiveControlsStyle
import dev.anilbeesetti.nextplayer.feature.player.extensions.drawableRes
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode
import dev.anilbeesetti.nextplayer.feature.player.model.labelRes

@Stable
data class PlayerControlActions(
    val player: Player? = null,
    val videoDecoderMode: DecoderMode? = null,
    val videoContentScale: VideoContentScale = VideoContentScale.BEST_FIT,
    val isPipSupported: Boolean = false,
    val onDecoderClick: () -> Unit = {},
    val onVideoQualityClick: () -> Unit = {},
    val onPlaylistClick: () -> Unit = {},
    val onAudioClick: () -> Unit = {},
    val onSubtitleClick: () -> Unit = {},
    val onLockControlsClick: () -> Unit = {},
    val onVideoContentScaleClick: () -> Unit = {},
    val onVideoContentScaleLongClick: () -> Unit = {},
    val onPictureInPictureClick: () -> Unit = {},
    val onPlayInBackgroundClick: () -> Unit = {},
    val onPlaybackSpeedClick: () -> Unit = {},
    val onInfoClick: () -> Unit = {},
)

@OptIn(UnstableApi::class)
@Composable
fun PlayerControlButtonItem(
    button: PlayerControlButton,
    region: PlayerLayoutRegion,
    actions: PlayerControlActions,
    modifier: Modifier = Modifier,
) {
    val compactTransport = region != PlayerLayoutRegion.MIDDLE
    val controlsStyle = rememberEffectiveControlsStyle()
    val usePillPadding = controlsStyle == PlayerControlsStyle.MATERIAL_3_EXPRESSIVE ||
        controlsStyle == PlayerControlsStyle.CINEMA
    when (button) {
        PlayerControlButton.DECODER -> {
            val decoderDescription = stringResource(R.string.select_decoders)
            PlayerButton(
                modifier = modifier.semantics { contentDescription = decoderDescription },
                onClick = actions.onDecoderClick,
                contentPadding = if (usePillPadding) {
                    PaddingValues(
                        horizontal = 12.dp,
                        vertical = 8.dp,
                    )
                } else {
                    PaddingValues(8.dp)
                },
            ) {
                Text(
                    text = stringResource(
                        id = (actions.videoDecoderMode ?: DecoderMode.HARDWARE).labelRes,
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                )
            }
        }

        PlayerControlButton.VIDEO_QUALITY -> {
            val description = stringResource(R.string.select_video_quality)
            PlayerButton(
                modifier = modifier.semantics { contentDescription = description },
                onClick = actions.onVideoQualityClick,
            ) {
                Icon(
                    imageVector = NextIcons.VideoQuality,
                    contentDescription = null,
                )
            }
        }

        PlayerControlButton.PLAYLIST -> {
            val description = stringResource(R.string.player_layout_button_playlist)
            PlayerButton(
                modifier = modifier.semantics { contentDescription = description },
                onClick = actions.onPlaylistClick,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_playlist),
                    contentDescription = null,
                )
            }
        }

        PlayerControlButton.AUDIO -> {
            val description = stringResource(R.string.select_audio_track)
            PlayerButton(
                modifier = modifier.semantics { contentDescription = description },
                onClick = actions.onAudioClick,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_audio_track),
                    contentDescription = null,
                )
            }
        }

        PlayerControlButton.SUBTITLE -> {
            val description = stringResource(R.string.select_subtitle_track)
            PlayerButton(
                modifier = modifier.semantics { contentDescription = description },
                onClick = actions.onSubtitleClick,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_subtitle_track),
                    contentDescription = null,
                )
            }
        }

        PlayerControlButton.PREVIOUS -> {
            PreviousButton(
                modifier = modifier,
                player = actions.player,
                compact = compactTransport,
            )
        }

        PlayerControlButton.PLAY_PAUSE -> {
            PlayPauseButton(
                modifier = modifier,
                player = actions.player,
                compact = compactTransport,
            )
        }

        PlayerControlButton.NEXT -> {
            NextButton(
                modifier = modifier,
                player = actions.player,
                compact = compactTransport,
            )
        }

        PlayerControlButton.LOCK -> {
            val description = stringResource(R.string.controls_lock)
            PlayerButton(
                modifier = modifier.semantics { contentDescription = description },
                onClick = actions.onLockControlsClick,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_lock_open),
                    contentDescription = null,
                )
            }
        }

        PlayerControlButton.VIDEO_CONTENT_SCALE -> {
            val description = stringResource(R.string.video_zoom)
            PlayerButton(
                modifier = modifier.semantics { contentDescription = description },
                onClick = actions.onVideoContentScaleClick,
                onLongClick = actions.onVideoContentScaleLongClick,
            ) {
                Icon(
                    painter = painterResource(actions.videoContentScale.drawableRes()),
                    contentDescription = null,
                )
            }
        }

        PlayerControlButton.PIP -> {
            if (actions.isPipSupported) {
                val description = stringResource(R.string.player_layout_button_pip)
                PlayerButton(
                    modifier = modifier.semantics { contentDescription = description },
                    onClick = actions.onPictureInPictureClick,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_pip),
                        contentDescription = null,
                    )
                }
            }
        }

        PlayerControlButton.BACKGROUND_PLAY -> {
            val description = stringResource(R.string.background_play)
            PlayerButton(
                modifier = modifier.semantics { contentDescription = description },
                onClick = actions.onPlayInBackgroundClick,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_headset),
                    contentDescription = null,
                )
            }
        }

        PlayerControlButton.LOOP -> {
            LoopButton(
                modifier = modifier,
                player = actions.player,
            )
        }

        PlayerControlButton.SHUFFLE -> {
            ShuffleButton(
                modifier = modifier,
                player = actions.player,
            )
        }

        PlayerControlButton.PLAYBACK_SPEED -> {
            PlaybackSpeedButton(
                modifier = modifier,
                player = actions.player,
                onClick = actions.onPlaybackSpeedClick,
            )
        }

        PlayerControlButton.ROTATE -> {
            RotateButton(modifier = modifier)
        }

        PlayerControlButton.INFO -> {
            val description = stringResource(R.string.info)
            PlayerButton(
                modifier = modifier.semantics { contentDescription = description },
                onClick = actions.onInfoClick,
            ) {
                Icon(
                    imageVector = NextIcons.InfoOutline,
                    contentDescription = null,
                )
            }
        }
    }
}
