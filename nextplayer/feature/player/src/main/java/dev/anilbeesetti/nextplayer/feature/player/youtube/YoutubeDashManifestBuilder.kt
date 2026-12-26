package dev.anilbeesetti.nextplayer.feature.player.youtube

import java.util.Locale

object YoutubeDashManifestBuilder {

    fun build(
        videoTracks: List<YoutubeVideoTrack>,
        audioTracks: List<YoutubeAudioTrack>,
        durationMs: Long,
    ): String? {
        val eligibleVideos = videoTracks.filter { it.hasDashByteRanges }
        val eligibleAudios = audioTracks.filter { it.hasDashByteRanges }
        if (videoTracks.isNotEmpty() && eligibleVideos.isEmpty()) return null
        if (eligibleVideos.isEmpty() && eligibleAudios.isEmpty()) return null

        val effectiveDurationMs = resolveDurationMs(
            eligibleVideos = eligibleVideos,
            eligibleAudios = eligibleAudios,
            fallbackDurationMs = durationMs,
        )
        if (effectiveDurationMs <= 0L) return null

        val formattedDuration = String.format(
            Locale.ENGLISH,
            "PT%.3fS",
            effectiveDurationMs / 1000.0,
        )

        val videoGroups = groupVideoTracks(eligibleVideos)
        val audioGroups = groupAudioTracks(eligibleAudios)
        if (videoGroups.isEmpty() && audioGroups.isEmpty()) return null

        val maxDynamicRangePriority = videoGroups.maxOfOrNull {
            dynamicRangePriority(it.dynamicRange)
        } ?: 0

        val sb = StringBuilder(4096)
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<MPD xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" ")
        sb.append("xmlns=\"urn:mpeg:DASH:schema:MPD:2011\" ")
        sb.append("xsi:schemaLocation=\"urn:mpeg:DASH:schema:MPD:2011 DASH-MPD.xsd\" ")
        sb.append("minBufferTime=\"PT1.500S\" ")
        sb.append("profiles=\"urn:mpeg:dash:profile:full:2011\" ")
        sb.append("type=\"static\" ")
        sb.append("mediaPresentationDuration=\"").append(formattedDuration).append("\">\n")
        sb.append("  <Period id=\"0\" duration=\"").append(formattedDuration).append("\">\n")

        var adaptationSetId = 0
        var representationCounter = 0

        videoGroups.forEach { group ->
            val setId = adaptationSetId++
            val isPreferredDynamicRange =
                dynamicRangePriority(group.dynamicRange) == maxDynamicRangePriority
            val roleValue = if (isPreferredDynamicRange) {
                "main"
            } else {
                "alternate"
            }
            sb.append("    <AdaptationSet id=\"").append(setId).append("\" ")
            sb.append("mimeType=\"").append(escapeXml(group.mimeType)).append("\" ")
            sb.append("subsegmentAlignment=\"true\">\n")
            sb.append("      <Role schemeIdUri=\"urn:mpeg:DASH:role:2011\" value=\"")
            sb.append(roleValue).append("\"/>\n")
            appendHdrCicpProperties(
                sb = sb,
                group = group,
            )
            group.tracks.forEach { track ->
                val repId = "${track.itag}_v${representationCounter++}"
                sb.append("      <Representation id=\"").append(repId).append("\" ")
                sb.append("codecs=\"").append(escapeXml(track.codec)).append("\" ")
                sb.append("bandwidth=\"").append(track.bitrate).append("\" ")
                sb.append("width=\"").append(track.width).append("\" ")
                sb.append("height=\"").append(track.height).append("\" ")
                if (track.fps > 0) {
                    sb.append("frameRate=\"").append(track.fps).append("\" ")
                }
                sb.append("startWithSAP=\"1\">\n")
                sb.append("        <BaseURL>").append(escapeXml(track.url)).append("</BaseURL>\n")
                sb.append("        <SegmentBase indexRange=\"")
                sb.append(track.indexStart).append('-').append(track.indexEnd).append("\">\n")
                sb.append("          <Initialization range=\"")
                sb.append(track.initStart).append('-').append(track.initEnd).append("\"/>\n")
                sb.append("        </SegmentBase>\n")
                sb.append("      </Representation>\n")
            }
            sb.append("    </AdaptationSet>\n")
        }

