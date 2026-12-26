package dev.anilbeesetti.nextplayer.feature.player.state

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.state.PlayerStateObserver
import androidx.media3.ui.compose.state.observeState
import dev.anilbeesetti.nextplayer.feature.player.extensions.disableVideoTrack
import dev.anilbeesetti.nextplayer.feature.player.extensions.selectAutoVideoQuality
import dev.anilbeesetti.nextplayer.feature.player.extensions.selectVideoQuality
import dev.anilbeesetti.nextplayer.feature.player.hdr.isHdrVideo
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Immutable
@UnstableApi
data class VideoQualityOption(
    val group: Tracks.Group,
    val trackIndex: Int,
    val format: Format,
    val label: String,
    val isSelected: Boolean,
)

@Immutable
@UnstableApi
data class VideoQualitySnapshot(
    val isAutoSelected: Boolean = true,
    val isNoneSelected: Boolean = false,
    val qualities: List<VideoQualityOption> = emptyList(),
)

@UnstableApi
@Composable
fun rememberVideoQualityState(player: Player?): VideoQualityState {
    val videoQualityState = remember(player) { VideoQualityState(player = player) }
    LaunchedEffect(key1 = player) { videoQualityState.observe() }
    return videoQualityState
}

@UnstableApi
class VideoQualityState(private val player: Player?) {
    var snapshot: VideoQualitySnapshot by mutableStateOf(value = VideoQualitySnapshot())
        private set

    val isAutoSelected: Boolean
        get() = snapshot.isAutoSelected

    val isNoneSelected: Boolean
        get() = snapshot.isNoneSelected

    val qualities: List<VideoQualityOption>
        get() = snapshot.qualities

    private val playerStateObserver: PlayerStateObserver? = player?.observeState(
        Player.EVENT_TRACKS_CHANGED,
        Player.EVENT_TRACK_SELECTION_PARAMETERS_CHANGED,
        Player.EVENT_MEDIA_ITEM_TRANSITION,
    ) { update() }

    fun selectAuto() {
        player?.selectAutoVideoQuality()
    }

    fun selectNone() {
        player?.disableVideoTrack()
    }

    fun selectQuality(option: VideoQualityOption) {
        player?.selectVideoQuality(
            mediaTrackGroup = option.group.mediaTrackGroup,
            trackIndex = option.trackIndex,
        )
    }

    suspend fun observe() {
        update()
        playerStateObserver?.observe()
    }

    private fun update() {
        snapshot = if (player == null) {
            VideoQualitySnapshot()
        } else {
            resolveVideoQualitySnapshot(
                tracks = player.currentTracks,
                trackSelectionParameters = player.trackSelectionParameters,
            )
        }
    }
}

@UnstableApi
internal fun resolveVideoQualitySnapshot(
    tracks: Tracks,
    trackSelectionParameters: TrackSelectionParameters,
): VideoQualitySnapshot {
    val isVideoDisabled =
        trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO)
    val videoGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
    val candidates = mutableListOf<VideoTrackCandidate>()

    videoGroups.forEachIndexed { groupIndex, group ->
        val hasStrictlySupported = (0 until group.length).any { index ->
            group.isTrackSupported(index) && !group.getTrackFormat(index).isTrickPlayOrImage()
        }
        val activeOverride = trackSelectionParameters.overrides[group.mediaTrackGroup]

        for (trackIndex in 0 until group.length) {
            val format = group.getTrackFormat(trackIndex)
            if (format.isTrickPlayOrImage()) continue
            val isPlayable = if (hasStrictlySupported) {
                group.isTrackSupported(trackIndex)
            } else {
                group.isTrackSupported(
                    trackIndex,
                    true,
                )
            }
            if (!isPlayable) continue

            val isSelected = !isVideoDisabled &&
                activeOverride != null &&
                activeOverride.trackIndices.contains(trackIndex)

            candidates += VideoTrackCandidate(
                groupIndex = groupIndex,
                group = group,
                trackIndex = trackIndex,
                format = format,
                isSelected = isSelected,
            )
        }
    }

    val sortedCandidates = candidates.sortedWith(
        Comparator { first, second ->
            val pixelComparison = second.format.pixelArea().compareTo(first.format.pixelArea())
            if (pixelComparison != 0) return@Comparator pixelComparison
            val hdrComparison = second.format.isHdrOrDolbyVision().compareTo(
                first.format.isHdrOrDolbyVision(),
            )
            if (hdrComparison != 0) return@Comparator hdrComparison
            val bitrateComparison =
                second.format.effectiveBitrate().compareTo(first.format.effectiveBitrate())
            if (bitrateComparison != 0) return@Comparator bitrateComparison
            val groupComparison = first.groupIndex.compareTo(second.groupIndex)
            if (groupComparison != 0) return@Comparator groupComparison
            first.trackIndex.compareTo(second.trackIndex)
        },
    )

    val baseLabels = sortedCandidates.mapIndexed { index, candidate ->
        formatVideoQualityBaseLabel(
            format = candidate.format,
            fallbackIndex = index,
        )
    }
    val resolvedLabels = disambiguateDuplicateLabels(
        candidates = sortedCandidates,
        baseLabels = baseLabels,
    )

    val qualities = sortedCandidates.mapIndexed { index, candidate ->
        VideoQualityOption(
            group = candidate.group,
            trackIndex = candidate.trackIndex,
            format = candidate.format,
            label = resolvedLabels[index],
            isSelected = candidate.isSelected,
        )
    }

    return VideoQualitySnapshot(
        isAutoSelected = !isVideoDisabled && qualities.none { it.isSelected },
        isNoneSelected = isVideoDisabled,
        qualities = qualities,
    )
}

