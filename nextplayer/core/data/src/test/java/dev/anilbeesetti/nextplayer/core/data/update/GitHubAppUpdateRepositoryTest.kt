package dev.anilbeesetti.nextplayer.core.data.update

import dev.anilbeesetti.nextplayer.core.model.InstalledAppVersion
import dev.anilbeesetti.nextplayer.core.model.UpdateCheckResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubAppUpdateRepositoryTest {

    private class FakeRemoteDataSource(
        private val releases: List<RemoteReleasePayload> = emptyList(),
        private val failure: Exception? = null,
    ) : ReleasesRemoteDataSource {
        override suspend fun fetchReleases(): List<RemoteReleasePayload> {
            failure?.let { throw it }
            return releases
        }
    }

    private class FakeInstalledAppInfoProvider(
        private val installed: InstalledAppVersion,
        private val abis: List<String> = listOf(
            "arm64-v8a",
            "armeabi-v7a",
        ),
    ) : InstalledAppInfoProvider {
        override fun getInstalledVersion(): InstalledAppVersion = installed
        override fun supportedAbis(): List<String> = abis
    }

    @Test
    fun returnsUpToDateWhenLatestTagMatchesInstalledVersion() = runTest {
        val repository = GitHubAppUpdateRepository(
            releasesRemoteDataSource = FakeRemoteDataSource(
                releases = listOf(
                    RemoteReleasePayload(
                        tagName = "v1.0.0",
                        name = "NextPlayer v1.0.0",
                        prerelease = false,
                        draft = false,
                        htmlUrl = "https://github.com/divudon21/Next-player-revanced/releases",
                    ),
                ),
            ),
            installedAppInfoProvider = FakeInstalledAppInfoProvider(
                installed = InstalledAppVersion(
                    versionName = "1.0.0",
                    versionCode = 78L,
                ),
            ),
        )

        val result = repository.checkForUpdates(includeBeta = false)
        assertTrue(result is UpdateCheckResult.UpToDate)
    }

    @Test
    fun ignoresBetaAndDraftReleasesUnlessBetaIsEnabled() = runTest {
        val repository = GitHubAppUpdateRepository(
            releasesRemoteDataSource = FakeRemoteDataSource(
                releases = listOf(
                    RemoteReleasePayload(
                        tagName = "v1.2.0",
                        draft = true,
                        htmlUrl = "https://example.com/draft",
                    ),
                    RemoteReleasePayload(
                        tagName = "v1.1.0-beta.1",
                        prerelease = true,
                        htmlUrl = "https://example.com/beta",
                        assets = listOf(
                            RemoteReleaseAssetPayload(
                                name = "NextPlayer-v1.1.0-beta.1-arm64-v8a.apk",
                                browserDownloadUrl = "https://example.com/beta-arm64.apk",
                            ),
                        ),
                    ),
                    RemoteReleasePayload(
                        tagName = "v1.0.0",
                        prerelease = false,
                        htmlUrl = "https://example.com/v1.0.0",
                    ),
                ),
            ),
            installedAppInfoProvider = FakeInstalledAppInfoProvider(
                installed = InstalledAppVersion(
                    versionName = "1.0.0",
                    versionCode = 78L,
                ),
            ),
        )

        val stableOnly = repository.checkForUpdates(includeBeta = false)
        assertTrue(stableOnly is UpdateCheckResult.UpToDate)

        val withBeta = repository.checkForUpdates(includeBeta = true)
        assertTrue(withBeta is UpdateCheckResult.UpdateAvailable)
        val available = withBeta as UpdateCheckResult.UpdateAvailable
        assertEquals(
            "v1.1.0-beta.1",
            available.release.tagName,
        )
        assertEquals(
            "https://example.com/beta-arm64.apk",
            available.release.downloadUrl,
        )
    }

    @Test
    fun selectsAbiMatchedApkBeforeUniversalAndFallsBackToErrorOnFailure() = runTest {
        val repository = GitHubAppUpdateRepository(
            releasesRemoteDataSource = FakeRemoteDataSource(
                releases = listOf(
                    RemoteReleasePayload(
                        tagName = "v1.0.1",
                        htmlUrl = "https://example.com/v1.0.1",
                        assets = listOf(
                            RemoteReleaseAssetPayload(
                                name = "NextPlayer-v1.0.1-universal.apk",
                                browserDownloadUrl = "https://example.com/universal.apk",
                            ),
                            RemoteReleaseAssetPayload(
                                name = "NextPlayer-v1.0.1-armeabi-v7a.apk",
                                browserDownloadUrl = "https://example.com/v7a.apk",
                            ),
                        ),
                    ),
                ),
            ),
            installedAppInfoProvider = FakeInstalledAppInfoProvider(
                installed = InstalledAppVersion(
                    versionName = "1.0.0",
                    versionCode = 78L,
                ),
                abis = listOf(
                    "arm64-v8a",
                    "armeabi-v7a",
                ),
            ),
        )

        val result = repository.checkForUpdates(includeBeta = false)
        assertTrue(result is UpdateCheckResult.UpdateAvailable)
        assertEquals(
            "https://example.com/v7a.apk",
            (result as UpdateCheckResult.UpdateAvailable).release.downloadUrl,
        )

        val errorRepository = GitHubAppUpdateRepository(
            releasesRemoteDataSource = FakeRemoteDataSource(
                failure = IllegalStateException("Network unreachable"),
            ),
            installedAppInfoProvider = FakeInstalledAppInfoProvider(
                installed = InstalledAppVersion(
                    versionName = "1.0.0",
                    versionCode = 78L,
                ),
            ),
        )
        val errorResult = errorRepository.checkForUpdates(includeBeta = false)
        assertTrue(errorResult is UpdateCheckResult.Error)
        assertEquals(
            "Network unreachable",
            (errorResult as UpdateCheckResult.Error).message,
        )
    }
}
