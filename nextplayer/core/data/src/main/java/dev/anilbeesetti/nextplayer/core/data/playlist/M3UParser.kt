package dev.anilbeesetti.nextplayer.core.data.playlist

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import dev.anilbeesetti.nextplayer.core.common.di.DiQualifiers
import dev.anilbeesetti.nextplayer.core.model.ClearKeyParser
import dev.anilbeesetti.nextplayer.core.model.HttpHeaderSanitizer
import dev.anilbeesetti.nextplayer.core.model.M3UPlaylist
import dev.anilbeesetti.nextplayer.core.model.M3UPlaylistItem
import dev.anilbeesetti.nextplayer.core.model.StreamDrmScheme
import dev.anilbeesetti.nextplayer.core.model.StreamManifestType
import dev.anilbeesetti.nextplayer.core.model.StreamPlaybackSpec
import dev.anilbeesetti.nextplayer.core.model.StreamUriParser
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.koin.core.annotation.Factory
import org.koin.core.annotation.Named

internal sealed interface M3USource {
    val fallbackName: String

    data class Remote(val uri: URI, override val fallbackName: String) : M3USource

    data class Document(val uri: Uri, override val fallbackName: String) : M3USource
}

private data class PendingEntryMetadata(
    val title: String? = null,
    val duration: Int = M3UPlaylistItem.UNKNOWN_DURATION,
    val tvgLogo: String? = null,
    val groupTitle: String? = null,
    val hasExtInf: Boolean = false,
    val headers: Map<String, String> = emptyMap(),
    val drmScheme: StreamDrmScheme? = null,
    val drmLicenseUri: String? = null,
    val drmLicenseHeaders: Map<String, String> = emptyMap(),
    val clearKeyJson: String? = null,
    val clearKeyCount: Int = 0,
    val drmMultiSession: Boolean? = null,
    val manifestType: StreamManifestType? = null,
) {
    fun toStreamPlaybackSpec(streamUri: String): StreamPlaybackSpec = StreamPlaybackSpec(
        streamUri = streamUri,
        headers = headers,
        drmScheme = drmScheme,
        drmLicenseUri = drmLicenseUri,
        drmLicenseHeaders = drmLicenseHeaders,
        clearKeyJson = clearKeyJson,
        clearKeyCount = clearKeyCount,
        drmMultiSession = drmMultiSession,
        manifestType = manifestType,
    )
}

