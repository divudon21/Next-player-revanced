package dev.anilbeesetti.nextplayer.feature.playlist.screens.list

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import dev.anilbeesetti.nextplayer.core.model.PlaylistSummary
import dev.anilbeesetti.nextplayer.core.model.PlaylistType
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.base.DataState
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
class PlaylistListScreenRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun m3uUrlDialogAllowsCreatingWithoutAndWithOptionalName() {
        val actions = mutableListOf<PlaylistUiAction>()

        composeRule.setContent {
            NextPlayerTheme {
                PlaylistListScreenContent(
                    state = PlaylistListUiState(
                        playlistsDataState = DataState.Success(value = emptyList()),
                        creationDialog = PlaylistCreationDialog.M3U_URL,
                    ),
                    onAction = actions::add,
                )
            }
        }

        val urlLabel = composeRule.activity.getString(R.string.playlist_url)
        val optionalNameLabel = composeRule.activity.getString(R.string.playlist_name_optional)
        val createLabel = composeRule.activity.getString(R.string.create)

        composeRule.onNodeWithText(text = urlLabel).assertIsDisplayed()
        composeRule.onNodeWithText(text = optionalNameLabel).assertIsDisplayed()
        composeRule.onNodeWithText(text = createLabel).assertIsNotEnabled()

        composeRule.onNodeWithText(text = urlLabel).performTextInput(
            text = "https://example.com/list.m3u",
        )
        composeRule.onNodeWithText(text = createLabel).assertIsEnabled()
        composeRule.onNodeWithText(text = createLabel).performClick()

        composeRule.onNodeWithText(text = optionalNameLabel).performTextInput(text = "Sports")
        composeRule.onNodeWithText(text = createLabel).performClick()

        assertEquals(
            listOf(
                PlaylistUiAction.CreateM3UUrl(
                    url = "https://example.com/list.m3u",
                    name = null,
                ),
                PlaylistUiAction.CreateM3UUrl(
                    url = "https://example.com/list.m3u",
                    name = "Sports",
                ),
            ),
            actions,
        )
    }

    @Test
    fun m3uUrlRenameDialogPreFillsNameAndUrlAndEmitsUpdateAction() {
        val playlist = PlaylistSummary(
            id = 5,
            name = "News Channels",
            type = PlaylistType.M3U_URL,
            itemCount = 4,
            lastRefreshedAt = 1_000L,
            source = "https://example.com/news.m3u",
        )
        val actions = mutableListOf<PlaylistUiAction>()

        composeRule.setContent {
            NextPlayerTheme {
                PlaylistListScreenContent(
                    state = PlaylistListUiState(
                        playlistsDataState = DataState.Success(value = listOf(element = playlist)),
                        showRenameDialogFor = playlist,
                    ),
                    onAction = actions::add,
                )
            }
        }

        val nameLabel = composeRule.activity.getString(R.string.playlist_name)
        val urlLabel = composeRule.activity.getString(R.string.playlist_url)
        val saveLabel = composeRule.activity.getString(R.string.save)

        composeRule.onNodeWithText(text = nameLabel).assertIsDisplayed()
        composeRule.onNodeWithText(text = urlLabel).assertIsDisplayed()
        composeRule.onNodeWithText(text = "https://example.com/news.m3u").assertIsDisplayed()

        composeRule.onNodeWithText(text = nameLabel).performTextReplacement(text = "Live TV")
        composeRule.onNodeWithText(text = urlLabel).performTextReplacement(
            text = "https://cdn.example.com/live.m3u",
        )
        composeRule.onNodeWithText(text = saveLabel).performClick()

        assertEquals(
            listOf(
                element = PlaylistUiAction.UpdateM3UUrl(
                    playlistId = 5,
                    name = "Live TV",
                    url = "https://cdn.example.com/live.m3u",
                ),
            ),
            actions,
        )
    }

    @Test
    fun localPlaylistMenuRenameShowsOnlyNameField() {
        val playlist = PlaylistSummary(
            id = 7,
            name = "Movies",
            type = PlaylistType.LOCAL,
            itemCount = 2,
            lastRefreshedAt = null,
        )
        val actions = mutableListOf<PlaylistUiAction>()

        composeRule.setContent {
            NextPlayerTheme {
                PlaylistListScreenContent(
                    state = PlaylistListUiState(
                        playlistsDataState = DataState.Success(value = listOf(element = playlist)),
                        showRenameDialogFor = playlist,
                    ),
                    onAction = actions::add,
                )
            }
        }

        val nameLabel = composeRule.activity.getString(R.string.playlist_name)
        val urlLabel = composeRule.activity.getString(R.string.playlist_url)
        val saveLabel = composeRule.activity.getString(R.string.save)
        val actionsDesc = composeRule.activity.getString(R.string.playlist_actions)

        composeRule.onNodeWithContentDescription(label = actionsDesc).assertIsDisplayed()
        composeRule.onNodeWithText(text = nameLabel).assertIsDisplayed()
        assertEquals(
            0,
            composeRule.onAllNodesWithText(text = urlLabel).fetchSemanticsNodes().size,
        )

        composeRule.onNodeWithText(text = nameLabel).performTextReplacement(text = "Favorites")
        composeRule.onNodeWithText(text = saveLabel).performClick()

        assertEquals(
            listOf(
                element = PlaylistUiAction.Rename(
                    playlistId = 7,
                    name = "Favorites",
                ),
            ),
            actions,
        )
    }
}
