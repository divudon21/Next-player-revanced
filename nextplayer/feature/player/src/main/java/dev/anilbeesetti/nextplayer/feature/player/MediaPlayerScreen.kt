package dev.anilbeesetti.nextplayer.feature.player

import android.widget.Toast
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dev.anilbeesetti.nextplayer.core.model.PlayerControlsStyle
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.LocalLiquidGlassBackdrop
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.LocalLiquidGlassControls
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.LocalLiquidGlassFrozen
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.backdrops.layerBackdrop
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.rememberLiquidGlassBackdrop
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.rememberLiquidGlassControlsSupported
import dev.anilbeesetti.nextplayer.feature.player.state.ControlsVisibilityState
import dev.anilbeesetti.nextplayer.feature.player.state.PlayerOrientationEffect
import dev.anilbeesetti.nextplayer.feature.player.state.rememberBrightnessState
import dev.anilbeesetti.nextplayer.feature.player.state.rememberControlsVisibilityState
import dev.anilbeesetti.nextplayer.feature.player.state.rememberCuesState
import dev.anilbeesetti.nextplayer.feature.player.state.rememberErrorState
import dev.anilbeesetti.nextplayer.feature.player.state.rememberPictureInPictureState
import dev.anilbeesetti.nextplayer.feature.player.state.rememberSeekGestureState
import dev.anilbeesetti.nextplayer.feature.player.state.rememberSubtitlePositionState
import dev.anilbeesetti.nextplayer.feature.player.state.rememberTapGestureState
import dev.anilbeesetti.nextplayer.feature.player.state.rememberVideoZoomAndContentScaleState
import dev.anilbeesetti.nextplayer.feature.player.state.rememberVolumeAndBrightnessGestureState
import dev.anilbeesetti.nextplayer.feature.player.state.rememberVolumeState
import dev.anilbeesetti.nextplayer.feature.player.ui.PlayerErrorDialogs
import dev.anilbeesetti.nextplayer.feature.player.ui.PlayerGestures
import dev.anilbeesetti.nextplayer.feature.player.ui.PlayerVerticalGestureIndicators
import dev.anilbeesetti.nextplayer.feature.player.ui.SubtitleConfiguration
import dev.anilbeesetti.nextplayer.feature.player.ui.preview.rememberPreviewPlayer
import dev.anilbeesetti.nextplayer.feature.player.utils.PlayerApi
import dev.anilbeesetti.nextplayer.feature.player.utils.resolvedStreamHeaders
import kotlin.time.Duration.Companion.seconds

val LocalControlsVisibilityState = compositionLocalOf<ControlsVisibilityState?> { null }
val LocalUseMaterialYouControls = compositionLocalOf { false }
val LocalPlayerControlsStyle = compositionLocalOf { PlayerControlsStyle.NORMAL }

@OptIn(UnstableApi::class)
@Composable
fun MediaPlayerScreen(viewModel: PlayerViewModel, player: Player?, api: PlayerApi? = null) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    MediaPlayerContent(
        player = player,
        state = state,
        onAction = viewModel::onAction,
        api = api,
    )
}

