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
    private val dialogResult = MutableStateFlow<UpdateCheckResult?>(null)

    override val state: StateFlow<UpdatesPreferencesUiState> = combine(
        preferencesRepository.applicationPreferences,
        appUpdateSessionManager.isChecking,
        dialogResult,
    ) { preferences, isChecking, result ->
        UpdatesPreferencesUiState(
            preferences = preferences,
            installedVersion = installedVersion,
            isChecking = isChecking,
            dialogResult = result,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
        initialValue = UpdatesPreferencesUiState(installedVersion = installedVersion),
    )

    override fun onAction(action: UpdatesPreferencesUiEvent) {
        when (action) {
            is UpdatesPreferencesUiEvent.NavigateUp -> output.navigateUp()

            is UpdatesPreferencesUiEvent.CheckForUpdates -> {
                viewModelScope.launch {
                    dialogResult.value = appUpdateSessionManager.checkNow()
                }
            }

            is UpdatesPreferencesUiEvent.DismissCheckDialog -> {
                dialogResult.value = null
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
}

@Immutable
data class UpdatesPreferencesUiState(
    val preferences: ApplicationPreferences = ApplicationPreferences(),
    val installedVersion: InstalledAppVersion = InstalledAppVersion(
        versionName = "0.0.0",
        versionCode = 0L,
    ),
    val isChecking: Boolean = false,
    val dialogResult: UpdateCheckResult? = null,
)

sealed interface UpdatesPreferencesUiEvent {
    data object NavigateUp : UpdatesPreferencesUiEvent
    data object CheckForUpdates : UpdatesPreferencesUiEvent
    data object DismissCheckDialog : UpdatesPreferencesUiEvent
    data object ToggleAutoCheckUpdates : UpdatesPreferencesUiEvent
    data class SetUpdateNotifications(val enabled: Boolean) : UpdatesPreferencesUiEvent
    data object ToggleBetaUpdates : UpdatesPreferencesUiEvent
    data object ToggleShowUpdatePopup : UpdatesPreferencesUiEvent
}
