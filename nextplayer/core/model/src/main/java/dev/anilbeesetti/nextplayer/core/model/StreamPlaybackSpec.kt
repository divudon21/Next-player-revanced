package dev.anilbeesetti.nextplayer.core.model

import java.util.Base64
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

enum class StreamDrmScheme(val uuidString: String, val canonicalName: String) {
    WIDEVINE(
        uuidString = "edef8ba9-79d6-4ace-a3c8-27dcd51d21ed",
        canonicalName = "widevine",
    ),
    CLEARKEY(
        uuidString = "e2719d58-a985-b3c9-781a-b030af78d30e",
        canonicalName = "clearkey",
    ),
    PLAYREADY(
        uuidString = "9a04f079-9840-4286-ab92-e65be0885f95",
        canonicalName = "playready",
    ),
    ;

    companion object {
        fun parse(raw: String?): StreamDrmScheme? {
            val normalized = raw?.trim()?.lowercase(Locale.ROOT)?.ifBlank { null } ?: return null
            return when (normalized) {
                "widevine",
                "com.widevine.alpha",
                WIDEVINE.uuidString,
                -> WIDEVINE

                "clearkey",
                "org.w3.clearkey",
                CLEARKEY.uuidString,
                "cenc",
                "common",
                "1077efec-c0b2-4d02-ace3-3c1e52e2fb4b",
                -> CLEARKEY

                "playready",
                "com.microsoft.playready",
                PLAYREADY.uuidString,
                -> PLAYREADY

                else -> when {
                    normalized.contains(other = "widevine") -> WIDEVINE
                    normalized.contains(other = "clearkey") -> CLEARKEY
                    normalized.contains(other = "playready") -> PLAYREADY
                    else -> null
                }
            }
        }
    }
}

enum class StreamManifestType(val mimeType: String?, val canonicalName: String) {
    DASH(
        mimeType = "application/dash+xml",
        canonicalName = "dash",
    ),
    HLS(
        mimeType = "application/x-mpegURL",
        canonicalName = "hls",
    ),
    SMOOTH_STREAMING(
        mimeType = "application/vnd.ms-sstr+xml",
        canonicalName = "smoothstreaming",
    ),
    PROGRESSIVE(
        mimeType = null,
        canonicalName = "progressive",
    ),
    ;

    companion object {
        fun parse(raw: String?): StreamManifestType? {
            val normalized = raw?.trim()?.lowercase(Locale.ROOT)?.ifBlank { null } ?: return null
            return when (normalized) {
                "mpd",
                "dash",
                "application/dash+xml",
                -> DASH

                "hls",
                "m3u8",
                "application/x-mpegurl",
                "application/vnd.apple.mpegurl",
                -> HLS

                "ism",
                "ss",
                "smoothstreaming",
                "smooth_streaming",
                "application/vnd.ms-sstr+xml",
                -> SMOOTH_STREAMING

                "progressive",
                "other",
                "mp4",
                "ts",
                -> PROGRESSIVE

                else -> null
            }
        }
    }
}

data class ClearKeyPayload(val jwkJson: String, val keyCount: Int)

data class ParsedKodiLicense(
    val licenseUri: String? = null,
    val licenseHeaders: Map<String, String> = emptyMap(),
    val clearKeyPayload: ClearKeyPayload? = null,
)

