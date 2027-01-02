package dev.anilbeesetti.nextplayer.settings.screens.appicon

import dev.anilbeesetti.nextplayer.core.data.repository.fake.FakeAppIconManager
import dev.anilbeesetti.nextplayer.core.data.repository.fake.FakePreferencesRepository
import dev.anilbeesetti.nextplayer.core.model.AppIconStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppIconPreferencesViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val preferencesRepository = FakePreferencesRepository()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher = dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun exposesAvailableIconsAndDefaultsToCurrentIcon() = runTest(context = dispatcher) {
        val iconManager = FakeAppIconManager()
        val viewModel = AppIconPreferencesViewModel(
            preferencesRepository = preferencesRepository,
            appIconManager = iconManager,
            output = AppIconPreferencesViewModel.Output(navigateUp = {}),
        )
        backgroundScope.launch(context = UnconfinedTestDispatcher(testScheduler)) {
            viewModel.state.collect()
        }
        advanceUntilIdle()

        assertEquals(
            AppIconStyle.DEFAULT,
            viewModel.state.value.selectedIcon,
        )
        assertEquals(
            listOf(AppIconStyle.DEFAULT),
            viewModel.state.value.availableIcons,
        )
    }

    @Test
    fun selectAppIconAppliesIconAndPersistsPreference() = runTest(context = dispatcher) {
        val iconManager = FakeAppIconManager()
        val viewModel = AppIconPreferencesViewModel(
            preferencesRepository = preferencesRepository,
            appIconManager = iconManager,
            output = AppIconPreferencesViewModel.Output(navigateUp = {}),
        )
        backgroundScope.launch(context = UnconfinedTestDispatcher(testScheduler)) {
            viewModel.state.collect()
        }

        viewModel.onAction(
            action = AppIconPreferencesUiEvent.SelectAppIcon(style = AppIconStyle.DEFAULT),
        )
        advanceUntilIdle()

        assertEquals(
            listOf(AppIconStyle.DEFAULT),
            iconManager.appliedIcons,
        )
        assertEquals(
            AppIconStyle.DEFAULT,
            preferencesRepository.applicationPreferences.value.appIcon,
        )
    }

    @Test
    fun navigateUpInvokesOutputCallback() = runTest(context = dispatcher) {
        var navigatedUp = false
        val viewModel = AppIconPreferencesViewModel(
            preferencesRepository = preferencesRepository,
            appIconManager = FakeAppIconManager(),
            output = AppIconPreferencesViewModel.Output(navigateUp = { navigatedUp = true }),
        )

        viewModel.onAction(action = AppIconPreferencesUiEvent.NavigateUp)

        assertTrue(navigatedUp)
    }
}
