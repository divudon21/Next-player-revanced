package dev.anilbeesetti.nextplayer.core.model

import java.util.Locale

data class StreamTokenMetadata(
    val name: String,
    val issuedAtEpochSeconds: Long?,
    val expiresAtEpochSeconds: Long?,
    val source: String,
) {
    fun isExpired(
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L,
        minRealEpochSeconds: Long = StreamAuthToken.MIN_REAL_EPOCH_SECONDS,
    ): Boolean = expiresAtEpochSeconds != null &&
        expiresAtEpochSeconds >= minRealEpochSeconds &&
        nowEpochSeconds >= expiresAtEpochSeconds
}

object StreamAuthToken {
    // 2000-01-01T00:00:00Z — ignores small synthetic test timestamps such as exp=2.
    const val MIN_REAL_EPOCH_SECONDS = 946_684_800L

    private val MIRRORED_QUERY_TOKEN_NAMES = setOf(
        "__hdnea__",
        "hdntl",
    )
    private val INSPECTED_TOKEN_NAMES = setOf(
        "__hdnea__",
        "hdnea",
        "hdntl",
        "hdnts",
    )
    private val VOLATILE_QUERY_PARAM_NAMES = setOf(
        "__hdnea__",
        "hdnea",
        "hdntl",
        "hdnts",
        "hmac",
        "sig",
        "signature",
        "exp",
        "expires",
        "token",
        "auth",
    )
    private val ST_PATTERN = Regex(pattern = """(?:^|~|&)st=(\d{1,12})(?:~|&|$)""")
    private val EXP_PATTERN = Regex(pattern = """(?:^|~|&)exp=(\d{1,12})(?:~|&|$)""")

    private data class QueryTokenCandidate(
        val name: String,
        val value: String,
        val cookiePair: String,
    )

    private data class TokenMergeKey(
        val lowerName: String,
        val st: Long?,
        val exp: Long?,
    )

    fun extractQueryAuthCookies(streamUri: String?): List<String> =
        extractQueryAuthCandidates(streamUri).map { it.cookiePair }

    fun withMirroredQueryAuthCookies(
        streamUri: String?,
        headers: Map<String, String>,
    ): Map<String, String> {
        val sanitized = HttpHeaderSanitizer.sanitizeHeaders(headers)
        val candidates = extractQueryAuthCandidates(streamUri)
        if (candidates.isEmpty()) return sanitized

        val existingCookie = sanitized.entries.firstOrNull {
            it.key.equals(
                "Cookie",
                ignoreCase = true,
            )
        }?.value
        val existingNames = parseCookieNames(existingCookie)
        val missingPairs = candidates
            .filter { it.name.lowercase(Locale.ROOT) !in existingNames }
            .map { it.cookiePair }
        if (missingPairs.isEmpty()) return sanitized

        return HttpHeaderSanitizer.mergeHeaders(
            sanitized,
            mapOf("Cookie" to missingPairs.joinToString(separator = "; ")),
        )
    }

    fun inspectTokens(
        streamUri: String?,
        headers: Map<String, String> = emptyMap(),
    ): List<StreamTokenMetadata> {
        val rawTokens = mutableListOf<StreamTokenMetadata>()

        extractQueryAuthCandidates(
            streamUri = streamUri,
            allInspectedNames = true,
        ).forEach { candidate ->
            parseTokenTimestamps(candidate.value)?.let { (st, exp) ->
                rawTokens += StreamTokenMetadata(
                    name = candidate.name,
                    issuedAtEpochSeconds = st,
                    expiresAtEpochSeconds = exp,
                    source = "URL",
                )
            }
        }

        val cookieHeader = headers.entries.firstOrNull {
            it.key.equals(
                "Cookie",
                ignoreCase = true,
            )
        }?.value
        if (!cookieHeader.isNullOrBlank()) {
            cookieHeader.split(';').forEach { segment ->
                val trimmed = segment.trim()
                val eqIndex = trimmed.indexOf('=')
                if (eqIndex <= 0) return@forEach
                val name = trimmed.substring(
                    startIndex = 0,
                    endIndex = eqIndex,
                ).trim()
                val value = trimmed.substring(startIndex = eqIndex + 1).trim()
                if (name.lowercase(Locale.ROOT) in INSPECTED_TOKEN_NAMES ||
                    value.contains(
                        other = "exp=",
                        ignoreCase = true,
                    )
                ) {
                    parseTokenTimestamps(value)?.let { (st, exp) ->
                        rawTokens += StreamTokenMetadata(
                            name = name,
                            issuedAtEpochSeconds = st,
                            expiresAtEpochSeconds = exp,
                            source = "Cookie",
                        )
                    }
                }
            }
        }

        if (rawTokens.isEmpty()) return emptyList()

        val merged = linkedMapOf<TokenMergeKey, StreamTokenMetadata>()
        for (token in rawTokens) {
            val key = TokenMergeKey(
                lowerName = token.name.lowercase(Locale.ROOT),
                st = token.issuedAtEpochSeconds,
                exp = token.expiresAtEpochSeconds,
            )
            val existing = merged[key]
            merged[key] = if (existing == null) {
                token
            } else if (existing.source == token.source) {
                existing
            } else {
                existing.copy(source = "URL + Cookie")
            }
        }
        return merged.values.toList()
    }

