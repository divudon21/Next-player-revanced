package dev.anilbeesetti.nextplayer.settings.screens.appearance

import dev.anilbeesetti.nextplayer.core.data.repository.fake.FakePreferencesRepository
import dev.anilbeesetti.nextplayer.core.model.DisplayRefreshRate
import dev.anilbeesetti.nextplayer.core.model.ThemeConfig
import dev.anilbeesetti.nextplayer.core.ui.display.DisplayRefreshRateCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    @Test
    fun refreshRateDefaultsToAutoAndRejectsUnsupportedRates() = runTest(context = dispatcher) {
        val viewModel = AppearancePreferencesViewModel(
            preferencesRepository = repository,
            output = AppearancePreferencesViewModel.Output(navigateUp = {}),
        )
        assertEquals(
            DisplayRefreshRate.AUTO,
            viewModel.state.value.preferences.displayRefreshRate,
        )

        val sixtyHzCapabilities = DisplayRefreshRateCapabilities(
            maxSupportedHz = 60,
            currentRefreshRateHz = 60,
            supportedRates = setOf(
                DisplayRefreshRate.AUTO,
                DisplayRefreshRate.HZ_60,
            ),
        )
        viewModel.onAction(
            AppearancePreferencesEvent.UpdateDisplayRefreshRateCapabilities(
                capabilities = sixtyHzCapabilities,
            ),
        )

        viewModel.onAction(
            AppearancePreferencesEvent.UpdateDisplayRefreshRate(
                refreshRate = DisplayRefreshRate.HZ_120,
            ),
        )
        advanceUntilIdle()
        assertEquals(
            DisplayRefreshRate.AUTO,
            viewModel.state.value.preferences.displayRefreshRate,
        )
        assertEquals(
            DisplayRefreshRate.HZ_120,
            viewModel.state.value.unsupportedRefreshRate,
        )

        viewModel.onAction(
            AppearancePreferencesEvent.UpdateDisplayRefreshRate(
                refreshRate = DisplayRefreshRate.HZ_60,
            ),
        )
        advanceUntilIdle()
        assertEquals(
            DisplayRefreshRate.HZ_60,
            viewModel.state.value.preferences.displayRefreshRate,
        )
        assertNull(viewModel.state.value.unsupportedRefreshRate)

        val highHzCapabilities = DisplayRefreshRateCapabilities(
            maxSupportedHz = 144,
            currentRefreshRateHz = 120,
            supportedRates = DisplayRefreshRate.entries.toSet(),
        )
        viewModel.onAction(
            AppearancePreferencesEvent.UpdateDisplayRefreshRateCapabilities(
                capabilities = highHzCapabilities,
            ),
        )
        viewModel.onAction(
            AppearancePreferencesEvent.UpdateDisplayRefreshRate(
                refreshRate = DisplayRefreshRate.HZ_144,
            ),
        )
        advanceUntilIdle()
        assertEquals(
            DisplayRefreshRate.HZ_144,
            viewModel.state.value.preferences.displayRefreshRate,
        )
        assertNull(viewModel.state.value.unsupportedRefreshRate)
    }
}
