package dev.anilbeesetti.nextplayer.core.model

object StreamTokenExpiry {
    private const val MILLIS_THRESHOLD = 100_000_000_000L

    private val expiryPattern = Regex(
        pattern = """(?i)(?:~|%7e)exp(?:=|%3d)(\d+)""",
    )

    fun expiryEpochSeconds(uri: String): Long? = rawExpiryValue(uri)
        ?.takeIf { it < MILLIS_THRESHOLD }

    fun expiryMillis(uri: String): Long? {
        val raw = rawExpiryValue(uri) ?: return null
        return if (raw >= MILLIS_THRESHOLD) raw else raw * 1000L
    }

    fun isExpiring(
        uri: String,
        nowMillis: Long,
        marginMillis: Long = M3UPlaylistRefreshPolicy.TOKEN_REFRESH_MARGIN_MILLIS,
    ): Boolean {
        val expiryMillis = expiryMillis(uri) ?: return false
        return expiryMillis - marginMillis <= nowMillis
    }

    private fun rawExpiryValue(uri: String): Long? = expiryPattern.find(uri)
        ?.groupValues
        ?.getOrNull(1)
        ?.toLongOrNull()
}

object M3UPlaylistRefreshPolicy {
    const val TOKEN_REFRESH_MARGIN_MILLIS = 10 * 60 * 1000L
    const val MAX_REFRESH_AGE_MILLIS = 6 * 60 * 60 * 1000L
    const val MIN_REFRESH_INTERVAL_MILLIS = 60 * 1000L

    fun shouldRefresh(
        type: PlaylistType,
        lastRefreshedAt: Long?,
        streamUris: Sequence<String>,
        nowMillis: Long,
    ): Boolean {
        if (type != PlaylistType.M3U_URL) return false
        if (lastRefreshedAt != null && nowMillis - lastRefreshedAt < MIN_REFRESH_INTERVAL_MILLIS) {
            return false
        }
        val hasExpiringToken = streamUris.any { uri ->
            StreamTokenExpiry.isExpiring(
                uri = uri,
                nowMillis = nowMillis,
                marginMillis = TOKEN_REFRESH_MARGIN_MILLIS,
            )
        }
        if (hasExpiringToken) return true
        return lastRefreshedAt == null || nowMillis - lastRefreshedAt >= MAX_REFRESH_AGE_MILLIS
    }
}

fun Playlist.shouldRefreshTokens(nowMillis: Long): Boolean = M3UPlaylistRefreshPolicy.shouldRefresh(
    type = type,
    lastRefreshedAt = lastRefreshedAt,
    streamUris = items.asSequence().map { it.uri },
    nowMillis = nowMillis,
)

fun PlaylistRecord.shouldRefreshTokens(nowMillis: Long): Boolean =
    M3UPlaylistRefreshPolicy.shouldRefresh(
        type = type,
        lastRefreshedAt = lastRefreshedAt,
        streamUris = items.asSequence().map { it.uri },
        nowMillis = nowMillis,
    )

object M3UPlaylistUriMatcher {
    fun findRefreshedUri(
        items: List<M3UPlaylistItem>,
        previousUri: String,
        previousPosition: Int = -1,
        previousTitle: String? = null,
    ): String? {
        val previousSignature = streamSignature(previousUri)
        val normalizedTitle = previousTitle?.trim()?.takeIf { it.isNotEmpty() }
        val indexedCandidate = items.getOrNull(previousPosition)
        if (indexedCandidate != null &&
            streamSignature(indexedCandidate.uri) == previousSignature &&
            (normalizedTitle == null || indexedCandidate.title?.trim() == normalizedTitle)
        ) {
            return indexedCandidate.uri
        }
        items.firstOrNull { streamSignature(it.uri) == previousSignature }
            ?.let { return it.uri }
        if (indexedCandidate != null &&
            (normalizedTitle == null || indexedCandidate.title?.trim() == normalizedTitle)
        ) {
            return indexedCandidate.uri
        }
        return normalizedTitle?.let { title ->
            items.firstOrNull { it.title?.trim() == title }?.uri
        }
    }

    private fun streamSignature(uri: String): String = StreamUriParser.stripOptions(uri)
        .substringBefore(delimiter = '?')
        .substringBefore(delimiter = '#')
        .trimEnd('/')
}
