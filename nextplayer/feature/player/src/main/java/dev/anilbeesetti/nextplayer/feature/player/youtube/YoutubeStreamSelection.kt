package dev.anilbeesetti.nextplayer.feature.player.youtube

import dev.anilbeesetti.nextplayer.core.ui.R as coreUiR
import java.net.URI
import java.util.Locale

object YoutubeStreamSelection {

    fun select(
        metadata: YoutubeStreamMetadata,
        videoOnlyStreams: List<YoutubeVideoTrack>,
        muxedVideoStreams: List<YoutubeMuxedTrack>,
        audioStreams: List<YoutubeAudioTrack>,
        subtitles: List<YoutubeSubtitleTrack>,
        dashMpdUrl: String?,
        hlsUrl: String?,
        startTimestampMs: Long? = null,
        extractedAtElapsedMs: Long = 0L,
    ): ResolvedYoutubePlayback {
        val cleanDashUrl = dashMpdUrl?.trim()?.takeIf { it.isNotEmpty() }
        val cleanHlsUrl = hlsUrl?.trim()?.takeIf { it.isNotEmpty() }
        val sortedSubtitles = deduplicateSubtitles(subtitles)

        if (metadata.isLive) {
            if (cleanHlsUrl != null) {
                return ResolvedYoutubePlayback(
                    metadata = metadata,
                    mode = YoutubeStreamMode.HLS,
                    manifestUrl = cleanHlsUrl,
                    subtitles = emptyList(),
                    expiresAtEpochMs = extractEarliestExpirationEpochMs(listOf(cleanHlsUrl)),
                    extractedAtElapsedMs = extractedAtElapsedMs,
                    startTimestampMs = startTimestampMs,
                )
            }
            if (cleanDashUrl != null) {
                return ResolvedYoutubePlayback(
                    metadata = metadata,
                    mode = YoutubeStreamMode.NATIVE_DASH,
                    manifestUrl = cleanDashUrl,
                    subtitles = emptyList(),
                    expiresAtEpochMs = extractEarliestExpirationEpochMs(listOf(cleanDashUrl)),
                    extractedAtElapsedMs = extractedAtElapsedMs,
                    startTimestampMs = startTimestampMs,
                )
            }
        }

        val syntheticDashXml = YoutubeDashManifestBuilder.build(
            videoTracks = videoOnlyStreams,
            audioTracks = audioStreams,
            durationMs = metadata.durationMs,
        )
        if (syntheticDashXml != null) {
            val usedUrls = videoOnlyStreams.filter { it.hasDashByteRanges }.map { it.url } +
                audioStreams.filter { it.hasDashByteRanges }.map { it.url }
            return ResolvedYoutubePlayback(
                metadata = metadata,
                mode = YoutubeStreamMode.SYNTHETIC_DASH,
                dashManifestXml = syntheticDashXml,
                subtitles = sortedSubtitles,
                expiresAtEpochMs = extractEarliestExpirationEpochMs(usedUrls),
                extractedAtElapsedMs = extractedAtElapsedMs,
                startTimestampMs = startTimestampMs,
            )
        }

        if (cleanDashUrl != null) {
            return ResolvedYoutubePlayback(
                metadata = metadata,
                mode = YoutubeStreamMode.NATIVE_DASH,
                manifestUrl = cleanDashUrl,
                subtitles = sortedSubtitles,
                expiresAtEpochMs = extractEarliestExpirationEpochMs(listOf(cleanDashUrl)),
                extractedAtElapsedMs = extractedAtElapsedMs,
                startTimestampMs = startTimestampMs,
            )
        }

        val bestAdaptiveVideo = pickBestVideoTrack(videoOnlyStreams)
        val bestAudios = selectPreferredAudioTracks(audioStreams)
        if (bestAdaptiveVideo != null && bestAudios.isNotEmpty()) {
            val urls = listOf(bestAdaptiveVideo.url) + bestAudios.map { it.url }
            return ResolvedYoutubePlayback(
                metadata = metadata,
                mode = YoutubeStreamMode.MERGING,
                primaryVideoUrl = bestAdaptiveVideo.url,
                audioTracks = bestAudios,
                subtitles = sortedSubtitles,
                expiresAtEpochMs = extractEarliestExpirationEpochMs(urls),
                extractedAtElapsedMs = extractedAtElapsedMs,
                startTimestampMs = startTimestampMs,
            )
        }

        if (cleanHlsUrl != null) {
            return ResolvedYoutubePlayback(
                metadata = metadata,
                mode = YoutubeStreamMode.HLS,
                manifestUrl = cleanHlsUrl,
                subtitles = if (metadata.durationMs > 0L) sortedSubtitles else emptyList(),
                expiresAtEpochMs = extractEarliestExpirationEpochMs(listOf(cleanHlsUrl)),
                extractedAtElapsedMs = extractedAtElapsedMs,
                startTimestampMs = startTimestampMs,
            )
        }

        val bestMuxed = pickBestMuxedTrack(muxedVideoStreams)
        if (bestMuxed != null) {
            return ResolvedYoutubePlayback(
                metadata = metadata,
                mode = YoutubeStreamMode.PROGRESSIVE,
                primaryVideoUrl = bestMuxed.url,
                subtitles = sortedSubtitles,
                expiresAtEpochMs = extractEarliestExpirationEpochMs(listOf(bestMuxed.url)),
                extractedAtElapsedMs = extractedAtElapsedMs,
                startTimestampMs = startTimestampMs,
            )
        }

        val fallbackAudio = bestAudios.firstOrNull()
        if (fallbackAudio != null) {
            return ResolvedYoutubePlayback(
                metadata = metadata,
                mode = YoutubeStreamMode.PROGRESSIVE,
                primaryVideoUrl = fallbackAudio.url,
                subtitles = sortedSubtitles,
                expiresAtEpochMs = extractEarliestExpirationEpochMs(listOf(fallbackAudio.url)),
                extractedAtElapsedMs = extractedAtElapsedMs,
                startTimestampMs = startTimestampMs,
            )
        }

        throw YoutubeExtractionException(
            userMessage = "No playable video or audio streams were found for this YouTube video.",
            messageRes = coreUiR.string.youtube_error_no_playable_streams,
            isRetryable = false,
        )
    }

