package dev.anilbeesetti.nextplayer.feature.player.service

import android.content.Context
import android.media.MediaDrmException
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.drm.DrmSession.DrmSessionException
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import androidx.media3.exoplayer.upstream.Loader
import dev.anilbeesetti.nextplayer.core.model.HttpHeaderSanitizer
import dev.anilbeesetti.nextplayer.feature.player.extensions.copy
import dev.anilbeesetti.nextplayer.feature.player.extensions.externalAudio
import dev.anilbeesetti.nextplayer.feature.player.extensions.ffmpegExtraction
import dev.anilbeesetti.nextplayer.feature.player.extensions.forceFfmpegExtraction
import dev.anilbeesetti.nextplayer.feature.player.extensions.videoDecoderMode
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode
import dev.anilbeesetti.nextplayer.feature.player.utils.apiHeaders
import dev.anilbeesetti.nextplayer.feature.player.utils.resolvedStreamHeaders
import dev.anilbeesetti.nextplayer.feature.player.utils.streamPlaybackSpec
import dev.anilbeesetti.nextplayer.feature.player.youtube.YoutubeMediaSourceFactory
import dev.anilbeesetti.nextplayer.feature.player.youtube.YoutubeSourceIOException
import dev.anilbeesetti.nextplayer.feature.player.youtube.YoutubeUrlParser
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegMediaSourceFactory
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.SubtitleRenderingMode
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.withFfmpegSubtitles
import java.io.EOFException
import java.io.FileNotFoundException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import javax.net.ssl.SSLException
import kotlin.coroutines.cancellation.CancellationException

@UnstableApi
internal class ApiMediaSourceFactory(
    private val context: Context,
    private val dataSourceFactory: DataSource.Factory,
    private val httpDataSourceFactoryProvider: (Map<String, String>) -> DataSource.Factory =
        StreamHttpClientFactory::createHttpDataSourceFactory,
    private val youtubeMediaSourceFactory: YoutubeMediaSourceFactory? = null,
    private val applyEmbeddedStyles: () -> Boolean = { true },
) : MediaSource.Factory by DefaultMediaSourceFactory(
    context,
    createStreamExtractorsFactory(context = context),
).setDataSourceFactory(dataSourceFactory) {
    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        val rawStreamUrl = mediaItem.localConfiguration?.uri?.toString() ?: mediaItem.mediaId
        if (YoutubeUrlParser.parse(rawStreamUrl) != null && youtubeMediaSourceFactory != null) {
            val mergedHeaders = HttpHeaderSanitizer.mergeHeaders(
                mediaItem.streamPlaybackSpec?.headers.orEmpty(),
                mediaItem.apiHeaders,
            )
            return youtubeMediaSourceFactory.createMediaSource(
                mediaItem = mediaItem,
                youtubeUrl = rawStreamUrl,
                baseHeaders = mergedHeaders,
            )
        }
        val resolvedHeaders = mediaItem.resolvedStreamHeaders()
        val httpFactory = httpDataSourceFactoryProvider(resolvedHeaders)
        val sources = SchemeDispatchingHttpDataSourceFactory(
            httpFactory = httpFactory,
            fallbackFactory = dataSourceFactory,
        )
        val useEmbeddedStyles = applyEmbeddedStyles()
        if (mediaItem.usesFfmpegExtractor) {
            return FfmpegMediaSourceFactory(sources).createMediaSource(
                item = mediaItem,
                subtitleRenderingMode = if (useEmbeddedStyles) {
                    SubtitleRenderingMode.FFMPEG
                } else {
                    SubtitleRenderingMode.MEDIA3
                },
                strictHdrExtraction = mediaItem.videoDecoderBackend != DecoderMode.FFMPEG,
            )
        }
        val factory = DefaultMediaSourceFactory(
            context,
            createStreamExtractorsFactory(context = context),
        )
            .setDataSourceFactory(sources)
            .setDrmSessionManagerProvider(
                StreamDrmSessionManagerProvider(
                    httpDataSourceFactory = sources,
                    baseHeaders = resolvedHeaders,
                ),
            )
        val mediaSourceFactory = if (useEmbeddedStyles) {
            factory.withFfmpegSubtitles(sources)
        } else {
            factory
        }
        return mediaSourceFactory.createMediaSource(mediaItem)
    }
}

