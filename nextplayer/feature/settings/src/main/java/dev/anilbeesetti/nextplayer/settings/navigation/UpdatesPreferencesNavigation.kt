package dev.anilbeesetti.nextplayer.settings.navigation

import androidx.compose.runtime.SideEffect
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import dev.anilbeesetti.nextplayer.settings.screens.updates.UpdatesPreferencesScreen
import dev.anilbeesetti.nextplayer.settings.screens.updates.UpdatesPreferencesViewModel
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Serializable
object UpdatesPreferencesRoute : NavKey

fun NavBackStack<NavKey>.navigateToUpdatesPreferences() {
    add(element = UpdatesPreferencesRoute)
}

fun EntryProviderScope<NavKey>.updatesPreferencesEntry(onNavigateUp: () -> Unit) {
    entry<UpdatesPreferencesRoute> {
        val output = UpdatesPreferencesViewModel.Output(navigateUp = onNavigateUp)
        val viewModel = koinViewModel<UpdatesPreferencesViewModel>(
            parameters = { parametersOf(output) },
        )
        SideEffect { viewModel.output = output }
        UpdatesPreferencesScreen(viewModel = viewModel)
    }
}
