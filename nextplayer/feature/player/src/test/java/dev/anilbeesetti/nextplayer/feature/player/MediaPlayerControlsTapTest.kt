package dev.anilbeesetti.nextplayer.feature.player

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dev.anilbeesetti.nextplayer.core.model.ControlButtonsPosition
import dev.anilbeesetti.nextplayer.core.model.DoubleTapGesture
import dev.anilbeesetti.nextplayer.core.model.PlayerControlsStyle
import dev.anilbeesetti.nextplayer.core.model.PlayerPreferences
import dev.anilbeesetti.nextplayer.core.model.VideoContentScale
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import dev.anilbeesetti.nextplayer.feature.player.state.ControlsVisibilityState
import dev.anilbeesetti.nextplayer.feature.player.state.rememberControlsVisibilityState
import dev.anilbeesetti.nextplayer.feature.player.state.rememberSeekGestureState
import dev.anilbeesetti.nextplayer.feature.player.state.rememberTapGestureState
import dev.anilbeesetti.nextplayer.feature.player.state.rememberVideoZoomAndContentScaleState
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [36],
    qualifiers = "w800dp-h400dp-land",
)
class MediaPlayerControlsTapTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun tappingEmptyAreasAcrossScreenHidesControlsInAllStyles() {
        val player = composeRule.runOnIdle { TestPlayer() }
        var style by mutableStateOf(value = PlayerControlsStyle.NORMAL)
        var buttonsPosition by mutableStateOf(value = ControlButtonsPosition.LEFT)
        lateinit var visibilityState: ControlsVisibilityState