    fun hasExpiredToken(
        rawUriOrSpec: String,
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L,
    ): Boolean {
        val spec = StreamUriParser.parse(rawUriOrSpec)
        return inspectTokens(
            streamUri = spec.streamUri,
            headers = spec.headers,
        ).any { it.isExpired(nowEpochSeconds = nowEpochSeconds) }
    }

    fun stripVolatileAuthParams(rawUri: String): String {
        val strippedOptions = StreamUriParser.stripOptions(rawUri).trim()
        val hashIndex = strippedOptions.indexOf('#')
        val withoutFragment = if (hashIndex >= 0) {
            strippedOptions.substring(
                startIndex = 0,
                endIndex = hashIndex,
            )
        } else {
            strippedOptions
        }
        val fragment = if (hashIndex >= 0) strippedOptions.substring(startIndex = hashIndex) else ""
        val queryIndex = withoutFragment.indexOf('?')
        if (queryIndex < 0) return strippedOptions

        val base = withoutFragment.substring(
            startIndex = 0,
            endIndex = queryIndex,
        )
        val query = withoutFragment.substring(startIndex = queryIndex + 1)
        val keptParams = query.split('&').filter { param ->
            if (param.isEmpty()) return@filter false
            val eqIndex = param.indexOf('=')
            val key = if (eqIndex >= 0) {
                param.substring(
                    startIndex = 0,
                    endIndex = eqIndex,
                )
            } else {
                param
            }
            key.trim().lowercase(Locale.ROOT) !in VOLATILE_QUERY_PARAM_NAMES
        }
        return if (keptParams.isEmpty()) {
            "$base$fragment"
        } else {
            "$base?${keptParams.joinToString(separator = "&")}$fragment"
        }
    }

    private fun extractQueryAuthCandidates(
        streamUri: String?,
        allInspectedNames: Boolean = false,
    ): List<QueryTokenCandidate> {
        val trimmed = streamUri?.trim()?.ifBlank { null } ?: return emptyList()
        val withoutFragment = trimmed.substringBefore(delimiter = '#')
        val queryIndex = withoutFragment.indexOf('?')
        if (queryIndex < 0 || queryIndex + 1 >= withoutFragment.length) return emptyList()

        val allowedNames = if (allInspectedNames) {
            INSPECTED_TOKEN_NAMES
        } else {
            MIRRORED_QUERY_TOKEN_NAMES
        }
        val query = withoutFragment.substring(startIndex = queryIndex + 1)
        val result = mutableListOf<QueryTokenCandidate>()
        for (param in query.split('&')) {
            val eqIndex = param.indexOf('=')
            if (eqIndex <= 0) continue
            val name = param.substring(
                startIndex = 0,
                endIndex = eqIndex,
            ).trim()
            if (name.lowercase(Locale.ROOT) !in allowedNames) continue
            val rawValue = param.substring(startIndex = eqIndex + 1).trim()
            if (rawValue.isEmpty()) continue
            val normalizedValue = normalizeQueryTokenValue(rawValue)
            if (HttpHeaderSanitizer.isValidHeaderValue(normalizedValue)) {
                result += QueryTokenCandidate(
                    name = name,
                    value = normalizedValue,
                    cookiePair = "$name=$normalizedValue",
                )
            }
        }
        return result
    }

    private fun normalizeQueryTokenValue(rawValue: String): String {
        if ('=' in rawValue) return rawValue
        val lower = rawValue.lowercase(Locale.ROOT)
        if ("%3d" !in lower) return rawValue
        return rawValue
            .replace(
                oldValue = "%3D",
                newValue = "=",
                ignoreCase = true,
            )
            .replace(
                oldValue = "%7E",
                newValue = "~",
                ignoreCase = true,
            )
    }

    private fun parseCookieNames(cookieHeader: String?): Set<String> {
        if (cookieHeader.isNullOrBlank()) return emptySet()
        return cookieHeader.split(';').mapNotNull { segment ->
            val trimmed = segment.trim()
            val eqIndex = trimmed.indexOf('=')
            if (eqIndex > 0) {
                trimmed.substring(
                    startIndex = 0,
                    endIndex = eqIndex,
                ).trim().lowercase(Locale.ROOT)
            } else {
                null
            }
        }.toSet()
    }

    private fun parseTokenTimestamps(rawValue: String): Pair<Long?, Long?>? {
        val candidate = normalizeQueryTokenValue(rawValue)
        val exp = EXP_PATTERN.find(candidate)?.groupValues?.getOrNull(1)?.toLongOrNull()
        val st = ST_PATTERN.find(candidate)?.groupValues?.getOrNull(1)?.toLongOrNull()
        if (st == null && exp == null) return null
        return st to exp
    }
}
