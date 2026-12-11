package dev.anilbeesetti.nextplayer.settings.screens.updates

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.anilbeesetti.nextplayer.core.model.AppUpdateRelease
import dev.anilbeesetti.nextplayer.core.model.AppVersion
import dev.anilbeesetti.nextplayer.core.model.InstalledAppVersion
import dev.anilbeesetti.nextplayer.core.model.UpdateCheckResult
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UpdatesPreferencesScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun clickingCheckForUpdatesExpandsInlineWithoutShowingAnyDialog() {
        val installed = InstalledAppVersion(
            versionName = "1.0.1-beta.1",
            versionCode = 2L,
        )
        val release = AppUpdateRelease(
            tagName = "v1.0.2-beta.1",
            name = "NextPlayer v1.0.2-beta.1",
            version = AppVersion.parse(raw = "v1.0.2-beta.1")!!,
            isPreRelease = true,
            releaseNotes = "DRM & inline update check",
            releaseUrl = "https://example.com/release",
            downloadUrl = "https://example.com/app.apk",
            publishedAt = "2026-12-04T00:00:00Z",
        )
        var toggleCalls = 0
        var expandedState by mutableStateOf(false)

        composeRule.setContent {
            NextPlayerTheme {
                UpdatesPreferencesScreenContent(
                    state = UpdatesPreferencesUiState(
                        installedVersion = installed,
                        isExpanded = expandedState,
                        checkResult = if (expandedState) {
                            UpdateCheckResult.UpdateAvailable(
                                installedVersion = installed,
                                release = release,
                            )
                        } else {
                            null
                        },
                    ),
                    onAction = { event ->
                        if (event == UpdatesPreferencesUiEvent.ToggleCheckUpdatesExpanded) {
                            toggleCalls++
                            expandedState = !expandedState
                        }
                    },
                )
            }
        }

        assertTrue(
            composeRule.onAllNodesWithText("DRM & inline update check")
                .fetchSemanticsNodes()
                .isEmpty(),
        )

        composeRule.onNodeWithText("Check for updates").performClick()
        composeRule.waitForIdle()

        assertEquals(
            1,
            toggleCalls,
        )
        composeRule.onNodeWithText("DRM & inline update check").assertIsDisplayed()
        composeRule.onNodeWithText("Download").assertIsDisplayed()
        assertTrue(
            composeRule.onAllNodes(isDialog())
                .fetchSemanticsNodes()
                .isEmpty(),
        )
    }
}
