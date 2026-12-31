package dev.anilbeesetti.nextplayer.settings.screens.player

import androidx.compose.runtime.Stable
import androidx.lifecycle.viewModelScope
import dev.anilbeesetti.nextplayer.core.common.extensions.round
import dev.anilbeesetti.nextplayer.core.common.shizuku.ShizukuPermissionController
import dev.anilbeesetti.nextplayer.core.common.shizuku.ShizukuRequestOutcome
import dev.anilbeesetti.nextplayer.core.common.shizuku.ShizukuStatus
import dev.anilbeesetti.nextplayer.core.data.repository.PreferencesRepository
import dev.anilbeesetti.nextplayer.core.model.ControlButtonsPosition
import dev.anilbeesetti.nextplayer.core.model.PlayerControlsStyle
import dev.anilbeesetti.nextplayer.core.model.PlayerPreferences
import dev.anilbeesetti.nextplayer.core.model.Resume
import dev.anilbeesetti.nextplayer.core.model.ScreenOrientation
import dev.anilbeesetti.nextplayer.core.ui.base.MviViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel

@KoinViewModel
class PlayerPreferencesViewModel(
    private val preferencesRepository: PreferencesRepository,
    private val shizukuPermissionController: ShizukuPermissionController,
    @InjectedParam internal var output: Output,
) : MviViewModel<PlayerPreferencesUiState, PlayerPreferencesUiEvent>() {

    data class Output(val navigateUp: () -> Unit, val openPlayerLayout: () -> Unit = {})

    private val stateInternal = MutableStateFlow(
        value = PlayerPreferencesUiState(
            preferences = preferencesRepository.playerPreferences.value,
            shizukuStatus = shizukuPermissionController.status.value,
        ),
    )
    override val state: StateFlow<PlayerPreferencesUiState> = stateInternal.asStateFlow()

    private val effectsChannel = Channel<PlayerPreferencesUiEffect>(capacity = Channel.BUFFERED)
    val effects: Flow<PlayerPreferencesUiEffect> = effectsChannel.receiveAsFlow()

    init {
        viewModelScope.launch {
            preferencesRepository.playerPreferences.collect { preferences ->
                stateInternal.update { it.copy(preferences = preferences) }
            }
        }
        viewModelScope.launch {
            shizukuPermissionController.status.collect { shizukuStatus ->
                stateInternal.update { it.copy(shizukuStatus = shizukuStatus) }
                if (shizukuStatus.isBinderAlive &&
                    !shizukuStatus.isPermissionGranted &&
                    preferencesRepository.playerPreferences.value.enableTunneledPlayback
                ) {
                    preferencesRepository.updatePlayerPreferences {
                        it.copy(enableTunneledPlayback = false)
                    }
                }
            }
        }
    }

    override fun onAction(action: PlayerPreferencesUiEvent) {
        when (action) {
            is PlayerPreferencesUiEvent.NavigateUp -> output.navigateUp()

            is PlayerPreferencesUiEvent.OpenPlayerLayout -> output.openPlayerLayout()

            is PlayerPreferencesUiEvent.ShowDialog -> showDialog(action.value)

            is PlayerPreferencesUiEvent.UpdatePlaybackResume -> updatePlaybackResume(action.resume)

            is PlayerPreferencesUiEvent.ToggleAutoplay -> toggleAutoplay()

            is PlayerPreferencesUiEvent.ToggleTunneledPlayback -> toggleTunneledPlayback()

            is PlayerPreferencesUiEvent.RequestShizukuPermission -> requestShizukuPermission()

            is PlayerPreferencesUiEvent.RefreshShizukuStatus ->
                shizukuPermissionController.refresh()

            is PlayerPreferencesUiEvent.ToggleAutoPip -> toggleAutoPip()

            is PlayerPreferencesUiEvent.ToggleAutoBackgroundPlay -> toggleAutoBackgroundPlay()

            is PlayerPreferencesUiEvent.ToggleRememberBrightnessLevel ->
                toggleRememberBrightnessLevel()

            is PlayerPreferencesUiEvent.ToggleRememberSelections -> toggleRememberSelections()

            is PlayerPreferencesUiEvent.UpdatePreferredPlayerOrientation ->
                updatePreferredPlayerOrientation(
                    action.value,
                )

            is PlayerPreferencesUiEvent.UpdatePreferredControlButtonsPosition ->
                updatePreferredControlButtonsPosition(
                    action.value,
                )

            is PlayerPreferencesUiEvent.UpdateDefaultPlaybackSpeed -> updateDefaultPlaybackSpeed(
                action.value,
            )

            is PlayerPreferencesUiEvent.UpdateBackBufferDuration -> updateBackBufferDuration(
                action.value,
            )

            is PlayerPreferencesUiEvent.UpdateControlAutoHideTimeout ->
                updateControlAutoHideTimeout(
                    action.value,
                )

            is PlayerPreferencesUiEvent.UpdateControlsStyle ->
                updateControlsStyle(action.value)

            is PlayerPreferencesUiEvent.ToggleLiquidGlass -> toggleLiquidGlass()
        }
    }

    private fun showDialog(value: PlayerPreferenceDialog?) {
        stateInternal.update { it.copy(showDialog = value) }
    }

    private fun updatePlaybackResume(resume: Resume) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences {
                it.copy(
                    resume = resume,
                )
            }
        }
    }

    private fun toggleAutoplay() {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences { it.copy(autoplay = !it.autoplay) }
        }
    }

    private fun toggleAutoPip() {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences { it.copy(autoPip = !it.autoPip) }
        }
    }

    private fun toggleTunneledPlayback() {
        viewModelScope.launch {
            if (!shizukuPermissionController.status.value.isPermissionGranted) {
                if (preferencesRepository.playerPreferences.value.enableTunneledPlayback) {
                    preferencesRepository.updatePlayerPreferences {
                        it.copy(enableTunneledPlayback = false)
                    }
                }
                return@launch
            }
            preferencesRepository.updatePlayerPreferences {
                it.copy(enableTunneledPlayback = !it.enableTunneledPlayback)
            }
        }
    }

    private fun requestShizukuPermission() {
        val outcome = shizukuPermissionController.requestPermission()
        effectsChannel.trySend(
            element = PlayerPreferencesUiEffect.ShizukuRequestResult(outcome = outcome),
        )
    }

    private fun toggleAutoBackgroundPlay() {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences {
                it.copy(autoBackgroundPlay = !it.autoBackgroundPlay)
            }
        }
    }

    private fun toggleRememberBrightnessLevel() {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences {
                it.copy(rememberPlayerBrightness = !it.rememberPlayerBrightness)
            }
        }
    }

    private fun toggleRememberSelections() {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences {
                it.copy(rememberSelections = !it.rememberSelections)
            }
        }
    }

    private fun updatePreferredPlayerOrientation(value: ScreenOrientation) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences {
                it.copy(playerScreenOrientation = value)
            }
        }
    }

    private fun updatePreferredControlButtonsPosition(value: ControlButtonsPosition) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences {
                it.copy(controlButtonsPosition = value)
            }
        }
    }

    private fun updateDefaultPlaybackSpeed(value: Float) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences {
                it.copy(defaultPlaybackSpeed = value.round(decimalPlaces = 1))
            }
        }
    }

    private fun updateBackBufferDuration(value: Int) {
        val clamped = value.coerceIn(
            PlayerPreferences.MIN_BACK_BUFFER_DURATION,
            PlayerPreferences.MAX_BACK_BUFFER_DURATION,
        )
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences {
                it.copy(backBufferDuration = clamped)
            }
        }
    }

    private fun updateControlAutoHideTimeout(value: Int) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences {
                it.copy(controllerAutoHideTimeout = value)
            }
        }
    }

    private fun updateControlsStyle(value: PlayerControlsStyle) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences {
                when (value) {
                    PlayerControlsStyle.NORMAL -> it.copy(
                        useMaterialYouControls = false,
                        useMaterial3ExpressiveControls = false,
                        useCinemaControls = false,
                    )

                    PlayerControlsStyle.MATERIAL_YOU -> it.copy(
                        useMaterialYouControls = true,
                        useMaterial3ExpressiveControls = false,
                        useCinemaControls = false,
                    )

                    PlayerControlsStyle.MATERIAL_3_EXPRESSIVE -> it.copy(
                        useMaterialYouControls = false,
                        useMaterial3ExpressiveControls = true,
                        useCinemaControls = false,
                    )

                    PlayerControlsStyle.CINEMA -> it.copy(
                        useMaterialYouControls = false,
                        useMaterial3ExpressiveControls = false,
                        useCinemaControls = true,
                    )
                }
            }
        }
    }

    private fun toggleLiquidGlass() {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences {
                it.copy(liquidGlass = !it.liquidGlass)
            }
        }
    }
}

