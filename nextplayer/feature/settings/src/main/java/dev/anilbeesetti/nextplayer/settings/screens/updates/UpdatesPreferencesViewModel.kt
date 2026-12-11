package dev.anilbeesetti.nextplayer.settings.screens.updates

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import dev.anilbeesetti.nextplayer.core.data.repository.PreferencesRepository
import dev.anilbeesetti.nextplayer.core.data.update.AppUpdateRepository
import dev.anilbeesetti.nextplayer.core.data.update.AppUpdateSessionManager
import dev.anilbeesetti.nextplayer.core.model.ApplicationPreferences
import dev.anilbeesetti.nextplayer.core.model.InstalledAppVersion
import dev.anilbeesetti.nextplayer.core.model.UpdateCheckResult
import dev.anilbeesetti.nextplayer.core.ui.base.MviViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel

@KoinViewModel
class UpdatesPreferencesViewModel(
    private val preferencesRepository: PreferencesRepository,
    appUpdateRepository: AppUpdateRepository,
    private val appUpdateSessionManager: AppUpdateSessionManager,
    @InjectedParam internal var output: Output,
) : MviViewModel<UpdatesPreferencesUiState, UpdatesPreferencesUiEvent>() {

    data class Output(val navigateUp: () -> Unit)

    private val installedVersion = appUpdateRepository.getInstalledVersion()
    private val checkResult = MutableStateFlow<UpdateCheckResult?>(null)
    private val isExpanded = MutableStateFlow(false)

    override val state: StateFlow<UpdatesPreferencesUiState> = combine(
        preferencesRepository.applicationPreferences,
        appUpdateSessionManager.isChecking,
        isExpanded,
        checkResult,
    ) { preferences, isChecking, expanded, result ->
        UpdatesPreferencesUiState(
            preferences = preferences,
            installedVersion = installedVersion,
            isChecking = isChecking,
            isExpanded = expanded,
            checkResult = result,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
        initialValue = UpdatesPreferencesUiState(installedVersion = installedVersion),
    )

    override fun onAction(action: UpdatesPreferencesUiEvent) {
        when (action) {
            is UpdatesPreferencesUiEvent.NavigateUp -> output.navigateUp()

            is UpdatesPreferencesUiEvent.ToggleCheckUpdatesExpanded -> {
                val nextExpanded = !isExpanded.value
                isExpanded.value = nextExpanded
                if (nextExpanded && !appUpdateSessionManager.isChecking.value) {
                    launchUpdateCheck()
                }
            }

            is UpdatesPreferencesUiEvent.CheckForUpdates -> {
                isExpanded.value = true
                if (!appUpdateSessionManager.isChecking.value) {
                    launchUpdateCheck()
                }
            }

            is UpdatesPreferencesUiEvent.ToggleAutoCheckUpdates -> {
                viewModelScope.launch {
                    preferencesRepository.updateApplicationPreferences {
                        it.copy(autoCheckUpdates = !it.autoCheckUpdates)
                    }
                }
            }

            is UpdatesPreferencesUiEvent.SetUpdateNotifications -> {
                viewModelScope.launch {
                    preferencesRepository.updateApplicationPreferences {
                        it.copy(updateNotificationsEnabled = action.enabled)
                    }
                }
            }

            is UpdatesPreferencesUiEvent.ToggleBetaUpdates -> {
                viewModelScope.launch {
                    preferencesRepository.updateApplicationPreferences {
                        it.copy(includeBetaUpdates = !it.includeBetaUpdates)
                    }
                }
            }

            is UpdatesPreferencesUiEvent.ToggleShowUpdatePopup -> {
                viewModelScope.launch {
                    preferencesRepository.updateApplicationPreferences {
                        it.copy(showUpdatePopup = !it.showUpdatePopup)
                    }
                }
            }
        }
    }

    private fun launchUpdateCheck() {
        viewModelScope.launch {
            checkResult.value = appUpdateSessionManager.checkNow()
        }
    }
}

@Immutable
data class UpdatesPreferencesUiState(
    val preferences: ApplicationPreferences = ApplicationPreferences(),
    val installedVersion: InstalledAppVersion = InstalledAppVersion(
        versionName = "0.0.0",
        versionCode = 0L,
    ),
    val isChecking: Boolean = false,
    val isExpanded: Boolean = false,
    val checkResult: UpdateCheckResult? = null,
)

sealed interface UpdatesPreferencesUiEvent {
    data object NavigateUp : UpdatesPreferencesUiEvent
    data object ToggleCheckUpdatesExpanded : UpdatesPreferencesUiEvent
    data object CheckForUpdates : UpdatesPreferencesUiEvent
    data object ToggleAutoCheckUpdates : UpdatesPreferencesUiEvent
    data class SetUpdateNotifications(val enabled: Boolean) : UpdatesPreferencesUiEvent
    data object ToggleBetaUpdates : UpdatesPreferencesUiEvent
    data object ToggleShowUpdatePopup : UpdatesPreferencesUiEvent
}
