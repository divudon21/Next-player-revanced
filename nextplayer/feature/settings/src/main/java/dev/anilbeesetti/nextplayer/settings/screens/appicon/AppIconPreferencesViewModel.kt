package dev.anilbeesetti.nextplayer.settings.screens.appicon

import android.graphics.drawable.Drawable
import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import dev.anilbeesetti.nextplayer.core.data.icon.AppIconManager
import dev.anilbeesetti.nextplayer.core.data.repository.PreferencesRepository
import dev.anilbeesetti.nextplayer.core.model.AppIconStyle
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
class AppIconPreferencesViewModel(
    private val preferencesRepository: PreferencesRepository,
    private val appIconManager: AppIconManager,
    @InjectedParam internal var output: Output,
) : MviViewModel<AppIconPreferencesUiState, AppIconPreferencesUiEvent>() {

    data class Output(val navigateUp: () -> Unit)

    private val availableIcons = appIconManager.availableIcons()
    private val selectedIconOverride = MutableStateFlow(value = appIconManager.activeIcon())

    override val state: StateFlow<AppIconPreferencesUiState> = combine(
        preferencesRepository.applicationPreferences,
        selectedIconOverride,
    ) { preferences, systemActiveIcon ->
        val selected = if (availableIcons.size > 1) {
            systemActiveIcon
        } else {
            preferences.appIcon
        }.takeIf { it in availableIcons } ?: AppIconStyle.DEFAULT
        AppIconPreferencesUiState(
            selectedIcon = selected,
            availableIcons = availableIcons,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
        initialValue = AppIconPreferencesUiState(
            selectedIcon = appIconManager.activeIcon()
                .takeIf { it in availableIcons } ?: AppIconStyle.DEFAULT,
            availableIcons = availableIcons,
        ),
    )

    fun previewDrawable(style: AppIconStyle): Drawable? = appIconManager.previewDrawable(style)

    override fun onAction(action: AppIconPreferencesUiEvent) {
        when (action) {
            is AppIconPreferencesUiEvent.NavigateUp -> output.navigateUp()

            is AppIconPreferencesUiEvent.SelectAppIcon -> selectAppIcon(action.style)
        }
    }

    private fun selectAppIcon(style: AppIconStyle) {
        if (style !in availableIcons) return
        val applied = appIconManager.applyIcon(style)
        if (!applied) return
        selectedIconOverride.value = style
        viewModelScope.launch {
            preferencesRepository.updateApplicationPreferences {
                it.copy(appIcon = style)
            }
        }
    }
}

@Immutable
data class AppIconPreferencesUiState(
    val selectedIcon: AppIconStyle = AppIconStyle.DEFAULT,
    val availableIcons: List<AppIconStyle> = listOf(AppIconStyle.DEFAULT),
)

sealed interface AppIconPreferencesUiEvent {
    data object NavigateUp : AppIconPreferencesUiEvent
    data class SelectAppIcon(val style: AppIconStyle) : AppIconPreferencesUiEvent
}
