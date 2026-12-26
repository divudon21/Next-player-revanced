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
        hdrCapabilityChecker: YoutubeHdrCapabilityChecker? = null,
        allowHdr: Boolean = true,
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

        val effectiveVideoStreams = filterVideoTracksForCapabilities(
            tracks = videoOnlyStreams,
            hdrCapabilityChecker = hdrCapabilityChecker,
            allowHdr = allowHdr,
            hasMuxedFallback = muxedVideoStreams.isNotEmpty(),
        )

        val syntheticDashXml = YoutubeDashManifestBuilder.build(
            videoTracks = effectiveVideoStreams,
            audioTracks = audioStreams,
            durationMs = metadata.durationMs,
        )
        if (syntheticDashXml != null) {
            val usedUrls = effectiveVideoStreams.filter { it.hasDashByteRanges }.map { it.url } +
                audioStreams.filter { it.hasDashByteRanges }.map { it.url }
            return ResolvedYoutubePlayback(
                metadata = metadata,
                mode = YoutubeStreamMode.SYNTHETIC_DASH,
                dashManifestXml = syntheticDashXml,
                subtitles = sortedSubtitles,
                expiresAtEpochMs = extractEarliestExpirationEpochMs(usedUrls),
                extractedAtElapsedMs = extractedAtElapsedMs,
                startTimestampMs = startTimestampMs,
                videoTracks = videoOnlyStreams,
                adaptiveAudioTracks = audioStreams,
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
                videoTracks = videoOnlyStreams,
                adaptiveAudioTracks = audioStreams,
            )
        }

        val bestAdaptiveVideo = pickBestVideoTrack(effectiveVideoStreams)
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
                videoTracks = videoOnlyStreams,
                adaptiveAudioTracks = audioStreams,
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

    fun selectForDevice(
        resolved: ResolvedYoutubePlayback,
        hdrCapabilityChecker: YoutubeHdrCapabilityChecker,
        allowHdr: Boolean = true,
    ): ResolvedYoutubePlayback {
        if (resolved.videoTracks.isEmpty()) return resolved
        if (resolved.mode != YoutubeStreamMode.SYNTHETIC_DASH &&
            resolved.mode != YoutubeStreamMode.MERGING
        ) {
            return resolved
        }

        val effectiveVideos = filterVideoTracksForCapabilities(
            tracks = resolved.videoTracks,
            hdrCapabilityChecker = hdrCapabilityChecker,
            allowHdr = allowHdr,
        )
        val audioPool = resolved.adaptiveAudioTracks.ifEmpty { resolved.audioTracks }

        if (resolved.mode == YoutubeStreamMode.SYNTHETIC_DASH) {
            val rebuiltXml = YoutubeDashManifestBuilder.build(
                videoTracks = effectiveVideos,
                audioTracks = audioPool,
                durationMs = resolved.metadata.durationMs,
            )
            if (rebuiltXml != null) {
                val usedUrls = effectiveVideos.filter { it.hasDashByteRanges }.map { it.url } +
                    audioPool.filter { it.hasDashByteRanges }.map { it.url }
                return resolved.copy(
                    dashManifestXml = rebuiltXml,
                    expiresAtEpochMs = extractEarliestExpirationEpochMs(usedUrls)
                        ?: resolved.expiresAtEpochMs,
                )
            }
        }

        if (resolved.mode == YoutubeStreamMode.MERGING) {
            val bestVideo = pickBestVideoTrack(effectiveVideos)
            if (bestVideo != null) {
                val urls = listOf(bestVideo.url) + resolved.audioTracks.map { it.url }
                return resolved.copy(
                    primaryVideoUrl = bestVideo.url,
                    expiresAtEpochMs = extractEarliestExpirationEpochMs(urls)
                        ?: resolved.expiresAtEpochMs,
                )
            }
        }

        return resolved
    }

    internal fun filterVideoTracksForCapabilities(
        tracks: List<YoutubeVideoTrack>,
        hdrCapabilityChecker: YoutubeHdrCapabilityChecker?,
        allowHdr: Boolean,
        hasMuxedFallback: Boolean = false,
    ): List<YoutubeVideoTrack> {
        if (tracks.isEmpty()) return tracks
        val sdrTracks = tracks.filter { !it.isHdr }
        if (!allowHdr) {
            return if (sdrTracks.isNotEmpty() || hasMuxedFallback) {
                sdrTracks
            } else {
                tracks
            }
        }
        if (hdrCapabilityChecker == null) {
            return tracks
        }
        val strictlySupportedHdr = tracks.filter {
            it.isHdr && hdrCapabilityChecker.isHdrTrackSupported(it)
        }
        val supportedHdrFamilies = strictlySupportedHdr
            .mapTo(hashSetOf()) { hdrCodecFamilyKey(it) }
        val supportedHdrTracks = tracks.filter { track ->
            if (!track.isHdr) {
                false
            } else {
                hdrCapabilityChecker.isHdrTrackSupported(track) ||
                    hdrCodecFamilyKey(track) in supportedHdrFamilies
            }
        }
        val combined = supportedHdrTracks + sdrTracks
        return if (combined.isNotEmpty() || hasMuxedFallback) {
            combined
        } else {
            tracks
        }
    }

    private fun hdrCodecFamilyKey(track: YoutubeVideoTrack): Pair<String, YoutubeDynamicRange> {
        val lowerCodec = track.codec.lowercase(Locale.ROOT)
        val family = when {
            lowerCodec.startsWith("vp9") || lowerCodec.startsWith("vp09") -> "VP9"
            lowerCodec.startsWith("av01") -> "AV1"
            lowerCodec.startsWith("hev1") || lowerCodec.startsWith("hvc1") -> "HEVC"
            lowerCodec.startsWith("avc") -> "H264"
            else -> lowerCodec.substringBefore('.').uppercase(Locale.ROOT)
        }
        return family to track.dynamicRange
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
                compareByDescending<YoutubeVideoTrack> { it.isHdr }
                    .thenByDescending { it.height }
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
            Triple(
                it.languageTag.orEmpty().lowercase(Locale.ROOT),
                it.label.trim(),
                it.isAutoGenerated,
            )
        }
        .values
        .mapNotNull { group ->
            group.minByOrNull { subtitleFormatPriority(it.mimeType) }
        }
        .sortedWith(
            compareBy<YoutubeSubtitleTrack> { it.isAutoGenerated }
                .thenBy { it.label.lowercase(Locale.ROOT) },
        )

    private fun codecPreferenceRank(codec: String): Int {
        val lower = codec.lowercase(Locale.ROOT)
        return when {
            lower.startsWith("vp9") || lower.startsWith("vp09") -> 0
            lower.startsWith("avc") -> 1
            lower.startsWith("hev") || lower.startsWith("hvc") -> 2
            lower.startsWith("av01") -> 3
            else -> 4
        }
    }

    private fun audioCodecRank(mimeType: String): Int = when (mimeType.lowercase(Locale.ROOT)) {
        "audio/mp4" -> 0
        "audio/webm" -> 1
        else -> 2
    }

    private fun subtitleFormatPriority(mimeType: String): Int =
        when (mimeType.lowercase(Locale.ROOT)) {
            "text/vtt" -> 0
            "application/ttml+xml" -> 1
            "application/x-subrip" -> 2
            else -> 3
        }
}
