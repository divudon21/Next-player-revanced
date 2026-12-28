package dev.anilbeesetti.nextplayer.feature.player

import android.graphics.Rect
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_SURFACE_VIEW
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import androidx.media3.ui.compose.modifiers.resizeWithContentScale
import androidx.media3.ui.compose.state.observeState
import androidx.media3.ui.compose.state.rememberPresentationState
import dev.anilbeesetti.nextplayer.feature.player.extensions.toContentScale
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.SurfaceBackdropCaptureEffect
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.backdrops.LayerBackdrop
import dev.anilbeesetti.nextplayer.feature.player.state.CuesState
import dev.anilbeesetti.nextplayer.feature.player.state.PictureInPictureState
import dev.anilbeesetti.nextplayer.feature.player.state.SubtitlePositionState
import dev.anilbeesetti.nextplayer.feature.player.state.VideoZoomAndContentScaleState
import dev.anilbeesetti.nextplayer.feature.player.ui.ShutterView
import dev.anilbeesetti.nextplayer.feature.player.ui.SubtitleConfiguration
import dev.anilbeesetti.nextplayer.feature.player.ui.SubtitleView

@OptIn(UnstableApi::class)
@Composable
fun PlayerContentFrame(
    modifier: Modifier = Modifier,
    player: Player,
    pictureInPictureState: PictureInPictureState,
    videoZoomAndContentScaleState: VideoZoomAndContentScaleState,
    subtitleConfiguration: SubtitleConfiguration,
    cuesState: CuesState,
    subtitlePositionState: SubtitlePositionState,
    videoVisible: Boolean = true,
    displayAspectRatio: Float? = null,
    useTextureView: Boolean = false,
    backdropModifier: Modifier = Modifier,
    liquidGlassBackdrop: LayerBackdrop? = null,
    liquidGlassFrozen: () -> Boolean = { false },
) {
    val presentationState = rememberPresentationState(player = player)
    var surfaceCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var videoTrackDisabled by remember(player) {
        mutableStateOf(
            value = player.trackSelectionParameters.disabledTrackTypes.contains(
                C.TRACK_TYPE_VIDEO,
            ),
        )
    }
    LaunchedEffect(player) {
        player.observeState(
            Player.EVENT_TRACKS_CHANGED,
            Player.EVENT_TRACK_SELECTION_PARAMETERS_CHANGED,
        ) { observedPlayer ->
            val disabledTypes = observedPlayer.trackSelectionParameters.disabledTrackTypes
            videoTrackDisabled = disabledTypes.contains(C.TRACK_TYPE_VIDEO)
        }.observe()
    }
    val videoModifier = Modifier
        .resizeWithContentScale(
            contentScale = videoZoomAndContentScaleState.videoContentScale
                .toContentScale(),
            sourceSizeDp = presentationState.videoSizeDp?.let { size ->
                size.copy(
                    width = with(LocalDensity.current) {
                        (
                            displayAspectRatio?.let {
                                size.height * it
                            } ?: size.width
                            ).toDp().value
                    },
                    height = with(LocalDensity.current) { size.height.toDp().value },
                )
            },
        )
        .graphicsLayer {
            scaleX = videoZoomAndContentScaleState.zoom
            scaleY = videoZoomAndContentScaleState.zoom
            translationX = videoZoomAndContentScaleState.offset.x
            translationY = videoZoomAndContentScaleState.offset.y
        }
    Box(modifier.fillMaxSize()) {
        Box(backdropModifier.fillMaxSize()) {
            if (videoVisible) {
                PlayerSurface(
                    player = player,
                    surfaceType = if (useTextureView) {
                        SURFACE_TYPE_TEXTURE_VIEW
                    } else {
                        SURFACE_TYPE_SURFACE_VIEW
                    },
                    modifier = videoModifier
                        .onGloballyPositioned {
                            surfaceCoordinates = it
                            val bounds = it.boundsInWindow()
                            val rect = Rect(
                                bounds.left.toInt(),
                                bounds.top.toInt(),
                                bounds.right.toInt(),
                                bounds.bottom.toInt(),
                            )
                            pictureInPictureState.setVideoViewRect(rect)
                        },
                )
            }

            if (!useTextureView && liquidGlassBackdrop != null) {
                SurfaceBackdropCaptureEffect(
                    backdrop = liquidGlassBackdrop,
                    player = player,
                    videoVisible = videoVisible,
                    controlsVisible = subtitleConfiguration.controlsVisible,
                    coverSurface = presentationState.coverSurface || videoTrackDisabled,
                    frozen = liquidGlassFrozen,
                    surfaceCoordinates = surfaceCoordinates,
                )
            }

            if (videoVisible && videoTrackDisabled) {
                ShutterView()
            }

            AnimatedVisibility(
                visible =
                    subtitleConfiguration.controlsVisible,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.3f)),
                )
            }
        }
        SubtitleView(
            bitmapModifier = videoModifier,
            cuesState = cuesState,
            positionState = subtitlePositionState,
            isInPictureInPictureMode = pictureInPictureState.isInPictureInPictureMode,
            configuration = subtitleConfiguration,
        )

        if (videoVisible && presentationState.coverSurface && !videoTrackDisabled) {
            ShutterView()
        }
    }
}