@UnstableApi
internal class RequestHeadersDataSourceFactory(
    private val delegate: DataSource.Factory,
    private val headers: Map<String, String>,
) : DataSource.Factory {
    override fun createDataSource(): DataSource {
        val source = delegate.createDataSource()
        return object : DataSource by source {
            override fun open(dataSpec: DataSpec): Long = source.open(
                if (dataSpec.uri.scheme?.lowercase(Locale.ROOT) in HTTP_SCHEMES) {
                    dataSpec.buildUpon().setHttpRequestHeaders(
                        HttpHeaderSanitizer.mergeHeaders(
                            headers,
                            dataSpec.httpRequestHeaders,
                        ),
                    ).build()
                } else {
                    dataSpec
                },
            )
        }
    }

    private companion object {
        val HTTP_SCHEMES = setOf(
            "http",
            "https",
        )
    }
}

@get:UnstableApi
internal val MediaItem.usesFfmpegExtractor: Boolean
    get() {
        val config = localConfiguration ?: return false
        if (YoutubeUrlParser.isYoutubeUrl(config.uri.toString()) ||
            YoutubeUrlParser.isYoutubeUrl(mediaId)
        ) {
            return false
        }
        if (!mediaMetadata.ffmpegExtraction || config.drmConfiguration != null) return false
        if (config.uri.scheme?.lowercase(Locale.ROOT) in NON_FILE_LIVE_SCHEMES) return false
        return mediaMetadata.forceFfmpegExtraction ||
            Util.inferContentType(
                config.uri,
                config.mimeType,
            ) == C.CONTENT_TYPE_OTHER
    }

internal val MediaItem.videoDecoderBackend: DecoderMode
    get() = when {
        mediaMetadata.videoDecoderMode == DecoderMode.FFMPEG -> DecoderMode.FFMPEG
        usesFfmpegExtractor -> DecoderMode.HW_PLUS
        else -> DecoderMode.HARDWARE
    }

internal fun MediaItem.withVideoDecoder(
    mode: DecoderMode,
    useFfmpegForSoftware: Boolean,
    useFfmpegForAuto: Boolean = mediaMetadata.ffmpegExtraction,
    forceFfmpegExtraction: Boolean = mediaMetadata.forceFfmpegExtraction,
): MediaItem {
    val nextFfmpegExtraction = when (mode) {
        DecoderMode.HW_PLUS -> true
        DecoderMode.FFMPEG -> useFfmpegForSoftware
        DecoderMode.HARDWARE -> false
        DecoderMode.AUTO -> useFfmpegForAuto
    }
    return copy(
        videoDecoderMode = mode,
        ffmpegExtraction = nextFfmpegExtraction,
        forceFfmpegExtraction = nextFfmpegExtraction && forceFfmpegExtraction,
    )
}

@UnstableApi
internal fun MediaItem.canForceFfmpegProgressiveFallback(): Boolean {
    val config = localConfiguration ?: return false
    if (config.drmConfiguration != null) return false
    val scheme = config.uri.scheme?.lowercase(Locale.ROOT)
    return scheme == null || scheme in FILE_LIKE_SCHEMES
}

@UnstableApi
internal fun Throwable.requiresForceFfmpegProgressive(mediaItem: MediaItem): Boolean {
    val config = mediaItem.localConfiguration ?: return false
    if (!mediaItem.canForceFfmpegProgressiveFallback()) return false
    return Util.inferContentType(
        config.uri,
        config.mimeType,
    ) != C.CONTENT_TYPE_OTHER
}

