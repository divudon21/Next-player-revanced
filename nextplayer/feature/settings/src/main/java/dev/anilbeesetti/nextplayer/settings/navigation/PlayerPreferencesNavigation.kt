package dev.anilbeesetti.nextplayer.settings.navigation

import androidx.compose.runtime.SideEffect
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import dev.anilbeesetti.nextplayer.settings.screens.player.PlayerLayoutScreen
import dev.anilbeesetti.nextplayer.settings.screens.player.PlayerLayoutViewModel
import dev.anilbeesetti.nextplayer.settings.screens.player.PlayerPreferencesScreen
import dev.anilbeesetti.nextplayer.settings.screens.player.PlayerPreferencesViewModel
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Serializable
object PlayerPreferencesRoute : NavKey

@Serializable
object PlayerLayoutRoute : NavKey

fun NavBackStack<NavKey>.navigateToPlayerPreferences() {
    add(element = PlayerPreferencesRoute)
}

fun NavBackStack<NavKey>.navigateToPlayerLayout() {
    add(element = PlayerLayoutRoute)
}

fun EntryProviderScope<NavKey>.playerPreferencesEntry(
    onNavigateUp: () -> Unit,
    onPlayerLayoutClick: () -> Unit = {},
) {
    entry<PlayerPreferencesRoute> {
        val output = PlayerPreferencesViewModel.Output(
            navigateUp = onNavigateUp,
            openPlayerLayout = onPlayerLayoutClick,
        )
        val viewModel = koinViewModel<PlayerPreferencesViewModel>(
            parameters = { parametersOf(output) },
        )
        SideEffect { viewModel.output = output }
        PlayerPreferencesScreen(viewModel = viewModel)
    }
}

fun EntryProviderScope<NavKey>.playerLayoutEntry(onNavigateUp: () -> Unit) {
    entry<PlayerLayoutRoute> {
        val output = PlayerLayoutViewModel.Output(
            navigateUp = onNavigateUp,
        )
        val viewModel = koinViewModel<PlayerLayoutViewModel>(
            parameters = { parametersOf(output) },
        )
        SideEffect { viewModel.output = output }
        PlayerLayoutScreen(viewModel = viewModel)
    }
}