        audioGroups.forEach { group ->
            val setId = adaptationSetId++
            sb.append("    <AdaptationSet id=\"").append(setId).append("\" ")
            group.languageTag?.takeIf { it.isNotBlank() }?.let { lang ->
                sb.append("lang=\"").append(escapeXml(lang)).append("\" ")
            }
            sb.append("mimeType=\"").append(escapeXml(group.mimeType)).append("\" ")
            sb.append("subsegmentAlignment=\"true\">\n")
            sb.append("      <Role schemeIdUri=\"urn:mpeg:DASH:role:2011\" value=\"")
            sb.append(group.role.dashRoleValue).append("\"/>\n")
            group.label?.takeIf { it.isNotBlank() }?.let { label ->
                sb.append("      <Label>").append(escapeXml(label)).append("</Label>\n")
            }
            group.tracks.forEach { track ->
                val repId = "${track.itag}_a${representationCounter++}"
                val channels = track.audioChannels.takeIf { it > 0 } ?: 2
                sb.append("      <Representation id=\"").append(repId).append("\" ")
                sb.append("codecs=\"").append(escapeXml(track.codec)).append("\" ")
                sb.append("bandwidth=\"").append(track.bitrate).append("\" ")
                if (track.sampleRate > 0) {
                    sb.append("audioSamplingRate=\"").append(track.sampleRate).append("\" ")
                }
                sb.append("startWithSAP=\"1\">\n")
                sb.append(
                    "        <AudioChannelConfiguration " +
                        "schemeIdUri=\"urn:mpeg:dash:23003:3:audio_channel_configuration:2011\" " +
                        "value=\"",
                )
                sb.append(channels).append("\"/>\n")
                sb.append("        <BaseURL>").append(escapeXml(track.url)).append("</BaseURL>\n")
                sb.append("        <SegmentBase indexRange=\"")
                sb.append(track.indexStart).append('-').append(track.indexEnd).append("\">\n")
                sb.append("          <Initialization range=\"")
                sb.append(track.initStart).append('-').append(track.initEnd).append("\"/>\n")
                sb.append("        </SegmentBase>\n")
                sb.append("      </Representation>\n")
            }
            sb.append("    </AdaptationSet>\n")
        }

