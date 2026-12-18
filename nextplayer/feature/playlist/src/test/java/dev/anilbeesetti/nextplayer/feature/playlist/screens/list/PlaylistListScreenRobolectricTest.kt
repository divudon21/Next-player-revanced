package dev.anilbeesetti.nextplayer.feature.playlist.screens.list

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import dev.anilbeesetti.nextplayer.core.model.PlaylistSummary
import dev.anilbeesetti.nextplayer.core.model.PlaylistType
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.base.DataState
import dev.anilbeesetti.nextplayer.core.ui.components.LocalTopLevelBottomBarVisibleSetter
import dev.anilbeesetti.nextplayer.core.ui.components.LocalTopLevelFabSetter
import dev.anilbeesetti.nextplayer.core.ui.components.TopLevelFabKey
import dev.anilbeesetti.nextplayer.core.ui.components.TopLevelFabState
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    @Test
    fun longPressOnAnyPlaylistEntersReorderModeWhenMultipleExist() {
        val playlists = listOf(
            PlaylistSummary(
                id = 1,
                name = "Movies",
                type = PlaylistType.LOCAL,
                itemCount = 2,
                lastRefreshedAt = null,
            ),
            PlaylistSummary(
                id = 2,
                name = "Sports",
                type = PlaylistType.M3U_URL,
                itemCount = 5,
                lastRefreshedAt = 1_000L,
                source = "https://example.com/sports.m3u",
            ),
        )
        val actions = mutableListOf<PlaylistUiAction>()

        composeRule.setContent {
            NextPlayerTheme {
                PlaylistListScreenContent(
                    state = PlaylistListUiState(
                        playlistsDataState = DataState.Success(value = playlists),
                    ),
                    onAction = actions::add,
                )
            }
        }

        composeRule.onNodeWithText(text = "Sports").performTouchInput { longClick() }

        assertEquals(
            listOf(element = PlaylistUiAction.EnterReorderMode),
            actions,
        )
    }

    @Test
    fun longPressOnSinglePlaylistDoesNotEnterReorderMode() {
        val playlist = PlaylistSummary(
            id = 1,
            name = "Solo",
            type = PlaylistType.LOCAL,
            itemCount = 1,
            lastRefreshedAt = null,
        )
        val actions = mutableListOf<PlaylistUiAction>()

        composeRule.setContent {
            NextPlayerTheme {
                PlaylistListScreenContent(
                    state = PlaylistListUiState(
                        playlistsDataState = DataState.Success(value = listOf(element = playlist)),
                    ),
                    onAction = actions::add,
                )
            }
        }

        composeRule.onNodeWithText(text = "Solo").performTouchInput { longClick() }

        assertFalse(actions.contains(PlaylistUiAction.EnterReorderMode))
        composeRule.onAllNodesWithContentDescription(
            label = "Reorder Solo",
        ).assertCountEquals(0)
    }

    @Test
    fun reorderModeShowsDragHandlesHidesChromeAndFinishesOnCheck() {
        val playlists = listOf(
            PlaylistSummary(
                id = 1,
                name = "Movies",
                type = PlaylistType.LOCAL,
                itemCount = 2,
                lastRefreshedAt = null,
            ),
            PlaylistSummary(
                id = 2,
                name = "Sports",
                type = PlaylistType.M3U_URL,
                itemCount = 5,
                lastRefreshedAt = 1_000L,
                source = "https://example.com/sports.m3u",
            ),
            PlaylistSummary(
                id = 3,
                name = "Docs",
                type = PlaylistType.M3U_FILE,
                itemCount = 1,
                lastRefreshedAt = 2_000L,
                source = "content://docs.m3u",
            ),
        )
        val actions = mutableListOf<PlaylistUiAction>()
        var isReordering by mutableStateOf(value = false)
        var fabState: TopLevelFabState? = null
        var bottomBarVisible = true

        composeRule.setContent {
            NextPlayerTheme {
                CompositionLocalProvider(
                    LocalTopLevelFabSetter provides { key, state ->
                        if (key == TopLevelFabKey.PLAYLISTS) fabState = state
                    },
                    LocalTopLevelBottomBarVisibleSetter provides { visible ->
                        bottomBarVisible = visible
                    },
                ) {
                    PlaylistListScreenContent(
                        state = PlaylistListUiState(
                            playlistsDataState = DataState.Success(value = playlists),
                            isReordering = isReordering,
                        ),
                        onAction = { action ->
                            actions.add(element = action)
                            when (action) {
                                PlaylistUiAction.EnterReorderMode -> isReordering = true
                                PlaylistUiAction.ExitReorderMode -> isReordering = false
                                else -> Unit
                            }
                        },
                    )
                }
            }
        }

        val reorderTitle = composeRule.activity.getString(R.string.reorder_playlists)
        val finishDesc = composeRule.activity.getString(R.string.finish_reordering)
        val settingsDesc = composeRule.activity.getString(R.string.settings)
        val actionsDesc = composeRule.activity.getString(R.string.playlist_actions)

        composeRule.runOnIdle {
            assertNotNull(fabState)
            assertTrue(bottomBarVisible)
        }

        composeRule.onNodeWithText(text = "Sports").performTouchInput { longClick() }

        composeRule.onNodeWithText(text = reorderTitle).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(label = finishDesc).assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription(label = settingsDesc).assertCountEquals(0)
        composeRule.onAllNodesWithContentDescription(label = actionsDesc).assertCountEquals(0)
        composeRule.onNodeWithContentDescription(label = "Reorder Movies").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(label = "Reorder Sports").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(label = "Reorder Docs").assertIsDisplayed()

        composeRule.runOnIdle {
            assertNull(fabState)
            assertFalse(bottomBarVisible)
        }

        actions.clear()
        composeRule.onNodeWithText(text = "Movies").performClick()
        assertEquals(
            emptyList<PlaylistUiAction>(),
            actions,
        )

        composeRule.onNodeWithContentDescription(label = finishDesc).performClick()
        assertEquals(
            listOf(element = PlaylistUiAction.ExitReorderMode),
            actions,
        )
        composeRule.runOnIdle {
            assertNotNull(fabState)
            assertTrue(bottomBarVisible)
        }
    }

    @Test
    fun draggingPlaylistHandleReordersItemsAndEmitsReplaceOrder() {
        val playlists = listOf(
            PlaylistSummary(
                id = 10,
                name = "First",
                type = PlaylistType.LOCAL,
                itemCount = 1,
                lastRefreshedAt = null,
            ),
            PlaylistSummary(
                id = 20,
                name = "Second",
                type = PlaylistType.LOCAL,
                itemCount = 2,
                lastRefreshedAt = null,
            ),
            PlaylistSummary(
                id = 30,
                name = "Third",
                type = PlaylistType.LOCAL,
                itemCount = 3,
                lastRefreshedAt = null,
            ),
        )
        val actions = mutableListOf<PlaylistUiAction>()

        composeRule.setContent {
            NextPlayerTheme {
                PlaylistListScreenContent(
                    state = PlaylistListUiState(
                        playlistsDataState = DataState.Success(value = playlists),
                        isReordering = true,
                    ),
                    onAction = actions::add,
                )
            }
        }

        val firstHandle = composeRule.onNodeWithContentDescription(
            label = "Reorder First",
            useUnmergedTree = true,
        )
        val firstHandleCenter = firstHandle
            .fetchSemanticsNode()
            .boundsInRoot
            .center
        val thirdHandleCenter = composeRule.onNodeWithContentDescription(
            label = "Reorder Third",
            useUnmergedTree = true,
        )
            .fetchSemanticsNode()
            .boundsInRoot
            .center
        val steps = 8
        val stepDeltaY = ((thirdHandleCenter.y - firstHandleCenter.y) + 16f) / steps

        firstHandle.performTouchInput {
            down(center)
            moveBy(
                delta = Offset(
                    x = 0f,
                    y = 32f,
                ),
                delayMillis = 16L,
            )
        }
        composeRule.waitForIdle()

        repeat(times = steps) {
            composeRule.onRoot().performTouchInput {
                moveBy(
                    delta = Offset(
                        x = 0f,
                        y = stepDeltaY,
                    ),
                    delayMillis = 16L,
                )
            }
            composeRule.waitForIdle()
        }

        composeRule.onRoot().performTouchInput {
            up()
        }
        composeRule.waitForIdle()

        assertEquals(
            listOf(
                element = PlaylistUiAction.ReplaceOrder(
                    orderedPlaylistIds = listOf(
                        20L,
                        30L,
                        10L,
                    ),
                ),
            ),
            actions,
        )
    }
}
