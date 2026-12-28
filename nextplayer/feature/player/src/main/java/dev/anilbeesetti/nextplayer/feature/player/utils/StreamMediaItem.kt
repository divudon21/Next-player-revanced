package dev.anilbeesetti.nextplayer.feature.player.utils

import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import dev.anilbeesetti.nextplayer.core.model.HttpHeaderSanitizer
import dev.anilbeesetti.nextplayer.core.model.StreamAuthToken
import dev.anilbeesetti.nextplayer.core.model.StreamDrmScheme
import dev.anilbeesetti.nextplayer.core.model.StreamPlaybackSpec
import dev.anilbeesetti.nextplayer.core.model.StreamUriParser
import dev.anilbeesetti.nextplayer.feature.player.youtube.YoutubeTarget
import dev.anilbeesetti.nextplayer.feature.player.youtube.YoutubeUrlParser
import java.util.UUID

internal const val API_HEADERS_KEY = "dev.anilbeesetti.nextplayer.api.HEADERS"
internal const val API_POSITION_KEY = "dev.anilbeesetti.nextplayer.api.POSITION"
internal const val STREAM_SPEC_JSON_KEY = "dev.anilbeesetti.nextplayer.extra.STREAM_SPEC"
internal const val CLEAR_KEY_JSON_KEY = "dev.anilbeesetti.nextplayer.extra.CLEAR_KEY_JSON"
internal const val CLEAR_KEY_COUNT_KEY = "dev.anilbeesetti.nextplayer.extra.CLEAR_KEY_COUNT"

internal val MediaItem.apiHeaders: Map<String, String>
    get() = requestMetadata.extras?.getBundle(API_HEADERS_KEY)?.let { headers ->
        headers.keySet().associateWith { headers.getString(it).orEmpty() }
    }.orEmpty()

internal fun MediaItem.resolvedStreamHeaders(): Map<String, String> {
    val mergedHeaders = HttpHeaderSanitizer.mergeHeaders(
        streamPlaybackSpec?.headers.orEmpty(),
        apiHeaders,
    )
    val rawStreamUrl = localConfiguration?.uri?.toString() ?: mediaId
    return StreamAuthToken.withMirroredQueryAuthCookies(
        streamUri = rawStreamUrl,
        headers = mergedHeaders,
    )
}

internal val MediaItem.hasApiPosition: Boolean
    get() = requestMetadata.extras?.getBoolean(API_POSITION_KEY) == true

internal val MediaItem.streamPlaybackSpec: StreamPlaybackSpec?
    get() = StreamUriParser.fromJsonString(
        requestMetadata.extras?.getString(STREAM_SPEC_JSON_KEY),
    )

internal val MediaItem.clearKeyPayloadJson: String?
    get() = requestMetadata.extras?.getString(CLEAR_KEY_JSON_KEY)

internal val MediaItem.clearKeyCount: Int
    get() = requestMetadata.extras?.getInt(
        CLEAR_KEY_COUNT_KEY,
        0,
    ) ?: 0

internal fun StreamDrmScheme.toDrmUuid(): UUID = when (this) {
    StreamDrmScheme.WIDEVINE -> C.WIDEVINE_UUID
    StreamDrmScheme.CLEARKEY -> C.CLEARKEY_UUID
    StreamDrmScheme.PLAYREADY -> C.PLAYREADY_UUID
}

internal fun buildStreamMediaItem(
    rawUri: String,
    mediaId: String = rawUri,
    fallbackMimeType: String? = null,
    mediaMetadata: MediaMetadata = MediaMetadata.EMPTY,
    subtitleConfigurations: List<MediaItem.SubtitleConfiguration> = emptyList(),
    extraHeaders: Map<String, String> = emptyMap(),
    rawHeadersBundle: Bundle? = null,
    hasApiPosition: Boolean = false,
    isExplicitPlaylist: Boolean = false,
): MediaItem {
    val parsedSpec = StreamUriParser.parse(rawUri)
    val canonicalYoutubeTarget =
        YoutubeUrlParser.parse(parsedSpec.streamUri) as? YoutubeTarget.Video
    val effectiveMediaId = if (mediaId == rawUri && canonicalYoutubeTarget != null) {
        canonicalYoutubeTarget.canonicalUrl
    } else {
        mediaId
    }
    val sanitizedExtra = HttpHeaderSanitizer.sanitizeHeaders(extraHeaders)
    val combinedHeaders = if (parsedSpec.headers.isNotEmpty() && sanitizedExtra.isNotEmpty()) {
        HttpHeaderSanitizer.mergeHeaders(
            parsedSpec.headers,
            sanitizedExtra,
        )
    } else if (parsedSpec.headers.isNotEmpty()) {
        parsedSpec.headers
    } else {
        sanitizedExtra
    }
    val effectiveSpec = parsedSpec.copy(headers = combinedHeaders)
    val effectiveFallbackMimeType = if (canonicalYoutubeTarget != null) {
        null
    } else {
        fallbackMimeType
    }
    val resolvedMimeType = effectiveSpec.manifestType?.mimeType ?: effectiveFallbackMimeType
    val drmConfiguration = effectiveSpec.toDrmConfiguration()

    val headersBundle = if (parsedSpec.headers.isEmpty() && rawHeadersBundle != null) {
        Bundle(rawHeadersBundle)
    } else {
        Bundle().apply {
            combinedHeaders.forEach { (name, value) ->
                putString(
                    name,
                    value,
                )
            }
        }
    }

    val requestExtras = Bundle().apply {
        putBundle(
            API_HEADERS_KEY,
            headersBundle,
        )
        if (hasApiPosition) {
            putBoolean(
                API_POSITION_KEY,
                true,
            )
        }
        if (effectiveSpec.hasPlaybackOptions) {
            putString(
                STREAM_SPEC_JSON_KEY,
                StreamUriParser.toJsonString(effectiveSpec),
            )
        }
        effectiveSpec.clearKeyJson?.let {
            putString(
                CLEAR_KEY_JSON_KEY,
                it,
            )
            putInt(
                CLEAR_KEY_COUNT_KEY,
                effectiveSpec.clearKeyCount,
            )
        }
    }

    return MediaItem.Builder()
        .setUri(effectiveSpec.streamUri.toUri())
        .setMediaId(effectiveMediaId)
        .setMimeType(resolvedMimeType)
        .setDrmConfiguration(drmConfiguration)
        .setMediaMetadata(mediaMetadata)
        .setSubtitleConfigurations(subtitleConfigurations)
        .setRequestMetadata(
            MediaItem.RequestMetadata.Builder()
                .setMediaUri(effectiveSpec.streamUri.toUri())
                .setExtras(requestExtras)
                .build(),
        )
        .build()
        .let { item ->
            if (isExplicitPlaylist) item.asExplicitPlaylistItem() else item
        }
}