@Factory
class M3UParser(
    private val context: Context,
    @Named(DiQualifiers.IO_DISPATCHER)
    private val ioDispatcher: CoroutineDispatcher,
) {
    suspend fun parseUrl(url: String): Result<M3UPlaylist> = withContext(context = ioDispatcher) {
        resultCatching {
            val requestSpec = StreamUriParser.parse(url)
            val sourceUri = URI(requestSpec.streamUri).takeIf {
                it.isValidNetworkUri(schemes = HTTP_SCHEMES)
            }
                ?: throw IllegalArgumentException("M3U URL must use HTTP or HTTPS")
            val (finalUri, content) = fetchRemotePlaylist(
                initialUri = sourceUri,
                headers = requestSpec.headers,
            )
            parseContent(
                content = content,
                source = M3USource.Remote(
                    uri = finalUri,
                    fallbackName = finalUri.sourceName(),
                ),
            ).getOrThrow()
        }
    }

    suspend fun parseUri(uri: Uri): Result<M3UPlaylist> = withContext(context = ioDispatcher) {
        resultCatching {
            require(uri.isReadableDocumentUri()) {
                "M3U file must use a content URI or an absolute file URI"
            }
            val content = context.contentResolver.openInputStream(uri)
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
                ?: throw IOException("Unable to open M3U document")
            parseContent(
                content = content,
                source = M3USource.Document(
                    uri = uri,
                    fallbackName = context.queryDisplayName(uri = uri)
                        ?: uri.lastPathSegment
                        ?: DEFAULT_PLAYLIST_NAME,
                ),
            ).getOrThrow()
        }
    }

    internal fun parseContent(content: String, source: M3USource): Result<M3UPlaylist> =
        runCatching {
            val normalizedContent = content.removePrefix(prefix = "\uFEFF")
            require(
                normalizedContent.lineSequence().none {
                    it.trim().startsWith(
                        prefix = "#EXT-X-",
                        ignoreCase = true,
                    )
                },
            ) { "HLS manifests cannot be imported as M3U playlists" }

            val entries = mutableListOf<M3UPlaylistItem>()
            val seenUris = mutableSetOf<String>()
            var playlistName: String? = null
            var playlistDefaultHeaders = emptyMap<String, String>()
            var pending = PendingEntryMetadata()

            normalizedContent.lineSequence().forEach { rawLine ->
                val line = rawLine.trim()
                when {
                    line.isEmpty() -> Unit

                    line.startsWith(
                        prefix = "#EXTM3U",
                        ignoreCase = true,
                    ) -> {
                        pending = PendingEntryMetadata()
                        val headerAttrs = line.substringAfter(
                            delimiter = "#EXTM3U",
                            missingDelimiterValue = "",
                        ).parseExtM3uDefaultHeaders()
                        if (headerAttrs.isNotEmpty()) {
                            playlistDefaultHeaders = HttpHeaderSanitizer.mergeHeaders(
                                playlistDefaultHeaders,
                                headerAttrs,
                            )
                        }
                    }

                    line.startsWith(
                        prefix = "#PLAYLIST:",
                        ignoreCase = true,
                    ) -> {
                        if (playlistName == null) {
                            playlistName =
                                line.substringAfter(delimiter = ':').trim().ifBlank { null }
                        }
                    }

                    line.startsWith(
                        prefix = "#EXTINF:",
                        ignoreCase = true,
                    ) -> {
                        val base = if (pending.hasExtInf) PendingEntryMetadata() else pending
                        pending = base.withExtInf(line = line)
                    }

                    line.startsWith(
                        prefix = "#EXTIMG:",
                        ignoreCase = true,
                    ) -> {
                        if (pending.tvgLogo == null) {
                            pending = pending.copy(
                                tvgLogo = line.substringAfter(delimiter = ':').trim().ifBlank {
                                    null
                                },
                            )
                        }
                    }

                    line.startsWith(
                        prefix = "#EXTVLCOPT:",
                        ignoreCase = true,
                    ) -> {
                        pending = pending.withExtVlcOpt(line = line)
                    }

                    line.startsWith(
                        prefix = "#EXTHTTP:",
                        ignoreCase = true,
                    ) -> {
                        pending = pending.withExtHttp(line = line)
                    }

                    line.startsWith(
                        prefix = "#KODIPROP:",
                        ignoreCase = true,
                    ) -> {
                        pending = pending.withKodiProp(line = line)
                    }

                    line.startsWith(char = '#') -> {
                        if (commentedStreamLineRegex.containsMatchIn(line)) {
                            pending = PendingEntryMetadata()
                        }
                    }

                    else -> {
                        val inlineSpec = StreamUriParser.parse(line)
                        val baseUri = resolveMediaUri(
                            rawValue = inlineSpec.streamUri,
                            source = source,
                        )
                        if (baseUri != null) {
                            val baseSpec = StreamPlaybackSpec(
                                streamUri = baseUri,
                                headers = playlistDefaultHeaders,
                            )
                            val combinedSpec = baseSpec
                                .mergedWith(pending.toStreamPlaybackSpec(streamUri = baseUri))
                                .mergedWith(inlineSpec.copy(streamUri = baseUri))
                            val finalUri = combinedSpec.toEncodedUriString()
                            if (seenUris.add(element = finalUri)) {
                                entries += M3UPlaylistItem(
                                    uri = finalUri,
                                    title = pending.title ?: deriveItemTitle(uri = baseUri),
                                    tvgLogo = pending.tvgLogo?.let {
                                        resolveArtworkUri(
                                            rawValue = it,
                                            source = source,
                                        )
                                    },
                                    duration = pending.duration,
                                    groupTitle = pending.groupTitle,
                                )
                            }
                        }
                        pending = PendingEntryMetadata()
                    }
                }
            }

            require(entries.isNotEmpty()) { "M3U playlist contains no playable entries" }
            M3UPlaylist(
                playlistName = playlistName ?: derivePlaylistName(source = source),
                items = entries,
            )
        }

    private fun fetchRemotePlaylist(
        initialUri: URI,
        headers: Map<String, String>,
    ): Pair<URI, String> {
        var currentUri = initialUri
        var accumulatedCookie = headers.entries.firstOrNull {
            it.key.equals(
                "Cookie",
                ignoreCase = true,
            )
        }?.value

        for (hop in 0..MAX_REDIRECT_HOPS) {
            val connection = URL(currentUri.toString()).openConnection() as HttpURLConnection
            try {
                connection.useCaches = false
                connection.connectTimeout = NETWORK_TIMEOUT_MILLIS
                connection.readTimeout = NETWORK_TIMEOUT_MILLIS
                connection.instanceFollowRedirects = false
                headers.forEach { (name, value) ->
                    if (!name.equals(
                            "Cookie",
                            ignoreCase = true,
                        )
                    ) {
                        connection.setRequestProperty(
                            name,
                            value,
                        )
                    }
                }
                if (headers.keys.none {
                        it.equals(
                            "Cache-Control",
                            ignoreCase = true,
                        )
                    }
                ) {
                    connection.setRequestProperty(
                        "Cache-Control",
                        "no-cache",
                    )
                }
                accumulatedCookie?.let {
                    connection.setRequestProperty(
                        "Cookie",
                        it,
                    )
                }

                val status = connection.responseCode
                val setCookieHeaders = connection.headerFields
                    .filterKeys {
                        it != null && it.equals(
                            "Set-Cookie",
                            ignoreCase = true,
                        )
                    }
                    .values
                    .flatten()
                    .mapNotNull { rawSetCookie ->
                        rawSetCookie.substringBefore(delimiter = ';').trim().ifBlank { null }
                    }
                if (setCookieHeaders.isNotEmpty()) {
                    accumulatedCookie = HttpHeaderSanitizer.mergeCookieHeaders(
                        accumulatedCookie,
                        *setCookieHeaders.toTypedArray(),
                    )
                }

                if (status in REDIRECT_STATUS_CODES) {
                    val location = connection.getHeaderField("Location")?.trim()
                        ?.ifBlank { null }
                        ?: throw IOException("Redirect without Location header")
                    val redirectedUri = currentUri.resolve(location)
                    if (!redirectedUri.isValidNetworkUri(schemes = HTTP_SCHEMES)) {
                        throw IOException("Unsupported redirect URI scheme")
                    }
                    currentUri = redirectedUri
                    continue
                }
                if (status !in 200..299) {
                    throw IOException("HTTP $status while reading M3U playlist")
                }
                val finalUri = connection.url.toURI()
                val content = connection.inputStream.bufferedReader(Charsets.UTF_8).use {
                    it.readText()
                }
                return finalUri to content
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("Too many redirects while reading M3U playlist")
    }

    private companion object {
        const val NETWORK_TIMEOUT_MILLIS = 15_000
        const val DEFAULT_PLAYLIST_NAME = "M3U Playlist"
        const val MAX_REDIRECT_HOPS = 5
        val HTTP_SCHEMES = setOf(
            "http",
            "https",
        )
        val REDIRECT_STATUS_CODES = setOf(
            HttpURLConnection.HTTP_MOVED_PERM,
            HttpURLConnection.HTTP_MOVED_TEMP,
            HttpURLConnection.HTTP_SEE_OTHER,
            307,
            308,
        )
    }
}

private val extInfAttribute = Regex(
    pattern = """([A-Za-z0-9_-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s,]+))""",
)

private val directiveJson = Json { ignoreUnknownKeys = true }

private fun PendingEntryMetadata.withExtInf(line: String): PendingEntryMetadata {
    val metadata = line.substringAfter(delimiter = ':')
    val commaIndex = metadata.firstUnquotedComma()
    val attributeSection = if (commaIndex >= 0) {
        metadata.substring(
            startIndex = 0,
            endIndex = commaIndex,
        )
    } else {
        metadata
    }
    val attributes = attributeSection.parseAttributes()
    val commaTitle = if (commaIndex >= 0) {
        metadata.substring(startIndex = commaIndex + 1).trim()
    } else {
        ""
    }
    val duration = signedIntegerAtStart
        .find(attributeSection.trim())
        ?.value
        ?.toIntOrNull()
        ?: M3UPlaylistItem.UNKNOWN_DURATION
    return copy(
        title = commaTitle.ifBlank { attributes["tvg-name"].orEmpty() }.ifBlank { null },
        duration = duration,
        tvgLogo = attributes["tvg-logo"]?.takeIf(predicate = String::isNotBlank)
            ?: attributes["logo"]?.takeIf(predicate = String::isNotBlank)
            ?: tvgLogo,
        groupTitle = attributes["group-title"]?.takeIf(predicate = String::isNotBlank),
        hasExtInf = true,
    )
}

private fun PendingEntryMetadata.withExtVlcOpt(line: String): PendingEntryMetadata {
    val body = line.substringAfter(delimiter = ':').trim()
    val equalsIndex = body.indexOf('=')
    if (equalsIndex <= 0) return this
    val rawKey = body.substring(
        startIndex = 0,
        endIndex = equalsIndex,
    ).trim().lowercase(Locale.ROOT)
    val value = body.substring(startIndex = equalsIndex + 1).trim()
    if (value.isEmpty()) return this
    val added = when (rawKey) {
        "http-user-agent",
        "http-referrer",
        "http-referer",
        "http-user-referer",
        "http-origin",
        -> {
            val headerName = if (rawKey == "http-user-referer") "http-referer" else rawKey
            val decoded = StreamUriParser.decodeHeaderValue(
                rawValue = value,
                headerName = headerName,
            )
            if (decoded.isEmpty()) return this
            mapOf(headerName to decoded)
        }

        "http-cookie" -> {
            val decoded = StreamUriParser.decodeHeaderValue(
                rawValue = value,
                headerName = "Cookie",
            )
            if (decoded.isEmpty()) return this
            mapOf("Cookie" to decoded)
        }

        "http-header",
        "http-headers",
        "http-extra-headers",
        -> {
            val headerBlockInput = if (':' !in value && '=' !in value && '%' in value) {
                StreamUriParser.decodeHeaderValue(value)
            } else {
                value
            }
            HttpHeaderSanitizer.parseHeaderBlock(headerBlockInput)
        }

        else -> return this
    }
    return copy(
        headers = HttpHeaderSanitizer.mergeHeaders(
            headers,
            added,
        ),
    )
}

private val extHttpKeyValueFallbackRegex = Regex(
    pattern = """["']([A-Za-z0-9_.-]+)["']\s*:\s*["']([^"'\r\n]*)(?:["']|$)""",
)

private fun PendingEntryMetadata.withExtHttp(line: String): PendingEntryMetadata {
    val body = line.substringAfter(delimiter = ':').trim()
    if (!body.startsWith(char = '{')) return this
    val added = parseExtHttpHeaders(body)
    if (added.isEmpty()) return this
    return copy(
        headers = HttpHeaderSanitizer.mergeHeaders(
            headers,
            added,
        ),
    )
}

private fun parseExtHttpHeaders(body: String): Map<String, String> {
    val obj = parseExtHttpJsonObject(body)
    if (obj != null) {
        val added = linkedMapOf<String, String>()
        obj.forEach { (key, element) ->
            when (element) {
                is JsonPrimitive -> added[key] = element.content

                is JsonObject -> if (key.equals(
                        "headers",
                        ignoreCase = true,
                    )
                ) {
                    element.forEach { (nestedKey, nestedValue) ->
                        val primitive = nestedValue as? JsonPrimitive ?: return@forEach
                        added[nestedKey] = primitive.content
                    }
                }

                else -> Unit
            }
        }
        return added
    }
    return extHttpKeyValueFallbackRegex.findAll(body)
        .associate { match ->
            match.groupValues[1] to match.groupValues[2]
        }
        .filterKeys {
            !it.equals(
                "headers",
                ignoreCase = true,
            )
        }
}

private fun parseExtHttpJsonObject(body: String): JsonObject? {
    val trimmed = body.trim()
    val withoutTrailingComma = trimmed.trimEnd().removeSuffix(",")
    val candidates = listOf(
        trimmed,
        "$withoutTrailingComma}",
        "$withoutTrailingComma\"}",
    )
    for (candidate in candidates) {
        val obj = runCatching {
            directiveJson.parseToJsonElement(candidate) as? JsonObject
        }.getOrNull()
        if (obj != null) return obj
    }
    return null
}

private fun PendingEntryMetadata.withKodiProp(line: String): PendingEntryMetadata {
    val body = line.substringAfter(delimiter = ':').trim()
    val equalsIndex = body.indexOf('=')
    if (equalsIndex <= 0) return this
    val rawKey = body.substring(
        startIndex = 0,
        endIndex = equalsIndex,
    ).trim().lowercase(Locale.ROOT)
    val value = body.substring(startIndex = equalsIndex + 1).trim()
    val normalizedKey = rawKey
        .removePrefix(prefix = "inputstream.adaptive.")
        .removePrefix(prefix = "inpustream.adaptive.")

    return when (normalizedKey) {
        "license_type" -> {
            if (value.isEmpty() ||
                value.equals(
                    "none",
                    ignoreCase = true,
                ) ||
                value.equals(
                    "disabled",
                    ignoreCase = true,
                )
            ) {
                copy(drmScheme = null)
            } else {
                copy(drmScheme = StreamDrmScheme.parse(value) ?: drmScheme)
            }
        }

        "license_key",
        "license_url",
        -> applyLicenseKeyValue(value)

        "license_data" -> {
            val clearKey = ClearKeyParser.parse(value) ?: return this
            copy(
                drmScheme = drmScheme ?: StreamDrmScheme.CLEARKEY,
                clearKeyJson = clearKey.jwkJson,
                clearKeyCount = clearKey.keyCount,
                drmLicenseUri = null,
            )
        }

        "license_url_append" -> {
            val baseLicense = drmLicenseUri?.takeIf { it.isNotBlank() } ?: return this
            if (value.isEmpty()) return this
            val separator = when {
                value.startsWith(char = '?') || value.startsWith(char = '&') -> ""
                '?' in baseLicense -> "&"
                else -> "?"
            }
            copy(drmLicenseUri = "$baseLicense$separator$value")
        }

        "drm_legacy" -> {
            if (value.isEmpty()) {
                copy(
                    drmScheme = null,
                    drmLicenseUri = null,
                    clearKeyJson = null,
                    clearKeyCount = 0,
                    drmLicenseHeaders = emptyMap(),
                )
            } else {
                val parts = value.split(
                    '|',
                    limit = 2,
                )
                val parsedScheme = StreamDrmScheme.parse(parts[0]) ?: drmScheme
                val updated = copy(drmScheme = parsedScheme)
                if (parts.size > 1) {
                    updated.applyLicenseKeyValue(parts[1])
                } else {
                    updated
                }
            }
        }

        "manifest_type" -> copy(manifestType = StreamManifestType.parse(value) ?: manifestType)

        "stream_headers",
        "manifest_headers",
        -> copy(
            headers = HttpHeaderSanitizer.mergeHeaders(
                headers,
                HttpHeaderSanitizer.parseHeaderBlock(value),
            ),
        )

        "license_headers" -> copy(
            drmLicenseHeaders = HttpHeaderSanitizer.mergeHeaders(
                drmLicenseHeaders,
                HttpHeaderSanitizer.parseHeaderBlock(value),
            ),
        )

        "license_flags" -> {
            val lower = value.lowercase(Locale.ROOT)
            if (lower.contains(other = "multi_session") || lower.contains(other = "multisession")) {
                copy(drmMultiSession = true)
            } else {
                this
            }
        }

        else -> this
    }
}

private fun PendingEntryMetadata.applyLicenseKeyValue(value: String): PendingEntryMetadata {
    if (value.isEmpty()) {
        return copy(
            drmLicenseUri = null,
            clearKeyJson = null,
            clearKeyCount = 0,
            drmLicenseHeaders = emptyMap(),
        )
    }
    val parsed = StreamUriParser.parseKodiLicenseKey(value)
    val clearKey = parsed.clearKeyPayload ?: ClearKeyParser.parse(value)
    return when {
        clearKey != null -> copy(
            drmScheme = drmScheme ?: StreamDrmScheme.CLEARKEY,
            clearKeyJson = clearKey.jwkJson,
            clearKeyCount = clearKey.keyCount,
            drmLicenseUri = null,
            drmLicenseHeaders = HttpHeaderSanitizer.mergeHeaders(
                drmLicenseHeaders,
                parsed.licenseHeaders,
            ),
        )

        !parsed.licenseUri.isNullOrBlank() -> copy(
            drmLicenseUri = parsed.licenseUri,
            clearKeyJson = null,
            clearKeyCount = 0,
            drmLicenseHeaders = HttpHeaderSanitizer.mergeHeaders(
                drmLicenseHeaders,
                parsed.licenseHeaders,
            ),
        )

        else -> this
    }
}

private fun String.parseExtM3uDefaultHeaders(): Map<String, String> {
    if (isBlank()) return emptyMap()
    val attrs = parseAttributes()
    val result = linkedMapOf<String, String>()
    val ua = attrs["http-user-agent"] ?: attrs["user-agent"]
    if (!ua.isNullOrBlank()) {
        val decoded = StreamUriParser.decodeHeaderValue(
            rawValue = ua,
            headerName = "User-Agent",
        )
        if (decoded.isNotEmpty()) result["User-Agent"] = decoded
    }
    val referer = attrs["http-referer"] ?: attrs["http-referrer"] ?: attrs["referer"]
    if (!referer.isNullOrBlank()) {
        val decoded = StreamUriParser.decodeHeaderValue(
            rawValue = referer,
            headerName = "Referer",
        )
        if (decoded.isNotEmpty()) result["Referer"] = decoded
    }
    val origin = attrs["http-origin"] ?: attrs["origin"]
    if (!origin.isNullOrBlank()) {
        val decoded = StreamUriParser.decodeHeaderValue(
            rawValue = origin,
            headerName = "Origin",
        )
        if (decoded.isNotEmpty()) result["Origin"] = decoded
    }
    val cookie = attrs["http-cookie"] ?: attrs["cookie"]
    if (!cookie.isNullOrBlank()) {
        val decoded = StreamUriParser.decodeHeaderValue(
            rawValue = cookie,
            headerName = "Cookie",
        )
        if (decoded.isNotEmpty()) result["Cookie"] = decoded
    }
    return HttpHeaderSanitizer.sanitizeHeaders(result)
}

private fun String.parseAttributes(): Map<String, String> =
    extInfAttribute.findAll(input = this).associate { match ->
        val value = match.groupValues.drop(
            n = 2,
        ).firstOrNull(predicate = String::isNotEmpty).orEmpty()
        match.groupValues[1].lowercase(Locale.ROOT) to value
    }

private fun String.firstUnquotedComma(): Int {
    var quote: Char? = null
    forEachIndexed { index, char ->
        when {
            quote == null && (char == '\'' || char == '"') -> quote = char
            quote == char -> quote = null
            quote == null && char == ',' -> return index
        }
    }
    return -1
}

private fun resolveMediaUri(rawValue: String, source: M3USource): String? = resolveUri(
    rawValue = rawValue,
    source = source,
    acceptedSchemes = MEDIA_SCHEMES,
)

private fun resolveArtworkUri(rawValue: String, source: M3USource): String? = resolveUri(
    rawValue = rawValue,
    source = source,
    acceptedSchemes = ARTWORK_SCHEMES,
)

private fun resolveUri(
    rawValue: String,
    source: M3USource,
    acceptedSchemes: Set<String>,
): String? = runCatching {
    val entry = rawValue.toUriOrNull() ?: return null
    if (!entry.isAbsolute &&
        entry.path.orEmpty().split('/').any { it == "." || it == ".." || '\\' in it }
    ) {
        return null
    }
    val resolved = when {
        entry.isAbsolute -> entry

        source is M3USource.Remote -> source.uri.resolve(entry)

        source is M3USource.Document &&
            source.uri.scheme.equals(
                ContentResolver.SCHEME_FILE,
                ignoreCase = true,
            ) -> {
            val segments = entry.path?.split('/').orEmpty()
            if (segments.any { it.isEmpty() || it == "." || it == ".." || '\\' in it }) return null
            URI(source.uri.toString()).resolve(entry)
        }

        else -> return null
    }
    resolved.validated(acceptedSchemes = acceptedSchemes)
}.getOrNull()

private fun URI.validated(acceptedSchemes: Set<String>): String? {
    val normalizedScheme = scheme?.lowercase(Locale.ROOT) ?: return null
    if (normalizedScheme !in acceptedSchemes) return null
    if (path.orEmpty().split('/').any { it == "." || it == ".." || '\\' in it }) return null
    return when (normalizedScheme) {
        "http", "https", "rtsp" -> toString().takeIf { !isOpaque && !host.isNullOrBlank() }

        "content" -> toString().takeIf {
            !isOpaque && !rawAuthority.isNullOrBlank() && path?.trim('/')?.isNotBlank() == true
        }

        "file" -> toString().takeIf {
            !isOpaque &&
                rawAuthority.isNullOrBlank() &&
                !path.isNullOrBlank() &&
                path.startsWith(char = '/')
        }

        else -> null
    }
}

private fun String.toUriOrNull(): URI? {
    val trimmed = trim()
    return runCatching { URI(trimmed) }
        .recoverCatching {
            val sanitized = trimmed.sanitizeUriWhitespaceAndBraces()
            if (sanitized != trimmed) {
                runCatching { URI(sanitized) }.getOrNull()?.let { return@recoverCatching it }
            }
            require(value = ':' !in trimmed && '\\' !in trimmed)
            URI(
                null,
                null,
                trimmed,
                null,
            )
        }
        .getOrNull()
}

private fun String.sanitizeUriWhitespaceAndBraces(): String {
    if ('\\' in this) return this
    return replace(
        regex = Regex(pattern = """\s+/"""),
        replacement = "/",
    )
        .replace(
            " ",
            "%20",
        )
        .replace(
            "{",
            "%7B",
        )
        .replace(
            "}",
            "%7D",
        )
        .replace(
            "[",
            "%5B",
        )
        .replace(
            "]",
            "%5D",
        )
        .replace(
            "^",
            "%5E",
        )
        .replace(
            "`",
            "%60",
        )
}

private fun URI.isValidNetworkUri(schemes: Set<String>): Boolean =
    scheme?.lowercase(Locale.ROOT) in schemes && !isOpaque && !host.isNullOrBlank()

private fun Uri.isReadableDocumentUri(): Boolean = when {
    scheme.equals(
        ContentResolver.SCHEME_CONTENT,
        ignoreCase = true,
    ) ->
        !authority.isNullOrBlank()

    scheme.equals(
        ContentResolver.SCHEME_FILE,
        ignoreCase = true,
    ) ->
        !path.isNullOrBlank() && path.orEmpty().startsWith(char = '/')

    else -> false
}

private fun Context.queryDisplayName(uri: Uri): String? = runCatching {
    contentResolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME),
        null,
        null,
        null,
    )?.use { cursor ->
        val nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (nameColumn >= 0 && cursor.moveToFirst()) cursor.getString(nameColumn) else null
    }
}.getOrNull()?.takeIf(predicate = String::isNotBlank)

