package dev.anilbeesetti.nextplayer.feature.player.ui

import android.media.MediaCodec
import android.media.MediaDrm
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaLibraryInfo
import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.drm.DrmSession
import androidx.media3.exoplayer.drm.MediaDrmCallbackException
import androidx.media3.exoplayer.mediacodec.MediaCodecRenderer
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import dev.anilbeesetti.nextplayer.core.model.StreamAuthToken
import dev.anilbeesetti.nextplayer.feature.player.youtube.YoutubeExtractionException
import dev.anilbeesetti.nextplayer.feature.player.youtube.YoutubeSourceIOException
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Collections
import java.util.IdentityHashMap

internal data class FormattedPlaybackError(
    val summary: String,
    val technicalDetails: String,
    val clipboardReport: String,
)

@OptIn(UnstableApi::class)
internal object PlaybackErrorDiagnostics {
    private const val MAX_CAUSE_DEPTH = 12
    private const val MAX_URL_LENGTH = 260
    private const val MAX_BODY_SNIPPET_LENGTH = 160
    private val htmlTagRegex = Regex(pattern = "<[^>]+>")
    private val whitespaceRegex = Regex(pattern = "\\s+")
    private val diagnosticResponseHeaders = listOf(
        "Server",
        "Date",
        "X-Cache",
        "X-Cache-Key",
        "CF-Ray",
        "WWW-Authenticate",
    )

    fun format(
        error: PlaybackException?,
        mediaUri: String? = null,
        requestHeaders: Map<String, String> = emptyMap(),
        fallbackMessage: String? = null,
        appVersion: String? = null,
        androidVersion: String? = null,
        deviceModel: String? = null,
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L,
    ): FormattedPlaybackError? {
        if (error == null) return null

        val causes = collectCauses(error)
        val summary = resolveSummary(
            error = error,
            causes = causes,
            fallbackMessage = fallbackMessage,
        )
        val technicalLines = buildTechnicalLines(
            error = error,
            causes = causes,
            mediaUri = mediaUri,
            requestHeaders = requestHeaders,
            nowEpochSeconds = nowEpochSeconds,
        )
        val technicalDetails = technicalLines.joinToString(separator = "\n")
        val clipboardReport = buildString {
            appVersion?.takeIf { it.isNotBlank() }?.let { appendLine("App: $it") }
            androidVersion?.takeIf { it.isNotBlank() }?.let { appendLine("Android: $it") }
            deviceModel?.takeIf { it.isNotBlank() }?.let { appendLine("Device: $it") }
            mediaUri?.takeIf { it.isNotBlank() }?.let {
                appendLine("Stream: ${truncateUrl(it)}")
            }
            appendLine("Summary: $summary")
            if (technicalDetails.isNotBlank()) {
                append(technicalDetails)
            }
        }.trimEnd()

        return FormattedPlaybackError(
            summary = summary,
            technicalDetails = technicalDetails,
            clipboardReport = clipboardReport,
        )
    }

    fun formatLogMessage(
        error: PlaybackException,
        mediaUri: String? = null,
        requestHeaders: Map<String, String> = emptyMap(),
    ): String {
        val formatted = format(
            error = error,
            mediaUri = mediaUri,
            requestHeaders = requestHeaders,
        ) ?: return "${error.errorCodeName} (${error.errorCode})"
        return buildString {
            append(formatted.summary)
            if (formatted.technicalDetails.isNotBlank()) {
                append('\n')
                append(formatted.technicalDetails)
            }
        }
    }

