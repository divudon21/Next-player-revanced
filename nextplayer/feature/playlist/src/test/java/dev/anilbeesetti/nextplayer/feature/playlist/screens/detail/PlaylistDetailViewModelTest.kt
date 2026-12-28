package dev.anilbeesetti.nextplayer.feature.playlist.screens.detail

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import com.sun.net.httpserver.HttpServer
import dev.anilbeesetti.nextplayer.core.data.playlist.M3UParser
import dev.anilbeesetti.nextplayer.core.data.repository.fake.FakeMediaRepository
import dev.anilbeesetti.nextplayer.core.domain.ObservePlaylistUseCase
import dev.anilbeesetti.nextplayer.core.model.PlaylistItemRecord
import dev.anilbeesetti.nextplayer.core.model.PlaylistRecord
import dev.anilbeesetti.nextplayer.core.model.PlaylistType
import dev.anilbeesetti.nextplayer.core.ui.base.DataState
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
import org.junit.Assert.assertFalse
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
class PlaylistDetailViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var repository: FakePlaylistRepository
    private lateinit var systemService: FakeSystemService
    private lateinit var mediaRepository: FakeMediaRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher = dispatcher)
        context = RuntimeEnvironment.getApplication()
        repository = FakePlaylistRepository()
        systemService = FakeSystemService()
        mediaRepository = FakeMediaRepository()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun fileRefreshReplacesItemsAndPreservesSavedName() = runTest(context = dispatcher) {
        val sourceFile = kotlin.io.path.createTempFile(suffix = ".m3u").toFile()
        sourceFile.writeText(text = "#PLAYLIST:New source name\nhttps://media.example/new")
        repository.playlist.value = linkedRecord(Uri.fromFile(sourceFile).toString())
        val viewModel = viewModel()
        try {
            runCurrent()
            viewModel.onAction(action = PlaylistDetailUiAction.Refresh)
            advanceUntilIdle()

            assertEquals(
                listOf(element = "https://media.example/new"),
                repository.replacementCalls.single().second.map { it.uri },
            )
            val playlist = (viewModel.state.value.playlistDataState as DataState.Success).value
            assertEquals(
                "Saved name",
                playlist?.name,
            )
            assertFalse(viewModel.state.value.isRefreshing)
            assertEquals(
                1,
                systemService.toasts.size,
            )
        } finally {
            sourceFile.delete()
        }
    }

    @Test
    fun failedRefreshKeepsCachedItemsAndSkipsReplacement() = runTest(context = dispatcher) {
        repository.playlist.value = linkedRecord(source = "file:///missing/list.m3u")
        val viewModel = viewModel()
        runCurrent()

        viewModel.onAction(action = PlaylistDetailUiAction.Refresh)
        advanceUntilIdle()

        val playlist = (viewModel.state.value.playlistDataState as DataState.Success).value
        assertEquals(
            listOf(element = "https://media.example/cached"),
            playlist?.items?.map { it.uri },
        )
        assertTrue(repository.replacementCalls.isEmpty())
        assertFalse(viewModel.state.value.isRefreshing)
        assertEquals(
            1,
            systemService.toasts.size,
        )
    }

    @Test
    fun localRefreshIsIgnored() = runTest(context = dispatcher) {
        repository.playlist.value = linkedRecord(source = null).copy(type = PlaylistType.LOCAL)
        val viewModel = viewModel()
        runCurrent()

        viewModel.onAction(action = PlaylistDetailUiAction.Refresh)
        advanceUntilIdle()

        assertTrue(repository.replacementCalls.isEmpty())
        assertTrue(systemService.toasts.isEmpty())
    }

    @Test
    fun playRefreshesExpiredRemotePlaylistBeforeStarting() = runTest(context = dispatcher) {
        val freshUri =
            "https://cdn.example/Star_Gold_Thrills/index.mpd?__hdnea__=st=1~exp=4102444800~hmac=fresh"
        val staleUri =
            "https://cdn.example/Star_Gold_Thrills/index.mpd?__hdnea__=st=1~exp=1000~hmac=stale"
        val server = HttpServer.create(
            InetSocketAddress(
                "127.0.0.1",
                0,
            ),
            0,
        )
        server.createContext("/jtv.m3u") { exchange ->
            val body = buildString {
                appendLine("#EXTM3U")
                appendLine("#EXTINF:-1 tvg-name=\"Star Gold Thrills\",Star Gold Thrills")
                appendLine(freshUri)
            }.toByteArray()
            exchange.sendResponseHeaders(
                200,
                body.size.toLong(),
            )
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            repository.playlist.value = PlaylistRecord(
                id = 7,
                name = "Jio",
                type = PlaylistType.M3U_URL,
                source = "http://127.0.0.1:${server.address.port}/jtv.m3u",
                items = listOf(
                    PlaylistItemRecord(
                        position = 0,
                        uri = staleUri,
                        title = "Star Gold Thrills",
                    ),
                ),
                lastRefreshedAt = 0L,
            )
            val playedUris = mutableListOf<Uri>()
            val viewModel = viewModel { _, uri -> playedUris += uri }
            runCurrent()

            viewModel.onAction(action = PlaylistDetailUiAction.OnPlay(startUri = staleUri.toUri()))
            advanceUntilIdle()

            assertEquals(
                1,
                repository.replacementCalls.size,
            )
            assertEquals(
                freshUri,
                playedUris.single().toString(),
            )
            assertFalse(viewModel.state.value.isRefreshing)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun playWithFreshRemoteTokensStartsWithoutRefreshing() = runTest(context = dispatcher) {
        val freshUri =
            "https://cdn.example/Star_Gold_Thrills/index.mpd?__hdnea__=st=1~exp=4102444800~hmac=fresh"
        repository.playlist.value = PlaylistRecord(
            id = 7,
            name = "Jio",
            type = PlaylistType.M3U_URL,
            source = "http://127.0.0.1:1/unused.m3u",
            items = listOf(
                PlaylistItemRecord(
                    position = 0,
                    uri = freshUri,
                    title = "Star Gold Thrills",
                ),
            ),
            lastRefreshedAt = System.currentTimeMillis(),
        )
        val playedUris = mutableListOf<Uri>()
        val viewModel = viewModel { _, uri -> playedUris += uri }
        runCurrent()

        viewModel.onAction(action = PlaylistDetailUiAction.OnPlay(startUri = freshUri.toUri()))
        advanceUntilIdle()

        assertTrue(repository.replacementCalls.isEmpty())
        assertEquals(
            freshUri,
            playedUris.single().toString(),
        )
    }

    private fun viewModel(playPlaylist: (Long, Uri) -> Unit = { _, _ -> }) =
        PlaylistDetailViewModel(
            observePlaylist = ObservePlaylistUseCase(
                playlistRepository = repository,
                mediaRepository = mediaRepository,
            ),
            playlistRepository = repository,
            m3uParser = M3UParser(
                context = context,
                Dispatchers.Unconfined,
            ),
            systemService = systemService,
            input = PlaylistDetailViewModel.Input(playlistId = 7),
            output = PlaylistDetailViewModel.Output(
                navigateUp = {},
                playPlaylist = playPlaylist,
            ),
        )

    private fun linkedRecord(source: String?) = PlaylistRecord(
        id = 7,
        name = "Saved name",
        type = PlaylistType.M3U_FILE,
        source = source,
        items = listOf(
            element = PlaylistItemRecord(
                position = 0,
                uri = "https://media.example/cached",
                title = "Cached",
            ),
        ),
        lastRefreshedAt = 123,
    )
}