data class StreamPlaybackSpec(
    val streamUri: String,
    val headers: Map<String, String> = emptyMap(),
    val drmScheme: StreamDrmScheme? = null,
    val drmLicenseUri: String? = null,
    val drmLicenseHeaders: Map<String, String> = emptyMap(),
    val clearKeyJson: String? = null,
    val clearKeyCount: Int = 0,
    val drmMultiSession: Boolean? = null,
    val manifestType: StreamManifestType? = null,
) {
    val hasDrm: Boolean
        get() = drmScheme != null ||
            !drmLicenseUri.isNullOrBlank() ||
            !clearKeyJson.isNullOrBlank()

    val hasPlaybackOptions: Boolean
        get() = headers.isNotEmpty() ||
            hasDrm ||
            drmLicenseHeaders.isNotEmpty() ||
            drmMultiSession != null ||
            manifestType != null

    val effectiveDrmScheme: StreamDrmScheme?
        get() = when {
            drmScheme != null -> drmScheme
            !clearKeyJson.isNullOrBlank() -> StreamDrmScheme.CLEARKEY
            !drmLicenseUri.isNullOrBlank() -> StreamDrmScheme.WIDEVINE
            else -> null
        }

    fun toEncodedUriString(): String {
        if (!hasPlaybackOptions) return streamUri
        val parts = mutableListOf<String>()
        headers.forEach { (name, value) ->
            parts += "${encodeOptionComponent(name)}=${encodeOptionComponent(value)}"
        }
        manifestType?.let {
            parts += "$PARAM_MANIFEST_TYPE=${encodeOptionComponent(it.canonicalName)}"
        }
        drmScheme?.let {
            parts += "$PARAM_DRM_SCHEME=${encodeOptionComponent(it.canonicalName)}"
        }
        val licenseValue = clearKeyJson ?: drmLicenseUri
        licenseValue?.takeIf { it.isNotBlank() }?.let {
            parts += "$PARAM_DRM_LICENSE=${encodeOptionComponent(it)}"
        }
        if (drmLicenseHeaders.isNotEmpty()) {
            val encodedHeaders = drmLicenseHeaders.entries.joinToString(separator = "&") {
                "${encodeOptionComponent(it.key)}=${encodeOptionComponent(it.value)}"
            }
            parts += "$PARAM_DRM_HEADERS=${encodeOptionComponent(encodedHeaders)}"
        }
        drmMultiSession?.let {
            parts += "$PARAM_DRM_MULTI_SESSION=$it"
        }
        if (parts.isEmpty()) return streamUri
        return "$streamUri|${parts.joinToString(separator = "&")}"
    }

    fun mergedWith(other: StreamPlaybackSpec): StreamPlaybackSpec {
        val mergedHeaders = HttpHeaderSanitizer.mergeHeaders(
            headers,
            other.headers,
        )
        val mergedLicenseHeaders = HttpHeaderSanitizer.mergeHeaders(
            drmLicenseHeaders,
            other.drmLicenseHeaders,
        )
        val resolvedClearKeyJson = other.clearKeyJson ?: clearKeyJson
        val resolvedClearKeyCount = if (other.clearKeyJson != null) {
            other.clearKeyCount
        } else {
            clearKeyCount
        }
        val resolvedLicenseUri = when {
            other.clearKeyJson != null -> null
            other.drmLicenseUri != null -> other.drmLicenseUri
            else -> drmLicenseUri
        }
        val resolvedDrmScheme = other.drmScheme ?: drmScheme
        return copy(
            streamUri = other.streamUri.ifBlank { streamUri },
            headers = mergedHeaders,
            drmScheme = resolvedDrmScheme,
            drmLicenseUri = if (resolvedClearKeyJson != null && other.drmLicenseUri == null) {
                null
            } else {
                resolvedLicenseUri
            },
            drmLicenseHeaders = mergedLicenseHeaders,
            clearKeyJson = resolvedClearKeyJson,
            clearKeyCount = resolvedClearKeyCount,
            drmMultiSession = other.drmMultiSession ?: drmMultiSession,
            manifestType = other.manifestType ?: manifestType,
        )
    }
}

object ClearKeyParser {
    private val hexRegex = Regex(pattern = "^[0-9a-fA-F]{32}$")
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(raw: String?): ClearKeyPayload? {
        val trimmed = raw
            ?.removePrefix(prefix = "\uFEFF")
            ?.trim()
            ?.stripMatchingQuotes()
            ?.ifBlank { null }
            ?: return null
        if (trimmed.startsWith(
                prefix = "http://",
                ignoreCase = true,
            ) ||
            trimmed.startsWith(
                prefix = "https://",
                ignoreCase = true,
            )
        ) {
            return null
        }

        val candidate = if (trimmed.startsWith(
                prefix = "data:",
                ignoreCase = true,
            )
        ) {
            decodeDataUriPayload(trimmed) ?: return null
        } else {
            trimmed
        }.removePrefix(prefix = "\uFEFF").trim()

        if (candidate.startsWith(char = '{')) {
            parseJsonPayload(candidate)?.let { return it }
        }

        return parseKeyPairs(candidate)
    }

    private fun decodeDataUriPayload(dataUri: String): String? {
        val commaIndex = dataUri.indexOf(',')
        if (commaIndex < 0) return null
        val meta = dataUri.substring(
            startIndex = 5,
            endIndex = commaIndex,
        ).lowercase(Locale.ROOT)
        val payload = dataUri.substring(startIndex = commaIndex + 1).trim()
        if (meta.endsWith(suffix = ";base64") || meta == "base64") {
            return runCatching {
                String(
                    Base64.getDecoder().decode(payload),
                    Charsets.UTF_8,
                )
            }.getOrNull()
        }
        return decodePercentOnly(payload)
    }