    internal fun extractEarliestExpirationEpochMs(urls: List<String>): Long? {
        val expirations = urls.mapNotNull(::extractUrlExpireEpochMs)
        return expirations.minOrNull()
    }

    private fun extractUrlExpireEpochMs(url: String): Long? {
        val query = runCatching { URI(url).rawQuery }.getOrNull() ?: return null
        val expireToken = query.split('&').firstOrNull { pair ->
            pair.startsWith(
                prefix = "expire=",
                ignoreCase = true,
            )
        } ?: return null
        val epochSeconds = expireToken.substringAfter('=').toLongOrNull() ?: return null
        return epochSeconds.takeIf { it > 0L }?.times(1_000L)
    }

    private fun pickBestVideoTrack(tracks: List<YoutubeVideoTrack>): YoutubeVideoTrack? =
        tracks.filter { it.isUrl && it.url.isNotBlank() }
            .sortedWith(
                compareByDescending<YoutubeVideoTrack> { it.height }
                    .thenBy { codecPreferenceRank(it.codec) }
                    .thenByDescending { it.fps }
                    .thenByDescending { it.bitrate },
            )
            .firstOrNull()

    private fun pickBestMuxedTrack(tracks: List<YoutubeMuxedTrack>): YoutubeMuxedTrack? =
        tracks.filter { it.url.isNotBlank() }
            .sortedWith(
                compareByDescending<YoutubeMuxedTrack> { it.height }
                    .thenBy { codecPreferenceRank(it.codec) }
                    .thenByDescending { it.bitrate },
            )
            .firstOrNull()

    private fun selectPreferredAudioTracks(
        tracks: List<YoutubeAudioTrack>,
    ): List<YoutubeAudioTrack> {
        val valid = tracks.filter { it.isUrl && it.url.isNotBlank() }
        if (valid.isEmpty()) return emptyList()

        return valid.groupBy {
            listOf(
                it.audioTrackId.orEmpty(),
                it.languageTag.orEmpty(),
                it.role.name,
            )
        }.values.mapNotNull { group ->
            group.sortedWith(
                compareBy<YoutubeAudioTrack> { audioCodecRank(it.mimeType) }
                    .thenByDescending { it.bitrate },
            ).firstOrNull()
        }.sortedBy { it.role.ordinal }
    }

    private fun deduplicateSubtitles(
        subtitles: List<YoutubeSubtitleTrack>,
    ): List<YoutubeSubtitleTrack> = subtitles
        .filter { it.url.isNotBlank() }
        .groupBy {
            listOf(
                it.languageTag.orEmpty(),
                it.isAutoGenerated.toString(),
            )
        }
        .values
        .mapNotNull { candidates ->
            candidates.minByOrNull { subtitleFormatRank(it.mimeType) }
        }

    private fun codecPreferenceRank(codec: String): Int {
        val lower = codec.lowercase(Locale.ROOT)
        return when {
            lower.startsWith("vp9") || lower.startsWith("vp09") -> 0
            lower.startsWith("avc1") || lower.startsWith("avc3") -> 1
            lower.startsWith("hev1") || lower.startsWith("hvc1") -> 2
            lower.startsWith("av01") -> 3
            else -> 4
        }
    }

    private fun audioCodecRank(mimeType: String): Int = when (mimeType.lowercase(Locale.ROOT)) {
        "audio/mp4" -> 0
        "audio/webm" -> 1
        else -> 2
    }

    private fun subtitleFormatRank(mimeType: String): Int = when (mimeType.lowercase(Locale.ROOT)) {
        "text/vtt" -> 0
        "application/ttml+xml" -> 1
        else -> 2
    }
}
