package dev.anilbeesetti.nextplayer.feature.player

import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import dev.anilbeesetti.nextplayer.core.data.repository.MediaRepository
import dev.anilbeesetti.nextplayer.core.data.repository.fake.FakeMediaRepository
import dev.anilbeesetti.nextplayer.core.data.repository.fake.FakePreferencesRepository
import dev.anilbeesetti.nextplayer.core.domain.GetSortedPlaylistUseCase
import dev.anilbeesetti.nextplayer.core.domain.GetSortedVideosUseCase
import dev.anilbeesetti.nextplayer.core.model.MediaInfo
import dev.anilbeesetti.nextplayer.core.model.Video
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderServiceState
import dev.anilbeesetti.nextplayer.feature.player.state.AudioOptionsEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PlayerViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val preferences = FakePreferencesRepository()
    private val updatedAudioDelays = mutableListOf<Pair<String, Long>>()
    private val fakeDelegate = FakeMediaRepository()
    private val mediaRepository = object : MediaRepository by fakeDelegate {
        override suspend fun updateAudioDelay(uri: String, delay: Long) {
            updatedAudioDelays += uri to delay
        }
    }
    private lateinit var viewModel: PlayerViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher = dispatcher)
        viewModel = PlayerViewModel(
            mediaRepository = mediaRepository,
            preferencesRepository = preferences,
            getSortedPlaylistUseCase = GetSortedPlaylistUseCase(
                getSortedVideosUseCase = GetSortedVideosUseCase(
                    mediaRepository = mediaRepository,
                    preferencesRepository = preferences,
                    defaultDispatcher = dispatcher,
                ),
                preferencesRepository = preferences,
                context = RuntimeEnvironment.getApplication(),
                defaultDispatcher = dispatcher,
            ),
            output = PlayerViewModel.Output(
                navigateUp = {},
                selectSubtitle = {},
                selectAudio = {},
                playInBackground = {},
                setVideoDecoderMode = {},
                setAudioDecoderMode = {},
                tryDecoderFallback = {},
            ),
        )
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun `preference and decoder updates preserve paused playback without a state subscriber`() =
        runTest(context = dispatcher) {
            viewModel.onAction(PlayerAction.UpdatePlayWhenReady(playWhenReady = false))
            assertFalse(viewModel.state.value.playWhenReady)
            val decoderState = DecoderServiceState(videoMode = DecoderMode.HW_PLUS)
            viewModel.onAction(PlayerAction.UpdateDecoderServiceState(state = decoderState))

            preferences.updatePlayerPreferences { it.copy(playerBrightness = 0.4f) }
            runCurrent()

            assertFalse(viewModel.state.value.playWhenReady)
            assertEquals(
                0.4f,
                viewModel.state.value.playerPreferences.playerBrightness,
            )
            assertEquals(
                decoderState,
                viewModel.state.value.decoderServiceState,
            )

            viewModel.onAction(PlayerAction.UpdatePlayWhenReady(playWhenReady = true))
            assertTrue(viewModel.state.value.playWhenReady)
            assertEquals(
                0.4f,
                viewModel.state.value.playerPreferences.playerBrightness,
            )
        }

    @Test
    fun `subtitle offset update is saved to preferences`() = runTest(context = dispatcher) {
        viewModel.onAction(PlayerAction.UpdateSubtitleOffset(y = -0.4f))
        runCurrent()

        assertEquals(
            -0.4f,
            viewModel.state.value.playerPreferences.subtitleOffsetY,
        )
    }

    @Test
    fun `queued toggles use latest preferences and preserve playback state`() =
        runTest(context = dispatcher) {
            preferences.updatePlayerPreferences { it.copy(showRemainingTime = false) }
            viewModel.onAction(PlayerAction.UpdatePlayWhenReady(playWhenReady = false))
            viewModel.onAction(action = PlayerAction.ToggleTimeDisplay)
            viewModel.onAction(PlayerAction.UpdatePlayerBrightness(value = 0.7f))
            viewModel.onAction(action = PlayerAction.ToggleTimeDisplay)
            runCurrent()

            assertFalse(viewModel.state.value.playerPreferences.showRemainingTime)
            assertEquals(
                0.7f,
                viewModel.state.value.playerPreferences.playerBrightness,
            )
            assertFalse(viewModel.state.value.playWhenReady)

            viewModel.onAction(action = PlayerAction.ToggleTimeDisplay)
            runCurrent()
            assertTrue(viewModel.state.value.playerPreferences.showRemainingTime)
        }

    @Test
    fun `loadMediaInfo updates state for active uri and clears stale info when uri changes`() =
        runTest(context = dispatcher) {
            val infoA = MediaInfo(
                video = Video(
                    id = 1L,
                    path = "/movies/sample_a.mkv",
                    parentPath = "/movies",
                    duration = 120_000L,
                    uriString = "content://media/1",
                    nameWithExtension = "sample_a.mkv",
                    width = 1920,
                    height = 1080,
                    size = 10_000L,
                    format = "Matroska",
                ),
            )
            fakeDelegate.mediaInfoByUri["content://media/1"] = infoA

            viewModel.onAction(PlayerAction.LoadMediaInfo(uri = "content://media/1"))
            runCurrent()
            assertEquals(
                infoA,
                viewModel.state.value.mediaInfo,
            )

            viewModel.onAction(PlayerAction.LoadMediaInfo(uri = "content://media/2"))
            runCurrent()
            assertNull(viewModel.state.value.mediaInfo)
        }

    @Test
    fun `audio delay option event persists delay for the media item`() =
        runTest(context = dispatcher) {
            val mediaItem = MediaItem.Builder()
                .setMediaId("content://media/42")
                .setUri("content://media/42")
                .build()

            viewModel.onAction(
                PlayerAction.OnAudioOptionEvent(
                    event = AudioOptionsEvent.DelayChanged(
                        mediaItem = mediaItem,
                        delay = -450L,
                    ),
                ),
            )
            runCurrent()

            assertEquals(
                listOf("content://media/42" to -450L),
                updatedAudioDelays,
            )
        }
}
