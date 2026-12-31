package dev.anilbeesetti.nextplayer.settings.screens.player

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import dev.anilbeesetti.nextplayer.core.data.repository.fake.FakePreferencesRepository
import dev.anilbeesetti.nextplayer.core.model.PlayerControlButton
import dev.anilbeesetti.nextplayer.core.model.PlayerControlLayout
import dev.anilbeesetti.nextplayer.core.model.PlayerControlsStyle
import dev.anilbeesetti.nextplayer.core.model.PlayerLayoutRegion
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [36],
    qualifiers = "w800dp-h400dp-land",
)
class PlayerLayoutScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun fullscreenEditorSwapsRemovesShowsInOverlayTrayRestoresAndResets() {
        var navigatedUp = false
        val repository = FakePreferencesRepository()
        val viewModel = PlayerLayoutViewModel(
            preferencesRepository = repository,
            output = PlayerLayoutViewModel.Output(navigateUp = { navigatedUp = true }),
        )

        composeRule.setContent {
            NextPlayerTheme {
                PlayerLayoutScreen(viewModel = viewModel)
            }
        }

        val sampleTitle = composeRule.activity.getString(R.string.player_layout_sample_title)
        val audioLabel = composeRule.activity.getString(R.string.player_layout_button_audio)
        val lockLabel = composeRule.activity.getString(R.string.player_layout_button_lock)
        val removeAudioCd = composeRule.activity.getString(
            R.string.player_layout_remove_button_cd,
            audioLabel,
        )
        val addAudioCd = composeRule.activity.getString(
            R.string.player_layout_add_button_cd,
            audioLabel,
        )
        val resetLabel = composeRule.activity.getString(R.string.reset)
        val navigateUpCd = composeRule.activity.getString(R.string.navigate_up)

        composeRule.onNodeWithText(sampleTitle).assertIsDisplayed()
        composeRule.onNodeWithText("00:00 / 00:10").assertIsDisplayed()

        composeRule.onNodeWithContentDescription(audioLabel).performClick()
        composeRule.onNodeWithContentDescription(lockLabel).performClick()
        composeRule.waitForIdle()

        val prefsAfterSwap = repository.playerPreferences.value
        assertTrue(PlayerControlButton.LOCK in prefsAfterSwap.topControlButtons)
        assertTrue(PlayerControlButton.AUDIO in prefsAfterSwap.bottomControlButtons)

        composeRule.onNodeWithContentDescription(removeAudioCd).performClick()
        composeRule.waitForIdle()

        val prefsAfterRemove = repository.playerPreferences.value
        assertFalse(PlayerControlButton.AUDIO in prefsAfterRemove.bottomControlButtons)
        composeRule.onNodeWithContentDescription(addAudioCd)
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()

        val prefsAfterAdd = repository.playerPreferences.value
        assertTrue(PlayerControlButton.AUDIO in prefsAfterAdd.topControlButtons)

        composeRule.onNodeWithContentDescription(resetLabel).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(resetLabel).performClick()
        composeRule.waitForIdle()

        assertEquals(
            PlayerControlLayout.DEFAULT_TOP_BUTTONS,
            repository.playerPreferences.value.topControlButtons,
        )
        assertEquals(
            PlayerControlLayout.DEFAULT_BOTTOM_BUTTONS,
            repository.playerPreferences.value.bottomControlButtons,
        )

