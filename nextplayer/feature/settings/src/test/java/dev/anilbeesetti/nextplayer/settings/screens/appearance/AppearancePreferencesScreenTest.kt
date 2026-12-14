package dev.anilbeesetti.nextplayer.settings.screens.appearance

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.anilbeesetti.nextplayer.core.model.AppThemeColor
import dev.anilbeesetti.nextplayer.core.model.ApplicationPreferences
import dev.anilbeesetti.nextplayer.core.model.DisplayRefreshRate
import dev.anilbeesetti.nextplayer.core.model.ThemeConfig
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.display.DisplayRefreshRateCapabilities
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [36],
    qualifiers = "w362dp-h800dp-port",
)
class AppearancePreferencesScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun allEighteenAppColorButtonsMatchFreshMintSizeAndSelectColor() {
        var preferences by mutableStateOf(ApplicationPreferences())

        composeRule.setContent {
            NextPlayerTheme {
                AppearancePreferencesScreenContent(
                    state = AppearancePreferencesUiState(preferences = preferences),
                    onAction = { event ->
                        if (event is AppearancePreferencesEvent.UpdateAppThemeColor) {
                            preferences = preferences.copy(appThemeColor = event.appThemeColor)
                        }
                    },
                )
            }
        }

        val appColorLabel = composeRule.activity.getString(R.string.app_color)
        composeRule.onNodeWithText(appColorLabel).performClick()
        composeRule.waitForIdle()

        val colorLabels = mapOf(
            AppThemeColor.TEAL to composeRule.activity.getString(R.string.color_teal),
            AppThemeColor.CRIMSON to composeRule.activity.getString(R.string.color_crimson),
            AppThemeColor.OCEAN_BLUE to composeRule.activity.getString(R.string.color_ocean_blue),
            AppThemeColor.EMERALD_GREEN to
                composeRule.activity.getString(R.string.color_emerald_green),
            AppThemeColor.VIOLET to composeRule.activity.getString(R.string.color_violet),
            AppThemeColor.SUNSET_ORANGE to
                composeRule.activity.getString(R.string.color_sunset_orange),
            AppThemeColor.AMBER_GOLD to composeRule.activity.getString(R.string.color_amber_gold),
            AppThemeColor.ROSE_PINK to composeRule.activity.getString(R.string.color_rose_pink),
            AppThemeColor.CYAN to composeRule.activity.getString(R.string.color_cyan),
            AppThemeColor.INDIGO to composeRule.activity.getString(R.string.color_indigo),
            AppThemeColor.LIME to composeRule.activity.getString(R.string.color_lime),
            AppThemeColor.SAKURA to composeRule.activity.getString(R.string.color_sakura),
            AppThemeColor.COBALT to composeRule.activity.getString(R.string.color_cobalt),
            AppThemeColor.MINT to composeRule.activity.getString(R.string.color_mint),
            AppThemeColor.LAVENDER to composeRule.activity.getString(R.string.color_lavender),
            AppThemeColor.CORAL to composeRule.activity.getString(R.string.color_coral),
            AppThemeColor.FOREST to composeRule.activity.getString(R.string.color_forest),
            AppThemeColor.BRONZE to composeRule.activity.getString(R.string.color_bronze),
        )

