package dev.anilbeesetti.nextplayer.feature.player.utils

import android.os.Bundle
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import dev.anilbeesetti.nextplayer.core.model.PlaylistItemRecord
import dev.anilbeesetti.nextplayer.core.model.PlaylistRecord
import dev.anilbeesetti.nextplayer.core.model.PlaylistType
import dev.anilbeesetti.nextplayer.core.model.StreamAuthToken
import dev.anilbeesetti.nextplayer.core.model.StreamUriParser
import java.util.Collections
import java.util.IdentityHashMap

object PlaylistPlaybackContract {
    const val EXTRA_PLAYLIST_ID =
        "dev.anilbeesetti.nextplayer.extra.PLAYLIST_ID"
}

private const val EXPLICIT_PLAYLIST_KEY = "dev.anilbeesetti.nextplayer.extra.EXPLICIT_PLAYLIST"
private const val MAX_ERROR_CAUSE_DEPTH = 12

internal val MediaItem.isExplicitPlaylistItem: Boolean
    get() = requestMetadata.extras?.getBoolean(EXPLICIT_PLAYLIST_KEY) == true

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

internal data class PlaylistMediaQueue(val mediaItems: List<MediaItem>, val startIndex: Int)

internal fun PlaylistRecord.toMediaQueue(selectedUri: String): PlaylistMediaQueue? {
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
            )
        },
        startIndex = startIndex,
    )
}

internal fun PlaylistRecord.findMatchingItem(
    selectedUri: String?,
    anchorItem: PlaylistItemRecord? = null,
): PlaylistItemRecord? {
    val anchorUri = anchorItem?.uri ?: selectedUri
    val anchorTitle = anchorItem?.title?.trim()?.takeIf { it.isNotBlank() }
    val anchorVolatileBase = anchorUri?.let(StreamAuthToken::stripVolatileAuthParams)
    val anchorStrippedBase = anchorUri?.let(StreamUriParser::stripOptions)

    return anchorUri?.let { uri -> items.firstOrNull { it.uri == uri } }
        ?: if (anchorVolatileBase != null && anchorTitle != null) {
            items.firstOrNull {
                StreamAuthToken.stripVolatileAuthParams(it.uri) == anchorVolatileBase &&
                    it.title?.trim().equals(
                        anchorTitle,
                        ignoreCase = true,
                    )
            }
        } else {
            null
        }
        ?: anchorVolatileBase?.let { base ->
            items.firstOrNull { StreamAuthToken.stripVolatileAuthParams(it.uri) == base }
        }
        ?: anchorStrippedBase?.let { stripped ->
            items.firstOrNull { StreamUriParser.stripOptions(it.uri) == stripped }
        }
        ?: anchorTitle?.let { title ->
            items.firstOrNull {
                it.title?.trim().equals(
                    title,
                    ignoreCase = true,
                )
            }
        }
}

internal fun PlaylistRecord.shouldProactivelyRefreshM3U(
    selectedItem: PlaylistItemRecord,
    nowEpochSeconds: Long = System.currentTimeMillis() / 1000L,
): Boolean = type == PlaylistType.M3U_URL &&
    !source.isNullOrBlank() &&
    StreamAuthToken.hasExpiredToken(
        rawUriOrSpec = selectedItem.uri,
        nowEpochSeconds = nowEpochSeconds,
    )

@OptIn(UnstableApi::class)
internal fun Throwable.isHttpAuthOrForbiddenError(): Boolean {
    val visited = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
    var current: Throwable? = this
    var depth = 0
    while (current != null && visited.add(current) && depth < MAX_ERROR_CAUSE_DEPTH) {
        if (current is HttpDataSource.InvalidResponseCodeException &&
            (current.responseCode == 401 || current.responseCode == 403)
        ) {
            return true
        }
        current = current.cause
        depth++
    }
    return false
}