        try {
            composeRule.setContent {
                val preferences = PlayerPreferences(
                    useMaterialYouControls = style == PlayerControlsStyle.MATERIAL_YOU,
                    useMaterial3ExpressiveControls =
                        style == PlayerControlsStyle.MATERIAL_3_EXPRESSIVE,
                    useCinemaControls = style == PlayerControlsStyle.CINEMA,
                    controlButtonsPosition = buttonsPosition,
                )
                val controlsVisibilityState = rememberControlsVisibilityState(
                    player = player,
                    hideAfter = 4.seconds,
                )
                visibilityState = controlsVisibilityState
                val tapGestureState = rememberTapGestureState(
                    player = player,
                    doubleTapGesture = DoubleTapGesture.FAST_FORWARD_AND_REWIND,
                    seekIncrementMillis = 10_000L,
                    useLongPressGesture = true,
                    longPressSpeed = 2.0f,
                )
                val seekGestureState = rememberSeekGestureState(
                    player = player,
                    sensitivity = 0.5f,
                    enableSeekGesture = true,
                )
                val videoZoomState = rememberVideoZoomAndContentScaleState(
                    player = player,
                    initialContentScale = VideoContentScale.BEST_FIT,
                    enableZoomGesture = true,
                    enablePanGesture = true,
                )
                NextPlayerTheme(darkTheme = true) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onTap = {
                                            controlsVisibilityState.toggleControlsVisibility()
                                        },
                                        onDoubleTap = {},
                                    )
                                },
                        )
                        MediaPlayerControls(
                            player = player,
                            state = PlayerUiState(playerPreferences = preferences),
                            onAction = {},
                            controlsVisibilityState = controlsVisibilityState,
                            tapGestureState = tapGestureState,
                            seekGestureState = seekGestureState,
                            videoZoomAndContentScaleState = videoZoomState,
                            isPipSupported = true,
                            onPictureInPictureClick = {},
                        )
                    }
                }
            }

            val playPauseCd = composeRule.activity.getString(R.string.play_pause)
            val speedCd = composeRule.activity.getString(R.string.select_playback_speed)
            val audioCd = composeRule.activity.getString(R.string.select_audio_track)
            val infoCd = composeRule.activity.getString(R.string.info)

            for (currentStyle in PlayerControlsStyle.entries) {
                composeRule.runOnIdle {
                    style = currentStyle
                    buttonsPosition = ControlButtonsPosition.LEFT
                    visibilityState.showControls()
                }
                composeRule.waitForIdle()

                val rootBounds = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
                val playPauseBounds = composeRule.onNodeWithContentDescription(playPauseCd)
                    .assertIsDisplayed()
                    .fetchSemanticsNode()
                    .boundsInRoot
                val speedBounds = composeRule.onNodeWithContentDescription(speedCd)
                    .assertIsDisplayed()
                    .fetchSemanticsNode()
                    .boundsInRoot
                val audioBounds = composeRule.onNodeWithContentDescription(audioCd)
                    .assertIsDisplayed()
                    .fetchSemanticsNode()
                    .boundsInRoot
                val infoBounds = composeRule.onNodeWithContentDescription(infoCd)
                    .assertIsDisplayed()
                    .fetchSemanticsNode()
                    .boundsInRoot

                val tapPoints = listOf(
                    Offset(
                        x = rootBounds.width * 0.12f,
                        y = playPauseBounds.center.y,
                    ),
                    Offset(
                        x = rootBounds.width * 0.88f,
                        y = playPauseBounds.center.y,
                    ),
                    Offset(
                        x = rootBounds.width * 0.50f,
                        y = speedBounds.center.y,
                    ),
                    Offset(
                        x = rootBounds.width * 0.88f,
                        y = infoBounds.center.y,
                    ),
                    Offset(
                        x = rootBounds.width * 0.15f,
                        y = rootBounds.height * 0.28f,
                    ),
                    Offset(
                        x = rootBounds.width * 0.85f,
                        y = rootBounds.height * 0.28f,
                    ),
                    Offset(
                        x = rootBounds.width * 0.15f,
                        y = rootBounds.height * 0.60f,
                    ),
                    Offset(
                        x = rootBounds.width * 0.85f,
                        y = rootBounds.height * 0.60f,
                    ),
                    Offset(
                        x = rootBounds.width * 0.35f,
                        y = audioBounds.center.y,
                    ),
                )

                tapPoints.forEach { tapPoint ->
                    composeRule.runOnIdle { visibilityState.showControls() }
                    composeRule.waitForIdle()
                    assertTrue(visibilityState.controlsVisible)

                    composeRule.onRoot().performTouchInput { click(position = tapPoint) }
                    composeRule.mainClock.advanceTimeBy(milliseconds = 500L)
                    composeRule.waitForIdle()
                    assertFalse(
                        "Expected controls to hide for $currentStyle at $tapPoint",
                        visibilityState.controlsVisible,
                    )

                    composeRule.onRoot().performTouchInput { click(position = tapPoint) }
                    composeRule.mainClock.advanceTimeBy(milliseconds = 500L)
                    composeRule.waitForIdle()
                    assertTrue(
                        "Expected controls to show for $currentStyle at $tapPoint",
                        visibilityState.controlsVisible,
                    )
                }

                composeRule.runOnIdle {
                    buttonsPosition = ControlButtonsPosition.RIGHT
                    visibilityState.showControls()
                }
                composeRule.waitForIdle()
                val bottomLeftEmpty = Offset(
                    x = rootBounds.width * 0.12f,
                    y = infoBounds.center.y,
                )
                composeRule.onRoot().performTouchInput { click(position = bottomLeftEmpty) }
                composeRule.mainClock.advanceTimeBy(milliseconds = 500L)
                composeRule.waitForIdle()
                assertFalse(
                    "Expected bottom-left tap to hide controls for $currentStyle",
                    visibilityState.controlsVisible,
                )
            }
        } finally {
            composeRule.runOnIdle { player.release() }
        }
    }

    @Test
    fun tappingButtonsInExpressiveStyleInvokesButtonsWithoutHidingControls() {
        val player = composeRule.runOnIdle { TestPlayer() }
        lateinit var visibilityState: ControlsVisibilityState

        try {
            composeRule.setContent {
                val preferences = PlayerPreferences(
                    useMaterialYouControls = false,
                    useMaterial3ExpressiveControls = true,
                )
                val controlsVisibilityState = rememberControlsVisibilityState(
                    player = player,
                    hideAfter = 4.seconds,
                )
                visibilityState = controlsVisibilityState
                val tapGestureState = rememberTapGestureState(
                    player = player,
                    doubleTapGesture = DoubleTapGesture.FAST_FORWARD_AND_REWIND,
                    seekIncrementMillis = 10_000L,
                    useLongPressGesture = true,
                    longPressSpeed = 2.0f,
                )
                val seekGestureState = rememberSeekGestureState(
                    player = player,
                    sensitivity = 0.5f,
                    enableSeekGesture = true,
                )
                val videoZoomState = rememberVideoZoomAndContentScaleState(
                    player = player,
                    initialContentScale = VideoContentScale.BEST_FIT,
                    enableZoomGesture = true,
                    enablePanGesture = true,
                )
                NextPlayerTheme(darkTheme = true) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onTap = {
                                            controlsVisibilityState.toggleControlsVisibility()
                                        },
                                        onDoubleTap = {},
                                    )
                                },
                        )
                        MediaPlayerControls(
                            player = player,
                            state = PlayerUiState(playerPreferences = preferences),
                            onAction = {},
                            controlsVisibilityState = controlsVisibilityState,
                            tapGestureState = tapGestureState,
                            seekGestureState = seekGestureState,
                            videoZoomAndContentScaleState = videoZoomState,
                            isPipSupported = true,
                            onPictureInPictureClick = {},
                        )
                    }
                }
            }

            val playPauseCd = composeRule.activity.getString(R.string.play_pause)
            val nextCd = composeRule.activity.getString(R.string.player_controls_next)
            val previousCd = composeRule.activity.getString(R.string.player_controls_previous)

            composeRule.onNodeWithContentDescription(playPauseCd).performClick()
            composeRule.mainClock.advanceTimeBy(milliseconds = 500L)
            composeRule.waitForIdle()
            assertTrue(player.playWhenReady)
            assertTrue(visibilityState.controlsVisible)

            composeRule.onNodeWithContentDescription(nextCd).performClick()
            composeRule.mainClock.advanceTimeBy(milliseconds = 500L)
            composeRule.waitForIdle()
            assertEquals(
                2,
                player.currentMediaItemIndex,
            )
            assertTrue(visibilityState.controlsVisible)

            composeRule.onNodeWithContentDescription(previousCd).performClick()
            composeRule.mainClock.advanceTimeBy(milliseconds = 500L)
            composeRule.waitForIdle()
            assertEquals(
                1,
                player.currentMediaItemIndex,
            )
            assertTrue(visibilityState.controlsVisible)
        } finally {
            composeRule.runOnIdle { player.release() }
        }
    }

    @Test
    fun tappingButtonsInCinemaStyleInvokesButtonsWithoutHidingControls() {
        val player = composeRule.runOnIdle { TestPlayer() }
        lateinit var visibilityState: ControlsVisibilityState

        try {
            composeRule.setContent {
                val preferences = PlayerPreferences(
                    useMaterialYouControls = false,
                    useMaterial3ExpressiveControls = false,
                    useCinemaControls = true,
                )
                val controlsVisibilityState = rememberControlsVisibilityState(
                    player = player,
                    hideAfter = 4.seconds,
                )
                visibilityState = controlsVisibilityState
                val tapGestureState = rememberTapGestureState(
                    player = player,
                    doubleTapGesture = DoubleTapGesture.FAST_FORWARD_AND_REWIND,
                    seekIncrementMillis = 10_000L,
                    useLongPressGesture = true,
                    longPressSpeed = 2.0f,
                )
                val seekGestureState = rememberSeekGestureState(
                    player = player,
                    sensitivity = 0.5f,
                    enableSeekGesture = true,
                )
                val videoZoomState = rememberVideoZoomAndContentScaleState(
                    player = player,
                    initialContentScale = VideoContentScale.BEST_FIT,
                    enableZoomGesture = true,
                    enablePanGesture = true,
                )
                NextPlayerTheme(darkTheme = true) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onTap = {
                                            controlsVisibilityState.toggleControlsVisibility()
                                        },
                                        onDoubleTap = {},
                                    )
                                },
                        )
                        MediaPlayerControls(
                            player = player,
                            state = PlayerUiState(playerPreferences = preferences),
                            onAction = {},
                            controlsVisibilityState = controlsVisibilityState,
                            tapGestureState = tapGestureState,
                            seekGestureState = seekGestureState,
                            videoZoomAndContentScaleState = videoZoomState,
                            isPipSupported = true,
                            onPictureInPictureClick = {},
                        )
                    }
                }
            }

            val playPauseCd = composeRule.activity.getString(R.string.play_pause)
            val nextCd = composeRule.activity.getString(R.string.player_controls_next)
            val previousCd = composeRule.activity.getString(R.string.player_controls_previous)

            composeRule.onNodeWithContentDescription(playPauseCd).performClick()
            composeRule.mainClock.advanceTimeBy(milliseconds = 500L)
            composeRule.waitForIdle()
            assertTrue(player.playWhenReady)
            assertTrue(visibilityState.controlsVisible)

            composeRule.onNodeWithContentDescription(nextCd).performClick()
            composeRule.mainClock.advanceTimeBy(milliseconds = 500L)
            composeRule.waitForIdle()
            assertEquals(
                2,
                player.currentMediaItemIndex,
            )
            assertTrue(visibilityState.controlsVisible)

            composeRule.onNodeWithContentDescription(previousCd).performClick()
            composeRule.mainClock.advanceTimeBy(milliseconds = 500L)
            composeRule.waitForIdle()
            assertEquals(
                1,
                player.currentMediaItemIndex,
            )
            assertTrue(visibilityState.controlsVisible)
        } finally {
            composeRule.runOnIdle { player.release() }
        }
    }

    private class TestPlayer : SimpleBasePlayer(Looper.getMainLooper()) {
        private var state = State.Builder()
            .setAvailableCommands(
                Player.Commands.Builder()
                    .addAll(
                        Player.COMMAND_GET_TIMELINE,
                        Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                        Player.COMMAND_GET_METADATA,
                        Player.COMMAND_PLAY_PAUSE,
                        Player.COMMAND_SEEK_TO_NEXT,
                        Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                        Player.COMMAND_SEEK_TO_PREVIOUS,
                        Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                    )
                    .build(),
            )
            .setPlaylist(
                List(size = 3) { index ->
                    MediaItemData.Builder(index)
                        .setMediaItem(
                            MediaItem.Builder()
                                .setMediaId("item-$index")
                                .setMediaMetadata(
                                    MediaMetadata.Builder().setTitle("Sample video").build(),
                                )
                                .build(),
                        )
                        .setDurationUs(120_000_000)
                        .build()
                },
            )
            .setCurrentMediaItemIndex(1)
            .setContentPositionMs(30_000)
            .setPlaybackState(Player.STATE_READY)
            .build()

        override fun getState(): State = state

        override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
            state = state.buildUpon().setPlayWhenReady(
                playWhenReady,
                Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST,
            ).build()
            return Futures.immediateVoidFuture()
        }

        override fun handleSeek(
            mediaItemIndex: Int,
            positionMs: Long,
            seekCommand: Int,
        ): ListenableFuture<*> {
            state = state.buildUpon()
                .setCurrentMediaItemIndex(mediaItemIndex)
                .setContentPositionMs(0)
                .build()
            return Futures.immediateVoidFuture()
        }
    }
}
