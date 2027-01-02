package dev.anilbeesetti.nextplayer.settings.screens.appicon

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.anilbeesetti.nextplayer.core.model.AppIconStyle
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppIconPreferencesScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun rendersAvailableIconAndDispatchesSelection() {
        val selectedEvents = mutableListOf<AppIconStyle>()

        composeRule.setContent {
            NextPlayerTheme {
                AppIconPreferencesScreenContent(
                    state = AppIconPreferencesUiState(
                        selectedIcon = AppIconStyle.DEFAULT,
                        availableIcons = listOf(AppIconStyle.DEFAULT),
                    ),
                    onAction = { event ->
                        if (event is AppIconPreferencesUiEvent.SelectAppIcon) {
                            selectedEvents.add(event.style)
                        }
                    },
                )
            }
        }

        val appIconTitle = composeRule.activity.getString(R.string.app_icon)
        val availableHeader = composeRule.activity.getString(R.string.app_icon_available)
        val defaultDesc = composeRule.activity.getString(R.string.app_icon_default_desc)
        val activeLabel = composeRule.activity.getString(R.string.app_icon_active)

        composeRule.onNodeWithText(text = appIconTitle).assertIsDisplayed()
        composeRule.onNodeWithText(text = availableHeader).assertIsDisplayed()
        composeRule.onNodeWithText(text = activeLabel).assertIsDisplayed()
        assertEquals(
            2,
            composeRule.onAllNodesWithText(
                text = composeRule.activity.getString(R.string.app_icon_default),
            ).fetchSemanticsNodes().size,
        )

        composeRule.onNodeWithText(text = defaultDesc).performClick()
        composeRule.waitForIdle()

        assertEquals(
            listOf(AppIconStyle.DEFAULT),
            selectedEvents,
        )
    }
}
