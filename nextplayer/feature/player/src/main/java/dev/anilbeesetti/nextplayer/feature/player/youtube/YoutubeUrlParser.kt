package dev.anilbeesetti.nextplayer.feature.player.youtube

import dev.anilbeesetti.nextplayer.core.model.StreamUriParser
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale

sealed interface YoutubeTarget {
    val startPositionMs: Long?

    data class Video(
        val videoId: String,
        val canonicalUrl: String,
        val originalUrl: String,
        override val startPositionMs: Long? = null,
    ) : YoutubeTarget

    data class Playlist(
        val listId: String,
        val canonicalPlaylistUrl: String,
        val seedVideoId: String? = null,
        val seedCanonicalUrl: String? = null,
        override val startPositionMs: Long? = null,
    ) : YoutubeTarget
}

object YoutubeUrlParser {
    private val VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")
    private val PLAYLIST_ID_REGEX = Regex("^[A-Za-z0-9_-]+$")
    private val STANDARD_HOSTS = setOf(
        "youtube.com",
        "www.youtube.com",
        "m.youtube.com",
        "music.youtube.com",
        "youtube-nocookie.com",
        "www.youtube-nocookie.com",
    )
    private val SHORT_HOSTS = setOf(
        "youtu.be",
        "y2u.be",
    )
    private val KNOWN_HOSTS = STANDARD_HOSTS + SHORT_HOSTS
    private val TIMESTAMP_TOKEN_REGEX = Regex("(?:(\\d+)h)?(?:(\\d+)m)?(?:(\\d+)s?)?")
    private val URL_CANDIDATE_REGEX = Regex(
        pattern = "(?:https?://|vnd\\.youtube(?:\\.launch)?:)\\S+",
        option = RegexOption.IGNORE_CASE,
    )
    private val BARE_YOUTUBE_URL_REGEX = Regex(
        pattern = "(?:www\\.|m\\.|music\\.)?" +
            "(?:youtube(?:-nocookie)?\\.com|youtu\\.be|y2u\\.be)/\\S+",
        option = RegexOption.IGNORE_CASE,
    )
    private val FALLBACK_STREAM_REGEX = Regex(
        pattern = "(?:https?|rtsp|rtmp|rtmps|rtp|mms|smb|ftp|sftp|webdav|webdavs)://\\S+",
        option = RegexOption.IGNORE_CASE,
    )

    fun canonicalVideoUrl(videoId: String): String =
        "https://www.youtube.com/watch?v=$videoId"

    fun canonicalPlaylistUrl(listId: String, seedVideoId: String? = null): String =
        if (seedVideoId != null) {
            "https://www.youtube.com/watch?v=$seedVideoId&list=$listId"
        } else {
            "https://www.youtube.com/playlist?list=$listId"
        }

    fun isYoutubeUrl(rawUri: String?): Boolean = parse(rawUri) != null