    private fun parseJsonPayload(candidate: String): ClearKeyPayload? = runCatching {
        val root = json.parseToJsonElement(candidate).jsonObject
        val obj = (root["data"] as? kotlinx.serialization.json.JsonObject) ?: root
        val keysElement = obj["keys"]
        if (keysElement is JsonArray) {
            val normalizedEntries = keysElement.mapNotNull { entry ->
                val item = entry.jsonObject
                val kRaw = item["k"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val kidRaw = item["kid"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val k = normalizeKeyOrBase64UrlToken(kRaw) ?: return@mapNotNull null
                val kid = normalizeKeyOrBase64UrlToken(kidRaw) ?: return@mapNotNull null
                Triple(
                    first = k,
                    second = kid,
                    third = item["kty"]?.jsonPrimitive?.content ?: "oct",
                )
            }
            if (normalizedEntries.isEmpty()) return@runCatching null
            val jwk = buildJsonObject {
                put(
                    "keys",
                    buildJsonArray {
                        normalizedEntries.forEach { (k, kid, kty) ->
                            add(
                                buildJsonObject {
                                    put(
                                        "kty",
                                        kty,
                                    )
                                    put(
                                        "k",
                                        k,
                                    )
                                    put(
                                        "kid",
                                        kid,
                                    )
                                },
                            )
                        }
                    },
                )
                put(
                    "type",
                    obj["type"]?.jsonPrimitive?.content ?: "temporary",
                )
            }
            return@runCatching ClearKeyPayload(
                jwkJson = jwk.toString(),
                keyCount = normalizedEntries.size,
            )
        }

        val mapSource = (keysElement as? kotlinx.serialization.json.JsonObject) ?: obj
        val mapEntries = mapSource.entries.mapNotNull { (rawKid, rawKeyElement) ->
            val keyValue = (rawKeyElement as? JsonPrimitive)?.content ?: return@mapNotNull null
            val kidBytes = parseHexOrBase64KeyBytes(rawKid) ?: return@mapNotNull null
            val keyBytes = parseHexOrBase64KeyBytes(keyValue) ?: return@mapNotNull null
            kidBytes to keyBytes
        }
        if (mapEntries.isEmpty() || mapEntries.size != mapSource.size) return@runCatching null
        buildJwkFromBytes(mapEntries)
    }.getOrNull()

    private fun parseKeyPairs(candidate: String): ClearKeyPayload? {
        val tokens = candidate.split(
            ',',
            ';',
            '\n',
            '\r',
            ' ',
            '\t',
        ).map { it.trim() }.filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return null
        val pairs = mutableListOf<Pair<ByteArray, ByteArray>>()
        for (token in tokens) {
            val parts = token.split(
                ':',
                limit = 2,
            )
            if (parts.size != 2) return null
            val kidBytes = parseHexOrBase64KeyBytes(parts[0]) ?: return null
            val keyBytes = parseHexOrBase64KeyBytes(parts[1]) ?: return null
            pairs += kidBytes to keyBytes
        }
        return buildJwkFromBytes(pairs)
    }

    private fun buildJwkFromBytes(pairs: List<Pair<ByteArray, ByteArray>>): ClearKeyPayload {
        val encoder = Base64.getUrlEncoder().withoutPadding()
        val jwk = buildJsonObject {
            put(
                "keys",
                buildJsonArray {
                    pairs.forEach { (kid, key) ->
                        add(
                            buildJsonObject {
                                put(
                                    "kty",
                                    "oct",
                                )
                                put(
                                    "k",
                                    encoder.encodeToString(key),
                                )
                                put(
                                    "kid",
                                    encoder.encodeToString(kid),
                                )
                            },
                        )
                    }
                },
            )
            put(
                "type",
                "temporary",
            )
        }
        return ClearKeyPayload(
            jwkJson = jwk.toString(),
            keyCount = pairs.size,
        )
    }

    private fun normalizeKeyOrBase64UrlToken(raw: String): String? {
        parseHexKeyBytes(raw)?.let { hexBytes ->
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hexBytes)
        }
        return normalizeBase64UrlToken(raw)
    }

    private fun parseHexOrBase64KeyBytes(raw: String): ByteArray? {
        parseHexKeyBytes(raw)?.let { return it }
        val normalized = raw.trim().replace(
            '-',
            '+',
        ).replace(
            '_',
            '/',
        )
        val padded = when (normalized.length % 4) {
            2 -> "$normalized=="
            3 -> "$normalized="
            else -> normalized
        }
        return runCatching {
            val decoded = Base64.getDecoder().decode(padded)
            decoded.takeIf { it.size == 16 }
        }.getOrNull()
    }

    private fun parseHexKeyBytes(raw: String): ByteArray? {
        val cleaned = raw.trim().removePrefix("0x").removePrefix("0X").replace(
            "-",
            "",
        )
        if (!hexRegex.matches(cleaned)) return null
        return ByteArray(16) { index ->
            val offset = index * 2
            cleaned.substring(
                startIndex = offset,
                endIndex = offset + 2,
            ).toInt(16).toByte()
        }
    }

    private fun normalizeBase64UrlToken(token: String): String? {
        val trimmed = token.trim().trimEnd('=')
        if (trimmed.isEmpty()) return null
        val standard = trimmed.replace(
            '-',
            '+',
        ).replace(
            '_',
            '/',
        )
        val padded = when (standard.length % 4) {
            0 -> standard
            2 -> "$standard=="
            3 -> "$standard="
            else -> return null
        }
        return runCatching {
            val decoded = Base64.getDecoder().decode(padded)
            Base64.getUrlEncoder().withoutPadding().encodeToString(decoded)
        }.getOrNull()
    }

    private fun String.stripMatchingQuotes(): String = if (length >= 2 &&
        (
            (first() == '"' && last() == '"') ||
                (first() == '\'' && last() == '\'')
            )
    ) {
        substring(
            startIndex = 1,
            endIndex = length - 1,
        ).trim()
    } else {
        this
    }
}

object HttpHeaderSanitizer {
    fun isValidHeaderName(name: String): Boolean =
        name.isNotBlank() && name.none { it <= ' ' || it >= '\u007f' || it == ':' }

