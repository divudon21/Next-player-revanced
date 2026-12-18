package dev.anilbeesetti.nextplayer.feature.player.ui.controls

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.state.rememberProgressStateWithTickInterval
import dev.anilbeesetti.nextplayer.core.model.PlayerControlButton
import dev.anilbeesetti.nextplayer.core.model.VideoContentScale
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import dev.anilbeesetti.nextplayer.feature.player.state.rememberChaptersState
import dev.anilbeesetti.nextplayer.feature.player.ui.preview.rememberPreviewPlayer
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlayerControlsCustomLayoutTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun topViewFocusesFirstCustomButtonAndRemovesOmittedButtons() {
        val groupFocusRequester = FocusRequester()
        composeRule.setContent {
            NextPlayerTheme {
                ControlsTopView(
                    modifier = Modifier.focusRequester(focusRequester = groupFocusRequester),
                    title = "Video",
                    videoDecoderMode = null,
                    buttons = listOf(
                        PlayerControlButton.AUDIO,
                        PlayerControlButton.SUBTITLE,
                    ),
                )
            }
        }

        val audio = composeRule.onNodeWithContentDescription(
            composeRule.activity.getString(R.string.select_audio_track),
        )
        val decoderDescription = composeRule.activity.getString(R.string.select_decoders)
        composeRule.onAllNodesWithContentDescription(decoderDescription).assertCountEquals(0)
        composeRule.runOnIdle { groupFocusRequester.requestFocus() }
        audio.assertIsDisplayed()
        audio.assertIsFocused()
    }

    @Test
    fun topAndMiddleViewsHandleEmptyButtonListsWithoutFocusCrash() {
        val topFocusRequester = FocusRequester()
        val middleFocusRequester = FocusRequester()
        composeRule.setContent {
            NextPlayerTheme {
                ControlsTopView(
                    modifier = Modifier.focusRequester(focusRequester = topFocusRequester),
                    title = "Video",
                    videoDecoderMode = null,
                    buttons = emptyList(),
                )
                ControlsMiddleView(
                    modifier = Modifier.focusRequester(focusRequester = middleFocusRequester),
                    player = null,
                    buttons = emptyList(),
                )
            }
        }

        composeRule.runOnIdle {
            topFocusRequester.requestFocus()
            middleFocusRequester.requestFocus()
        }
    }

    @Test
    fun bottomViewRespectsCustomOrderAndRemovalOnWideLayout() {
        composeRule.setContent {
            NextPlayerTheme {
                val player = rememberPreviewPlayer()
                val progressState = rememberProgressStateWithTickInterval(player = player)
                ControlsBottomView(
                    modifier = Modifier.width(640.dp),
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
                    seekbarTopEndButtons = emptyList(),
                    buttons = listOf(
                        PlayerControlButton.PLAYBACK_SPEED,
                        PlayerControlButton.LOCK,
                    ),
                )
            }
        }

        val speedBounds = composeRule.onNodeWithContentDescription(
            composeRule.activity.getString(R.string.select_playback_speed),
        ).fetchSemanticsNode().boundsInRoot
        val lockBounds = composeRule.onNodeWithContentDescription(
            composeRule.activity.getString(R.string.controls_lock),
        ).fetchSemanticsNode().boundsInRoot
        val rotateDescription = composeRule.activity.getString(R.string.screen_rotation)

        composeRule.onAllNodesWithContentDescription(rotateDescription).assertCountEquals(0)
        assertTrue(speedBounds.left < lockBounds.left)
    }

    @Test
    @Config(qualifiers = "w800dp-h400dp-land")
    fun bottomViewRendersCustomSeekbarTopEndButtonsAboveSeekbarAndTriggersInfoCallback() {
        var infoClicked = false
        composeRule.setContent {
            NextPlayerTheme {
                val player = rememberPreviewPlayer()
                val progressState = rememberProgressStateWithTickInterval(player = player)
                ControlsBottomView(
                    modifier = Modifier.width(640.dp),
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
                    seekbarTopEndButtons = listOf(
                        PlayerControlButton.INFO,
                        PlayerControlButton.PLAYBACK_SPEED,
                    ),
                    buttons = listOf(PlayerControlButton.LOCK),
                    onInfoClick = { infoClicked = true },
                )
            }
        }

        val infoBounds = composeRule.onNodeWithContentDescription(
            composeRule.activity.getString(R.string.info),
        ).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val speedBounds = composeRule.onNodeWithContentDescription(
            composeRule.activity.getString(R.string.select_playback_speed),
        ).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val lockBounds = composeRule.onNodeWithContentDescription(
            composeRule.activity.getString(R.string.controls_lock),
        ).assertIsDisplayed().fetchSemanticsNode().boundsInRoot

        assertTrue(infoBounds.left < speedBounds.left)
        assertTrue(infoBounds.bottom < lockBounds.top)
        composeRule.onNodeWithContentDescription(
            composeRule.activity.getString(R.string.info),
        ).performClick()
        assertTrue(infoClicked)
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-port")
    fun bottomViewFoldsCustomSeekbarTopEndButtonsBelowSeekbarOnCompactWidth() {
        composeRule.setContent {
            NextPlayerTheme {
                val player = rememberPreviewPlayer()
                val progressState = rememberProgressStateWithTickInterval(player = player)
                ControlsBottomView(
                    modifier = Modifier.width(360.dp),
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
                    seekbarTopEndButtons = listOf(PlayerControlButton.INFO),
                    buttons = listOf(PlayerControlButton.LOCK),
                )
            }
        }

        val lockBounds = composeRule.onNodeWithContentDescription(
            composeRule.activity.getString(R.string.controls_lock),
        ).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val infoBounds = composeRule.onNodeWithContentDescription(
            composeRule.activity.getString(R.string.info),
        ).assertIsDisplayed().fetchSemanticsNode().boundsInRoot

        assertTrue(infoBounds.left >= lockBounds.right)
    }
}