@Stable
data class PlayerPreferencesUiState(
    val showDialog: PlayerPreferenceDialog? = null,
    val preferences: PlayerPreferences = PlayerPreferences(),
    val shizukuStatus: ShizukuStatus = ShizukuStatus(),
)

sealed interface PlayerPreferencesUiEffect {
    data class ShizukuRequestResult(val outcome: ShizukuRequestOutcome) :
        PlayerPreferencesUiEffect
}

sealed interface PlayerPreferenceDialog {
    data object ControlButtonsDialog : PlayerPreferenceDialog
    data object BackBufferDialog : PlayerPreferenceDialog
}

sealed interface PlayerPreferencesUiEvent {
    data object NavigateUp : PlayerPreferencesUiEvent
    data object OpenPlayerLayout : PlayerPreferencesUiEvent

    data class ShowDialog(val value: PlayerPreferenceDialog?) : PlayerPreferencesUiEvent
    data class UpdatePlaybackResume(val resume: Resume) : PlayerPreferencesUiEvent
    data object ToggleAutoplay : PlayerPreferencesUiEvent
    data object ToggleTunneledPlayback : PlayerPreferencesUiEvent
    data object RequestShizukuPermission : PlayerPreferencesUiEvent
    data object RefreshShizukuStatus : PlayerPreferencesUiEvent
    data object ToggleAutoPip : PlayerPreferencesUiEvent
    data object ToggleAutoBackgroundPlay : PlayerPreferencesUiEvent
    data object ToggleRememberBrightnessLevel : PlayerPreferencesUiEvent
    data object ToggleRememberSelections : PlayerPreferencesUiEvent
    data class UpdatePreferredPlayerOrientation(val value: ScreenOrientation) :
        PlayerPreferencesUiEvent
    data class UpdatePreferredControlButtonsPosition(val value: ControlButtonsPosition) :
        PlayerPreferencesUiEvent
    data class UpdateDefaultPlaybackSpeed(val value: Float) : PlayerPreferencesUiEvent
    data class UpdateBackBufferDuration(val value: Int) : PlayerPreferencesUiEvent
    data class UpdateControlAutoHideTimeout(val value: Int) : PlayerPreferencesUiEvent
    data class UpdateControlsStyle(val value: PlayerControlsStyle) : PlayerPreferencesUiEvent
    data object ToggleLiquidGlass : PlayerPreferencesUiEvent
}