    fun isValidHeaderValue(value: String): Boolean =
        value.none { it == '\r' || it == '\n' || it == '\u0000' }

    fun canonicalHeaderName(name: String): String {
        val trimmed = name.trim()
        return when (trimmed.lowercase(Locale.ROOT)) {
            "user-agent",
            "useragent",
            "http-user-agent",
            "ua",
            -> "User-Agent"

            "cookie",
            "cookies",
            "http-cookie",
            -> "Cookie"

            "referer",
            "referrer",
            "http-referer",
            "http-referrer",
            -> "Referer"

            "origin",
            "http-origin",
            -> "Origin"

            "authorization",
            "auth",
            -> "Authorization"

            else -> trimmed
        }
    }

    fun sanitizeHeaders(raw: Map<String, String>): Map<String, String> = mergeHeaders(raw)

    fun mergeHeaders(vararg sources: Map<String, String>): Map<String, String> {
        val canonicalByLowerKey = linkedMapOf<String, Pair<String, String>>()
        for (source in sources) {
            for ((rawName, rawValue) in source) {
                val canonicalName = canonicalHeaderName(rawName)
                val trimmedValue = rawValue.trim()
                if (!isValidHeaderName(canonicalName) || !isValidHeaderValue(trimmedValue)) {
                    continue
                }
                val lowerKey = canonicalName.lowercase(Locale.ROOT)
                if (lowerKey == "cookie") {
                    val mergedCookie = mergeCookieHeaders(
                        canonicalByLowerKey[lowerKey]?.second,
                        trimmedValue,
                    )
                    if (!mergedCookie.isNullOrEmpty()) {
                        canonicalByLowerKey[lowerKey] = "Cookie" to mergedCookie
                    }
                } else {
                    canonicalByLowerKey[lowerKey] = canonicalName to trimmedValue
                }
            }
        }
        val result = linkedMapOf<String, String>()
        canonicalByLowerKey.values.forEach { (name, value) ->
            result[name] = value
        }
        return result
    }

    fun mergeCookieHeaders(vararg headerValues: String?): String? {
        val pairs = linkedMapOf<String, String>()
        val bareValues = linkedSetOf<String>()
        for (headerValue in headerValues) {
            if (headerValue.isNullOrBlank()) continue
            headerValue.split(';').forEach { segment ->
                val trimmed = segment.trim()
                if (trimmed.isEmpty()) return@forEach
                val equalsIndex = trimmed.indexOf('=')
                if (equalsIndex > 0) {
                    val cookieName = trimmed.substring(
                        startIndex = 0,
                        endIndex = equalsIndex,
                    ).trim()
                    val cookieVal = trimmed.substring(startIndex = equalsIndex + 1).trim()
                    if (cookieName.isNotEmpty() && isValidHeaderValue(cookieVal)) {
                        pairs[cookieName] = cookieVal
                    }
                } else if (isValidHeaderValue(trimmed)) {
                    bareValues += trimmed
                }
            }
        }
        val combined = buildList {
            pairs.forEach { (name, value) -> add("$name=$value") }
            addAll(bareValues)
        }
        return combined.joinToString(separator = "; ").ifEmpty { null }
    }

    fun parseHeaderBlock(raw: String?): Map<String, String> {
        val text = raw?.trim()?.ifBlank { null } ?: return emptyMap()
        val parsed = linkedMapOf<String, String>()
        val lines = text.lines()
        if (lines.size > 1 ||
            (lines.size == 1 && ':' in text && '=' !in text.substringBefore(':'))
        ) {
            lines.forEach { line ->
                val trimmed = line.trim()
                if (trimmed.isEmpty()) return@forEach
                val colonIndex = trimmed.indexOf(':')
                if (colonIndex > 0) {
                    val name = trimmed.substring(
                        startIndex = 0,
                        endIndex = colonIndex,
                    )
                    val value = trimmed.substring(startIndex = colonIndex + 1)
                    val merged = mergeHeaders(
                        parsed,
                        mapOf(name to value),
                    )
                    parsed.clear()
                    parsed.putAll(merged)
                }
            }
            if (parsed.isNotEmpty()) return parsed
        }
        return StreamUriParser.parseParameterPairs(text)
    }
}

object StreamUriParser {
    private val networkPrefixRegex = Regex(pattern = "^(?i)(https?|rtsp)://.*")
    private val percentPipeOptionStartRegex = Regex(pattern = "^[A-Za-z0-9_.-]+\\s*=")
    private val dummyQueryKeySuffixRegex = Regex(pattern = """([?&])[A-Za-z0-9_.-]+=$""")
    private val percentPipeSplitRegex = Regex(
        pattern = "(?i)%7c(?=[A-Za-z0-9_.-]+\\s*=)",
    )
    private val kodiSegmentSplitRegex = Regex(
        pattern = """\||(?i)%7c(?=[A-Za-z0-9_.-]+\s*=|[RbJB]?\{[A-Za-z0-9_]+\}|J\[\]|$)""",
    )
    private val json = Json { ignoreUnknownKeys = true }