private fun derivePlaylistName(source: M3USource): String =
    source.fallbackName.cleanPlaylistName().ifBlank { "M3U Playlist" }

private fun URI.sourceName(): String =
    rawPath?.substringAfterLast(delimiter = '/')?.decodePathSegment().orEmpty()
        .ifBlank { host.orEmpty() }
        .ifBlank { "M3U Playlist" }

private fun String.cleanPlaylistName(): String = decodePathSegment()
    .replace(
        regex = Regex(pattern = "(?i)\\.m3u8?$"),
        replacement = "",
    )
    .replace(
        oldChar = '_',
        newChar = ' ',
    )
    .replace(
        oldChar = '-',
        newChar = ' ',
    )
    .trim()

private fun deriveItemTitle(uri: String): String = runCatching {
    val parsed = URI(uri)
    parsed.rawPath
        ?.substringAfterLast(delimiter = '/')
        ?.decodePathSegment()
        ?.substringBeforeLast(
            delimiter = '.',
            missingDelimiterValue = parsed.rawPath.substringAfterLast(
                delimiter = '/',
            ).decodePathSegment(),
        )
        ?.replace(
            oldChar = '_',
            newChar = ' ',
        )
        ?.replace(
            oldChar = '-',
            newChar = ' ',
        )
        ?.trim()
        .orEmpty()
}.getOrDefault(defaultValue = "").ifBlank { uri.substringAfterLast(delimiter = '/').take(n = 80) }

private fun String.decodePathSegment(): String = runCatching {
    URLDecoder.decode(
        replace(
            oldValue = "+",
            newValue = "%2B",
        ),
        Charsets.UTF_8.name(),
    )
}.getOrDefault(defaultValue = this)

private inline fun <T> resultCatching(block: () -> T): Result<T> = try {
    Result.success(value = block())
} catch (cancellation: CancellationException) {
    throw cancellation
} catch (error: Exception) {
    Result.failure(exception = error)
}

private val MEDIA_SCHEMES = setOf(
    "http",
    "https",
    "rtsp",
    "content",
    "file",
)
private val ARTWORK_SCHEMES = setOf(
    "http",
    "https",
    "content",
    "file",
)
private val signedIntegerAtStart = Regex(pattern = """^[+-]?\d+""")
private val commentedStreamLineRegex = Regex(
    pattern = """^#+\s*(?i)(https?|rtsp|rtmp|mms|udp)://""",
)