        composeRule.onNodeWithContentDescription(navigateUpCd).performClick()
        composeRule.waitForIdle()
        assertTrue(navigatedUp)
    }

    @Test
    fun draggingButtonToAnotherRegionMovesItDirectly() {
        val repository = FakePreferencesRepository()
        val viewModel = PlayerLayoutViewModel(
            preferencesRepository = repository,
            output = PlayerLayoutViewModel.Output(navigateUp = {}),
        )

        composeRule.setContent {
            NextPlayerTheme {
                PlayerLayoutScreen(viewModel = viewModel)
            }
        }

        val lockLabel = composeRule.activity.getString(R.string.player_layout_button_lock)
        val decoderLabel = composeRule.activity.getString(R.string.player_layout_button_decoder)

        val lockBounds = composeRule.onNodeWithContentDescription(lockLabel)
            .fetchSemanticsNode()
            .boundsInRoot
        val decoderBounds = composeRule.onNodeWithContentDescription(decoderLabel)
            .fetchSemanticsNode()
            .boundsInRoot

        composeRule.onNodeWithContentDescription(lockLabel).performTouchInput {
            swipe(
                start = center,
                end = Offset(
                    x = center.x + (decoderBounds.center.x - lockBounds.center.x),
                    y = center.y + (decoderBounds.center.y - lockBounds.center.y),
                ),
                durationMillis = 300L,
            )
        }
        composeRule.waitForIdle()

        assertTrue(PlayerControlButton.LOCK in repository.playerPreferences.value.topControlButtons)
        assertFalse(
            PlayerControlButton.LOCK in repository.playerPreferences.value.bottomControlButtons,
        )
    }

    @Test
    fun draggingInfoButtonAboveSeekbarEndPlacesItInSeekbarTopEndRegion() {
        val repository = FakePreferencesRepository()
        val viewModel = PlayerLayoutViewModel(
            preferencesRepository = repository,
            output = PlayerLayoutViewModel.Output(navigateUp = {}),
        )

        composeRule.setContent {
            NextPlayerTheme {
                PlayerLayoutScreen(viewModel = viewModel)
            }
        }

        val infoLabel = composeRule.activity.getString(R.string.player_layout_button_info)
        val speedLabel = composeRule.activity.getString(R.string.player_layout_button_speed)

        val infoBounds = composeRule.onNodeWithContentDescription(infoLabel)
            .fetchSemanticsNode()
            .boundsInRoot
        val speedBounds = composeRule.onNodeWithContentDescription(speedLabel)
            .fetchSemanticsNode()
            .boundsInRoot

        composeRule.onNodeWithContentDescription(infoLabel).performTouchInput {
            swipe(
                start = center,
                end = Offset(
                    x = center.x + (speedBounds.center.x - infoBounds.center.x),
                    y = center.y + (speedBounds.center.y - infoBounds.center.y),
                ),
                durationMillis = 300L,
            )
        }
        composeRule.waitForIdle()

        assertTrue(
            PlayerControlButton.INFO in
                repository.playerPreferences.value.seekbarTopEndControlButtons,
        )
        assertEquals(
            PlayerLayoutRegion.SEEKBAR_TOP_END,
            viewModel.state.value.layout.regionOf(PlayerControlButton.INFO),
        )
    }

    @Test
    fun expressiveControlsStylePreviewRendersAndSupportsButtonSwaps() = runTest {
        val repository = FakePreferencesRepository()
        repository.updatePlayerPreferences {
            it.copy(
                useMaterialYouControls = false,
                useMaterial3ExpressiveControls = true,
            )
        }
        val viewModel = PlayerLayoutViewModel(
            preferencesRepository = repository,
            output = PlayerLayoutViewModel.Output(navigateUp = {}),
        )

        composeRule.setContent {
            NextPlayerTheme {
                PlayerLayoutScreen(viewModel = viewModel)
            }
        }
        composeRule.waitForIdle()

        assertEquals(
            PlayerControlsStyle.MATERIAL_3_EXPRESSIVE,
            viewModel.state.value.controlsStyle,
        )

        val audioLabel = composeRule.activity.getString(R.string.player_layout_button_audio)
        val lockLabel = composeRule.activity.getString(R.string.player_layout_button_lock)

        composeRule.onNodeWithContentDescription(audioLabel).assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription(lockLabel).assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertTrue(PlayerControlButton.LOCK in repository.playerPreferences.value.topControlButtons)
        assertTrue(
            PlayerControlButton.AUDIO in repository.playerPreferences.value.bottomControlButtons,
        )
    }

    @Test
    fun cinemaControlsStylePreviewRendersAndSupportsButtonSwaps() = runTest {
        val repository = FakePreferencesRepository()
        repository.updatePlayerPreferences {
            it.copy(
                useMaterialYouControls = false,
                useMaterial3ExpressiveControls = false,
                useCinemaControls = true,
            )
        }
        val viewModel = PlayerLayoutViewModel(
            preferencesRepository = repository,
            output = PlayerLayoutViewModel.Output(navigateUp = {}),
        )

        composeRule.setContent {
            NextPlayerTheme {
                PlayerLayoutScreen(viewModel = viewModel)
            }
        }
        composeRule.waitForIdle()

        assertEquals(
            PlayerControlsStyle.CINEMA,
            viewModel.state.value.controlsStyle,
        )

        val audioLabel = composeRule.activity.getString(R.string.player_layout_button_audio)
        val lockLabel = composeRule.activity.getString(R.string.player_layout_button_lock)

        composeRule.onNodeWithContentDescription(audioLabel).assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription(lockLabel).assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertTrue(PlayerControlButton.LOCK in repository.playerPreferences.value.topControlButtons)
        assertTrue(
            PlayerControlButton.AUDIO in repository.playerPreferences.value.bottomControlButtons,
        )
    }
}
