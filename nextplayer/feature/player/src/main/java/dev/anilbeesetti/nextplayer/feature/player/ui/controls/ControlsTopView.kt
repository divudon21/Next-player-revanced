package dev.anilbeesetti.nextplayer.feature.player.ui.controls

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dev.anilbeesetti.nextplayer.core.model.PlayerControlButton
import dev.anilbeesetti.nextplayer.core.model.PlayerControlLayout
import dev.anilbeesetti.nextplayer.core.model.PlayerControlsStyle
import dev.anilbeesetti.nextplayer.core.model.PlayerLayoutRegion
import dev.anilbeesetti.nextplayer.core.model.VideoContentScale
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.thenIf
import dev.anilbeesetti.nextplayer.core.ui.extensions.copy
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import dev.anilbeesetti.nextplayer.feature.player.buttons.CinemaDock
import dev.anilbeesetti.nextplayer.feature.player.buttons.ExpressiveButtonGroup
import dev.anilbeesetti.nextplayer.feature.player.buttons.PlayerButton
import dev.anilbeesetti.nextplayer.feature.player.buttons.rememberEffectiveControlsStyle
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode

@OptIn(UnstableApi::class)
@Composable
fun ControlsTopView(
    modifier: Modifier = Modifier,
    title: String,
    videoDecoderMode: DecoderMode?,
    buttons: List<PlayerControlButton> = PlayerControlLayout.DEFAULT_TOP_BUTTONS,
    player: Player? = null,
    videoContentScale: VideoContentScale = VideoContentScale.BEST_FIT,
    isPipSupported: Boolean = false,
    onBackClick: () -> Unit = {},
    onDecoderClick: () -> Unit = {},
    onVideoQualityClick: () -> Unit = {},
    onAudioClick: () -> Unit = {},
    onSubtitleClick: () -> Unit = {},
    onPlaylistClick: () -> Unit = {},
    onLockControlsClick: () -> Unit = {},
    onVideoContentScaleClick: () -> Unit = {},
    onVideoContentScaleLongClick: () -> Unit = {},
    onPictureInPictureClick: () -> Unit = {},
    onPlayInBackgroundClick: () -> Unit = {},
    onPlaybackSpeedClick: () -> Unit = {},
    onInfoClick: () -> Unit = {},
) {
    val firstControlFocusRequester = remember { FocusRequester() }
    val systemBarsPadding = WindowInsets.systemBars.union(
        WindowInsets.displayCutout,
    ).asPaddingValues()
    val extraTopPadding = if (systemBarsPadding.calculateTopPadding() == 0.dp) 16.dp else 0.dp
    val visibleButtons = remember(
        buttons,
        isPipSupported,
    ) {
        buttons.filter { it != PlayerControlButton.PIP || isPipSupported }
    }
    val controlsStyle = rememberEffectiveControlsStyle()
    val isExpressive = controlsStyle == PlayerControlsStyle.MATERIAL_3_EXPRESSIVE
    val isCinema = controlsStyle == PlayerControlsStyle.CINEMA
    val topScrimBrush = remember(isCinema) {
        if (isCinema) {
            Brush.verticalGradient(
                colors = listOf(
                    Color.Black.copy(alpha = 0.72f),
                    Color.Black.copy(alpha = 0.46f),
                    Color.Black.copy(alpha = 0.22f),
                    Color.Black.copy(alpha = 0.06f),
                    Color.Transparent,
                ),
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    Color.Black.copy(alpha = 0.48f),
                    Color.Black.copy(alpha = 0.18f),
                    Color.Transparent,
                ),
            )
        }
    }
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
    Row(
        modifier = modifier
            .thenIf(condition = isExpressive || isCinema) {
                drawBehind {
                    drawRect(brush = topScrimBrush)
                }
            }
            .padding(systemBarsPadding.copy(bottom = 0.dp))
            .padding(horizontal = 16.dp)
            .padding(bottom = 16.dp)
            .padding(top = extraTopPadding)
            .focusProperties { onEnter = { firstControlFocusRequester.requestFocus() } }
            .focusGroup(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        PlayerButton(
            modifier = Modifier.thenIf(condition = visibleButtons.isEmpty()) {
                focusRequester(focusRequester = firstControlFocusRequester)
            },
            onClick = onBackClick,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_arrow_left),
                contentDescription = null,
            )
        }
        Row(
            modifier = Modifier.weight(weight = 1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(space = 10.dp),
        ) {
            if (isCinema) {
                Box(
                    modifier = Modifier
                        .width(width = 2.5.dp)
                        .height(height = 18.dp)
                        .background(
                            color = MaterialTheme.colorScheme.primary,
                            shape = CircleShape,
                        ),
                )
            }
            Text(
                text = title,
                style = if (isCinema) {
                    MaterialTheme.typography.titleMedium.copy(
                        lineBreak = LineBreak.Heading,
                        fontWeight = FontWeight.SemiBold,
                    )
                } else {
                    MaterialTheme.typography.titleMedium.copy(lineBreak = LineBreak.Heading)
                },
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(weight = 1f),
            )
        }

        if (visibleButtons.isNotEmpty()) {
            val firstButton = visibleButtons.first()
            when {
                isExpressive -> Row(
                    modifier = Modifier
                        .thenIf(condition = visibleButtons.size > 5) {
                            weight(
                                weight = 1f,
                                fill = false,
                            )
                        }
                        .horizontalScroll(state = rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ExpressiveButtonGroup(items = visibleButtons) { button, itemModifier ->
                        PlayerControlButtonItem(
                            button = button,
                            region = PlayerLayoutRegion.TOP,
                            actions = actions,
                            modifier = itemModifier.thenIf(condition = button == firstButton) {
                                focusRequester(focusRequester = firstControlFocusRequester)
                            },
                        )
                    }
                }

                isCinema -> CinemaDock(
                    modifier = Modifier.thenIf(condition = visibleButtons.size > 5) {
                        weight(
                            weight = 1f,
                            fill = false,
                        )
                    },
                ) {
                    Row(
                        modifier = Modifier.horizontalScroll(state = rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(space = 2.dp),
                    ) {
                        visibleButtons.forEachIndexed { index, button ->
                            PlayerControlButtonItem(
                                button = button,
                                region = PlayerLayoutRegion.TOP,
                                actions = actions,
                                modifier = Modifier.thenIf(condition = index == 0) {
                                    focusRequester(focusRequester = firstControlFocusRequester)
                                },
                            )
                        }
                    }
                }

                else -> Row(
                    modifier = Modifier.thenIf(condition = visibleButtons.size > 5) {
                        weight(
                            weight = 1f,
                            fill = false,
                        ).horizontalScroll(state = rememberScrollState())
                    },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    visibleButtons.forEachIndexed { index, button ->
                        PlayerControlButtonItem(
                            button = button,
                            region = PlayerLayoutRegion.TOP,
                            actions = actions,
                            modifier = Modifier.thenIf(condition = index == 0) {
                                focusRequester(focusRequester = firstControlFocusRequester)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Preview
@Composable
private fun ControlsTopViewPreview() {
    NextPlayerTheme(darkTheme = true) {
        Surface {
            ControlsTopView(
                title = "Title",
                videoDecoderMode = DecoderMode.HARDWARE,
                onBackClick = {},
            )
        }
    }
}