internal fun MediaItem.withRestoredStreamConfiguration(): MediaItem {
    val currentConfig = localConfiguration
    if (YoutubeUrlParser.isYoutubeUrl(currentConfig?.uri?.toString() ?: mediaId)) {
        return this
    }
    val spec = streamPlaybackSpec ?: StreamUriParser.parse(mediaId).takeIf { it.hasPlaybackOptions }
    if (spec == null) {
        if (currentConfig != null) return this
        val fallbackUri = requestMetadata.mediaUri ?: mediaId.takeIf { it.isNotBlank() }?.toUri()
            ?: return this
        return buildUpon().setUri(fallbackUri).build()
    }
    val expectedUri = spec.streamUri.toUri()
    val expectedMimeType = spec.manifestType?.mimeType ?: currentConfig?.mimeType
    val expectedDrm = spec.toDrmConfiguration()
    val alreadyConfigured = currentConfig != null &&
        currentConfig.uri == expectedUri &&
        currentConfig.mimeType == expectedMimeType &&
        currentConfig.drmConfiguration == expectedDrm &&
        (!spec.clearKeyJson.isNullOrBlank() == !clearKeyPayloadJson.isNullOrBlank())

    if (alreadyConfigured) return this

    val mergedHeaders = HttpHeaderSanitizer.mergeHeaders(
        spec.headers,
        apiHeaders,
    )
    val mergedSpec = spec.copy(headers = mergedHeaders)
    val existingExtras = requestMetadata.extras?.let(::Bundle) ?: Bundle()
    existingExtras.putString(
        STREAM_SPEC_JSON_KEY,
        StreamUriParser.toJsonString(mergedSpec),
    )
    mergedSpec.clearKeyJson?.let {
        existingExtras.putString(
            CLEAR_KEY_JSON_KEY,
            it,
        )
        existingExtras.putInt(
            CLEAR_KEY_COUNT_KEY,
            mergedSpec.clearKeyCount,
        )
    }
    if (mergedHeaders.isNotEmpty()) {
        existingExtras.putBundle(
            API_HEADERS_KEY,
            Bundle().apply {
                mergedHeaders.forEach { (name, value) ->
                    putString(
                        name,
                        value,
                    )
                }
            },
        )
    }

    return buildUpon()
        .setUri(expectedUri)
        .setMimeType(expectedMimeType)
        .setDrmConfiguration(expectedDrm)
        .setRequestMetadata(
            requestMetadata.buildUpon()
                .setMediaUri(expectedUri)
                .setExtras(existingExtras)
                .build(),
        )
        .build()
}

private fun StreamPlaybackSpec.toDrmConfiguration(): MediaItem.DrmConfiguration? {
    val scheme = effectiveDrmScheme ?: return null
    val hasLocalClearKey = !clearKeyJson.isNullOrBlank()
    val multiSession = drmMultiSession ?: !hasLocalClearKey
    val builder = MediaItem.DrmConfiguration.Builder(scheme.toDrmUuid())
        .setMultiSession(multiSession)
        .setPlayClearContentWithoutKey(true)

    if (!hasLocalClearKey) {
        drmLicenseUri?.takeIf { it.isNotBlank() }?.let { uri ->
            builder.setLicenseUri(uri)
            builder.setForceDefaultLicenseUri(true)
        }
        if (drmLicenseHeaders.isNotEmpty()) {
            builder.setLicenseRequestHeaders(drmLicenseHeaders)
        }
    }
    return builder.build()
}