        val toggleableMatcher = SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState)
        val mintLabel = colorLabels.getValue(AppThemeColor.MINT)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(toggleableMatcher and hasText(mintLabel))
                .fetchSemanticsNodes()
                .size == 1
        }
        val mintNode = composeRule.onNode(toggleableMatcher and hasText(mintLabel))
            .performScrollTo()
            .assertIsDisplayed()
        val mintSize = mintNode.fetchSemanticsNode().size

        colorLabels.forEach { (color, label) ->
            val node = composeRule.onNode(toggleableMatcher and hasText(label))
                .performScrollTo()
                .assertIsDisplayed()
            val nodeSize = node.fetchSemanticsNode().size
            assertTrue(
                "Width mismatch for $color ($label): ${nodeSize.width} vs ${mintSize.width}",
                abs(mintSize.width - nodeSize.width) <= 1,
            )
            assertEquals(
                "Height mismatch for $color ($label)",
                mintSize.height,
                nodeSize.height,
            )
        }

        val indigoLabel = colorLabels.getValue(AppThemeColor.INDIGO)
        composeRule.onNode(toggleableMatcher and hasText(indigoLabel))
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(
            AppThemeColor.INDIGO,
            preferences.appThemeColor,
        )
    }

    @Test
    fun highContrastDarkThemeToggleIsDisabledInLightModeAndEnabledInDarkMode() {
        var preferences by mutableStateOf(
            ApplicationPreferences(
                themeConfig = ThemeConfig.OFF,
                useHighContrastDarkTheme = true,
            ),
        )
        var toggleCount = 0

        composeRule.setContent {
            NextPlayerTheme {
                AppearancePreferencesScreenContent(
                    state = AppearancePreferencesUiState(preferences = preferences),
                    onAction = { event ->
                        if (event is AppearancePreferencesEvent.ToggleUseHighContrastDarkTheme) {
                            toggleCount++
                            preferences = preferences.copy(
                                useHighContrastDarkTheme = !preferences.useHighContrastDarkTheme,
                            )
                        }
                    },
                )
            }
        }

        val highContrastLabel =
            composeRule.activity.getString(R.string.high_contrast_dark_theme)
        val highContrastNode = composeRule.onNodeWithText(highContrastLabel).performScrollTo()
        highContrastNode.assertIsNotEnabled()
        highContrastNode.assertIsOn()
        highContrastNode.performClick()
        composeRule.waitForIdle()
        assertEquals(
            0,
            toggleCount,
        )

        preferences = preferences.copy(themeConfig = ThemeConfig.ON)
        composeRule.waitForIdle()
        highContrastNode.assertIsEnabled()
        highContrastNode.performClick()
        composeRule.waitForIdle()
        assertEquals(
            1,
            toggleCount,
        )
    }

    @Test
    fun selectingUnsupportedRefreshRateOnSixtyHzDeviceShowsDeviceNotSupported() {
        var state by mutableStateOf(
            AppearancePreferencesUiState(
                preferences = ApplicationPreferences(),
                refreshRateCapabilities = DisplayRefreshRateCapabilities(
                    maxSupportedHz = 60,
                    currentRefreshRateHz = 60,
                    supportedRates = setOf(
                        DisplayRefreshRate.AUTO,
                        DisplayRefreshRate.HZ_60,
                    ),
                ),
            ),
        )

        composeRule.setContent {
            NextPlayerTheme {
                AppearancePreferencesScreenContent(
                    state = state,
                    onAction = { event ->
                        if (event is AppearancePreferencesEvent.UpdateDisplayRefreshRate) {
                            val requested = event.refreshRate
                            state = if (requested in state.refreshRateCapabilities.supportedRates) {
                                state.copy(
                                    preferences = state.preferences.copy(
                                        displayRefreshRate = requested,
                                    ),
                                    unsupportedRefreshRate = null,
                                )
                            } else {
                                state.copy(unsupportedRefreshRate = requested)
                            }
                        }
                    },
                )
            }
        }

        val toggleableMatcher = SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState)
        val autoLabel = composeRule.activity.getString(R.string.refresh_rate_auto)
        val hz60Label = composeRule.activity.getString(
            R.string.refresh_rate_hz,
            60,
        )
        val hz120Label = composeRule.activity.getString(
            R.string.refresh_rate_hz,
            120,
        )
        val expectedUnsupportedText = composeRule.activity.getString(
            R.string.refresh_rate_not_supported,
            120,
            60,
        )

        composeRule.onNode(toggleableMatcher and hasText(autoLabel))
            .performScrollTo()
            .assertIsOn()
        composeRule.onNode(toggleableMatcher and hasText(hz120Label))
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        assertEquals(
            DisplayRefreshRate.AUTO,
            state.preferences.displayRefreshRate,
        )
        composeRule.onNode(toggleableMatcher and hasText(autoLabel)).assertIsOn()
        composeRule.onNode(toggleableMatcher and hasText(hz120Label)).assertIsOff()
        composeRule.onNodeWithText(expectedUnsupportedText)
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNode(toggleableMatcher and hasText(hz60Label))
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        assertEquals(
            DisplayRefreshRate.HZ_60,
            state.preferences.displayRefreshRate,
        )
        composeRule.onNode(toggleableMatcher and hasText(hz60Label)).assertIsOn()
        composeRule.onNodeWithText(expectedUnsupportedText).assertDoesNotExist()
    }

    @Test
    fun selectingSupportedHighRefreshRateUpdatesPreference() {
        var state by mutableStateOf(
            AppearancePreferencesUiState(
                preferences = ApplicationPreferences(),
                refreshRateCapabilities = DisplayRefreshRateCapabilities(
                    maxSupportedHz = 144,
                    currentRefreshRateHz = 120,
                    supportedRates = DisplayRefreshRate.entries.toSet(),
                ),
            ),
        )

        composeRule.setContent {
            NextPlayerTheme {
                AppearancePreferencesScreenContent(
                    state = state,
                    onAction = { event ->
                        if (event is AppearancePreferencesEvent.UpdateDisplayRefreshRate) {
                            state = state.copy(
                                preferences = state.preferences.copy(
                                    displayRefreshRate = event.refreshRate,
                                ),
                                unsupportedRefreshRate = null,
                            )
                        }
                    },
                )
            }
        }

        val toggleableMatcher = SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState)
        val hz144Label = composeRule.activity.getString(
            R.string.refresh_rate_hz,
            144,
        )

        composeRule.onNode(toggleableMatcher and hasText(hz144Label))
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        assertEquals(
            DisplayRefreshRate.HZ_144,
            state.preferences.displayRefreshRate,
        )
        composeRule.onNode(toggleableMatcher and hasText(hz144Label)).assertIsOn()
    }
}