    private data class OptionDelimiter(
        val baseEndIndex: Int,
        val optionsStartIndex: Int,
        val isPercentPipe: Boolean,
    )

    fun stripOptions(rawUri: String): String {
        val trimmed = rawUri.trim()
        if (!networkPrefixRegex.matches(trimmed)) return rawUri
        val delimiter = findOptionDelimiter(trimmed) ?: return trimmed
        return trimmed.substring(
            startIndex = 0,
            endIndex = delimiter.baseEndIndex,
        ).trim()
    }

    fun parse(rawUri: String): StreamPlaybackSpec {
        val trimmed = rawUri.trim()
        if (!networkPrefixRegex.matches(trimmed)) {
            return StreamPlaybackSpec(streamUri = rawUri)
        }
        val delimiter = findOptionDelimiter(trimmed) ?: return StreamPlaybackSpec(
            streamUri = trimmed,
        )
        val baseUri = trimmed.substring(
            startIndex = 0,
            endIndex = delimiter.baseEndIndex,
        ).trim()
        val optionPart = trimmed.substring(startIndex = delimiter.optionsStartIndex)
        return parseOptionsIntoSpec(
            baseUri = baseUri,
            optionSegments = splitOptionSegments(
                optionPart = optionPart,
                allowPercentPipe = delimiter.isPercentPipe,
            ),
        )
    }

    fun parseParameterPairs(raw: String): Map<String, String> {
        val spec = parseOptionsIntoSpec(
            baseUri = "",
            optionSegments = raw.split('|'),
        )
        return spec.headers
    }

    fun parseKodiLicenseKey(raw: String?): ParsedKodiLicense {
        val trimmed = raw?.trim()?.ifBlank { null } ?: return ParsedKodiLicense()
        ClearKeyParser.parse(trimmed)?.let {
            return ParsedKodiLicense(clearKeyPayload = it)
        }
        val parts = trimmed.split(kodiSegmentSplitRegex)
            .map { it.trim() }
        val rawFirstPart = parts.firstOrNull().orEmpty()
        val firstPart = if (parts.size > 1 &&
            (rawFirstPart.endsWith(char = '?') || rawFirstPart.endsWith(char = '&'))
        ) {
            rawFirstPart.dropLast(1).trim()
        } else {
            rawFirstPart
        }
        ClearKeyParser.parse(firstPart)?.let {
            return ParsedKodiLicense(clearKeyPayload = it)
        }
        val optionParts = parts.drop(1).takeWhile {
            it.isNotBlank() &&
                !it.isKodiPlaceholder() &&
                !it.startsWith(char = '{')
        }
        val licenseHeaders = if (optionParts.isNotEmpty()) {
            parseOptionsIntoSpec(
                baseUri = "",
                optionSegments = optionParts,
            ).headers
        } else {
            emptyMap()
        }
        val licenseUri = firstPart.takeIf {
            it.isNotBlank() && !it.isKodiPlaceholder()
        }
        return ParsedKodiLicense(
            licenseUri = licenseUri,
            licenseHeaders = licenseHeaders,
        )
    }

    private fun findOptionDelimiter(raw: String): OptionDelimiter? {
        val pipeIndex = raw.indexOf('|')
        var searchFrom = 0
        var percentPipeIndex = -1
        while (searchFrom + 3 <= raw.length) {
            val idx = raw.indexOf(
                '%',
                startIndex = searchFrom,
            )
            if (idx < 0 || idx + 3 > raw.length) break
            if (pipeIndex in 0 until idx) break
            if (raw[idx + 1] == '7' && (raw[idx + 2] == 'c' || raw[idx + 2] == 'C')) {
                val remainder = raw.substring(startIndex = idx + 3)
                if (percentPipeOptionStartRegex.containsMatchIn(remainder)) {
                    percentPipeIndex = idx
                    break
                }
            }
            searchFrom = idx + 1
        }
        return when {
            pipeIndex >= 0 && (percentPipeIndex < 0 || pipeIndex < percentPipeIndex) -> {
                OptionDelimiter(
                    baseEndIndex = trimTrailingQuerySeparator(
                        raw = raw,
                        delimiterIndex = pipeIndex,
                    ),
                    optionsStartIndex = pipeIndex + 1,
                    isPercentPipe = false,
                )
            }

            percentPipeIndex >= 0 -> {
                OptionDelimiter(
                    baseEndIndex = trimTrailingQuerySeparator(
                        raw = raw,
                        delimiterIndex = percentPipeIndex,
                        isPercentPipe = true,
                    ),
                    optionsStartIndex = percentPipeIndex + 3,
                    isPercentPipe = true,
                )
            }

            else -> null
        }
    }