    private fun resolveSummary(
        error: PlaybackException,
        causes: List<Throwable>,
        fallbackMessage: String?,
    ): String {
        causes.firstNotNullOfOrNull { cause ->
            when (cause) {
                is YoutubeSourceIOException -> cause.userMessage
                is YoutubeExtractionException -> cause.userMessage
                else -> null
            }
        }?.let { return it }

        val invalidResponse = causes.filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
            .firstOrNull()
        if (invalidResponse != null) {
            val statusText = invalidResponse.responseMessage
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let { " $it" }
                .orEmpty()
            return "HTTP ${invalidResponse.responseCode}$statusText"
        }

        val invalidContentType = causes
            .filterIsInstance<HttpDataSource.InvalidContentTypeException>()
            .firstOrNull()
        if (invalidContentType != null) {
            return "Unexpected HTTP content type: ${invalidContentType.contentType}"
        }

        val initException = causes
            .filterIsInstance<MediaCodecRenderer.DecoderInitializationException>()
            .firstOrNull()
        if (initException != null) {
            val codecName = initException.codecInfo?.name?.let { " ($it)" }.orEmpty()
            val mime = initException.mimeType ?: "unknown"
            return "Decoder init failed for $mime$codecName"
        }

        val cryptoException = causes.filterIsInstance<MediaCodec.CryptoException>()
            .firstOrNull()
        if (cryptoException != null) {
            val detail = cryptoException.message?.takeIf { it.isNotBlank() }
                ?: "errorCode=${cryptoException.errorCode}"
            return "DRM crypto error: $detail"
        }

        val baseMessage = error.message
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val rootCause = causes.lastOrNull()?.takeIf { it !== error }
        val rootDetail = rootCause?.let { cause ->
            val name = cause.javaClass.simpleName.ifBlank { "Exception" }
            val msg = cause.message?.trim()?.takeIf { it.isNotEmpty() }
            if (msg != null) "$name: $msg" else name
        }

        return when {
            baseMessage != null && rootDetail != null && !baseMessage.contains(rootDetail) ->
                "$baseMessage ($rootDetail)"

            baseMessage != null -> baseMessage

            rootDetail != null -> rootDetail

            fallbackMessage != null -> fallbackMessage

            else -> error.errorCodeName
        }
    }

    private fun buildTechnicalLines(
        error: PlaybackException,
        causes: List<Throwable>,
        mediaUri: String?,
        requestHeaders: Map<String, String>,
        nowEpochSeconds: Long,
    ): List<String> = buildList {
        add("Code: ${error.errorCodeName} (${error.errorCode})")

        if (error is ExoPlaybackException) {
            val typeName = when (error.type) {
                ExoPlaybackException.TYPE_SOURCE -> "SOURCE"
                ExoPlaybackException.TYPE_RENDERER -> "RENDERER"
                ExoPlaybackException.TYPE_UNEXPECTED -> "UNEXPECTED"
                ExoPlaybackException.TYPE_REMOTE -> "REMOTE"
                else -> "OTHER(${error.type})"
            }
            add("Type: $typeName")
            if (error.type == ExoPlaybackException.TYPE_RENDERER) {
                val renderer = error.rendererName ?: "unknown"
                add("Renderer: $renderer (index=${error.rendererIndex})")
                error.rendererFormat?.let { format ->
                    add("Format: ${describeFormat(format)}")
                }
            }
        }

        val httpException = causes.filterIsInstance<HttpDataSource.HttpDataSourceException>()
            .firstOrNull()
        val hasHttpCauseUrl = httpException != null || causes.any {
            it is MediaDrmCallbackException
        }
        if (!hasHttpCauseUrl && !mediaUri.isNullOrBlank()) {
            add("Stream: ${truncateUrl(mediaUri)}")
        }

        if (hasHttpCauseUrl) {
            val failingUri = httpException?.dataSpec?.uri?.toString() ?: mediaUri
            val effectiveHeaders = StreamAuthToken.withMirroredQueryAuthCookies(
                streamUri = failingUri ?: mediaUri,
                headers = requestHeaders,
            )
            val userAgent = effectiveHeaders.headerIgnoreCase("User-Agent")
            add(
                if (!userAgent.isNullOrBlank()) {
                    "Request User-Agent: $userAgent"
                } else {
                    "Request User-Agent: <default ${MediaLibraryInfo.VERSION_SLASHY}>"
                },
            )
            effectiveHeaders.headerIgnoreCase("Referer")?.let { add("Request Referer: $it") }
            effectiveHeaders.headerIgnoreCase("Origin")?.let { add("Request Origin: $it") }
            val cookieHeader = effectiveHeaders.headerIgnoreCase("Cookie")
            if (cookieHeader.isNullOrBlank()) {
                add("Request Cookies: <none>")
            } else {
                val cookieNames = cookieHeader.split(';')
                    .mapNotNull { segment ->
                        segment.trim().substringBefore('=').trim().ifEmpty { null }
                    }
                    .distinct()
                val cookieSummary = if (cookieNames.isEmpty()) {
                    "<present>"
                } else {
                    "${cookieNames.joinToString(separator = ", ")} (present)"
                }
                add("Request Cookies: $cookieSummary")
            }

            StreamAuthToken.inspectTokens(
                streamUri = failingUri ?: mediaUri,
                headers = effectiveHeaders,
            ).forEach { token ->
                val parts = buildList {
                    token.issuedAtEpochSeconds?.let { add("st=${formatUtcIso(it)}") }
                    token.expiresAtEpochSeconds?.let { exp ->
                        val status = if (exp < StreamAuthToken.MIN_REAL_EPOCH_SECONDS) {
                            "synthetic"
                        } else if (nowEpochSeconds >= exp) {
                            "expired ${formatDuration(nowEpochSeconds - exp)} ago"
                        } else {
                            "valid, ${formatDuration(exp - nowEpochSeconds)} remaining"
                        }
                        add("exp=${formatUtcIso(exp)} ($status)")
                    }
                }
                if (parts.isNotEmpty()) {
                    add(
                        "Auth token [${token.name} via ${token.source}]: " +
                            parts.joinToString(separator = ", "),
                    )
                }
            }

            val invalidResponse = causes
                .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
                .firstOrNull()
            if (invalidResponse != null) {
                val selectedHeaders = diagnosticResponseHeaders.mapNotNull { key ->
                    val values = invalidResponse.headerFields.entries.firstOrNull {
                        it.key != null && it.key.equals(
                            key,
                            ignoreCase = true,
                        )
                    }?.value.orEmpty()
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                    if (values.isNotEmpty()) {
                        "$key=${values.joinToString(separator = "; ")}"
                    } else {
                        null
                    }
                }
                if (selectedHeaders.isNotEmpty()) {
                    add("Response headers: ${selectedHeaders.joinToString(separator = ", ")}")
                }
                extractReadableBodySnippet(invalidResponse.responseBody)?.let { snippet ->
                    add("Response body: $snippet")
                }
            }
        }

        if (causes.size > 1 || (causes.size == 1 && causes.first().message != null)) {
            add("Cause chain:")
            causes.forEachIndexed { index, cause ->
                add("  [${index + 1}] ${describeCause(cause)}")
            }
        }
    }

