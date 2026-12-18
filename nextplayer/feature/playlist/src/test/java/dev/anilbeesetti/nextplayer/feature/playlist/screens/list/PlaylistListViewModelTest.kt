package dev.anilbeesetti.nextplayer.feature.playlist.screens.list

import android.content.Context
import com.sun.net.httpserver.HttpServer
import dev.anilbeesetti.nextplayer.core.data.playlist.M3UDocumentPermissionManager
import dev.anilbeesetti.nextplayer.core.data.playlist.M3UParser
import dev.anilbeesetti.nextplayer.core.media.sync.MediaSynchronizer
import dev.anilbeesetti.nextplayer.core.model.PlaylistSummary
import dev.anilbeesetti.nextplayer.core.model.PlaylistType
import dev.anilbeesetti.nextplayer.core.ui.base.ActionState
import dev.anilbeesetti.nextplayer.feature.playlist.FakePlaylistRepository
import dev.anilbeesetti.nextplayer.feature.playlist.FakeSystemService
import java.net.InetSocketAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class PlaylistListViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var repository: FakePlaylistRepository
    private lateinit var systemService: FakeSystemService

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher = dispatcher)
        context = RuntimeEnvironment.getApplication()
        repository = FakePlaylistRepository()
        systemService = FakeSystemService()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun urlCreationParsesPersistsAndNavigatesWithoutEvents() = runTest(context = dispatcher) {
        val server = playlistServer()
        val openedIds = mutableListOf<Long>()
        val viewModel = viewModel(openedIds = openedIds)
        val source = "http://127.0.0.1:${server.address.port}/News_List.m3u"
        try {
            viewModel.onAction(PlaylistUiAction.CreateM3UUrl(url = source))
            advanceUntilIdle()

            val call = repository.createM3UCalls.single()
            assertEquals(
                PlaylistType.M3U_URL,
                call.type,
            )
            assertEquals(
                source,
                call.source,
            )
            assertEquals(
                "News List",
                call.playlist.playlistName,
            )
            assertEquals(
                listOf(element = "https://media.example/live"),
                call.playlist.items.map { it.uri },
            )
            assertEquals(
                listOf(element = 42L),
                openedIds,
            )
            assertEquals(
                PlaylistCreationDialog.NONE,
                viewModel.state.value.creationDialog,
            )
            assertTrue(viewModel.state.value.saveActionState is ActionState.Success)
            assertTrue(systemService.toasts.isEmpty())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun urlPersistenceFailureRemainsInlineAndDoesNotNavigate() = runTest(context = dispatcher) {
        val server = playlistServer()
        repository.createM3UFailure = IllegalStateException("Database unavailable")
        val openedIds = mutableListOf<Long>()
        val viewModel = viewModel(openedIds = openedIds)
        try {
            viewModel.onAction(
                PlaylistUiAction.CreateM3UUrl(
                    url = "http://127.0.0.1:${server.address.port}/News_List.m3u",
                ),
            )
            advanceUntilIdle()

            assertTrue(viewModel.state.value.saveActionState is ActionState.Failed)
            assertEquals(
                "Database unavailable",
                viewModel.state.value.saveActionState.errorMessage,
            )
            assertTrue(openedIds.isEmpty())
            assertTrue(systemService.toasts.isEmpty())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun duplicateUrlCreationRequestsCreateOnlyOnePlaylist() = runTest(context = dispatcher) {
        val server = playlistServer()
        val viewModel = viewModel(openedIds = mutableListOf())
        val source = "http://127.0.0.1:${server.address.port}/News_List.m3u"
        try {
            viewModel.onAction(PlaylistUiAction.CreateM3UUrl(url = source))
            viewModel.onAction(PlaylistUiAction.CreateM3UUrl(url = source))
            advanceUntilIdle()

            assertEquals(
                1,
                repository.createM3UCalls.size,
            )
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun urlCreationUsesOptionalNameWhenProvided() = runTest(context = dispatcher) {
        val server = playlistServer()
        val openedIds = mutableListOf<Long>()
        val viewModel = viewModel(openedIds = openedIds)
        val source = "http://127.0.0.1:${server.address.port}/News_List.m3u"
        try {
            viewModel.onAction(
                PlaylistUiAction.CreateM3UUrl(
                    url = source,
                    name = "  Custom IPTV  ",
                ),
            )
            advanceUntilIdle()

            val call = repository.createM3UCalls.single()
            assertEquals(
                "Custom IPTV",
                call.playlist.playlistName,
            )
            assertEquals(
                listOf(element = 42L),
                openedIds,
            )
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun urlCreationUsesParsedNameWhenOptionalNameIsBlank() = runTest(context = dispatcher) {
        val server = playlistServer()
        val viewModel = viewModel(openedIds = mutableListOf())
        val source = "http://127.0.0.1:${server.address.port}/News_List.m3u"
        try {
            viewModel.onAction(
                PlaylistUiAction.CreateM3UUrl(
                    url = source,
                    name = "   ",
                ),
            )
            advanceUntilIdle()

            assertEquals(
                "News List",
                repository.createM3UCalls.single().playlist.playlistName,
            )
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun updateM3UUrlWithNewLinkReparsesAndUpdates() = runTest(context = dispatcher) {
        val server = playlistServer(
            path = "/Updated_List.m3u",
            bodyText = "https://media.example/updated",
        )
        val summary = PlaylistSummary(
            id = 7,
            name = "Old Name",
            type = PlaylistType.M3U_URL,
            itemCount = 1,
            lastRefreshedAt = 100L,
            source = "http://127.0.0.1:${server.address.port}/Old_List.m3u",
        )
        repository.playlists.value = listOf(element = summary)
        val viewModel = viewModel(openedIds = mutableListOf())
        runCurrent()
        viewModel.onAction(PlaylistUiAction.ShowRenameDialogFor(playlist = summary))

        val newUrl = "http://127.0.0.1:${server.address.port}/Updated_List.m3u"
        try {
            viewModel.onAction(
                PlaylistUiAction.UpdateM3UUrl(
                    playlistId = 7,
                    name = "Updated Name",
                    url = newUrl,
                ),
            )
            advanceUntilIdle()

            val call = repository.updateM3UUrlCalls.single()
            assertEquals(
                7L,
                call.playlistId,
            )
            assertEquals(
                "Updated Name",
                call.name,
            )
            assertEquals(
                newUrl,
                call.source,
            )
            assertEquals(
                listOf(element = "https://media.example/updated"),
                call.items.map { it.uri },
            )
            assertNull(viewModel.state.value.showRenameDialogFor)
            assertTrue(viewModel.state.value.saveActionState is ActionState.Success)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun updatingM3UUrlWithUnchangedLinkOnlyRenamesPlaylist() = runTest(context = dispatcher) {
        val existingUrl = "https://example.com/channels.m3u"
        val summary = PlaylistSummary(
            id = 9,
            name = "Before",
            type = PlaylistType.M3U_URL,
            itemCount = 3,
            lastRefreshedAt = 200L,
            source = existingUrl,
        )
        repository.playlists.value = listOf(element = summary)
        val viewModel = viewModel(openedIds = mutableListOf())
        runCurrent()
        viewModel.onAction(PlaylistUiAction.ShowRenameDialogFor(playlist = summary))

        viewModel.onAction(
            PlaylistUiAction.UpdateM3UUrl(
                playlistId = 9,
                name = "After",
                url = "  $existingUrl  ",
            ),
        )
        advanceUntilIdle()

        assertEquals(
            listOf(element = 9L to "After"),
            repository.renameCalls,
        )
        assertTrue(repository.updateM3UUrlCalls.isEmpty())
        assertNull(viewModel.state.value.showRenameDialogFor)
    }

    @Test
    fun failedM3UUrlUpdateKeepsDialogOpenWithInlineError() = runTest(context = dispatcher) {
        val server = playlistServer(
            path = "/Updated_List.m3u",
            bodyText = "https://media.example/updated",
        )
        repository.updateM3UUrlFailure = IllegalStateException("Write failed")
        val summary = PlaylistSummary(
            id = 11,
            name = "Old Name",
            type = PlaylistType.M3U_URL,
            itemCount = 1,
            lastRefreshedAt = 100L,
            source = "http://127.0.0.1:${server.address.port}/Old.m3u",
        )
        repository.playlists.value = listOf(element = summary)
        val viewModel = viewModel(openedIds = mutableListOf())
        runCurrent()
        viewModel.onAction(PlaylistUiAction.ShowRenameDialogFor(playlist = summary))

        try {
            viewModel.onAction(
                PlaylistUiAction.UpdateM3UUrl(
                    playlistId = 11,
                    name = "New Name",
                    url = "http://127.0.0.1:${server.address.port}/Updated_List.m3u",
                ),
            )
            advanceUntilIdle()

            assertNotNull(viewModel.state.value.showRenameDialogFor)
            assertTrue(viewModel.state.value.saveActionState is ActionState.Failed)
            assertEquals(
                "Write failed",
                viewModel.state.value.saveActionState.errorMessage,
            )
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun enterReorderModeRequiresMultiplePlaylistsAndBlocksOpen() = runTest(context = dispatcher) {
        val openedIds = mutableListOf<Long>()
        val first = PlaylistSummary(
            id = 1,
            name = "First",
            type = PlaylistType.LOCAL,
            itemCount = 2,
            lastRefreshedAt = null,
        )
        val second = PlaylistSummary(
            id = 2,
            name = "Second",
            type = PlaylistType.M3U_URL,
            itemCount = 3,
            lastRefreshedAt = 100L,
            source = "https://example.com/list.m3u",
        )
        repository.playlists.value = listOf(element = first)
        val viewModel = viewModel(openedIds = openedIds)
        runCurrent()

        viewModel.onAction(PlaylistUiAction.EnterReorderMode)
        assertTrue(!viewModel.state.value.isReordering)

        repository.playlists.value = listOf(
            first,
            second,
        )
        runCurrent()

        viewModel.onAction(PlaylistUiAction.ShowCreationChooser)
        viewModel.onAction(PlaylistUiAction.EnterReorderMode)
        assertTrue(viewModel.state.value.isReordering)
        assertEquals(
            PlaylistCreationDialog.NONE,
            viewModel.state.value.creationDialog,
        )

        viewModel.onAction(PlaylistUiAction.OnPlaylistClick(playlist = first))
        assertTrue(openedIds.isEmpty())

        repository.playlists.value = listOf(element = first)
        runCurrent()
        assertTrue(!viewModel.state.value.isReordering)
    }

    @Test
    fun replaceOrderPersistsOrderAndExitLeavesReorderMode() = runTest(context = dispatcher) {
        val first = PlaylistSummary(
            id = 1,
            name = "First",
            type = PlaylistType.LOCAL,
            itemCount = 0,
            lastRefreshedAt = null,
        )
        val second = PlaylistSummary(
            id = 2,
            name = "Second",
            type = PlaylistType.M3U_FILE,
            itemCount = 1,
            lastRefreshedAt = 100L,
        )
        repository.playlists.value = listOf(
            first,
            second,
        )
        val viewModel = viewModel(openedIds = mutableListOf())
        runCurrent()

        viewModel.onAction(PlaylistUiAction.EnterReorderMode)
        assertTrue(viewModel.state.value.isReordering)

        viewModel.onAction(
            PlaylistUiAction.ReplaceOrder(
                orderedPlaylistIds = listOf(
                    2L,
                    1L,
                ),
            ),
        )
        advanceUntilIdle()

        assertEquals(
            listOf(
                listOf(
                    2L,
                    1L,
                ),
            ),
            repository.replacePlaylistsOrderCalls,
        )
        assertTrue(systemService.toasts.isEmpty())

        viewModel.onAction(PlaylistUiAction.ExitReorderMode)
        assertTrue(!viewModel.state.value.isReordering)
    }

    @Test
    fun failedReplaceOrderShowsToastAndKeepsReorderModeActive() = runTest(context = dispatcher) {
        repository.replacePlaylistsOrderFailure = IllegalStateException("Write error")
        repository.playlists.value = listOf(
            PlaylistSummary(
                id = 1,
                name = "First",
                type = PlaylistType.LOCAL,
                itemCount = 0,
                lastRefreshedAt = null,
            ),
            PlaylistSummary(
                id = 2,
                name = "Second",
                type = PlaylistType.LOCAL,
                itemCount = 0,
                lastRefreshedAt = null,
            ),
        )
        val viewModel = viewModel(openedIds = mutableListOf())
        runCurrent()

        viewModel.onAction(PlaylistUiAction.EnterReorderMode)
        viewModel.onAction(
            PlaylistUiAction.ReplaceOrder(
                orderedPlaylistIds = listOf(
                    2L,
                    1L,
                ),
            ),
        )
        advanceUntilIdle()

        assertTrue(viewModel.state.value.isReordering)
        assertEquals(
            1,
            systemService.toasts.size,
        )
    }

    private fun viewModel(openedIds: MutableList<Long>) = PlaylistListViewModel(
        playlistRepository = repository,
        m3uParser = M3UParser(
            context = context,
            Dispatchers.Unconfined,
        ),
        documentPermissionManager = M3UDocumentPermissionManager(context = context),
        mediaSynchronizer = FakeMediaSynchronizer,
        systemService = systemService,
        output = PlaylistListViewModel.Output(
            openPlaylist = openedIds::add,
            openSettings = {},
        ),
    )

    private fun playlistServer(
        path: String = "/News_List.m3u",
        bodyText: String = "https://media.example/live",
    ): HttpServer = HttpServer.create(
        InetSocketAddress(0),
        0,
    ).apply {
        createContext(path) { exchange ->
            val body = bodyText.encodeToByteArray()
            exchange.sendResponseHeaders(
                200,
                body.size.toLong(),
            )
            exchange.responseBody.use { it.write(body) }
        }
        start()
    }

    private object FakeMediaSynchronizer : MediaSynchronizer {
        override suspend fun refresh(path: String?): Boolean = true

        override fun startSync() = Unit

        override fun stopSync() = Unit
    }
}