@UnstableApi
internal fun MediaItem.hasPrimaryParserError(
    error: Throwable,
    failedLoadUri: Uri? = null,
): Boolean {
    val config = localConfiguration ?: return false
    if (config.drmConfiguration != null) return false
    if (YoutubeUrlParser.isYoutubeUrl(config.uri.toString()) ||
        YoutubeUrlParser.isYoutubeUrl(mediaId)
    ) {
        return false
    }

    val causes = generateSequence(error) { it.cause }.toList()
    if (causes.any {
            it is SidecarSourceException ||
                it is YoutubeSourceIOException ||
                it is CancellationException ||
                it is InterruptedIOException ||
                it.isNonContainerIoOrDrmError()
        }
    ) {
        return false
    }
    if ((error as? PlaybackException)?.isNonContainerPlaybackError() == true) {
        return false
    }

    val sidecarUris = buildSet {
        addAll(mediaMetadata.externalAudio)
        config.subtitleConfigurations.forEach { add(it.uri) }
    }
    if (failedLoadUri != null && failedLoadUri != config.uri && failedLoadUri in sidecarUris) {
        return false
    }

    val playbackError = error as? PlaybackException
    if (playbackError?.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ||
        playbackError?.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED
    ) {
        return canForceFfmpegProgressiveFallback()
    }

    val isRemoteAdaptiveStream =
        Util.inferContentType(
            config.uri,
            config.mimeType,
        ) != C.CONTENT_TYPE_OTHER && !canForceFfmpegProgressiveFallback()
    if (isRemoteAdaptiveStream) {
        return false
    }

    val parserError = causes.filterIsInstance<ParserException>().firstOrNull()
    if (parserError != null) {
        return when (parserError) {
            is UnrecognizedInputFormatException ->
                parserError.uri == config.uri ||
                    (
                        failedLoadUri != null &&
                            failedLoadUri == parserError.uri &&
                            failedLoadUri !in sidecarUris
                        )

            else -> true
        }
    }

    if (playbackError == null) return false
    return when (playbackError.errorCode) {
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        -> true

        PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
        PlaybackException.ERROR_CODE_UNSPECIFIED,
        -> (playbackError as? ExoPlaybackException)?.type == ExoPlaybackException.TYPE_SOURCE &&
            causes.any { it.isContainerDemuxerCrash() }

        else -> false
    }
}

internal fun MediaItem.isMpegProgramStream(context: Context): Boolean =
    containerMimeType(context) in listOf(
        "video/mpeg",
        "video/mp2p",
    )

// The standard readers preserve embedded TX3G and WebVTT in software mode.
internal fun MediaItem.requiresStandardReaderForSoftware(context: Context): Boolean =
    containerMimeType(context) in listOf(
        "video/mp4",
        "video/webm",
    )

private fun MediaItem.containerMimeType(context: Context): String? {
    val config = localConfiguration ?: return null
    val extension = config.uri.lastPathSegment?.substringAfterLast('.')?.lowercase()
    return config.mimeType ?: if (config.uri.scheme == "content") {
        runCatching { context.contentResolver.getType(config.uri) }.getOrNull()
    } else if (extension == "vob") {
        "video/mpeg"
    } else {
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
    }
}

@UnstableApi
private fun Throwable.isNonContainerIoOrDrmError(): Boolean = when (this) {
    is MediaDrmException,
    is DrmSessionException,
    is UnknownHostException,
    is ConnectException,
    is SocketTimeoutException,
    is SocketException,
    is SSLException,
    is HttpDataSource.CleartextNotPermittedException,
    is HttpDataSource.InvalidResponseCodeException,
    is FileNotFoundException,
    is SecurityException,
    -> true

    else -> false
}

private fun PlaybackException.isNonContainerPlaybackError(): Boolean = when (errorCode) {
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
    PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
    PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED,
    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
    PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
    PlaybackException.ERROR_CODE_REMOTE_ERROR,
    PlaybackException.ERROR_CODE_TIMEOUT,
    -> true

    else -> isDrmErrorCode(errorCode)
}

private fun isDrmErrorCode(errorCode: Int): Boolean =
    errorCode >= PlaybackException.ERROR_CODE_DRM_UNSPECIFIED &&
        errorCode <= PlaybackException.ERROR_CODE_DRM_LICENSE_EXPIRED

@UnstableApi
private fun Throwable.isContainerDemuxerCrash(): Boolean = when (this) {
    is EOFException,
    is Loader.UnexpectedLoaderException,
    is IndexOutOfBoundsException,
    is IllegalStateException,
    is IllegalArgumentException,
    is NegativeArraySizeException,
    is ArithmeticException,
    is NullPointerException,
    -> true

    is DataSourceException ->
        reason == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE

    else -> false
}

private val NON_FILE_LIVE_SCHEMES = setOf(
    "rtsp",
    "rtmp",
    "ssai",
)

private val FILE_LIKE_SCHEMES = setOf(
    "file",
    "content",
    "smb",
    "ftp",
    "sftp",
    "webdav",
)
