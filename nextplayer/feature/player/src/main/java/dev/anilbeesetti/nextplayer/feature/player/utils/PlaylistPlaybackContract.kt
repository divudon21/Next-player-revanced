package dev.anilbeesetti.nextplayer.feature.player.utils

import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import dev.anilbeesetti.nextplayer.core.model.PlaylistRecord

object PlaylistPlaybackContract {
    const val EXTRA_PLAYLIST_ID =
        "dev.anilbeesetti.nextplayer.extra.PLAYLIST_ID"
}

private const val EXPLICIT_PLAYLIST_KEY = "dev.anilbeesetti.nextplayer.extra.EXPLICIT_PLAYLIST"
private const val REQUEST_PLAYLIST_ID_KEY = "dev.anilbeesetti.nextplayer.extra.REQUEST_PLAYLIST_ID"

internal val MediaItem.isExplicitPlaylistItem: Boolean
    get() = requestMetadata.extras?.getBoolean(EXPLICIT_PLAYLIST_KEY) == true

internal val MediaItem.playlistId: Long?
    get() = requestMetadata.extras
        ?.takeIf { it.containsKey(REQUEST_PLAYLIST_ID_KEY) }
        ?.getLong(REQUEST_PLAYLIST_ID_KEY)

internal fun MediaItem.asExplicitPlaylistItem(): MediaItem = buildUpon()
    .setRequestMetadata(
        requestMetadata.buildUpon().setExtras(
            (requestMetadata.extras?.let(block = ::Bundle) ?: Bundle()).apply {
                putBoolean(
                    EXPLICIT_PLAYLIST_KEY,
                    true,
                )
            },
        ).build(),
    ).build()

internal fun MediaItem.withPlaylistId(playlistId: Long): MediaItem = buildUpon()
    .setRequestMetadata(
        requestMetadata.buildUpon().setExtras(
            (requestMetadata.extras?.let(block = ::Bundle) ?: Bundle()).apply {
                putLong(
                    REQUEST_PLAYLIST_ID_KEY,
                    playlistId,
                )
            },
        ).build(),
    ).build()

internal data class PlaylistMediaQueue(val mediaItems: List<MediaItem>, val startIndex: Int)

internal fun PlaylistRecord.toMediaQueue(
    selectedUri: String,
    playlistId: Long? = null,
): PlaylistMediaQueue? {
    val startIndex = items.indexOfFirst { it.uri == selectedUri }
        .takeIf { it >= 0 }
        ?: return null

    return PlaylistMediaQueue(
        mediaItems = items.map { item ->
            buildStreamMediaItem(
                rawUri = item.uri,
                mediaId = item.uri,
                mediaMetadata = MediaMetadata.Builder()
                    .setTitle(item.title)
                    .setArtworkUri(
                        item.tvgLogo
                            ?.takeIf(predicate = String::isNotBlank)
                            ?.toUri(),
                    )
                    .build(),
                isExplicitPlaylist = true,
            ).let { mediaItem ->
                if (playlistId != null) mediaItem.withPlaylistId(playlistId) else mediaItem
            }
        },
        startIndex = startIndex,
    )
}
