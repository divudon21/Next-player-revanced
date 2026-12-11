package dev.anilbeesetti.nextplayer.core.data.repository.fake

import dev.anilbeesetti.nextplayer.core.data.update.AppUpdateRepository
import dev.anilbeesetti.nextplayer.core.model.InstalledAppVersion
import dev.anilbeesetti.nextplayer.core.model.UpdateCheckResult

class FakeAppUpdateRepository(
    var currentInstalledVersion: InstalledAppVersion = InstalledAppVersion(
        versionName = "1.0.2-beta.1",
        versionCode = 3L,
    ),
    var resultProvider: suspend (Boolean) -> UpdateCheckResult = {
        UpdateCheckResult.UpToDate(installedVersion = currentInstalledVersion)
    },
) : AppUpdateRepository {

    var lastIncludeBeta: Boolean? = null
        private set

    override fun getInstalledVersion(): InstalledAppVersion = currentInstalledVersion

    override suspend fun checkForUpdates(includeBeta: Boolean): UpdateCheckResult {
        lastIncludeBeta = includeBeta
        return resultProvider(includeBeta)
    }
}
