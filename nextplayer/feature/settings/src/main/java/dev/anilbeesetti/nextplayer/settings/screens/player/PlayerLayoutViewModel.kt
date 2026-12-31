package dev.anilbeesetti.nextplayer.settings.screens.player

import androidx.compose.runtime.Stable
import androidx.lifecycle.viewModelScope
import dev.anilbeesetti.nextplayer.core.data.repository.PreferencesRepository
import dev.anilbeesetti.nextplayer.core.model.AppThemeColor
import dev.anilbeesetti.nextplayer.core.model.ControlButtonsPosition
import dev.anilbeesetti.nextplayer.core.model.PlayerControlButton
import dev.anilbeesetti.nextplayer.core.model.PlayerControlLayout
import dev.anilbeesetti.nextplayer.core.model.PlayerControlsStyle
import dev.anilbeesetti.nextplayer.core.model.PlayerLayoutRegion
import dev.anilbeesetti.nextplayer.core.model.PlayerPreferences
import dev.anilbeesetti.nextplayer.core.ui.base.MviViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel

@KoinViewModel
class PlayerLayoutViewModel(
    private val preferencesRepository: PreferencesRepository,
    @InjectedParam internal var output: Output,
) : MviViewModel<PlayerLayoutUiState, PlayerLayoutUiEvent>() {

    data class Output(val navigateUp: () -> Unit)

    private val initialPlayerPrefs = preferencesRepository.playerPreferences.value
    private val initialAppPrefs = preferencesRepository.applicationPreferences.value

    private val stateInternal = MutableStateFlow(
        value = PlayerLayoutUiState(
            layout = PlayerControlLayout.from(preferences = initialPlayerPrefs),
            useMaterialYouControls = initialPlayerPrefs.useMaterialYouControls,
            useMaterial3ExpressiveControls = initialPlayerPrefs.useMaterial3ExpressiveControls,
            useCinemaControls = initialPlayerPrefs.useCinemaControls,
            controlButtonsPosition = initialPlayerPrefs.controlButtonsPosition,
            appThemeColor = initialAppPrefs.appThemeColor,
            useHighContrastDarkTheme = initialAppPrefs.useHighContrastDarkTheme,
        ),
    )
    override val state: StateFlow<PlayerLayoutUiState> = stateInternal.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                preferencesRepository.playerPreferences,
                preferencesRepository.applicationPreferences,
            ) { playerPrefs, appPrefs ->
                playerPrefs to appPrefs
            }.collect { (preferences, appPreferences) ->
                val updatedLayout = PlayerControlLayout.from(preferences = preferences)
                stateInternal.update { current ->
                    current.copy(
                        layout = updatedLayout,
                        selectedButton = current.selectedButton?.takeIf {
                            it in updatedLayout.allPlacedButtons
                        },
                        useMaterialYouControls = preferences.useMaterialYouControls,
                        useMaterial3ExpressiveControls = preferences.useMaterial3ExpressiveControls,
                        useCinemaControls = preferences.useCinemaControls,
                        controlButtonsPosition = preferences.controlButtonsPosition,
                        appThemeColor = appPreferences.appThemeColor,
                        useHighContrastDarkTheme = appPreferences.useHighContrastDarkTheme,
                    )
                }
            }
        }
    }

    override fun onAction(action: PlayerLayoutUiEvent) {
        when (action) {
            is PlayerLayoutUiEvent.NavigateUp -> output.navigateUp()

            is PlayerLayoutUiEvent.SelectOrSwapButton -> handleSelectOrSwap(action.button)

            is PlayerLayoutUiEvent.ClearSelection -> stateInternal.update {
                it.copy(selectedButton = null)
            }

            is PlayerLayoutUiEvent.MoveSelectedButton -> {
                val selected = stateInternal.value.selectedButton ?: return
                updateLayout {
                    it.moveButton(
                        button = selected,
                        offset = action.offset,
                    )
                }
            }

            is PlayerLayoutUiEvent.MoveSelectedToRegion -> {
                val selected = stateInternal.value.selectedButton ?: return
                updateLayout {
                    it.moveButtonToRegion(
                        button = selected,
                        targetRegion = action.region,
                    )
                }
            }

            is PlayerLayoutUiEvent.PlaceButtonAt -> {
                stateInternal.update { it.copy(selectedButton = null) }
                updateLayout {
                    it.placeButtonAt(
                        button = action.button,
                        targetRegion = action.region,
                        targetIndex = action.index,
                    )
                }
            }

            is PlayerLayoutUiEvent.RemoveButton -> {
                if (stateInternal.value.selectedButton == action.button) {
                    stateInternal.update { it.copy(selectedButton = null) }
                }
                updateLayout { it.removeButton(button = action.button) }
            }

            is PlayerLayoutUiEvent.AddButton -> {
                val targetRegion = stateInternal.value.addTargetRegion
                updateLayout {
                    it.addButton(
                        button = action.button,
                        targetRegion = targetRegion,
                    )
                }
            }

            is PlayerLayoutUiEvent.UpdateAddTargetRegion -> stateInternal.update {
                it.copy(addTargetRegion = action.region)
            }

            is PlayerLayoutUiEvent.ShowResetDialog -> stateInternal.update {
                it.copy(showResetDialog = true)
            }

            is PlayerLayoutUiEvent.DismissResetDialog -> stateInternal.update {
                it.copy(showResetDialog = false)
            }

            is PlayerLayoutUiEvent.ResetLayout -> {
                stateInternal.update {
                    it.copy(
                        selectedButton = null,
                        showResetDialog = false,
                    )
                }
                updateLayout { PlayerControlLayout.DEFAULT }
            }
        }
    }

    private fun handleSelectOrSwap(button: PlayerControlButton) {
        val currentSelected = stateInternal.value.selectedButton
        when {
            currentSelected == null -> stateInternal.update {
                it.copy(selectedButton = button)
            }

            currentSelected == button -> stateInternal.update {
                it.copy(selectedButton = null)
            }

            else -> {
                stateInternal.update { it.copy(selectedButton = null) }
                updateLayout {
                    it.swapButtons(
                        first = currentSelected,
                        second = button,
                    )
                }
            }
        }
    }

    private fun updateLayout(transform: (PlayerControlLayout) -> PlayerControlLayout) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences { prefs ->
                val current = PlayerControlLayout.from(preferences = prefs)
                val updated = transform(current).sanitized()
                prefs.copy(
                    topControlButtons = updated.topButtons,
                    middleControlButtons = updated.middleButtons,
                    seekbarTopEndControlButtons = updated.seekbarTopEndButtons,
                    bottomControlButtons = updated.bottomButtons,
                )
            }
        }
    }
}