    fun parse(rawUri: String?, depth: Int = 0): YoutubeTarget? {
        if (depth > 2) return null
        val trimmed = StreamUriParser.stripOptions(rawUri.orEmpty()).trim()
        if (trimmed.isEmpty()) return null

        val normalized = normalizeUrl(trimmed) ?: return null
        val uri = runCatching { URI(normalized) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null

        if (scheme == "vnd.youtube" || scheme == "vnd.youtube.launch") {
            return parseVndYoutubeUri(
                uri = uri,
                rawUrl = trimmed,
                depth = depth,
            )
        }

        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return null
        if (host !in KNOWN_HOSTS) return null

        val queryParams = parseKeyValues(uri.rawQuery)
        val fragmentParams = parseKeyValues(uri.rawFragment)
        val pathSegments = uri.rawPath.orEmpty()
            .split('/')
            .filter { it.isNotEmpty() }
            .map(::decodeComponent)

        if (host in STANDARD_HOSTS &&
            pathSegments.firstOrNull()?.equals(
                "attribution_link",
                ignoreCase = true,
            ) == true
        ) {
            val embeddedPath = queryParams["u"]?.takeIf { it.isNotBlank() } ?: return null
            val targetCandidate = if (embeddedPath.startsWith("http")) {
                embeddedPath
            } else if (embeddedPath.startsWith("/")) {
                "https://www.youtube.com$embeddedPath"
            } else {
                "https://www.youtube.com/$embeddedPath"
            }
            return parse(
                rawUri = targetCandidate,
                depth = depth + 1,
            )
        }

        val startPositionMs = extractTimestampMs(
            queryParams = queryParams,
            fragmentParams = fragmentParams,
            rawFragment = uri.rawFragment,
        )

        val videoId = if (host in SHORT_HOSTS) {
            pathSegments.firstOrNull()?.takeIf { VIDEO_ID_REGEX.matches(it) }
        } else {
            extractStandardHostVideoId(
                pathSegments = pathSegments,
                queryParams = queryParams,
            )
        }

        val listId = queryParams["list"]?.takeIf { PLAYLIST_ID_REGEX.matches(it) }
        if (listId != null && shouldTreatAsPlaylist(
                host = host,
                pathSegments = pathSegments,
            )
        ) {
            return YoutubeTarget.Playlist(
                listId = listId,
                canonicalPlaylistUrl = canonicalPlaylistUrl(
                    listId = listId,
                    seedVideoId = videoId,
                ),
                seedVideoId = videoId,
                seedCanonicalUrl = videoId?.let(::canonicalVideoUrl),
                startPositionMs = startPositionMs,
            )
        }

        if (videoId != null) {
            return YoutubeTarget.Video(
                videoId = videoId,
                canonicalUrl = canonicalVideoUrl(videoId),
                originalUrl = normalized,
                startPositionMs = startPositionMs,
            )
        }

        return null
    }

    fun extractPlayableUrlFromSharedText(sharedText: String?): String? {
        val text = sharedText?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val urlMatches = URL_CANDIDATE_REGEX.findAll(text)
            .map { cleanUrlCandidate(it.value) }
            .toList()
        val bareYoutubeMatches = BARE_YOUTUBE_URL_REGEX.findAll(text)
            .map { cleanUrlCandidate(it.value) }
            .toList()

        val youtubeMatch = (urlMatches + bareYoutubeMatches).firstOrNull { isYoutubeUrl(it) }
        if (youtubeMatch != null) {
            return normalizeUrl(youtubeMatch) ?: youtubeMatch
        }

        return FALLBACK_STREAM_REGEX.find(text)?.value?.let(::cleanUrlCandidate)
    }

    private fun parseVndYoutubeUri(
        uri: URI,
        rawUrl: String,
        depth: Int,
    ): YoutubeTarget? {
        val ssp = uri.rawSchemeSpecificPart.orEmpty()
        if (ssp.startsWith("//")) {
            val withoutSlashes = ssp.removePrefix("//")
            val candidateHost = withoutSlashes.substringBefore('/').substringBefore('?').lowercase(
                Locale.ROOT,
            )
            if (candidateHost in KNOWN_HOSTS) {
                return parse(
                    rawUri = "https://$withoutSlashes",
                    depth = depth + 1,
                )
            }
        }
        val cleanPart = ssp.removePrefix("//")
        val pathPart = cleanPart.substringBefore('?').substringBefore('#').trimEnd('/')
        val queryString = cleanPart.substringAfter(
            delimiter = '?',
            missingDelimiterValue = "",
        ).substringBefore('#')
        val fragmentString = cleanPart.substringAfter(
            delimiter = '#',
            missingDelimiterValue = "",
        )
        val queryParams = parseKeyValues(queryString)
        val fragmentParams = parseKeyValues(fragmentString)
        val startPositionMs = extractTimestampMs(
            queryParams = queryParams,
            fragmentParams = fragmentParams,
            rawFragment = fragmentString,
        )

        val videoId = pathPart.takeIf { VIDEO_ID_REGEX.matches(it) }
            ?: queryParams["v"]?.takeIf { VIDEO_ID_REGEX.matches(it) }
        val listId = queryParams["list"]?.takeIf { PLAYLIST_ID_REGEX.matches(it) }
        if (listId != null) {
            return YoutubeTarget.Playlist(
                listId = listId,
                canonicalPlaylistUrl = canonicalPlaylistUrl(
                    listId = listId,
                    seedVideoId = videoId,
                ),
                seedVideoId = videoId,
                seedCanonicalUrl = videoId?.let(::canonicalVideoUrl),
                startPositionMs = startPositionMs,
            )
        }
        if (videoId != null) {
            return YoutubeTarget.Video(
                videoId = videoId,
                canonicalUrl = canonicalVideoUrl(videoId),
                originalUrl = rawUrl,
                startPositionMs = startPositionMs,
            )
        }
        return null
    }

    private fun extractStandardHostVideoId(
        pathSegments: List<String>,
        queryParams: Map<String, String>,
    ): String? {
        val queryVideoId = queryParams["v"]?.takeIf { VIDEO_ID_REGEX.matches(it) }
        if (queryVideoId != null) return queryVideoId
        if (pathSegments.size < 2) return null
        val prefix = pathSegments[0].lowercase(Locale.ROOT)
        val candidate = pathSegments[1]
        return when (prefix) {
            "watch",
            "shorts",
            "live",
            "embed",
            "v",
            "w",
            -> candidate.takeIf { VIDEO_ID_REGEX.matches(it) }

            else -> null
        }
    }

    private fun shouldTreatAsPlaylist(
        host: String,
        pathSegments: List<String>,
    ): Boolean {
        if (host in SHORT_HOSTS) return true
        val first = pathSegments.firstOrNull()?.lowercase(Locale.ROOT) ?: return true
        return first == "playlist" || first == "watch"
    }

    private fun normalizeUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("//")) return "https:$trimmed"
        val hasScheme = trimmed.contains("://") ||
            trimmed.startsWith(
                prefix = "vnd.youtube:",
                ignoreCase = true,
            ) ||
            trimmed.startsWith(
                prefix = "vnd.youtube.launch:",
                ignoreCase = true,
            )
        if (hasScheme) return trimmed
        val hostCandidate = trimmed.substringBefore('/').substringBefore('?').lowercase(Locale.ROOT)
        return if (hostCandidate in KNOWN_HOSTS) "https://$trimmed" else null
    }

    private fun parseKeyValues(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        val result = linkedMapOf<String, String>()
        raw.split('&').forEach { pair ->
            if (pair.isEmpty()) return@forEach
            val idx = pair.indexOf('=')
            val key = if (idx >= 0) {
                decodeComponent(
                    pair.substring(
                        0,
                        idx,
                    ),
                )
            } else {
                decodeComponent(pair)
            }
            val value = if (idx >= 0) {
                decodeComponent(pair.substring(idx + 1))
            } else {
                ""
            }
            if (key.isNotEmpty() && key !in result) {
                result[key] = value
            }
        }
        return result
    }

    private fun decodeComponent(value: String): String = runCatching {
        URLDecoder.decode(
            value,
            StandardCharsets.UTF_8.name(),
        )
    }.getOrDefault(value)

    private fun extractTimestampMs(
        queryParams: Map<String, String>,
        fragmentParams: Map<String, String>,
        rawFragment: String?,
    ): Long? {
        val rawValue = queryParams["t"]
            ?: queryParams["start"]
            ?: queryParams["time_continue"]
            ?: fragmentParams["t"]
            ?: rawFragment?.takeIf {
                it.startsWith(
                    prefix = "t=",
                    ignoreCase = true,
                )
            }?.substring(2)
            ?: return null
        return parseTimestampSeconds(rawValue)?.times(1_000L)
    }

    private fun parseTimestampSeconds(raw: String): Long? {
        val clean = raw.trim().lowercase(Locale.ROOT)
        if (clean.isEmpty()) return null
        clean.toLongOrNull()?.takeIf { it >= 0L }?.let { return it }

        val match = TIMESTAMP_TOKEN_REGEX.matchEntire(clean) ?: return null
        val hours = match.groupValues[1].toLongOrNull() ?: 0L
        val minutes = match.groupValues[2].toLongOrNull() ?: 0L
        val seconds = match.groupValues[3].toLongOrNull() ?: 0L
        if (match.groupValues[1].isEmpty() &&
            match.groupValues[2].isEmpty() &&
            match.groupValues[3].isEmpty()
        ) {
            return null
        }
        return (hours * 3600L + minutes * 60L + seconds).takeIf { it >= 0L }
    }

    private fun cleanUrlCandidate(raw: String): String = raw.trim().trimEnd(
        '.',
        ',',
        ';',
        ')',
        ']',
        '"',
        '\'',
        '>',
    )
}
