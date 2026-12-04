package dev.anilbeesetti.nextplayer.core.data.update

import dev.anilbeesetti.nextplayer.core.data.repository.PreferencesRepository
import dev.anilbeesetti.nextplayer.core.model.AppUpdateRelease
import dev.anilbeesetti.nextplayer.core.model.UpdateCheckResult
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.koin.core.annotation.Single

@Single
class AppUpdateSessionManager(
    private val appUpdateRepository: AppUpdateRepository,
    private val preferencesRepository: PreferencesRepository,
    private val appUpdateNotifier: AppUpdateNotifier,
) {
    private val launchCheckExecuted = AtomicBoolean(false)
    private val checkMutex = Mutex()
    private var lastNotifiedTag: String? = null

    private val _isChecking = MutableStateFlow(false)
    val isChecking: StateFlow<Boolean> = _isChecking.asStateFlow()

    private val _lastResult = MutableStateFlow<UpdateCheckResult?>(null)
    val lastResult: StateFlow<UpdateCheckResult?> = _lastResult.asStateFlow()

    private val _pendingPopupRelease = MutableStateFlow<AppUpdateRelease?>(null)
    val pendingPopupRelease: StateFlow<AppUpdateRelease?> = _pendingPopupRelease.asStateFlow()

    suspend fun checkOnAppLaunch() {
        if (!launchCheckExecuted.compareAndSet(
                false,
                true,
            )
        ) {
            return
        }
        val prefs = preferencesRepository.readApplicationPreferences()
        if (!prefs.autoCheckUpdates) return

        val result = runUpdateCheck(includeBeta = prefs.includeBetaUpdates)
        if (result is UpdateCheckResult.UpdateAvailable) {
            if (prefs.updateNotificationsEnabled && lastNotifiedTag != result.release.tagName) {
                lastNotifiedTag = result.release.tagName
                appUpdateNotifier.notifyUpdateAvailable(release = result.release)
            }
            if (prefs.showUpdatePopup) {
                _pendingPopupRelease.value = result.release
            }
        }
    }

    suspend fun checkNow(): UpdateCheckResult {
        val prefs = preferencesRepository.readApplicationPreferences()
        return runUpdateCheck(includeBeta = prefs.includeBetaUpdates)
    }

    fun dismissPopup() {
        _pendingPopupRelease.value = null
    }

    private suspend fun runUpdateCheck(includeBeta: Boolean): UpdateCheckResult =
        checkMutex.withLock {
            _isChecking.value = true
            try {
                val result = appUpdateRepository.checkForUpdates(includeBeta = includeBeta)
                _lastResult.value = result
                result
            } finally {
                _isChecking.value = false
            }
        }
}
