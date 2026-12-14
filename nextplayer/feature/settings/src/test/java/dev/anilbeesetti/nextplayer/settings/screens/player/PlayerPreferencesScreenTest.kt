package dev.anilbeesetti.nextplayer.settings.screens.player

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.anilbeesetti.nextplayer.core.common.shizuku.ShizukuStatus
import dev.anilbeesetti.nextplayer.core.model.PlayerControlButton
import dev.anilbeesetti.nextplayer.core.model.PlayerControlLayout
import dev.anilbeesetti.nextplayer.core.model.PlayerPreferences
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import org.junit.Assert.assertEquals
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
class PlayerPreferencesScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun shizukuPermissionRowIsShownOnlyWhenUngrantedAndGatesTunneledPlayback() {
        var state by mutableStateOf(
            PlayerPreferencesUiState(
                preferences = PlayerPreferences(enableTunneledPlayback = true),
                shizukuStatus = ShizukuStatus(
                    isBinderAlive = true,
                    isPermissionGranted = false,
                ),
            ),
        )
        var requestedShizukuCount = 0
        var toggledTunneledCount = 0

        composeRule.setContent {
            NextPlayerTheme {
                PlayerPreferencesScreenContent(
                    state = state,
                    isShizukuInstalled = true,
                    onAction = { event ->
                        when (event) {
                            PlayerPreferencesUiEvent.RequestShizukuPermission ->
                                requestedShizukuCount++

                            PlayerPreferencesUiEvent.ToggleTunneledPlayback ->
                                toggledTunneledCount++

                            else -> Unit
                        }
                    },
                )
            }
        }

        val shizukuTitle = composeRule.activity.getString(R.string.shizuku_permission)
        val allowLabel = composeRule.activity.getString(R.string.shizuku_permission_allow)
        val tunneledTitle = composeRule.activity.getString(R.string.tunneled_playback)

        composeRule.onNodeWithText(shizukuTitle).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(allowLabel).assertIsDisplayed()
        composeRule.onNodeWithText(shizukuTitle).performClick()
        composeRule.waitForIdle()
        assertEquals(
            1,
            requestedShizukuCount,
        )

        val tunneledNode = composeRule.onNodeWithText(tunneledTitle).performScrollTo()
        tunneledNode.assertIsNotEnabled()
        tunneledNode.assertIsOff()
        tunneledNode.performClick()
        composeRule.waitForIdle()
        assertEquals(
            0,
            toggledTunneledCount,
        )

        state = state.copy(
            shizukuStatus = ShizukuStatus(
                isBinderAlive = true,
                isPermissionGranted = true,
            ),
        )
        composeRule.waitForIdle()

        composeRule.onNodeWithText(shizukuTitle).assertDoesNotExist()
        val enabledTunneledNode = composeRule.onNodeWithText(tunneledTitle).performScrollTo()
        enabledTunneledNode.assertIsEnabled()
        enabledTunneledNode.assertIsOn()
        enabledTunneledNode.performClick()
        composeRule.waitForIdle()
        assertEquals(
            1,
            toggledTunneledCount,
        )
    }

    @Test
    fun shizukuPermissionRowShowsOpenWhenServiceStoppedAndSetupWhenNotInstalled() {
        var isInstalled by mutableStateOf(true)

        composeRule.setContent {
            NextPlayerTheme {
                PlayerPreferencesScreenContent(
                    state = PlayerPreferencesUiState(
                        shizukuStatus = ShizukuStatus(
                            isBinderAlive = false,
                            isPermissionGranted = false,
                        ),
                    ),
                    isShizukuInstalled = isInstalled,
                    onAction = {},
                )
            }
        }

        val openLabel = composeRule.activity.getString(R.string.shizuku_permission_open)
        val setupLabel = composeRule.activity.getString(R.string.shizuku_permission_setup)

        composeRule.onNodeWithText(openLabel).performScrollTo().assertIsDisplayed()

        isInstalled = false
        composeRule.waitForIdle()

        composeRule.onNodeWithText(setupLabel).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun playerLayoutRowOpensEditorAndUpdatesSummaryWhenCustomized() {
        var openPlayerLayoutCount = 0
        var state by mutableStateOf(PlayerPreferencesUiState())

        composeRule.setContent {
            NextPlayerTheme {
                PlayerPreferencesScreenContent(
                    state = state,
                    isShizukuInstalled = true,
                    onAction = { event ->
                        if (event == PlayerPreferencesUiEvent.OpenPlayerLayout) {
                            openPlayerLayoutCount++
                        }
                    },
                )
            }
        }

        val title = composeRule.activity.getString(R.string.player_layout)
        val defaultDesc = composeRule.activity.getString(R.string.player_layout_desc)

        composeRule.onNodeWithText(title).assertIsDisplayed().performClick()
        composeRule.onNodeWithText(defaultDesc).assertIsDisplayed()
        assertEquals(
            1,
            openPlayerLayoutCount,
        )

        val customized = PlayerControlLayout.DEFAULT.removeButton(PlayerControlButton.AUDIO)
        state = state.copy(
            preferences = state.preferences.copy(
                topControlButtons = customized.topButtons,
                middleControlButtons = customized.middleButtons,
                bottomControlButtons = customized.bottomButtons,
            ),
        )
        composeRule.waitForIdle()

        val customDesc = composeRule.activity.getString(
            R.string.player_layout_summary,
            customized.allPlacedButtons.size,
            customized.removedButtons.size,
        )
        composeRule.onNodeWithText(customDesc).assertIsDisplayed()
    }
}