@UnstableApi
internal fun formatVideoQualityBaseLabel(format: Format, fallbackIndex: Int): String {
    val resolutionPart = if (format.width > 0 && format.height > 0) {
        "${format.width} x ${format.height}"
    } else {
        null
    }
    val bitratePart = format.formattedBitrate()
    val hdrTag = format.hdrQualityTag()
    val parts = listOfNotNull(
        resolutionPart,
        bitratePart,
        hdrTag,
    )
    if (parts.isNotEmpty()) {
        return parts.joinToString(separator = ", ")
    }
    return format.label?.trim()?.takeIf { it.isNotEmpty() }
        ?: "Video Track #${fallbackIndex + 1}"
}

private data class VideoTrackCandidate(
    val groupIndex: Int,
    val group: Tracks.Group,
    val trackIndex: Int,
    val format: Format,
    val isSelected: Boolean,
)

@UnstableApi
private fun disambiguateDuplicateLabels(
    candidates: List<VideoTrackCandidate>,
    baseLabels: List<String>,
): List<String> {
    val indicesByBaseLabel = baseLabels.indices.groupBy { baseLabels[it] }
    val resolved = baseLabels.toMutableList()

    indicesByBaseLabel.forEach { (baseLabel, indices) ->
        if (indices.size <= 1) return@forEach

        val trackLabels = indices.map { idx ->
            candidates[idx].format.label?.trim()?.takeIf {
                it.isNotEmpty() && !baseLabel.contains(it)
            }
        }
        val frameRates = indices.map { idx -> candidates[idx].format.formattedFrameRate() }
        val codecs = indices.map { idx -> candidates[idx].format.codecDisplayName() }

        val distinctTrackLabels = trackLabels.filterNotNull().distinct().size > 1
        val distinctFrameRates = frameRates.filterNotNull().distinct().size > 1
        val distinctCodecs = codecs.filterNotNull().distinct().size > 1

        val candidateSuffixes = indices.mapIndexed { position, idx ->
            val extras = buildList {
                if (distinctTrackLabels) trackLabels[position]?.let(::add)
                if (distinctFrameRates) frameRates[position]?.let(::add)
                if (distinctCodecs) codecs[position]?.let(::add)
            }
            if (extras.isNotEmpty()) {
                "$baseLabel (${extras.joinToString(separator = ", ")})"
            } else {
                baseLabel
            }
        }

        val stillDuplicates = candidateSuffixes.groupingBy { it }.eachCount().any { it.value > 1 }
        indices.forEachIndexed { position, idx ->
            resolved[idx] = if (stillDuplicates) {
                "${candidateSuffixes[position]} #${position + 1}"
            } else {
                candidateSuffixes[position]
            }
        }
    }

    return resolved
}

@UnstableApi
private fun Format.isTrickPlayOrImage(): Boolean =
    (roleFlags and C.ROLE_FLAG_TRICK_PLAY) != 0 || MimeTypes.isImage(sampleMimeType)

@UnstableApi
private fun Format.pixelArea(): Long = if (width > 0 && height > 0) {
    width.toLong() * height.toLong()
} else {
    0L
}

@UnstableApi
private fun Format.effectiveBitrate(): Int = bitrate.takeIf { it > 0 } ?: 0

@UnstableApi
private fun Format.formattedBitrate(): String? {
    val value = bitrate
    return when {
        value >= 10_000 -> String.format(
            Locale.US,
            "%.2f Mbps",
            value / 1_000_000.0,
        )

        value >= 1_000 -> "${(value + 500) / 1_000} kbps"

        value > 0 -> "$value bps"

        else -> null
    }
}

@UnstableApi
private fun Format.formattedFrameRate(): String? {
    if (frameRate <= 0f) return null
    val rounded = frameRate.roundToInt()
    return if (abs(frameRate - rounded) < 0.05f) {
        "$rounded fps"
    } else {
        String.format(
            Locale.US,
            "%.2f fps",
            frameRate,
        )
    }
}

@UnstableApi
private fun Format.isHdrOrDolbyVision(): Boolean {
    if (isHdrVideo(this)) return true
    if (sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION) return true
    return codecs?.startsWith(
        "dv",
        ignoreCase = true,
    ) == true
}

@UnstableApi
private fun Format.hdrQualityTag(): String? {
    if (sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION ||
        codecs?.startsWith(
            "dv",
            ignoreCase = true,
        ) == true
    ) {
        return "Dolby Vision"
    }
    return when (colorInfo?.colorTransfer) {
        C.COLOR_TRANSFER_ST2084 -> "HDR10"
        C.COLOR_TRANSFER_HLG -> "HLG"
        else -> null
    }
}

@UnstableApi
private fun Format.codecDisplayName(): String? {
    val mimeType = sampleMimeType ?: MimeTypes.getVideoMediaMimeType(codecs) ?: return null
    return when (mimeType) {
        MimeTypes.VIDEO_H264 -> "H.264"
        MimeTypes.VIDEO_H265 -> "HEVC"
        MimeTypes.VIDEO_AV1 -> "AV1"
        MimeTypes.VIDEO_VP9 -> "VP9"
        MimeTypes.VIDEO_VP8 -> "VP8"
        MimeTypes.VIDEO_DOLBY_VISION -> "Dolby Vision"
        MimeTypes.VIDEO_MP4V -> "MPEG-4"
        MimeTypes.VIDEO_MPEG2 -> "MPEG-2"
        else -> null
    }
}