@Stable
data class PlayerLayoutUiState(
    val layout: PlayerControlLayout = PlayerControlLayout.DEFAULT,
    val selectedButton: PlayerControlButton? = null,
    val addTargetRegion: PlayerLayoutRegion? = null,
    val showResetDialog: Boolean = false,
    val useMaterialYouControls: Boolean = false,
    val useMaterial3ExpressiveControls: Boolean = false,
    val useCinemaControls: Boolean = false,
    val controlButtonsPosition: ControlButtonsPosition = ControlButtonsPosition.LEFT,
    val appThemeColor: AppThemeColor = AppThemeColor.TEAL,
    val useHighContrastDarkTheme: Boolean = false,
) {
    val controlsStyle: PlayerControlsStyle
        get() = PlayerPreferences.resolveControlsStyle(
            useMaterialYouControls = useMaterialYouControls,
            useMaterial3ExpressiveControls = useMaterial3ExpressiveControls,
            useCinemaControls = useCinemaControls,
        )
}

sealed interface PlayerLayoutUiEvent {
    data object NavigateUp : PlayerLayoutUiEvent
    data class SelectOrSwapButton(val button: PlayerControlButton) : PlayerLayoutUiEvent
    data object ClearSelection : PlayerLayoutUiEvent
    data class MoveSelectedButton(val offset: Int) : PlayerLayoutUiEvent
    data class MoveSelectedToRegion(val region: PlayerLayoutRegion) : PlayerLayoutUiEvent
    data class PlaceButtonAt(
        val button: PlayerControlButton,
        val region: PlayerLayoutRegion,
        val index: Int,
    ) : PlayerLayoutUiEvent
    data class RemoveButton(val button: PlayerControlButton) : PlayerLayoutUiEvent
    data class AddButton(val button: PlayerControlButton) : PlayerLayoutUiEvent
    data class UpdateAddTargetRegion(val region: PlayerLayoutRegion?) : PlayerLayoutUiEvent
    data object ShowResetDialog : PlayerLayoutUiEvent
    data object DismissResetDialog : PlayerLayoutUiEvent
    data object ResetLayout : PlayerLayoutUiEvent
}
