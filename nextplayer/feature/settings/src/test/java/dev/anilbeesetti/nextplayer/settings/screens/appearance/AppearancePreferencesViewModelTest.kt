package dev.anilbeesetti.nextplayer.settings.screens.appearance

import dev.anilbeesetti.nextplayer.core.data.repository.fake.FakePreferencesRepository
import dev.anilbeesetti.nextplayer.core.model.ThemeConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppearancePreferencesViewModelTest {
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
    fun highContrastDarkThemeCannotBeToggledWhenThemeIsLight() = runTest(context = dispatcher) {
        repository.updateApplicationPreferences {
            it.copy(
                themeConfig = ThemeConfig.OFF,
                useHighContrastDarkTheme = false,
            )
        }
        val viewModel = AppearancePreferencesViewModel(
            preferencesRepository = repository,
            output = AppearancePreferencesViewModel.Output(navigateUp = {}),
        )

        viewModel.onAction(AppearancePreferencesEvent.ToggleUseHighContrastDarkTheme)
        advanceUntilIdle()
        assertFalse(viewModel.state.value.preferences.useHighContrastDarkTheme)

        repository.updateApplicationPreferences { it.copy(useHighContrastDarkTheme = true) }
        advanceUntilIdle()
        viewModel.onAction(AppearancePreferencesEvent.ToggleUseHighContrastDarkTheme)
        advanceUntilIdle()
        assertTrue(viewModel.state.value.preferences.useHighContrastDarkTheme)

        viewModel.onAction(AppearancePreferencesEvent.UpdateThemeConfig(ThemeConfig.ON))
        advanceUntilIdle()
        viewModel.onAction(AppearancePreferencesEvent.ToggleUseHighContrastDarkTheme)
        advanceUntilIdle()
        assertFalse(viewModel.state.value.preferences.useHighContrastDarkTheme)
    }
}
