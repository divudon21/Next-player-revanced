package dev.anilbeesetti.nextplayer.feature.player.ui.controls

import androidx.annotation.OptIn
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util.getStringForTime
import androidx.media3.extractor.metadata.Chapter
import androidx.media3.ui.compose.state.ProgressStateWithTickInterval
import androidx.media3.ui.compose.state.rememberPlayPauseButtonState
import androidx.media3.ui.compose.state.rememberProgressStateWithTickInterval
import dev.anilbeesetti.nextplayer.core.common.extensions.isTelevision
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
import dev.anilbeesetti.nextplayer.feature.player.buttons.PlayerButtonBlackAlpha
import dev.anilbeesetti.nextplayer.feature.player.buttons.rememberEffectiveControlsStyle
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode
import dev.anilbeesetti.nextplayer.feature.player.state.ChaptersState
import dev.anilbeesetti.nextplayer.feature.player.state.rememberChaptersState
import dev.anilbeesetti.nextplayer.feature.player.ui.preview.rememberPreviewPlayer
import dev.anilbeesetti.nextplayer.feature.player.ui.titleOrDefault

private const val MILLISECONDS_PER_SECOND = 1_000L

@OptIn(UnstableApi::class)
@Composable
fun ControlsBottomView(
    modifier: Modifier = Modifier,
    player: Player?,
    progressState: ProgressStateWithTickInterval,
    chaptersState: ChaptersState,
    controlsAlignment: Alignment.Horizontal,
    videoContentScale: VideoContentScale,
    isPipSupported: Boolean,
    showRemainingTime: Boolean,
    onToggleTimeDisplay: () -> Unit,
    onChaptersClick: () -> Unit,
    onVideoContentScaleClick: () -> Unit,
    onVideoContentScaleLongClick: () -> Unit,
    onLockControlsClick: () -> Unit,
    onPictureInPictureClick: () -> Unit,
    onPlaybackSpeedClick: () -> Unit,
    onPlayInBackgroundClick: () -> Unit,
    onSeek: (Long) -> Unit,
    onSeekEnd: () -> Unit,
    seekbarTopEndButtons: List<PlayerControlButton> =
        PlayerControlLayout.DEFAULT_SEEKBAR_TOP_END_BUTTONS,
    buttons: List<PlayerControlButton> = PlayerControlLayout.DEFAULT_BOTTOM_BUTTONS,
    videoDecoderMode: DecoderMode? = null,
    onDecoderClick: () -> Unit = {},
    onVideoQualityClick: () -> Unit = {},
    onPlaylistClick: () -> Unit = {},
    onAudioClick: () -> Unit = {},
    onSubtitleClick: () -> Unit = {},
    onInfoClick: () -> Unit = {},
) {
    val systemBarsPadding = WindowInsets.systemBars.union(
        WindowInsets.displayCutout,
    ).asPaddingValues()
    val context = LocalContext.current
    val isTv = remember { context.isTelevision }
    val timeButtonFocusRequester = remember { FocusRequester() }
    val playPauseState = rememberPlayPauseButtonState(player = player)
    val controlsStyle = rememberEffectiveControlsStyle()
    val isExpressive = controlsStyle == PlayerControlsStyle.MATERIAL_3_EXPRESSIVE
    val isCinema = controlsStyle == PlayerControlsStyle.CINEMA
    val useEnhancedMetrics = isExpressive || isCinema
    val visibleBottomButtons = remember(
        buttons,
        isPipSupported,
    ) {
        buttons.filter { it != PlayerControlButton.PIP || isPipSupported }
    }
    val visibleSeekbarTopEndButtons = remember(
        seekbarTopEndButtons,
        visibleBottomButtons,
        isPipSupported,
        isTv,
    ) {
        seekbarTopEndButtons.filter {
            (it != PlayerControlButton.PIP || isPipSupported) &&
                (it != PlayerControlButton.ROTATE || !isTv) &&
                it !in visibleBottomButtons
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
    BoxWithConstraints(modifier = modifier) {
        val useCompactControls = maxWidth < 600.dp && !isTv
        val shownSeekbarTopEndButtons = if (useCompactControls) {
            emptyList()
        } else {
            visibleSeekbarTopEndButtons
        }
        val bottomRowButtons = remember(
            visibleBottomButtons,
            visibleSeekbarTopEndButtons,
            useCompactControls,
        ) {
            if (useCompactControls) {
                (visibleBottomButtons + visibleSeekbarTopEndButtons).distinct()
            } else {
                visibleBottomButtons
            }
        }
        val bottomScrimBrush = remember(isCinema) {
            if (isCinema) {
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.10f),
                        Color.Black.copy(alpha = 0.30f),
                        Color.Black.copy(alpha = 0.56f),
                        Color.Black.copy(alpha = 0.78f),
                    ),
                )
            } else {
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.24f),
                        Color.Black.copy(alpha = 0.56f),
                    ),
                )
            }
        }
        Column(
            modifier = Modifier
                .thenIf(condition = useEnhancedMetrics) {
                    drawBehind {
                        drawRect(brush = bottomScrimBrush)
                    }
                }
                .padding(systemBarsPadding.copy(top = 0.dp))
                .padding(horizontal = 16.dp)
                .padding(top = 16.dp)
                .padding(
                    bottom =
                        16.dp.takeIf { systemBarsPadding.calculateBottomPadding() == 0.dp } ?: 0.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(if (useEnhancedMetrics) 6.dp else 4.dp),
        ) {
            Row(
                modifier = Modifier
                    .focusProperties { onEnter = { timeButtonFocusRequester.requestFocus() } }
                    .focusGroup(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.weight(weight = 1f),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PlayerButton(
                        modifier = Modifier.focusRequester(
                            focusRequester = timeButtonFocusRequester,
                        ),
                        onClick = onToggleTimeDisplay,
                        containerColor = PlayerButtonBlackAlpha,
                        contentPadding = if (useEnhancedMetrics) {
                            PaddingValues(
                                horizontal = 12.dp,
                                vertical = 6.dp,
                            )
                        } else {
                            PaddingValues(
                                horizontal = 8.dp,
                                vertical = 1.dp,
                            )
                        },
                    ) {
                        val timeTextPositionMs by remember(progressState) {
                            derivedStateOf {
                                val wholeSeconds =
                                    progressState.currentPositionMs / MILLISECONDS_PER_SECOND
                                wholeSeconds * MILLISECONDS_PER_SECOND
                            }
                        }
                        Text(
                            text = buildString {
                                val positionText = when (showRemainingTime) {
                                    true -> if (progressState.durationMs != C.TIME_UNSET) {
                                        val remainingMs =
                                            timeTextPositionMs - progressState.durationMs
                                        getStringForTime(remainingMs)
                                    } else {
                                        getStringForTime(C.TIME_UNSET)
                                    }

                                    false -> getStringForTime(timeTextPositionMs)
                                }
                                append(positionText)
                                append(" / ")
                                append(getStringForTime(progressState.durationMs))
                            },
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFeatureSettings = if (useEnhancedMetrics) "tnum" else null,
                            ),
                        )
                    }

                    if (chaptersState.chapters.isNotEmpty()) {
                        PlayerButton(
                            modifier = Modifier.weight(
                                weight = 1f,
                                fill = false,
                            ),
                            onClick = onChaptersClick,
                            containerColor = PlayerButtonBlackAlpha,
                            contentPadding = if (useEnhancedMetrics) {
                                PaddingValues(
                                    vertical = 6.dp,
                                    horizontal = 12.dp,
                                ).copy(end = 6.dp)
                            } else {
                                PaddingValues(
                                    vertical = 1.dp,
                                    horizontal = 8.dp,
                                ).copy(end = 2.dp)
                            },
                        ) {
                            Row(
                                modifier = Modifier,
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text =
                                        chaptersState.chapters.getOrNull(
                                            chaptersState.currentChapterIndex,
                                        )
                                            ?.titleOrDefault(chaptersState.currentChapterIndex)
                                            ?: stringResource(R.string.chapters),
                                    modifier = Modifier.weight(
                                        weight = 1f,
                                        fill = false,
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.NavigateNext,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }

                if (shownSeekbarTopEndButtons.isNotEmpty()) {
                    when {
                        isExpressive -> Row(
                            modifier = Modifier
                                .thenIf(condition = shownSeekbarTopEndButtons.size > 3) {
                                    weight(
                                        weight = 0.6f,
                                        fill = false,
                                    )
                                }
                                .horizontalScroll(state = rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ExpressiveButtonGroup(
                                items = shownSeekbarTopEndButtons,
                            ) { button, itemModifier ->
                                PlayerControlButtonItem(
                                    button = button,
                                    region = PlayerLayoutRegion.SEEKBAR_TOP_END,
                                    actions = actions,
                                    modifier = itemModifier,
                                )
                            }
                        }

                        isCinema -> CinemaDock(
                            modifier = Modifier.thenIf(
                                condition = shownSeekbarTopEndButtons.size > 3,
                            ) {
                                weight(
                                    weight = 0.6f,
                                    fill = false,
                                )
                            },
                        ) {
                            Row(
                                modifier = Modifier.horizontalScroll(state = rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(space = 2.dp),
                            ) {
                                shownSeekbarTopEndButtons.forEach { button ->
                                    PlayerControlButtonItem(
                                        button = button,
                                        region = PlayerLayoutRegion.SEEKBAR_TOP_END,
                                        actions = actions,
                                    )
                                }
                            }
                        }

                        else -> Row(
                            modifier = Modifier.thenIf(
                                condition = shownSeekbarTopEndButtons.size > 3,
                            ) {
                                weight(
                                    weight = 0.6f,
                                    fill = false,
                                ).horizontalScroll(state = rememberScrollState())
                            },
                            horizontalArrangement = Arrangement.spacedBy(
                                if (shownSeekbarTopEndButtons.size <= 2) 16.dp else 8.dp,
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            shownSeekbarTopEndButtons.forEach { button ->
                                PlayerControlButtonItem(
                                    button = button,
                                    region = PlayerLayoutRegion.SEEKBAR_TOP_END,
                                    actions = actions,
                                )
                            }
                        }
                    }
                }
            }
            ControlsBottomSeekbar(
                progressState = progressState,
                chapters = chaptersState.chapters,
                onSeek = onSeek,
                onSeekEnd = onSeekEnd,
                isPlaying = !playPauseState.showPlay,
            )
            if (bottomRowButtons.isNotEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = if (controlsAlignment == Alignment.End) {
                        Alignment.CenterEnd
                    } else {
                        Alignment.CenterStart
                    },
                ) {
                    when {
                        isExpressive -> Row(
                            modifier = Modifier.horizontalScroll(state = rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ExpressiveButtonGroup(
                                items = bottomRowButtons,
                            ) { button, itemModifier ->
                                PlayerControlButtonItem(
                                    button = button,
                                    region = PlayerLayoutRegion.BOTTOM,
                                    actions = actions,
                                    modifier = itemModifier,
                                )
                            }
                        }

                        isCinema -> CinemaDock {
                            Row(
                                modifier = Modifier.horizontalScroll(state = rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(space = 2.dp),
                            ) {
                                bottomRowButtons.forEach { button ->
                                    PlayerControlButtonItem(
                                        button = button,
                                        region = PlayerLayoutRegion.BOTTOM,
                                        actions = actions,
                                    )
                                }
                            }
                        }

                        else -> Row(
                            modifier = Modifier.horizontalScroll(state = rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(
                                8.dp,
                                alignment = controlsAlignment,
                            ),
                        ) {
                            bottomRowButtons.forEach { button ->
                                PlayerControlButtonItem(
                                    button = button,
                                    region = PlayerLayoutRegion.BOTTOM,
                                    actions = actions,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun ControlsBottomSeekbar(
    progressState: ProgressStateWithTickInterval,
    chapters: List<Chapter>,
    onSeek: (Long) -> Unit,
    onSeekEnd: () -> Unit,
    isPlaying: Boolean,
) {
    PlayerSeekbar(
        position = progressState.currentPositionMs.toFloat(),
        duration = progressState.durationMs.toFloat(),
        chapters = chapters,
        onSeek = { onSeek(it.toLong()) },
        onSeekFinished = onSeekEnd,
        isPlaying = isPlaying,
    )
}

@OptIn(UnstableApi::class)
@Preview
@Composable
private fun ControlsBottomViewPreview() {
    val player = rememberPreviewPlayer()
    val progressState = rememberProgressStateWithTickInterval(player = player)
    NextPlayerTheme(darkTheme = true) {
        Surface {
            ControlsBottomView(
                player = player,
                progressState = progressState,
                chaptersState = rememberChaptersState(
                    player = player,
                    progressState = progressState,
                ),
                controlsAlignment = Alignment.Start,
                videoContentScale = VideoContentScale.BEST_FIT,
                isPipSupported = true,
                showRemainingTime = false,
                onToggleTimeDisplay = {},
                onChaptersClick = {},
                onVideoContentScaleClick = {},
                onVideoContentScaleLongClick = {},
                onLockControlsClick = {},
                onPictureInPictureClick = {},
                onPlaybackSpeedClick = {},
                onPlayInBackgroundClick = {},
                onSeek = {},
                onSeekEnd = {},
            )
        }
    }
}
