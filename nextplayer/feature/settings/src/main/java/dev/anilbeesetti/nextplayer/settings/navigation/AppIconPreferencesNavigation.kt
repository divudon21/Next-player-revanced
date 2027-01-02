package dev.anilbeesetti.nextplayer.settings.navigation

import androidx.compose.runtime.SideEffect
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import dev.anilbeesetti.nextplayer.settings.screens.appicon.AppIconPreferencesScreen
import dev.anilbeesetti.nextplayer.settings.screens.appicon.AppIconPreferencesViewModel
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Serializable
object AppIconPreferencesRoute : NavKey

fun NavBackStack<NavKey>.navigateToAppIconPreferences() {
    add(element = AppIconPreferencesRoute)
}

fun EntryProviderScope<NavKey>.appIconPreferencesEntry(onNavigateUp: () -> Unit) {
    entry<AppIconPreferencesRoute> {
        val output = AppIconPreferencesViewModel.Output(navigateUp = onNavigateUp)
        val viewModel = koinViewModel<AppIconPreferencesViewModel>(
            parameters = { parametersOf(output) },
        )
        SideEffect { viewModel.output = output }
        AppIconPreferencesScreen(viewModel = viewModel)
    }
}
