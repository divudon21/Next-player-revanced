package dev.anilbeesetti.nextplayer.core.data.update

import dev.anilbeesetti.nextplayer.core.common.di.DiQualifiers
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.koin.core.annotation.Named
import org.koin.core.annotation.Single

interface ReleasesRemoteDataSource {
    suspend fun fetchReleases(): List<RemoteReleasePayload>
}

@Single
class GitHubReleasesRemoteDataSource(
    @Named(DiQualifiers.IO_DISPATCHER) private val ioDispatcher: CoroutineDispatcher,
) : ReleasesRemoteDataSource {

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun fetchReleases(): List<RemoteReleasePayload> = withContext(ioDispatcher) {
        val connection = (URL(RELEASES_API_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty(
                "Accept",
                "application/vnd.github+json",
            )
            setRequestProperty(
                "X-GitHub-Api-Version",
                "2022-11-28",
            )
            setRequestProperty(
                "User-Agent",
                "NextPlayer-Android",
            )
        }
        try {
            val responseCode = connection.responseCode
            if (responseCode !in 200..299) {
                throw IllegalStateException("GitHub API returned HTTP $responseCode")
            }
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            json.decodeFromString(
                deserializer = ListSerializer(RemoteReleasePayload.serializer()),
                string = body,
            )
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val RELEASES_API_URL =
            "https://api.github.com/repos/divudon21/Next-player-revanced/releases?per_page=20"
        const val TIMEOUT_MS = 10_000
    }
}