    fun decodeHeaderValue(rawValue: String, headerName: String? = null): String {
        val isCookie = headerName?.let {
            HttpHeaderSanitizer.canonicalHeaderName(it).equals(
                "Cookie",
                ignoreCase = true,
            )
        } ?: false
        val unquoted = rawValue.trim().stripMatchingQuotesIfHeader()
        val decoded = if (isCookie && isRawUnencodedCookieValue(unquoted)) {
            unquoted
        } else {
            decodePercentOnly(unquoted).trim()
        }
        return if (isCookie || decoded.startsWith(char = '{')) {
            decoded
        } else {
            decoded.stripMatchingQuotesIfHeader()
        }
    }

    private fun trimTrailingQuerySeparator(
        raw: String,
        delimiterIndex: Int,
        isPercentPipe: Boolean = false,
    ): Int {
        if (delimiterIndex > 0) {
            if (isPercentPipe) {
                dummyQueryKeySuffixRegex.find(
                    raw.substring(
                        startIndex = 0,
                        endIndex = delimiterIndex,
                    ),
                )?.let { match ->
                    return match.range.first
                }
            }
            val prev = raw[delimiterIndex - 1]
            if (prev == '?' || prev == '&') {
                return delimiterIndex - 1
            }
        }
        return delimiterIndex
    }

    private fun splitOptionSegments(optionPart: String, allowPercentPipe: Boolean): List<String> {
        val literalSegments = optionPart.split('|')
        if (!allowPercentPipe) return literalSegments
        return literalSegments.flatMap { segment ->
            percentPipeSplitRegex.split(segment).filter { part ->
                part.isNotBlank()
            }
        }
    }

    fun toJsonString(spec: StreamPlaybackSpec): String = buildJsonObject {
        put(
            "streamUri",
            spec.streamUri,
        )
        if (spec.headers.isNotEmpty()) {
            put(
                "headers",
                buildJsonObject {
                    spec.headers.forEach { (k, v) ->
                        put(
                            k,
                            v,
                        )
                    }
                },
            )
        }
        spec.drmScheme?.let {
            put(
                "drmScheme",
                it.canonicalName,
            )
        }
        spec.drmLicenseUri?.let {
            put(
                "drmLicenseUri",
                it,
            )
        }
        if (spec.drmLicenseHeaders.isNotEmpty()) {
            put(
                "drmLicenseHeaders",
                buildJsonObject {
                    spec.drmLicenseHeaders.forEach { (k, v) ->
                        put(
                            k,
                            v,
                        )
                    }
                },
            )
        }
        spec.clearKeyJson?.let {
            put(
                "clearKeyJson",
                it,
            )
        }
        if (spec.clearKeyCount > 0) {
            put(
                "clearKeyCount",
                spec.clearKeyCount,
            )
        }
        spec.drmMultiSession?.let {
            put(
                "drmMultiSession",
                it,
            )
        }
        spec.manifestType?.let {
            put(
                "manifestType",
                it.canonicalName,
            )
        }
    }.toString()

