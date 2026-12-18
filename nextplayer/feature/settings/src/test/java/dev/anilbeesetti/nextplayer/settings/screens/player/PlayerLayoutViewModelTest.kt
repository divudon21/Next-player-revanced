package dev.anilbeesetti.nextplayer.settings.screens.player

import dev.anilbeesetti.nextplayer.core.data.repository.fake.FakePreferencesRepository
import dev.anilbeesetti.nextplayer.core.model.PlayerControlButton
import dev.anilbeesetti.nextplayer.core.model.PlayerControlLayout
import dev.anilbeesetti.nextplayer.core.model.PlayerLayoutRegion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerLayoutViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = FakePreferencesRepository()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher = dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun selectAndSwapPersistsSwappedButtonsAcrossRegions() = runTest(context = dispatcher) {
        val viewModel = PlayerLayoutViewModel(
            preferencesRepository = repository,
            output = PlayerLayoutViewModel.Output(navigateUp = {}),
        )

        viewModel.onAction(
            PlayerLayoutUiEvent.SelectOrSwapButton(button = PlayerControlButton.AUDIO),
        )
        assertEquals(
            PlayerControlButton.AUDIO,
            viewModel.state.value.selectedButton,
        )

        viewModel.onAction(
            PlayerLayoutUiEvent.SelectOrSwapButton(button = PlayerControlButton.LOCK),
        )
        advanceUntilIdle()

        assertNull(viewModel.state.value.selectedButton)
        assertEquals(
            PlayerLayoutRegion.BOTTOM,
            viewModel.state.value.layout.regionOf(PlayerControlButton.AUDIO),
        )
        assertEquals(
            PlayerLayoutRegion.TOP,
            viewModel.state.value.layout.regionOf(PlayerControlButton.LOCK),
        )
        assertEquals(
            viewModel.state.value.layout.topButtons,
            repository.playerPreferences.value.topControlButtons,
        )
        assertEquals(
            viewModel.state.value.layout.bottomButtons,
            repository.playerPreferences.value.bottomControlButtons,
        )
    }

    @Test
    fun removeAndAddRestoresButtonToSelectedOrDefaultRegion() = runTest(context = dispatcher) {
        val viewModel = PlayerLayoutViewModel(
            preferencesRepository = repository,
            output = PlayerLayoutViewModel.Output(navigateUp = {}),
        )

        viewModel.onAction(
            PlayerLayoutUiEvent.SelectOrSwapButton(button = PlayerControlButton.PIP),
        )
        viewModel.onAction(
            PlayerLayoutUiEvent.RemoveButton(button = PlayerControlButton.PIP),
        )
        advanceUntilIdle()

        assertNull(viewModel.state.value.selectedButton)
        assertEquals(
            listOf(PlayerControlButton.PIP),
            viewModel.state.value.layout.removedButtons,
        )

        viewModel.onAction(
            PlayerLayoutUiEvent.UpdateAddTargetRegion(region = PlayerLayoutRegion.TOP),
        )
        viewModel.onAction(
            PlayerLayoutUiEvent.AddButton(button = PlayerControlButton.PIP),
        )
        advanceUntilIdle()

        assertEquals(
            PlayerLayoutRegion.TOP,
            viewModel.state.value.layout.regionOf(PlayerControlButton.PIP),
        )
        assertTrue(viewModel.state.value.layout.removedButtons.isEmpty())
    }

    @Test
    fun moveAndResetUpdateLayoutAndRestoreDefaults() = runTest(context = dispatcher) {
        val viewModel = PlayerLayoutViewModel(
            preferencesRepository = repository,
            output = PlayerLayoutViewModel.Output(navigateUp = {}),
        )

        viewModel.onAction(
            PlayerLayoutUiEvent.SelectOrSwapButton(button = PlayerControlButton.SUBTITLE),
        )
        viewModel.onAction(PlayerLayoutUiEvent.MoveSelectedButton(offset = -1))
        advanceUntilIdle()

        assertEquals(
            3,
            viewModel.state.value.layout.topButtons.indexOf(PlayerControlButton.SUBTITLE),
        )

        viewModel.onAction(PlayerLayoutUiEvent.ShowResetDialog)
        assertTrue(viewModel.state.value.showResetDialog)

        viewModel.onAction(PlayerLayoutUiEvent.ResetLayout)
        advanceUntilIdle()

        assertEquals(
            PlayerControlLayout.DEFAULT,
            viewModel.state.value.layout,
        )
        assertEquals(
            PlayerControlLayout.DEFAULT_TOP_BUTTONS,
            repository.playerPreferences.value.topControlButtons,
        )
    }

    @Test
    fun placeButtonAtInsertsButtonAtExactRegionAndIndex() = runTest(context = dispatcher) {
        val viewModel = PlayerLayoutViewModel(
            preferencesRepository = repository,
            output = PlayerLayoutViewModel.Output(navigateUp = {}),
        )

        viewModel.onAction(
            PlayerLayoutUiEvent.PlaceButtonAt(
                button = PlayerControlButton.LOCK,
                region = PlayerLayoutRegion.TOP,
                index = 0,
            ),
        )
        advanceUntilIdle()

        assertEquals(
            PlayerControlButton.LOCK,
            viewModel.state.value.layout.topButtons.first(),
        )
        assertEquals(
            PlayerLayoutRegion.TOP,
            viewModel.state.value.layout.regionOf(PlayerControlButton.LOCK),
        )
    }

    @Test
    fun movingInfoToSeekbarTopEndPersistsAcrossPreferences() = runTest(context = dispatcher) {
        val viewModel = PlayerLayoutViewModel(
            preferencesRepository = repository,
            output = PlayerLayoutViewModel.Output(navigateUp = {}),
        )

        viewModel.onAction(
            PlayerLayoutUiEvent.SelectOrSwapButton(button = PlayerControlButton.INFO),
        )
        viewModel.onAction(
            PlayerLayoutUiEvent.MoveSelectedToRegion(region = PlayerLayoutRegion.SEEKBAR_TOP_END),
        )
        advanceUntilIdle()

        assertEquals(
            PlayerLayoutRegion.SEEKBAR_TOP_END,
            viewModel.state.value.layout.regionOf(PlayerControlButton.INFO),
        )
        assertTrue(
            PlayerControlButton.INFO in
                repository.playerPreferences.value.seekbarTopEndControlButtons,
        )
        assertEquals(
            viewModel.state.value.layout.bottomButtons,
            repository.playerPreferences.value.bottomControlButtons,
        )
    }
}
