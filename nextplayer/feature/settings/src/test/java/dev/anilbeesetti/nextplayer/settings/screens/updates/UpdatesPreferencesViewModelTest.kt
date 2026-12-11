package dev.anilbeesetti.nextplayer.settings.screens.updates

import dev.anilbeesetti.nextplayer.core.data.repository.fake.FakeAppUpdateRepository
import dev.anilbeesetti.nextplayer.core.data.repository.fake.FakePreferencesRepository
import dev.anilbeesetti.nextplayer.core.data.update.AppUpdateNotifier
import dev.anilbeesetti.nextplayer.core.data.update.AppUpdateSessionManager
import dev.anilbeesetti.nextplayer.core.model.AppUpdateRelease
import dev.anilbeesetti.nextplayer.core.model.AppVersion
import dev.anilbeesetti.nextplayer.core.model.InstalledAppVersion
import dev.anilbeesetti.nextplayer.core.model.UpdateCheckResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
class UpdatesPreferencesViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val preferencesRepository = FakePreferencesRepository()

    private class RecordingNotifier : AppUpdateNotifier {
        val notifiedTags = mutableListOf<String>()

        override fun notifyUpdateAvailable(release: AppUpdateRelease) {
            notifiedTags.add(release.tagName)
        }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher = dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun togglesUpdateAllFourPreferencesProperly() = runTest(context = dispatcher) {
        val updateRepository = FakeAppUpdateRepository()
        val sessionManager = AppUpdateSessionManager(
            appUpdateRepository = updateRepository,
            preferencesRepository = preferencesRepository,
            appUpdateNotifier = RecordingNotifier(),
        )
        val viewModel = UpdatesPreferencesViewModel(
            preferencesRepository = preferencesRepository,
            appUpdateRepository = updateRepository,
            appUpdateSessionManager = sessionManager,
            output = UpdatesPreferencesViewModel.Output(navigateUp = {}),
        )
        backgroundScope.launch(context = UnconfinedTestDispatcher(testScheduler)) {
            viewModel.state.collect()
        }

        viewModel.onAction(action = UpdatesPreferencesUiEvent.ToggleAutoCheckUpdates)
        viewModel.onAction(
            action = UpdatesPreferencesUiEvent.SetUpdateNotifications(enabled = false),
        )
        viewModel.onAction(action = UpdatesPreferencesUiEvent.ToggleBetaUpdates)
        viewModel.onAction(action = UpdatesPreferencesUiEvent.ToggleShowUpdatePopup)
        advanceUntilIdle()

        val prefs = viewModel.state.value.preferences
        assertFalse(prefs.autoCheckUpdates)
        assertFalse(prefs.updateNotificationsEnabled)
        assertTrue(prefs.includeBetaUpdates)
        assertFalse(prefs.showUpdatePopup)
    }

    @Test
    fun checkForUpdatesExpandsInlineAndCollapsesOnSecondToggle() = runTest(context = dispatcher) {
        val installed = InstalledAppVersion(
            versionName = "1.0.0",
            versionCode = 78L,
        )
        val betaRelease = AppUpdateRelease(
            tagName = "v1.1.0-beta.1",
            name = "NextPlayer v1.1.0-beta.1",
            version = AppVersion.parse(raw = "v1.1.0-beta.1")!!,
            isPreRelease = true,
            releaseNotes = "Beta notes",
            releaseUrl = "https://example.com/beta",
            downloadUrl = "https://example.com/beta.apk",
            publishedAt = "2026-11-29T00:00:00Z",
        )
        val updateRepository = FakeAppUpdateRepository(
            currentInstalledVersion = installed,
            resultProvider = { includeBeta ->
                if (includeBeta) {
                    UpdateCheckResult.UpdateAvailable(
                        installedVersion = installed,
                        release = betaRelease,
                    )
                } else {
                    UpdateCheckResult.UpToDate(installedVersion = installed)
                }
            },
        )
        val sessionManager = AppUpdateSessionManager(
            appUpdateRepository = updateRepository,
            preferencesRepository = preferencesRepository,
            appUpdateNotifier = RecordingNotifier(),
        )
        val viewModel = UpdatesPreferencesViewModel(
            preferencesRepository = preferencesRepository,
            appUpdateRepository = updateRepository,
            appUpdateSessionManager = sessionManager,
            output = UpdatesPreferencesViewModel.Output(navigateUp = {}),
        )
        backgroundScope.launch(context = UnconfinedTestDispatcher(testScheduler)) {
            viewModel.state.collect()
        }

        assertFalse(viewModel.state.value.isExpanded)
        assertNull(viewModel.state.value.checkResult)

        viewModel.onAction(action = UpdatesPreferencesUiEvent.ToggleCheckUpdatesExpanded)
        advanceUntilIdle()
        assertTrue(viewModel.state.value.isExpanded)
        assertTrue(viewModel.state.value.checkResult is UpdateCheckResult.UpToDate)
        assertEquals(
            false,
            updateRepository.lastIncludeBeta,
        )

        viewModel.onAction(action = UpdatesPreferencesUiEvent.ToggleCheckUpdatesExpanded)
        advanceUntilIdle()
        assertFalse(viewModel.state.value.isExpanded)

        viewModel.onAction(action = UpdatesPreferencesUiEvent.ToggleBetaUpdates)
        advanceUntilIdle()
        viewModel.onAction(action = UpdatesPreferencesUiEvent.CheckForUpdates)
        advanceUntilIdle()

        assertTrue(viewModel.state.value.isExpanded)
        assertEquals(
            true,
            updateRepository.lastIncludeBeta,
        )
        assertTrue(viewModel.state.value.checkResult is UpdateCheckResult.UpdateAvailable)
    }

    @Test
    fun appLaunchAutoCheckRespectsFlagsAndNotifiesOnce() = runTest(context = dispatcher) {
        val installed = InstalledAppVersion(
            versionName = "1.0.0",
            versionCode = 78L,
        )
        val release = AppUpdateRelease(
            tagName = "v1.0.1",
            name = "NextPlayer v1.0.1",
            version = AppVersion.parse(raw = "v1.0.1")!!,
            isPreRelease = false,
            releaseNotes = "Bug fixes",
            releaseUrl = "https://example.com/v1.0.1",
            downloadUrl = "https://example.com/v1.0.1.apk",
            publishedAt = "2026-11-29T00:00:00Z",
        )
        val notifier = RecordingNotifier()
        val updateRepository = FakeAppUpdateRepository(
            currentInstalledVersion = installed,
            resultProvider = {
                UpdateCheckResult.UpdateAvailable(
                    installedVersion = installed,
                    release = release,
                )
            },
        )
        val sessionManager = AppUpdateSessionManager(
            appUpdateRepository = updateRepository,
            preferencesRepository = preferencesRepository,
            appUpdateNotifier = notifier,
        )

        sessionManager.checkOnAppLaunch()
        sessionManager.checkOnAppLaunch()

        assertEquals(
            listOf("v1.0.1"),
            notifier.notifiedTags,
        )
        assertEquals(
            release,
            sessionManager.pendingPopupRelease.value,
        )

        sessionManager.dismissPopup()
        assertNull(sessionManager.pendingPopupRelease.value)
    }
}