    fun fromJsonString(rawJson: String?): StreamPlaybackSpec? {
        if (rawJson.isNullOrBlank()) return null
        return runCatching {
            val obj = json.parseToJsonElement(rawJson).jsonObject
            val streamUri = obj["streamUri"]?.jsonPrimitive?.content ?: return@runCatching null
            val headers = obj["headers"]?.jsonObject?.entries?.associate {
                it.key to it.value.jsonPrimitive.content
            }.orEmpty()
            val licenseHeaders = obj["drmLicenseHeaders"]?.jsonObject?.entries?.associate {
                it.key to it.value.jsonPrimitive.content
            }.orEmpty()
            StreamPlaybackSpec(
                streamUri = streamUri,
                headers = HttpHeaderSanitizer.sanitizeHeaders(headers),
                drmScheme = StreamDrmScheme.parse(obj["drmScheme"]?.jsonPrimitive?.content),
                drmLicenseUri = obj["drmLicenseUri"]?.jsonPrimitive?.content,
                drmLicenseHeaders = HttpHeaderSanitizer.sanitizeHeaders(licenseHeaders),
                clearKeyJson = obj["clearKeyJson"]?.jsonPrimitive?.content,
                clearKeyCount = obj["clearKeyCount"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0,
                drmMultiSession = obj["drmMultiSession"]?.jsonPrimitive?.booleanOrNull,
                manifestType = StreamManifestType.parse(
                    obj["manifestType"]?.jsonPrimitive?.content,
                ),
            )
        }.getOrNull()
    }

    private fun parseOptionsIntoSpec(
        baseUri: String,
        optionSegments: List<String>,
    ): StreamPlaybackSpec {
        var headers = linkedMapOf<String, String>()
        var drmScheme: StreamDrmScheme? = null
        var drmLicenseUri: String? = null
        var drmLicenseHeaders = linkedMapOf<String, String>()
        var clearKeyJson: String? = null
        var clearKeyCount = 0
        var drmMultiSession: Boolean? = null
        var manifestType: StreamManifestType? = null

        val tokens = splitOptionTokens(optionSegments)
        for ((rawKey, rawValue) in tokens) {
            val key = decodePercentOnly(rawKey).trim()
            if (key.isEmpty()) continue
            val lowerKey = key.lowercase(Locale.ROOT)
            val isCookieKey = HttpHeaderSanitizer.canonicalHeaderName(key)
                .equals(
                    "Cookie",
                    ignoreCase = true,
                )
            val rawDecoded = if (isCookieKey && isRawUnencodedCookieValue(rawValue)) {
                rawValue.trim()
            } else {
                decodePercentOnly(rawValue).trim()
            }
            val value = if (isCookieKey || rawDecoded.startsWith(char = '{')) {
                rawDecoded
            } else {
                rawDecoded.stripMatchingQuotesIfHeader()
            }

            when (lowerKey) {
                "domain" -> Unit

                PARAM_DRM_SCHEME,
                "drm-scheme",
                "drmtype",
                "drm-type",
                "licensetype",
                "license-type",
                "license_type",
                -> drmScheme = StreamDrmScheme.parse(value) ?: drmScheme

                PARAM_DRM_LICENSE,
                "drm-license",
                "licenseurl",
                "license-url",
                "licenseuri",
                "license-uri",
                "licensekey",
                "license-key",
                "license_key",
                "drmkey",
                -> {
                    val parsed = parseKodiLicenseKey(value)
                    if (parsed.clearKeyPayload != null) {
                        clearKeyJson = parsed.clearKeyPayload.jwkJson
                        clearKeyCount = parsed.clearKeyPayload.keyCount
                        drmLicenseUri = null
                        if (drmScheme == null) drmScheme = StreamDrmScheme.CLEARKEY
                    } else if (!parsed.licenseUri.isNullOrBlank()) {
                        drmLicenseUri = parsed.licenseUri
                        clearKeyJson = null
                        clearKeyCount = 0
                    }
                    if (parsed.licenseHeaders.isNotEmpty()) {
                        drmLicenseHeaders = LinkedHashMap(
                            HttpHeaderSanitizer.mergeHeaders(
                                drmLicenseHeaders,
                                parsed.licenseHeaders,
                            ),
                        )
                    }
                }

                PARAM_DRM_HEADERS,
                "drm-headers",
                "licenseheaders",
                "license-headers",
                "license_headers",
                -> {
                    val parsed = HttpHeaderSanitizer.parseHeaderBlock(value)
                    if (parsed.isNotEmpty()) {
                        drmLicenseHeaders = LinkedHashMap(
                            HttpHeaderSanitizer.mergeHeaders(
                                drmLicenseHeaders,
                                parsed,
                            ),
                        )
                    }
                }

                PARAM_DRM_MULTI_SESSION,
                "multi-session",
                "multisession",
                "multi_session",
                -> drmMultiSession = value.toBooleanStrictOrNull()

                PARAM_MANIFEST_TYPE,
                "manifest-type",
                "manifest_type",
                "streamtype",
                "mimetype",
                "mime-type",
                -> manifestType = StreamManifestType.parse(value) ?: manifestType

                else -> {
                    val merged = HttpHeaderSanitizer.mergeHeaders(
                        headers,
                        mapOf(key to value),
                    )
                    headers = LinkedHashMap(merged)
                }
            }
        }

        return StreamPlaybackSpec(
            streamUri = baseUri,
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

    private fun splitOptionTokens(segments: List<String>): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        for (segment in segments) {
            if (segment.isBlank()) continue
            var braceDepth = 0
            val partStart = mutableListOf(0)
            for (index in segment.indices) {
                when (segment[index]) {
                    '{' -> braceDepth++
                    '}' -> if (braceDepth > 0) braceDepth--
                    '&' -> if (braceDepth == 0) partStart += index + 1
                }
            }
            val pieces = partStart.mapIndexed { i, start ->
                val end = if (i + 1 < partStart.size) partStart[i + 1] - 1 else segment.length
                segment.substring(
                    startIndex = start,
                    endIndex = end,
                )
            }
            for (piece in pieces) {
                val equalsIndex = piece.indexOf('=')
                if (equalsIndex > 0) {
                    val key = piece.substring(
                        startIndex = 0,
                        endIndex = equalsIndex,
                    )
                    val value = piece.substring(startIndex = equalsIndex + 1)
                    if (result.isNotEmpty() && shouldJoinToPreviousValue(
                            key = key,
                            previousValue = result.last().second,
                        )
                    ) {
                        val last = result.removeAt(result.lastIndex)
                        result += last.first to "${last.second}&$piece"
                    } else {
                        result += key to value
                    }
                } else if (result.isNotEmpty()) {
                    val last = result.removeAt(result.lastIndex)
                    result += last.first to "${last.second}&$piece"
                }
            }
        }
        return result
    }

    private fun shouldJoinToPreviousValue(key: String, previousValue: String): Boolean {
        val decodedKey = decodePercentOnly(key).trim()
        if (!HttpHeaderSanitizer.isValidHeaderName(decodedKey)) return true
        val lower = decodedKey.lowercase(Locale.ROOT)
        if (lower in KNOWN_OPTION_AND_HEADER_KEYS) return false
        return (
            previousValue.startsWith(
                prefix = "http://",
                ignoreCase = true,
            ) ||
                previousValue.startsWith(
                    prefix = "https://",
                    ignoreCase = true,
                )
            ) && '?' in previousValue
    }

    private fun String.isKodiPlaceholder(): Boolean =
        matches(Regex(pattern = """^[RbJB]?\{[A-Za-z0-9_]+\}$|^\{[A-Za-z0-9_]+\}$|^J\[\]$"""))

    private val KNOWN_OPTION_AND_HEADER_KEYS = setOf(
        "user-agent",
        "useragent",
        "http-user-agent",
        "ua",
        "cookie",
        "cookies",
        "http-cookie",
        "referer",
        "referrer",
        "http-referer",
        "http-referrer",
        "origin",
        "http-origin",
        "authorization",
        "auth",
        PARAM_DRM_SCHEME,
        "drm-scheme",
        "drmtype",
        "drm-type",
        "licensetype",
        "license-type",
        "license_type",
        PARAM_DRM_LICENSE,
        "drm-license",
        "licenseurl",
        "license-url",
        "licenseuri",
        "license-uri",
        "licensekey",
        "license-key",
        "license_key",
        "drmkey",
        PARAM_DRM_HEADERS,
        "drm-headers",
        "licenseheaders",
        "license-headers",
        "license_headers",
        PARAM_DRM_MULTI_SESSION,
        "multi-session",
        "multisession",
        "multi_session",
        PARAM_MANIFEST_TYPE,
        "manifest-type",
        "manifest_type",
        "streamtype",
        "mimetype",
        "mime-type",
    )
}

private const val PARAM_DRM_SCHEME = "drmscheme"
private const val PARAM_DRM_LICENSE = "drmlicense"
private const val PARAM_DRM_HEADERS = "drmheaders"
private const val PARAM_DRM_MULTI_SESSION = "drmmultisession"
private const val PARAM_MANIFEST_TYPE = "manifesttype"

private fun isRawUnencodedCookieValue(rawValue: String): Boolean {
    if ('=' !in rawValue) return false
    val lower = rawValue.lowercase(Locale.ROOT)
    return "%25" !in lower && "%3d" !in lower
}

private fun String.stripMatchingQuotesIfHeader(): String = if (length >= 2 &&
    (
        (first() == '"' && last() == '"') ||
            (first() == '\'' && last() == '\'')
        )
) {
    substring(
        startIndex = 1,
        endIndex = length - 1,
    ).trim()
} else {
    this
}

private fun decodePercentOnly(input: String): String {
    if ('%' !in input) return input
    val bytes = ArrayList<Byte>(input.length)
    var index = 0
    while (index < input.length) {
        val ch = input[index]
        if (ch == '%' && index + 2 < input.length) {
            val hex = input.substring(
                startIndex = index + 1,
                endIndex = index + 3,
            ).toIntOrNull(16)
            if (hex != null) {
                bytes += hex.toByte()
                index += 3
                continue
            }
        }
        if (ch.code < 0x80) {
            bytes += ch.code.toByte()
        } else {
            ch.toString().toByteArray(Charsets.UTF_8).forEach { bytes += it }
        }
        index++
    }
    return String(
        bytes.toByteArray(),
        Charsets.UTF_8,
    )
}

private fun encodeOptionComponent(value: String): String {
    val result = StringBuilder(value.length)
    for (ch in value) {
        when {
            ch == '%' ||
                ch == '|' ||
                ch == '&' ||
                ch == '=' ||
                ch == '#' ||
                ch <= ' ' ||
                ch >= '\u007f' -> {
                ch.toString().toByteArray(Charsets.UTF_8).forEach { b ->
                    val unsigned = b.toInt() and 0xFF
                    result.append('%')
                    result.append(HEX_DIGITS[unsigned ushr 4])
                    result.append(HEX_DIGITS[unsigned and 0x0F])
                }
            }

            else -> result.append(ch)
        }
    }
    return result.toString()
}

private val HEX_DIGITS = charArrayOf(
    '0',
    '1',
    '2',
    '3',
    '4',
    '5',
    '6',
    '7',
    '8',
    '9',
    'A',
    'B',
    'C',
    'D',
    'E',
    'F',
)
