package dev.anilbeesetti.nextplayer.core.data.update

import dev.anilbeesetti.nextplayer.core.model.AppUpdateRelease
import dev.anilbeesetti.nextplayer.core.model.AppVersion
import dev.anilbeesetti.nextplayer.core.model.InstalledAppVersion
import dev.anilbeesetti.nextplayer.core.model.UpdateCheckResult
import kotlinx.coroutines.CancellationException
import org.koin.core.annotation.Single

interface AppUpdateRepository {
    fun getInstalledVersion(): InstalledAppVersion
    suspend fun checkForUpdates(includeBeta: Boolean): UpdateCheckResult
}

@Single
class GitHubAppUpdateRepository(
    private val releasesRemoteDataSource: ReleasesRemoteDataSource,
    private val installedAppInfoProvider: InstalledAppInfoProvider,
) : AppUpdateRepository {

    override fun getInstalledVersion(): InstalledAppVersion =
        installedAppInfoProvider.getInstalledVersion()

    override suspend fun checkForUpdates(includeBeta: Boolean): UpdateCheckResult {
        val installedVersion = installedAppInfoProvider.getInstalledVersion()
        return try {
            val releases = releasesRemoteDataSource.fetchReleases()
            val candidates = releases.mapNotNull { payload ->
                if (payload.draft) return@mapNotNull null
                val parsedVersion = AppVersion.parse(raw = payload.tagName)
                    ?: AppVersion.parse(raw = payload.name)
                    ?: return@mapNotNull null
                val isPreRelease = payload.prerelease || parsedVersion.isPreRelease
                if (!includeBeta && isPreRelease) return@mapNotNull null
                val downloadUrl = selectDownloadUrl(
                    payload = payload,
                    supportedAbis = installedAppInfoProvider.supportedAbis(),
                )
                AppUpdateRelease(
                    tagName = payload.tagName.ifBlank { parsedVersion.formatted },
                    name = payload.name.ifBlank { payload.tagName },
                    version = parsedVersion,
                    isPreRelease = isPreRelease,
                    releaseNotes = payload.body.trim(),
                    releaseUrl = payload.htmlUrl,
                    downloadUrl = downloadUrl,
                    publishedAt = payload.publishedAt,
                )
            }

            val latestRelease = candidates.maxWithOrNull(
                comparator = compareBy<AppUpdateRelease> { it.version }
                    .thenBy { !it.isPreRelease },
            ) ?: return UpdateCheckResult.UpToDate(
                installedVersion = installedVersion,
                latestVersion = null,
            )

            if (installedVersion.isOlderThan(remoteVersion = latestRelease.version)) {
                UpdateCheckResult.UpdateAvailable(
                    installedVersion = installedVersion,
                    release = latestRelease,
                )
            } else {
                UpdateCheckResult.UpToDate(
                    installedVersion = installedVersion,
                    latestVersion = latestRelease.version,
                )
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (exception: Exception) {
            UpdateCheckResult.Error(
                installedVersion = installedVersion,
                message = exception.message ?: exception::class.simpleName.orEmpty(),
            )
        }
    }

    private fun selectDownloadUrl(
        payload: RemoteReleasePayload,
        supportedAbis: List<String>,
    ): String {
        val apkAssets = payload.assets.filter { asset ->
            asset.name.endsWith(
                suffix = ".apk",
                ignoreCase = true,
            ) && asset.browserDownloadUrl.isNotBlank()
        }

        for (abi in supportedAbis) {
            val abiAsset = apkAssets.firstOrNull { asset ->
                asset.name.contains(
                    other = abi,
                    ignoreCase = true,
                )
            }
            if (abiAsset != null) return abiAsset.browserDownloadUrl
        }

        val universalAsset = apkAssets.firstOrNull { asset ->
            asset.name.contains(
                other = "universal",
                ignoreCase = true,
            )
        }
        if (universalAsset != null) return universalAsset.browserDownloadUrl

        val firstApk = apkAssets.firstOrNull()
        if (firstApk != null) return firstApk.browserDownloadUrl

        return payload.htmlUrl
    }
}
