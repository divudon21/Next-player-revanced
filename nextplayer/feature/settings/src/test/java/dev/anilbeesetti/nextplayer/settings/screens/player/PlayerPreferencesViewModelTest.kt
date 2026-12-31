package dev.anilbeesetti.nextplayer.settings.screens.player

import dev.anilbeesetti.nextplayer.core.common.shizuku.ShizukuPermissionController
import dev.anilbeesetti.nextplayer.core.common.shizuku.ShizukuRequestOutcome
import dev.anilbeesetti.nextplayer.core.common.shizuku.ShizukuStatus
import dev.anilbeesetti.nextplayer.core.data.repository.fake.FakePreferencesRepository
import dev.anilbeesetti.nextplayer.core.model.PlayerControlsStyle
import dev.anilbeesetti.nextplayer.core.model.PlayerPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerPreferencesViewModelTest {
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
    fun toggleTunneledPlaybackUpdatesWhenShizukuGranted() = runTest(context = dispatcher) {
        repository.updatePlayerPreferences {
            it.copy(
                autoplay = false,
                preferredAudioLanguage = "en",
            )
        }
        val original = repository.playerPreferences.value
        val shizukuController = FakeShizukuPermissionController(
            initialStatus = ShizukuStatus(
                isBinderAlive = true,
                isPermissionGranted = true,
            ),
        )
        val viewModel = PlayerPreferencesViewModel(
            preferencesRepository = repository,
            shizukuPermissionController = shizukuController,
            PlayerPreferencesViewModel.Output(navigateUp = {}),
        )

        viewModel.onAction(action = PlayerPreferencesUiEvent.ToggleTunneledPlayback)
        advanceUntilIdle()

        assertTrue(repository.playerPreferences.value.enableTunneledPlayback)
        assertEquals(
            original.copy(enableTunneledPlayback = true),
            viewModel.state.value.preferences,
        )

        viewModel.onAction(action = PlayerPreferencesUiEvent.ToggleTunneledPlayback)
        advanceUntilIdle()

        assertFalse(repository.playerPreferences.value.enableTunneledPlayback)
        assertEquals(
            original,
            viewModel.state.value.preferences,
        )
    }

    @Test
    fun toggleTunneledPlaybackIsBlockedWithoutShizukuPermission() = runTest(context = dispatcher) {
        val shizukuController = FakeShizukuPermissionController(
            initialStatus = ShizukuStatus(
                isBinderAlive = true,
                isPermissionGranted = false,
            ),
        )
        val viewModel = PlayerPreferencesViewModel(
            preferencesRepository = repository,
            shizukuPermissionController = shizukuController,
            PlayerPreferencesViewModel.Output(navigateUp = {}),
        )

        viewModel.onAction(action = PlayerPreferencesUiEvent.ToggleTunneledPlayback)
        advanceUntilIdle()

        assertFalse(repository.playerPreferences.value.enableTunneledPlayback)
        assertFalse(viewModel.state.value.preferences.enableTunneledPlayback)
    }

    @Test
    fun revokingShizukuPermissionDisablesSavedTunneledPlayback() = runTest(context = dispatcher) {
        repository.updatePlayerPreferences { it.copy(enableTunneledPlayback = true) }
        val shizukuController = FakeShizukuPermissionController(
            initialStatus = ShizukuStatus(
                isBinderAlive = true,
                isPermissionGranted = true,
            ),
        )
        val viewModel = PlayerPreferencesViewModel(
            preferencesRepository = repository,
            shizukuPermissionController = shizukuController,
            PlayerPreferencesViewModel.Output(navigateUp = {}),
        )
        advanceUntilIdle()
        assertTrue(viewModel.state.value.preferences.enableTunneledPlayback)

        shizukuController.setStatus(
            ShizukuStatus(
                isBinderAlive = true,
                isPermissionGranted = false,
            ),
        )
        advanceUntilIdle()

        assertFalse(repository.playerPreferences.value.enableTunneledPlayback)
        assertFalse(viewModel.state.value.preferences.enableTunneledPlayback)
    }

    @Test
    fun requestShizukuPermissionEmitsOutcomeEffect() = runTest(context = dispatcher) {
        val shizukuController = FakeShizukuPermissionController(
            initialStatus = ShizukuStatus(
                isBinderAlive = false,
                isPermissionGranted = false,
            ),
            outcome = ShizukuRequestOutcome.BINDER_UNAVAILABLE,
        )
        val viewModel = PlayerPreferencesViewModel(
            preferencesRepository = repository,
            shizukuPermissionController = shizukuController,
            PlayerPreferencesViewModel.Output(navigateUp = {}),
        )

        viewModel.onAction(PlayerPreferencesUiEvent.RequestShizukuPermission)
        val effect = viewModel.effects.first()

        assertEquals(
            PlayerPreferencesUiEffect.ShizukuRequestResult(
                outcome = ShizukuRequestOutcome.BINDER_UNAVAILABLE,
            ),
            effect,
        )
    }

    @Test
    fun screenRestoresSavedTunneledPlaybackPreferenceWhenGranted() = runTest(context = dispatcher) {
        repository.updatePlayerPreferences { it.copy(enableTunneledPlayback = true) }
        val shizukuController = FakeShizukuPermissionController(
            initialStatus = ShizukuStatus(
                isBinderAlive = true,
                isPermissionGranted = true,
            ),
        )
        val viewModel = PlayerPreferencesViewModel(
            preferencesRepository = repository,
            shizukuPermissionController = shizukuController,
            PlayerPreferencesViewModel.Output(navigateUp = {}),
        )
        advanceUntilIdle()

        assertTrue(viewModel.state.value.preferences.enableTunneledPlayback)
    }

    @Test
    fun updateBackBufferDurationClampsRangeAndRestoresDefault() = runTest(context = dispatcher) {
        val shizukuController = FakeShizukuPermissionController(
            initialStatus = ShizukuStatus(
                isBinderAlive = true,
                isPermissionGranted = false,
            ),
        )
        val viewModel = PlayerPreferencesViewModel(
            preferencesRepository = repository,
            shizukuPermissionController = shizukuController,
            PlayerPreferencesViewModel.Output(navigateUp = {}),
        )

        viewModel.onAction(action = PlayerPreferencesUiEvent.UpdateBackBufferDuration(value = 120))
        advanceUntilIdle()
        assertEquals(
            120,
            repository.playerPreferences.value.backBufferDuration,
        )

        viewModel.onAction(action = PlayerPreferencesUiEvent.UpdateBackBufferDuration(value = 999))
        advanceUntilIdle()
        assertEquals(
            PlayerPreferences.MAX_BACK_BUFFER_DURATION,
            repository.playerPreferences.value.backBufferDuration,
        )

        viewModel.onAction(action = PlayerPreferencesUiEvent.UpdateBackBufferDuration(value = -10))
        advanceUntilIdle()
        assertEquals(
            PlayerPreferences.MIN_BACK_BUFFER_DURATION,
            repository.playerPreferences.value.backBufferDuration,
        )

        viewModel.onAction(
            action = PlayerPreferencesUiEvent.UpdateBackBufferDuration(
                value = PlayerPreferences.DEFAULT_BACK_BUFFER_DURATION,
            ),
        )
        advanceUntilIdle()
        assertEquals(
            PlayerPreferences.DEFAULT_BACK_BUFFER_DURATION,
            repository.playerPreferences.value.backBufferDuration,
        )
    }

    @Test
    fun updateControlsStyleSetsMutuallyExclusiveStyleFlags() = runTest(context = dispatcher) {
        val shizukuController = FakeShizukuPermissionController(
            initialStatus = ShizukuStatus(
                isBinderAlive = false,
                isPermissionGranted = false,
            ),
        )
        val viewModel = PlayerPreferencesViewModel(
            preferencesRepository = repository,
            shizukuPermissionController = shizukuController,
            PlayerPreferencesViewModel.Output(navigateUp = {}),
        )
        advanceUntilIdle()

        assertEquals(
            PlayerControlsStyle.NORMAL,
            viewModel.state.value.preferences.controlsStyle,
        )

        viewModel.onAction(
            action = PlayerPreferencesUiEvent.UpdateControlsStyle(
                value = PlayerControlsStyle.MATERIAL_3_EXPRESSIVE,
            ),
        )
        advanceUntilIdle()
        assertTrue(repository.playerPreferences.value.useMaterial3ExpressiveControls)
        assertFalse(repository.playerPreferences.value.useMaterialYouControls)
        assertFalse(repository.playerPreferences.value.useCinemaControls)
        assertEquals(
            PlayerControlsStyle.MATERIAL_3_EXPRESSIVE,
            viewModel.state.value.preferences.controlsStyle,
        )

        viewModel.onAction(
            action = PlayerPreferencesUiEvent.UpdateControlsStyle(
                value = PlayerControlsStyle.CINEMA,
            ),
        )
        advanceUntilIdle()
        assertTrue(repository.playerPreferences.value.useCinemaControls)
        assertFalse(repository.playerPreferences.value.useMaterialYouControls)
        assertFalse(repository.playerPreferences.value.useMaterial3ExpressiveControls)
        assertEquals(
            PlayerControlsStyle.CINEMA,
            viewModel.state.value.preferences.controlsStyle,
        )

        viewModel.onAction(
            action = PlayerPreferencesUiEvent.UpdateControlsStyle(
                value = PlayerControlsStyle.MATERIAL_YOU,
            ),
        )
        advanceUntilIdle()
        assertTrue(repository.playerPreferences.value.useMaterialYouControls)
        assertFalse(repository.playerPreferences.value.useMaterial3ExpressiveControls)
        assertFalse(repository.playerPreferences.value.useCinemaControls)
        assertEquals(
            PlayerControlsStyle.MATERIAL_YOU,
            viewModel.state.value.preferences.controlsStyle,
        )

        viewModel.onAction(
            action = PlayerPreferencesUiEvent.UpdateControlsStyle(
                value = PlayerControlsStyle.NORMAL,
            ),
        )
        advanceUntilIdle()
        assertFalse(repository.playerPreferences.value.useMaterialYouControls)
        assertFalse(repository.playerPreferences.value.useMaterial3ExpressiveControls)
        assertFalse(repository.playerPreferences.value.useCinemaControls)
        assertEquals(
            PlayerControlsStyle.NORMAL,
            viewModel.state.value.preferences.controlsStyle,
        )
    }

    @Test
    fun toggleLiquidGlassFlipsAndPersistsPreference() = runTest(context = dispatcher) {
        val shizukuController = FakeShizukuPermissionController(
            initialStatus = ShizukuStatus(
                isBinderAlive = false,
                isPermissionGranted = false,
            ),
        )
        val viewModel = PlayerPreferencesViewModel(
            preferencesRepository = repository,
            shizukuPermissionController = shizukuController,
            PlayerPreferencesViewModel.Output(navigateUp = {}),
        )
        advanceUntilIdle()

        assertFalse(viewModel.state.value.preferences.liquidGlass)

        viewModel.onAction(action = PlayerPreferencesUiEvent.ToggleLiquidGlass)
        advanceUntilIdle()

        assertTrue(repository.playerPreferences.value.liquidGlass)
        assertTrue(viewModel.state.value.preferences.liquidGlass)

        viewModel.onAction(action = PlayerPreferencesUiEvent.ToggleLiquidGlass)
        advanceUntilIdle()

        assertFalse(repository.playerPreferences.value.liquidGlass)
        assertFalse(viewModel.state.value.preferences.liquidGlass)
    }
}

private class FakeShizukuPermissionController(
    initialStatus: ShizukuStatus,
    private val outcome: ShizukuRequestOutcome = ShizukuRequestOutcome.REQUEST_SENT,
) : ShizukuPermissionController {
    private val statusFlow = MutableStateFlow(initialStatus)
    override val status: StateFlow<ShizukuStatus> = statusFlow

    fun setStatus(status: ShizukuStatus) {
        statusFlow.value = status
    }

    override fun refresh() = Unit

    override fun requestPermission(): ShizukuRequestOutcome = outcome
}
