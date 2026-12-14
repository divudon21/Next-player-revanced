package dev.anilbeesetti.nextplayer.settings.screens.player

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.anilbeesetti.nextplayer.core.data.repository.fake.FakePreferencesRepository
import dev.anilbeesetti.nextplayer.core.model.PlayerControlButton
import dev.anilbeesetti.nextplayer.core.model.PlayerControlLayout
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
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
    qualifiers = "w400dp-h900dp-port",
)
class PlayerLayoutScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun tapButtonsToSwapAndRemoveWithTopRightBadgeThenAddBackAndReset() {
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

        composeRule.onNodeWithText(audioLabel).performScrollTo().performClick()
        composeRule.onNodeWithText(lockLabel).performScrollTo().performClick()
        composeRule.waitForIdle()

        val prefsAfterSwap = repository.playerPreferences.value
        assertTrue(PlayerControlButton.LOCK in prefsAfterSwap.topControlButtons)
        assertTrue(PlayerControlButton.AUDIO in prefsAfterSwap.bottomControlButtons)

        composeRule.onNodeWithContentDescription(removeAudioCd).performScrollTo().performClick()
        composeRule.waitForIdle()

        val prefsAfterRemove = repository.playerPreferences.value
        assertFalse(PlayerControlButton.AUDIO in prefsAfterRemove.bottomControlButtons)
        composeRule.onNodeWithContentDescription(addAudioCd)
            .performScrollTo()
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
    }
}