        sb.append("  </Period>\n")
        sb.append("</MPD>\n")
        return sb.toString()
    }

    private fun appendHdrCicpProperties(sb: StringBuilder, group: VideoAdaptationGroup) {
        if (!group.dynamicRange.isHdr) return

        val sampleColorInfo = group.tracks.firstNotNullOfOrNull { it.colorInfo }
        val primaries = YoutubeColorInfo.CICP_PRIMARIES_BT2020
        val transfer = when (group.dynamicRange) {
            YoutubeDynamicRange.HLG -> YoutubeColorInfo.CICP_TRANSFER_HLG

            YoutubeDynamicRange.HDR10,
            YoutubeDynamicRange.HDR10_PLUS,
            YoutubeDynamicRange.DOLBY_VISION,
            -> YoutubeColorInfo.CICP_TRANSFER_PQ

            YoutubeDynamicRange.SDR -> return
        }
        val matrix = when (sampleColorInfo?.cicpMatrix) {
            YoutubeColorInfo.CICP_MATRIX_BT2020_CL -> YoutubeColorInfo.CICP_MATRIX_BT2020_CL
            else -> YoutubeColorInfo.CICP_MATRIX_BT2020_NCL
        }

        appendCicpProperty(
            sb = sb,
            scheme = "urn:mpeg:mpegB:cicp:ColourPrimaries",
            value = primaries,
        )
        appendCicpProperty(
            sb = sb,
            scheme = "urn:mpeg:mpegB:cicp:TransferCharacteristics",
            value = transfer,
        )
        appendCicpProperty(
            sb = sb,
            scheme = "urn:mpeg:mpegB:cicp:MatrixCoefficients",
            value = matrix,
        )
        appendCicpProperty(
            sb = sb,
            scheme = "urn:mpeg:mpegB:cicp:VideoFullRangeFlag",
            value = YoutubeColorInfo.CICP_RANGE_LIMITED,
        )
    }

    private fun appendCicpProperty(sb: StringBuilder, scheme: String, value: Int) {
        sb.append("      <SupplementalProperty schemeIdUri=\"")
        sb.append(scheme)
        sb.append("\" value=\"")
        sb.append(value)
        sb.append("\"/>\n")
    }

    private data class VideoAdaptationGroup(
        val mimeType: String,
        val codecFamily: String,
        val dynamicRange: YoutubeDynamicRange,
        val tracks: List<YoutubeVideoTrack>,
    )

    private data class AudioAdaptationGroup(
        val mimeType: String,
        val languageTag: String?,
        val role: YoutubeAudioRole,
        val label: String?,
        val tracks: List<YoutubeAudioTrack>,
    )

    private fun groupVideoTracks(tracks: List<YoutubeVideoTrack>): List<VideoAdaptationGroup> {
        val deduplicated = tracks
            .distinctBy {
                listOf(
                    it.itag,
                    it.dynamicRange,
                    it.width,
                    it.height,
                    it.fps,
                    it.codec,
                )
            }
            .groupBy {
                Triple(
                    it.mimeType,
                    codecFamily(it.codec),
                    it.dynamicRange,
                )
            }
            .map { (key, groupTracks) ->
                val sortedTracks = groupTracks.sortedWith(
                    compareByDescending<YoutubeVideoTrack> { it.height }
                        .thenByDescending { it.fps }
                        .thenByDescending { it.bitrate },
                )
                VideoAdaptationGroup(
                    mimeType = key.first,
                    codecFamily = key.second,
                    dynamicRange = key.third,
                    tracks = sortedTracks,
                )
            }

        return deduplicated.sortedWith(
            compareByDescending<VideoAdaptationGroup> { dynamicRangePriority(it.dynamicRange) }
                .thenByDescending { group -> group.tracks.maxOfOrNull { it.height } ?: 0 }
                .thenBy { videoCodecPriority(it.codecFamily) },
        )
    }

    private fun dynamicRangePriority(range: YoutubeDynamicRange): Int = when (range) {
        YoutubeDynamicRange.DOLBY_VISION -> 4
        YoutubeDynamicRange.HDR10_PLUS -> 3
        YoutubeDynamicRange.HDR10 -> 2
        YoutubeDynamicRange.HLG -> 1
        YoutubeDynamicRange.SDR -> 0
    }

    private fun groupAudioTracks(tracks: List<YoutubeAudioTrack>): List<AudioAdaptationGroup> {
        val grouped = tracks
            .distinctBy {
                listOf(
                    it.itag,
                    it.audioTrackId,
                    it.languageTag,
                    it.role,
                    it.codec,
                    it.bitrate,
                )
            }
            .groupBy { track ->
                listOf(
                    track.mimeType,
                    track.audioTrackId.orEmpty(),
                    track.languageTag.orEmpty(),
                    track.role.name,
                )
            }
            .map { (_, groupTracks) ->
                val sorted = groupTracks.sortedByDescending { it.bitrate }
                val representative = sorted.first()
                AudioAdaptationGroup(
                    mimeType = representative.mimeType,
                    languageTag = representative.languageTag,
                    role = representative.role,
                    label = representative.audioTrackName?.takeIf { it.isNotBlank() },
                    tracks = sorted,
                )
            }

        return grouped.sortedWith(
            compareBy<AudioAdaptationGroup> { it.role.ordinal }
                .thenBy { audioMimePriority(it.mimeType) }
                .thenByDescending { it.tracks.maxOfOrNull { track -> track.bitrate } ?: 0 },
        )
    }

    private fun resolveDurationMs(
        eligibleVideos: List<YoutubeVideoTrack>,
        eligibleAudios: List<YoutubeAudioTrack>,
        fallbackDurationMs: Long,
    ): Long {
        if (fallbackDurationMs > 0L) return fallbackDurationMs
        val allDurations = eligibleVideos.map { it.approxDurationMs } +
            eligibleAudios.map { it.approxDurationMs }
        return allDurations.firstOrNull { it > 0L } ?: 0L
    }

    private fun codecFamily(codec: String): String {
        val lower = codec.lowercase(Locale.ROOT)
        return when {
            lower.startsWith("vp9") || lower.startsWith("vp09") -> "VP9"
            lower.startsWith("avc1") || lower.startsWith("avc3") -> "H264"
            lower.startsWith("hev1") || lower.startsWith("hvc1") -> "HEVC"
            lower.startsWith("av01") -> "AV1"
            else -> lower.substringBefore('.').uppercase(Locale.ROOT)
        }
    }

    private fun videoCodecPriority(codecFamily: String): Int = when (codecFamily) {
        "VP9" -> 0
        "H264" -> 1
        "HEVC" -> 2
        "AV1" -> 3
        else -> 4
    }

    private fun audioMimePriority(mimeType: String): Int = when (mimeType.lowercase(Locale.ROOT)) {
        "audio/mp4" -> 0
        "audio/webm" -> 1
        else -> 2
    }

    internal fun escapeXml(value: String): String {
        val out = StringBuilder(value.length + 16)
        value.forEach { ch ->
            when (ch) {
                '&' -> out.append("&amp;")
                '<' -> out.append("&lt;")
                '>' -> out.append("&gt;")
                '"' -> out.append("&quot;")
                '\'' -> out.append("&apos;")
                else -> out.append(ch)
            }
        }
        return out.toString()
    }
}