    private fun Map<String, String>.headerIgnoreCase(name: String): String? =
        entries.firstOrNull {
            it.key.equals(
                name,
                ignoreCase = true,
            )
        }?.value?.takeIf { it.isNotBlank() }

    private fun formatUtcIso(epochSeconds: Long): String =
        DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochSecond(epochSeconds))

    private fun formatDuration(seconds: Long): String {
        val totalSeconds = seconds.coerceAtLeast(0L)
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val secs = totalSeconds % 60L
        return when {
            hours > 0L -> "${hours}h ${minutes}m"
            minutes > 0L -> "${minutes}m ${secs}s"
            else -> "${secs}s"
        }
    }

    private fun extractReadableBodySnippet(body: ByteArray): String? {
        if (body.isEmpty()) return null
        val text = body.copyOfRange(
            0,
            body.size.coerceAtMost(512),
        ).toString(Charsets.UTF_8)
        val cleaned = text
            .replace(
                regex = htmlTagRegex,
                replacement = " ",
            )
            .replace(
                regex = whitespaceRegex,
                replacement = " ",
            )
            .trim()
        if (cleaned.isEmpty() || cleaned.any { it < ' ' }) return null
        return if (cleaned.length <= MAX_BODY_SNIPPET_LENGTH) {
            cleaned
        } else {
            "${cleaned.take(MAX_BODY_SNIPPET_LENGTH)}…"
        }
    }

    private fun describeFormat(format: Format): String = buildString {
        append(format.sampleMimeType ?: "unknown")
        format.codecs?.takeIf { it.isNotBlank() }?.let { append(" ($it)") }
        if (format.width > 0 && format.height > 0) {
            append(" ${format.width}x${format.height}")
        }
        if (format.cryptoType != C.CRYPTO_TYPE_NONE) {
            append(" cryptoType=${format.cryptoType}")
        }
    }

    private fun describeCause(cause: Throwable): String {
        val name = cause.javaClass.simpleName.ifBlank { cause.javaClass.name }
        val message = cause.message?.trim()?.takeIf { it.isNotEmpty() }
        return when (cause) {
            is HttpDataSource.InvalidResponseCodeException -> buildString {
                append("$name: HTTP ${cause.responseCode}")
                cause.responseMessage?.trim()?.takeIf { it.isNotEmpty() }?.let { append(" $it") }
                append(" @ ${truncateUrl(cause.dataSpec.uri.toString())}")
            }

            is HttpDataSource.InvalidContentTypeException ->
                "$name: ${cause.contentType} @ ${truncateUrl(cause.dataSpec.uri.toString())}"

            is HttpDataSource.HttpDataSourceException -> {
                val op = when (cause.type) {
                    HttpDataSource.HttpDataSourceException.TYPE_OPEN -> "OPEN"
                    HttpDataSource.HttpDataSourceException.TYPE_READ -> "READ"
                    HttpDataSource.HttpDataSourceException.TYPE_CLOSE -> "CLOSE"
                    else -> cause.type.toString()
                }
                val detail = message?.let { ": $it" }.orEmpty()
                "$name [$op]$detail @ ${truncateUrl(cause.dataSpec.uri.toString())}"
            }

            is MediaDrmCallbackException -> {
                val url = cause.uriAfterRedirects.toString()
                val detail = message?.let { ": $it" }.orEmpty()
                "$name$detail @ ${truncateUrl(url)}"
            }

            is MediaCodecRenderer.DecoderInitializationException -> buildString {
                append("$name: mime=${cause.mimeType}")
                append(", secure=${cause.secureDecoderRequired}")
                cause.codecInfo?.name?.let { append(", codec=$it") }
                cause.diagnosticInfo?.let { append(", diag=$it") }
                message?.let { append(" ($it)") }
                cause.fallbackDecoderInitializationException?.let { fallback ->
                    append("; fallback=${fallback.codecInfo?.name ?: fallback.message}")
                }
            }

            is MediaCodec.CryptoException ->
                "$name (errorCode=${cause.errorCode})${message?.let { ": $it" }.orEmpty()}"

            is MediaCodec.CodecException -> buildString {
                val diag: String? = cause.diagnosticInfo
                append("$name (code=${cause.errorCode}")
                append(", recoverable=${cause.isRecoverable}")
                append(", transient=${cause.isTransient}")
                diag?.takeIf { it.isNotBlank() }?.let { append(", diag=$it") }
                append(')')
                message?.let { append(": $it") }
            }

            is MediaDrm.MediaDrmStateException -> {
                val diag: String? = cause.diagnosticInfo
                val diagPart = diag?.takeIf { it.isNotBlank() }?.let { " (diag=$it)" }.orEmpty()
                "$name$diagPart${message?.let { ": $it" }.orEmpty()}"
            }

            is DrmSession.DrmSessionException ->
                "$name (drmCode=${PlaybackException.getErrorCodeName(cause.errorCode)})" +
                    message?.let { ": $it" }.orEmpty()

            is UnrecognizedInputFormatException ->
                "$name @ ${truncateUrl(cause.uri.toString())}" +
                    message?.let { ": $it" }.orEmpty()

            is ParserException ->
                "$name (malformed=${cause.contentIsMalformed}, dataType=${cause.dataType})" +
                    message?.let { ": $it" }.orEmpty()

            else -> if (message != null) "$name: $message" else name
        }
    }

    private fun collectCauses(root: Throwable): List<Throwable> {
        val visited = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
        val result = mutableListOf<Throwable>()
        var current: Throwable? = root
        while (current != null && visited.add(current) && result.size < MAX_CAUSE_DEPTH) {
            result += current
            current = current.cause
        }
        return result
    }

    private fun truncateUrl(url: String): String = if (url.length <= MAX_URL_LENGTH) {
        url
    } else {
        "${url.take(MAX_URL_LENGTH)}…"
    }
}