@OptIn(UnstableApi::class)
@Composable
internal fun MediaPlayerContent(
    player: Player?,
    state: PlayerUiState,
    onAction: (PlayerAction) -> Unit,
    api: PlayerApi? = null,
) {
    val playerPreferences = state.playerPreferences
    val isPreview = LocalInspectionMode.current
    val volumeState = if (!isPreview) {
        rememberVolumeState(
            player = player,
            showVolumePanelIfHeadsetIsOn = playerPreferences.showSystemVolumePanel,
        )
    } else {
        null
    }
    if (player == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            PlaylistLoadingOverlay(
                isVisible = state.isLoadingYoutubePlaylist || state.isRefreshingPlaylist,
                messageRes = if (state.isRefreshingPlaylist) {
                    R.string.refreshing_playlist
                } else {
                    R.string.loading_youtube_playlist
                },
            )
        }
        return
    }
    val context = LocalContext.current
    val controlsVisibilityState = rememberControlsVisibilityState(
        player = player,
        hideAfter = playerPreferences.controllerAutoHideTimeout.seconds,
    )
    val tapGestureState = rememberTapGestureState(
        player = player,
        doubleTapGesture = playerPreferences.doubleTapGesture,
        seekIncrementMillis = playerPreferences.seekIncrement.seconds.inWholeMilliseconds,
        useLongPressGesture = playerPreferences.useLongPressControls,
        longPressSpeed = playerPreferences.longPressControlsSpeed,
    )
    val seekGestureState = rememberSeekGestureState(
        player = player,
        sensitivity = playerPreferences.seekSensitivity,
        enableSeekGesture = playerPreferences.useSeekControls,
    )
    val pictureInPictureState = if (!isPreview) {
        rememberPictureInPictureState(
            player = player,
            autoEnter = playerPreferences.autoPip,
        )
    } else {
        null
    }
    val videoZoomAndContentScaleState = rememberVideoZoomAndContentScaleState(
        player = player,
        initialContentScale = api?.videoContentScale ?: playerPreferences.playerVideoZoom,
        enableZoomGesture = playerPreferences.useZoomControls,
        enablePanGesture = playerPreferences.enablePanGesture,
        onEvent = { onAction(PlayerAction.OnVideoZoomEvent(event = it)) },
    )
    val brightnessState = if (!isPreview) rememberBrightnessState() else null
    val volumeAndBrightnessGestureState = if (volumeState != null && brightnessState != null) {
        rememberVolumeAndBrightnessGestureState(
            volumeState = volumeState,
            brightnessState = brightnessState,
            enableVolumeGesture = playerPreferences.enableVolumeSwipeGesture,
            enableBrightnessGesture = playerPreferences.enableBrightnessSwipeGesture,
            volumeGestureSensitivity = playerPreferences.volumeGestureSensitivity,
            brightnessGestureSensitivity = playerPreferences.brightnessGestureSensitivity,
        )
    } else {
        null
    }
    if (!isPreview) {
        PlayerOrientationEffect(
            player = player,
            screenOrientation = playerPreferences.playerScreenOrientation,
            orientationOverride = api?.orientation,
        )
    }
    val errorState = rememberErrorState(player = player)
    val cuesState = rememberCuesState(player = player)
    val subtitlePositionState = rememberSubtitlePositionState(
        savedOffsetY = playerPreferences.subtitleOffsetY,
        onPositionSaved = { onAction(PlayerAction.UpdateSubtitleOffset(it)) },
    )
    val hapticFeedback = LocalHapticFeedback.current
    var wasDraggingSubtitle by remember { mutableStateOf(false) }
    LaunchedEffect(subtitlePositionState.isDragging) {
        if (subtitlePositionState.isDragging) {
            wasDraggingSubtitle = true
            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
            controlsVisibilityState.hideControls()
        } else if (wasDraggingSubtitle) {
            wasDraggingSubtitle = false
            controlsVisibilityState.showControls()
        }
    }

    LaunchedEffect(pictureInPictureState?.isInPictureInPictureMode) {
        if (pictureInPictureState?.isInPictureInPictureMode == true) {
            controlsVisibilityState.hideControls()
        }
    }
    LaunchedEffect(tapGestureState.isLongPressGestureInAction) {
        if (tapGestureState.isLongPressGestureInAction) controlsVisibilityState.hideControls()
    }
    if (brightnessState != null) {
        LifecycleEventEffect(Lifecycle.Event.ON_START) {
            if (playerPreferences.rememberPlayerBrightness) {
                brightnessState.setBrightness(playerPreferences.playerBrightness)
            }
        }
        LaunchedEffect(brightnessState.currentBrightness) {
            if (playerPreferences.rememberPlayerBrightness) {
                onAction(PlayerAction.UpdatePlayerBrightness(brightnessState.currentBrightness))
            }
        }
    }

    val liquidGlassSupported = rememberLiquidGlassControlsSupported()
    val liquidGlassActive = playerPreferences.liquidGlass && liquidGlassSupported
    val liquidGlassControlsShown = controlsVisibilityState.controlsVisible &&
        !controlsVisibilityState.controlsLocked
    val liquidGlassFrozenState = rememberUpdatedState(
        newValue = !liquidGlassControlsShown,
    )
    val liquidGlassFrozen = remember { { liquidGlassFrozenState.value } }
    val liquidGlassBackdrop = rememberLiquidGlassBackdrop(
        enabled = liquidGlassActive,
        frozen = liquidGlassFrozen,
    )
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (pictureInPictureState != null) {
            PlayerContentFrame(
                player = player,
                pictureInPictureState = pictureInPictureState,
                videoZoomAndContentScaleState = videoZoomAndContentScaleState,
                videoVisible = api?.videoVisible ?: true,
                displayAspectRatio = api?.displayAspectRatio,
                cuesState = cuesState,
                subtitlePositionState = subtitlePositionState,
                subtitleConfiguration = SubtitleConfiguration(
                    useSystemCaptionStyle = playerPreferences.useSystemCaptionStyle,
                    showBackground = playerPreferences.subtitleBackground,
                    font = playerPreferences.subtitleFont,
                    textSize = playerPreferences.subtitleTextSize,
                    textBold = playerPreferences.subtitleTextBold,
                    applyEmbeddedStyles = playerPreferences.applyEmbeddedStyles,
                    useMaterialYouControls = playerPreferences.useMaterialYouControls,
                    controlsStyle = playerPreferences.controlsStyle,
                    controlsVisible = controlsVisibilityState.controlsVisible &&
                        !controlsVisibilityState.controlsLocked,
                ),
                useTextureView = false,
                backdropModifier = if (liquidGlassActive) {
                    Modifier.layerBackdrop(liquidGlassBackdrop)
                } else {
                    Modifier
                },
                liquidGlassBackdrop = liquidGlassBackdrop.takeIf { liquidGlassActive },
                liquidGlassFrozen = liquidGlassFrozen,
            )
            if (volumeAndBrightnessGestureState != null) {
                PlayerGestures(
                    controlsVisibilityState = controlsVisibilityState,
                    tapGestureState = tapGestureState,
                    pictureInPictureState = pictureInPictureState,
                    seekGestureState = seekGestureState,
                    videoZoomAndContentScaleState = videoZoomAndContentScaleState,
                    volumeAndBrightnessGestureState = volumeAndBrightnessGestureState,
                    subtitlePositionState = subtitlePositionState,
                    hasSubtitles = cuesState.currentCues?.cues?.isNotEmpty() == true,
                    canRepositionSubtitles = cuesState.canReposition,
                )
            }
        }
        CompositionLocalProvider(
            LocalLiquidGlassControls provides liquidGlassActive,
            LocalLiquidGlassBackdrop provides liquidGlassBackdrop.takeIf { liquidGlassActive },
            LocalLiquidGlassFrozen provides liquidGlassFrozen,
        ) {
            MediaPlayerControls(
                player = player,
                state = state,
                onAction = onAction,
                controlsVisibilityState = controlsVisibilityState,
                tapGestureState = tapGestureState,
                seekGestureState = seekGestureState,
                videoZoomAndContentScaleState = videoZoomAndContentScaleState,
                dpadUpDown = api?.dpadUpDown,
                isPipSupported = pictureInPictureState?.isPipSupported == true,
                onPictureInPictureClick = {
                    pictureInPictureState?.let {
                        if (!it.hasPipPermission) {
                            Toast.makeText(
                                context,
                                R.string.enable_pip_from_settings,
                                Toast.LENGTH_SHORT,
                            ).show()
                            it.openPictureInPictureSettings()
                        } else {
                            it.enterPictureInPictureMode()
                        }
                    }
                },
            )
        }
        if (volumeAndBrightnessGestureState != null && volumeState != null &&
            brightnessState != null
        ) {
            PlayerVerticalGestureIndicators(
                activeGesture = volumeAndBrightnessGestureState.activeGesture,
                volumePercentage = volumeState.volumePercentage,
                maxVolumePercentage = volumeState.maxVolumePercentage,
                brightnessPercentage = brightnessState.brightnessPercentage,
                useMaterialYouControls = playerPreferences.useMaterialYouControls,
                controlsStyle = playerPreferences.controlsStyle,
            )
        }
        PlaylistLoadingOverlay(
            isVisible = state.isLoadingYoutubePlaylist || state.isRefreshingPlaylist,
            messageRes = if (state.isRefreshingPlaylist) {
                R.string.refreshing_playlist
            } else {
                R.string.loading_youtube_playlist
            },
        )
    }

    if (api?.suppressErrorMessage != true && !state.isRefreshingPlaylist) {
        PlayerErrorDialogs(
            decoderRecoveryState = state.decoderServiceState.recoveryState,
            playbackError = errorState.playbackError,
            hasNextMediaItem = player.hasNextMediaItem(),
            onTryDecoderFallback = { onAction(PlayerAction.TryDecoderFallback) },
            onPlayNextVideo = {
                errorState.dismiss()
                player.seekToNext()
                player.play()
            },
            onExit = {
                errorState.dismiss()
                onAction(PlayerAction.NavigateUp)
            },
            currentMediaUri = player.currentMediaItem?.localConfiguration?.uri?.toString(),
            currentRequestHeaders = player.currentMediaItem?.resolvedStreamHeaders().orEmpty(),
            canRefreshPlaylist = state.canRefreshPlaylist,
            onRetryPlayback = {
                if (state.canRefreshPlaylist) {
                    onAction(PlayerAction.RefreshPlaylistAndRetry)
                } else {
                    errorState.dismiss()
                    player.prepare()
                    player.play()
                }
            },
            youtubePlaylistErrorMessage = state.youtubePlaylistErrorMessage,
            onRetryYoutubePlaylist = { onAction(PlayerAction.RetryYoutubePlaylistLoad) },
        )
    }
}

@Composable
private fun PlaylistLoadingOverlay(isVisible: Boolean, messageRes: Int) {
    if (!isVisible) return
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            Text(
                text = stringResource(messageRes),
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@OptIn(UnstableApi::class)
@Preview(
    name = "Landscape",
    widthDp = 960,
    heightDp = 540,
)
@Preview(
    name = "Portrait",
    widthDp = 540,
    heightDp = 960,
)
@Composable
private fun MediaPlayerContentPreview() {
    NextPlayerTheme(darkTheme = true) {
        MediaPlayerContent(
            player = rememberPreviewPlayer(),
            state = PlayerUiState(),
            onAction = {},
        )
    }
}
