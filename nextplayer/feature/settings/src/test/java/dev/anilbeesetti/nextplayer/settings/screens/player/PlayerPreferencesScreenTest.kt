package dev.anilbeesetti.nextplayer.settings.screens.player

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import dev.anilbeesetti.nextplayer.core.common.shizuku.ShizukuStatus
import dev.anilbeesetti.nextplayer.core.model.PlayerControlButton
import dev.anilbeesetti.nextplayer.core.model.PlayerControlLayout
import dev.anilbeesetti.nextplayer.core.model.PlayerControlsStyle
import dev.anilbeesetti.nextplayer.core.model.PlayerPreferences
import dev.anilbeesetti.nextplayer.core.model.Resume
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

    @Test
    fun resumePreferenceExpandsInlineAndUpdatesSelectionWithoutDialog() {
        var state by mutableStateOf(
            PlayerPreferencesUiState(
                preferences = PlayerPreferences(resume = Resume.YES),
            ),
        )
        var shownDialog: PlayerPreferenceDialog? = null

        composeRule.setContent {
            NextPlayerTheme {
                PlayerPreferencesScreenContent(
                    state = state,
                    isShizukuInstalled = true,
                    onAction = { event ->
                        when (event) {
                            is PlayerPreferencesUiEvent.UpdatePlaybackResume -> {
                                state = state.copy(
                                    preferences = state.preferences.copy(resume = event.resume),
                                )
                            }

                            is PlayerPreferencesUiEvent.ShowDialog -> {
                                shownDialog = event.value
                            }

                            else -> Unit
                        }
                    },
                )
            }
        }

        val resumeTitle = composeRule.activity.getString(R.string.resume)
        val yesLabel = composeRule.activity.getString(R.string.yes)
        val noLabel = composeRule.activity.getString(R.string.no)
        val resumeDesc = composeRule.activity.getString(R.string.resume_description)

        composeRule.onNodeWithText("$yesLabel · $resumeDesc").performScrollTo().assertIsDisplayed()
        composeRule.onNode(matcher = isToggleable() and hasText(yesLabel)).assertDoesNotExist()
        composeRule.onNode(matcher = isToggleable() and hasText(noLabel)).assertDoesNotExist()

        composeRule.onNodeWithText(resumeTitle).performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(
            null,
            shownDialog,
        )
        val yesToggle = composeRule.onNode(matcher = isToggleable() and hasText(yesLabel))
        val noToggle = composeRule.onNode(matcher = isToggleable() and hasText(noLabel))
        yesToggle.assertIsDisplayed().assertIsOn()
        noToggle.assertIsDisplayed().assertIsOff()

        noToggle.performClick()
        composeRule.waitForIdle()

        assertEquals(
            Resume.NO,
            state.preferences.resume,
        )
        noToggle.assertIsOn()
        yesToggle.assertIsOff()
        composeRule.onNodeWithText("$noLabel · $resumeDesc").assertIsDisplayed()

        composeRule.onNodeWithText(resumeTitle).performClick()
        composeRule.waitForIdle()

        composeRule.onNode(matcher = isToggleable() and hasText(yesLabel)).assertDoesNotExist()
    }

    @Test
    fun backBufferPreferenceAllowsCustomValueClampsToLimitAndResetsToDefault() {
        var state by mutableStateOf(
            PlayerPreferencesUiState(
                preferences = PlayerPreferences(backBufferDuration = 90),
            ),
        )

        composeRule.setContent {
            NextPlayerTheme {
                PlayerPreferencesScreenContent(
                    state = state,
                    isShizukuInstalled = true,
                    onAction = { event ->
                        when (event) {
                            is PlayerPreferencesUiEvent.ShowDialog -> {
                                state = state.copy(showDialog = event.value)
                            }

                            is PlayerPreferencesUiEvent.UpdateBackBufferDuration -> {
                                state = state.copy(
                                    preferences = state.preferences.copy(
                                        backBufferDuration = event.value,
                                    ),
                                )
                            }

                            else -> Unit
                        }
                    },
                )
            }
        }

        val title = composeRule.activity.getString(R.string.back_buffer)
        val resetRowCd = composeRule.activity.getString(R.string.reset_back_buffer)
        val resetDialogCd = composeRule.activity.getString(R.string.reset)
        val doneLabel = composeRule.activity.getString(R.string.done)
        val rangeError = composeRule.activity.getString(
            R.string.back_buffer_range_error,
            PlayerPreferences.MIN_BACK_BUFFER_DURATION,
            PlayerPreferences.MAX_BACK_BUFFER_DURATION,
        )
        val ninetySecondsText = composeRule.activity.getString(
            R.string.seconds,
            90,
        )
        val defaultSecondsText = composeRule.activity.getString(
            R.string.seconds,
            PlayerPreferences.DEFAULT_BACK_BUFFER_DURATION,
        )
        val offText = composeRule.activity.getString(R.string.off)

        composeRule.onNodeWithText(ninetySecondsText).performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithText(title).performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNode(hasSetTextAction()).performTextReplacement(text = "500")
        composeRule.waitForIdle()
        composeRule.onNodeWithText(rangeError).assertIsDisplayed()
        composeRule.onNodeWithText(doneLabel).assertIsNotEnabled()

        composeRule.onNodeWithContentDescription(label = resetDialogCd).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(doneLabel).assertIsEnabled()

        composeRule.onNode(hasSetTextAction()).performTextReplacement(text = "0")
        composeRule.waitForIdle()
        composeRule.onNodeWithText(doneLabel).assertIsEnabled().performClick()
        composeRule.waitForIdle()

        assertEquals(
            0,
            state.preferences.backBufferDuration,
        )
        composeRule.onNodeWithText(offText).performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithContentDescription(label = resetRowCd)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        assertEquals(
            PlayerPreferences.DEFAULT_BACK_BUFFER_DURATION,
            state.preferences.backBufferDuration,
        )
        composeRule.onNodeWithText(defaultSecondsText).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun playerAppearanceExpandsInlineAndSelectsStyleWithoutSwitches() {
        var state by mutableStateOf(PlayerPreferencesUiState())
        val dispatchedEvents = mutableListOf<PlayerPreferencesUiEvent>()

        composeRule.setContent {
            NextPlayerTheme {
                PlayerPreferencesScreenContent(
                    state = state,
                    isShizukuInstalled = false,
                    onAction = { event ->
                        dispatchedEvents += event
                        if (event is PlayerPreferencesUiEvent.UpdateControlsStyle) {
                            state = state.copy(
                                preferences = when (event.value) {
                                    PlayerControlsStyle.NORMAL -> state.preferences.copy(
                                        useMaterialYouControls = false,
                                        useMaterial3ExpressiveControls = false,
                                        useCinemaControls = false,
                                    )

                                    PlayerControlsStyle.MATERIAL_YOU -> state.preferences.copy(
                                        useMaterialYouControls = true,
                                        useMaterial3ExpressiveControls = false,
                                        useCinemaControls = false,
                                    )

                                    PlayerControlsStyle.MATERIAL_3_EXPRESSIVE ->
                                        state.preferences.copy(
                                            useMaterialYouControls = false,
                                            useMaterial3ExpressiveControls = true,
                                            useCinemaControls = false,
                                        )

                                    PlayerControlsStyle.CINEMA -> state.preferences.copy(
                                        useMaterialYouControls = false,
                                        useMaterial3ExpressiveControls = false,
                                        useCinemaControls = true,
                                    )
                                },
                            )
                        }
                    },
                )
            }
        }

        val appearanceTitle = composeRule.activity.getString(R.string.player_appearance)
        val defaultTitle = composeRule.activity.getString(R.string.default_name)
        val materialYouTitle = composeRule.activity.getString(R.string.material_you_controls)
        val expressiveTitle = composeRule.activity.getString(
            R.string.material_3_expressive_controls,
        )
        val cinemaTitle = composeRule.activity.getString(R.string.cinema_controls)
        val radioRoleMatcher = SemanticsMatcher.expectValue(
            SemanticsProperties.Role,
            Role.RadioButton,
        )

        composeRule.onNodeWithText(appearanceTitle).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(defaultTitle).assertIsDisplayed()
        composeRule.onNodeWithText(materialYouTitle).assertDoesNotExist()
        composeRule.onNodeWithText(expressiveTitle).assertDoesNotExist()
        composeRule.onNodeWithText(cinemaTitle).assertDoesNotExist()
        composeRule.onNode(matcher = isToggleable() and hasText(materialYouTitle))
            .assertDoesNotExist()
        composeRule.onNode(matcher = isToggleable() and hasText(expressiveTitle))
            .assertDoesNotExist()
        composeRule.onNode(matcher = isToggleable() and hasText(cinemaTitle))
            .assertDoesNotExist()

        composeRule.onNodeWithText(appearanceTitle).performClick()
        composeRule.waitForIdle()

        val defaultOption = composeRule.onNode(
            matcher = isSelectable() and radioRoleMatcher and hasText(defaultTitle),
        )
        val materialYouOption = composeRule.onNode(
            matcher = isSelectable() and radioRoleMatcher and hasText(materialYouTitle),
        )
        val expressiveOption = composeRule.onNode(
            matcher = isSelectable() and radioRoleMatcher and hasText(expressiveTitle),
        )
        val cinemaOption = composeRule.onNode(
            matcher = isSelectable() and radioRoleMatcher and hasText(cinemaTitle),
        )

        defaultOption.assertIsDisplayed().assertIsSelected()
        materialYouOption.assertIsDisplayed().assertIsNotSelected()
        expressiveOption.assertIsDisplayed().assertIsNotSelected()
        cinemaOption.assertIsDisplayed().assertIsNotSelected()

        cinemaOption.performClick()
        composeRule.waitForIdle()
        cinemaOption.assertIsSelected()
        defaultOption.assertIsNotSelected()
        materialYouOption.assertIsNotSelected()
        expressiveOption.assertIsNotSelected()

        expressiveOption.performClick()
        composeRule.waitForIdle()
        expressiveOption.assertIsSelected()
        defaultOption.assertIsNotSelected()
        materialYouOption.assertIsNotSelected()
        cinemaOption.assertIsNotSelected()

        materialYouOption.performClick()
        composeRule.waitForIdle()
        materialYouOption.assertIsSelected()
        expressiveOption.assertIsNotSelected()
        defaultOption.assertIsNotSelected()
        cinemaOption.assertIsNotSelected()

        defaultOption.performClick()
        composeRule.waitForIdle()
        defaultOption.assertIsSelected()
        materialYouOption.assertIsNotSelected()
        expressiveOption.assertIsNotSelected()
        cinemaOption.assertIsNotSelected()

        assertEquals(
            listOf(
                PlayerPreferencesUiEvent.UpdateControlsStyle(
                    value = PlayerControlsStyle.CINEMA,
                ),
                PlayerPreferencesUiEvent.UpdateControlsStyle(
                    value = PlayerControlsStyle.MATERIAL_3_EXPRESSIVE,
                ),
                PlayerPreferencesUiEvent.UpdateControlsStyle(
                    value = PlayerControlsStyle.MATERIAL_YOU,
                ),
                PlayerPreferencesUiEvent.UpdateControlsStyle(
                    value = PlayerControlsStyle.NORMAL,
                ),
            ),
            dispatchedEvents,
        )
    }

    @Test
    fun liquidGlassSwitchDefaultsOffAndDispatchesToggle() {
        var state by mutableStateOf(PlayerPreferencesUiState())
        val dispatchedEvents = mutableListOf<PlayerPreferencesUiEvent>()

        composeRule.setContent {
            NextPlayerTheme {
                PlayerPreferencesScreenContent(
                    state = state,
                    isShizukuInstalled = false,
                    onAction = { event ->
                        dispatchedEvents += event
                        if (event == PlayerPreferencesUiEvent.ToggleLiquidGlass) {
                            state = state.copy(
                                preferences = state.preferences.copy(
                                    liquidGlass = !state.preferences.liquidGlass,
                                ),
                            )
                        }
                    },
                )
            }
        }

        val liquidGlassTitle = composeRule.activity.getString(R.string.liquid_glass)
        val liquidGlassNode = composeRule.onNodeWithText(liquidGlassTitle).performScrollTo()

        liquidGlassNode.assertIsDisplayed().assertIsOff()

        liquidGlassNode.performClick()
        composeRule.waitForIdle()

        liquidGlassNode.assertIsOn()
        assertEquals(
            listOf(PlayerPreferencesUiEvent.ToggleLiquidGlass),
            dispatchedEvents,
        )
    }
}
