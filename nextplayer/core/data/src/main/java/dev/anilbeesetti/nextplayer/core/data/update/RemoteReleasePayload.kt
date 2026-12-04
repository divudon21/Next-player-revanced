package dev.anilbeesetti.nextplayer.core.data.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class RemoteReleaseAssetPayload(
    val name: String = "",
    @SerialName("browser_download_url")
    val browserDownloadUrl: String = "",
)

@Serializable
data class RemoteReleasePayload(
    @SerialName("tag_name")
    val tagName: String = "",
    val name: String = "",
    val prerelease: Boolean = false,
    val draft: Boolean = false,
    val body: String = "",
    @SerialName("html_url")
    val htmlUrl: String = "",
    @SerialName("published_at")
    val publishedAt: String = "",
    val assets: List<RemoteReleaseAssetPayload> = emptyList(),
)
