package dev.anilbeesetti.nextplayer.settings.screens.appearance

import androidx.compose.runtime.Stable
import androidx.lifecycle.viewModelScope
import dev.anilbeesetti.nextplayer.core.data.repository.PreferencesRepository
import dev.anilbeesetti.nextplayer.core.model.AppThemeColor
import dev.anilbeesetti.nextplayer.core.model.ApplicationPreferences
import dev.anilbeesetti.nextplayer.core.model.DisplayRefreshRate
import dev.anilbeesetti.nextplayer.core.model.ThemeConfig
import dev.anilbeesetti.nextplayer.core.ui.base.MviViewModel
import dev.anilbeesetti.nextplayer.core.ui.display.DisplayRefreshRateCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel

@KoinViewModel
class AppearancePreferencesViewModel(
    private val preferencesRepository: PreferencesRepository,
    @InjectedParam internal var output: Output,
) : MviViewModel<AppearancePreferencesUiState, AppearancePreferencesEvent>() {

    data class Output(val navigateUp: () -> Unit)

    private val stateInternal = MutableStateFlow(
        value = AppearancePreferencesUiState(
            preferences = preferencesRepository.applicationPreferences.value,
        ),
    )
    override val state: StateFlow<AppearancePreferencesUiState> = stateInternal.asStateFlow()

    init {
        viewModelScope.launch {
            preferencesRepository.applicationPreferences.collect { preferences ->
                stateInternal.update { it.copy(preferences = preferences) }
            }
        }
    }

    override fun onAction(action: AppearancePreferencesEvent) {
        when (action) {
            is AppearancePreferencesEvent.NavigateUp -> output.navigateUp()

            is AppearancePreferencesEvent.UpdateThemeConfig -> updateThemeConfig(action.themeConfig)

            is AppearancePreferencesEvent.ToggleUseHighContrastDarkTheme ->
                toggleUseHighContrastDarkTheme()

            is AppearancePreferencesEvent.UpdateAppThemeColor ->
                updateAppThemeColor(action.appThemeColor)

            is AppearancePreferencesEvent.UpdateDisplayRefreshRateCapabilities ->
                updateDisplayRefreshRateCapabilities(action.capabilities)

            is AppearancePreferencesEvent.UpdateDisplayRefreshRate ->
                updateDisplayRefreshRate(action.refreshRate)
        }
    }

    private fun updateThemeConfig(themeConfig: ThemeConfig) {
        viewModelScope.launch {
            preferencesRepository.updateApplicationPreferences {
                it.copy(themeConfig = themeConfig)
            }
        }
    }

    private fun updateAppThemeColor(appThemeColor: AppThemeColor) {
        viewModelScope.launch {
            preferencesRepository.updateApplicationPreferences {
                it.copy(appThemeColor = appThemeColor)
            }
        }
    }

    private fun toggleUseHighContrastDarkTheme() {
        viewModelScope.launch {
            if (preferencesRepository.applicationPreferences.value.themeConfig == ThemeConfig.OFF) {
                return@launch
            }
            preferencesRepository.updateApplicationPreferences {
                it.copy(useHighContrastDarkTheme = !it.useHighContrastDarkTheme)
            }
        }
    }

    private fun updateDisplayRefreshRateCapabilities(capabilities: DisplayRefreshRateCapabilities) {
        stateInternal.update { current ->
            val clearUnsupported = current.unsupportedRefreshRate != null &&
                current.unsupportedRefreshRate in capabilities.supportedRates
            current.copy(
                refreshRateCapabilities = capabilities,
                unsupportedRefreshRate = if (clearUnsupported) {
                    null
                } else {
                    current.unsupportedRefreshRate
                },
            )
        }
    }

    private fun updateDisplayRefreshRate(refreshRate: DisplayRefreshRate) {
        val supportedRates = stateInternal.value.refreshRateCapabilities.supportedRates
        if (refreshRate !in supportedRates) {
            stateInternal.update { it.copy(unsupportedRefreshRate = refreshRate) }
            return
        }
        stateInternal.update { it.copy(unsupportedRefreshRate = null) }
        viewModelScope.launch {
            preferencesRepository.updateApplicationPreferences {
                it.copy(displayRefreshRate = refreshRate)
            }
        }
    }
}

@Stable
data class AppearancePreferencesUiState(
    val preferences: ApplicationPreferences = ApplicationPreferences(),
    val refreshRateCapabilities: DisplayRefreshRateCapabilities = DisplayRefreshRateCapabilities(),
    val unsupportedRefreshRate: DisplayRefreshRate? = null,
)

sealed interface AppearancePreferencesEvent {
    data object NavigateUp : AppearancePreferencesEvent

    data class UpdateThemeConfig(val themeConfig: ThemeConfig) : AppearancePreferencesEvent
    data object ToggleUseHighContrastDarkTheme : AppearancePreferencesEvent
    data class UpdateAppThemeColor(val appThemeColor: AppThemeColor) : AppearancePreferencesEvent
    data class UpdateDisplayRefreshRateCapabilities(
        val capabilities: DisplayRefreshRateCapabilities,
    ) : AppearancePreferencesEvent

    data class UpdateDisplayRefreshRate(val refreshRate: DisplayRefreshRate) :
        AppearancePreferencesEvent
}
