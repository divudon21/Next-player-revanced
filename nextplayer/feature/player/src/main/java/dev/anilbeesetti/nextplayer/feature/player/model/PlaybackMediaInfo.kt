package dev.anilbeesetti.nextplayer.feature.player.model

import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.runtime.Immutable
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import dev.anilbeesetti.nextplayer.core.common.Utils
import dev.anilbeesetti.nextplayer.core.model.MediaInfo
import dev.anilbeesetti.nextplayer.feature.player.extensions.externalAudioIndex
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Immutable
data class PlaybackMediaInfo(
    val fileName: String? = null,
    val location: String? = null,
    val fileSize: String? = null,
    val duration: String? = null,
    val containerFormat: String? = null,
    val videoTrack: PlaybackVideoInfo? = null,
    val audioTracks: List<PlaybackAudioInfo> = emptyList(),
    val subtitleTracks: List<PlaybackSubtitleInfo> = emptyList(),
)

@Immutable
data class PlaybackVideoInfo(
    val title: String? = null,
    val codec: String? = null,
    val hdrFormat: ActiveHdrFormat? = null,
    val resolution: String? = null,
    val frameRate: String? = null,
    val bitrate: String? = null,
    val decoderMode: DecoderMode? = null,
)

@Immutable
data class PlaybackAudioInfo(
    val index: Int,
    val isSelected: Boolean = false,
    val title: String? = null,
    val codec: String? = null,
    val sampleRate: String? = null,
    val sampleFormat: String? = null,
    val bitrate: String? = null,
    val channels: String? = null,
    val language: String? = null,
)

@Immutable
data class PlaybackSubtitleInfo(
    val index: Int,
    val isSelected: Boolean = false,
    val title: String? = null,
    val codec: String? = null,
    val language: String? = null,
)

@OptIn(UnstableApi::class)
object PlaybackMediaInfoBuilder {

    fun build(
        player: Player?,
        activeStreamInfo: ActiveStreamInfo = ActiveStreamInfo(),
        videoDecoderMode: DecoderMode? = null,
        loadedMediaInfo: MediaInfo? = null,
        externalAudioNames: List<String> = emptyList(),
    ): PlaybackMediaInfo {
        val currentItem = player?.currentMediaItem
        val rawUri = currentItem?.localConfiguration?.uri?.toString()
            ?: currentItem?.mediaId?.takeIf { it.isNotBlank() }
        val parsedUri = rawUri?.let { runCatching { it.toUri() }.getOrNull() }

        val videoGroups = player?.currentTracks?.groups
            ?.filter { it.type == C.TRACK_TYPE_VIDEO && it.isSupported }
            .orEmpty()
        val selectedVideoGroup = videoGroups.firstOrNull { it.isSelected }
            ?: videoGroups.firstOrNull()
        val liveVideoFormat = selectedVideoGroup?.let { group ->
            (0 until group.length)
                .firstOrNull { group.isTrackSelected(it) }
                ?.let { group.getTrackFormat(it) }
                ?: group.getTrackFormat(0)
        } ?: (player as? ExoPlayer)?.videoFormat

        val audioGroups = player?.currentTracks?.groups
            ?.filter { it.type == C.TRACK_TYPE_AUDIO && it.isSupported }
            .orEmpty()
        val liveAudioFormat = audioGroups.firstOrNull { it.isSelected }
            ?.mediaTrackGroup?.getFormat(0)
            ?: (player as? ExoPlayer)?.audioFormat

        val textGroups = player?.currentTracks?.groups
            ?.filter { it.type == C.TRACK_TYPE_TEXT && it.isSupported }
            .orEmpty()

        val probedVideo = loadedMediaInfo?.videoStream
        val probedAudio = loadedMediaInfo?.audioStreams.orEmpty()
        val probedSubtitles = loadedMediaInfo?.subtitleStreams.orEmpty()

        val fileName = loadedMediaInfo?.video?.nameWithExtension?.takeIf { it.isNotBlank() }
            ?: currentItem?.mediaMetadata?.title?.toString()?.takeIf { it.isNotBlank() }
            ?: parsedUri?.lastPathSegment?.takeIf { it.isNotBlank() }

        val location = loadedMediaInfo?.video?.parentPath?.takeIf { it.isNotBlank() }
            ?: formatLocation(
                uri = parsedUri,
                rawUri = rawUri,
            )

        val fileSize = loadedMediaInfo?.video?.formattedFileSize?.takeIf { it.isNotBlank() }
        val duration = loadedMediaInfo?.video?.formattedDuration?.takeIf { it.isNotBlank() }
            ?: player?.duration
                ?.takeIf { it > 0L && it != C.TIME_UNSET }
                ?.let(Utils::formatDurationMillis)

        val containerFormat = loadedMediaInfo?.video?.format?.takeIf { it.isNotBlank() }
            ?: liveVideoFormat?.containerMimeType?.let(::formatContainerMime)
            ?: liveAudioFormat?.containerMimeType?.let(::formatContainerMime)

        val videoTrack = buildVideoInfo(
            probedVideo = probedVideo,
            liveFormat = liveVideoFormat,
            player = player,
            activeStreamInfo = activeStreamInfo,
            decoderMode = videoDecoderMode,
        )

        val audioTracks = buildAudioTracks(
            audioGroups = audioGroups,
            probedAudio = probedAudio,
            externalAudioNames = externalAudioNames,
        )

        val subtitleTracks = buildSubtitleTracks(
            textGroups = textGroups,
            probedSubtitles = probedSubtitles,
        )

        return PlaybackMediaInfo(
            fileName = fileName,
            location = location,
            fileSize = fileSize,
            duration = duration,
            containerFormat = containerFormat,
            videoTrack = videoTrack,
            audioTracks = audioTracks,
            subtitleTracks = subtitleTracks,
        )
    }

    private fun buildVideoInfo(
        probedVideo: dev.anilbeesetti.nextplayer.core.model.VideoStreamInfo?,
        liveFormat: Format?,
        player: Player?,
        activeStreamInfo: ActiveStreamInfo,
        decoderMode: DecoderMode?,
    ): PlaybackVideoInfo? {
        val title = probedVideo?.title?.takeIf { it.isNotBlank() }
            ?: liveFormat?.label?.takeIf { it.isNotBlank() }
        val codec = activeStreamInfo.codecName?.takeIf { it.isNotBlank() }
            ?: probedVideo?.codecName?.takeIf { it.isNotBlank() }
            ?: formatMimeType(liveFormat?.sampleMimeType)
        val width = probedVideo?.frameWidth?.takeIf { it > 0 }
            ?: liveFormat?.width?.takeIf { it > 0 }
            ?: player?.videoSize?.width?.takeIf { it > 0 }
        val height = probedVideo?.frameHeight?.takeIf { it > 0 }
            ?: liveFormat?.height?.takeIf { it > 0 }
            ?: player?.videoSize?.height?.takeIf { it > 0 }
        val resolution = if (width != null && height != null) "$width x $height" else null
        val rawFps = probedVideo?.frameRate?.takeIf { it > 0.0 }
            ?: liveFormat?.frameRate?.takeIf { it > 0f }?.toDouble()
        val frameRate = rawFps?.let(::formatFrameRate)
        val rawBitrate = probedVideo?.bitRate?.takeIf { it > 0L }
            ?: activeStreamInfo.bitrateBps?.takeIf { it > 0L }
            ?: liveFormat?.bitrate?.takeIf { it > 0 }?.toLong()
        val bitrate = rawBitrate?.let(Utils::formatBitrate)

        if (title == null &&
            codec == null &&
            activeStreamInfo.hdrFormat == null &&
            resolution == null &&
            frameRate == null &&
            bitrate == null
        ) {
            return null
        }

        return PlaybackVideoInfo(
            title = title,
            codec = codec,
            hdrFormat = activeStreamInfo.hdrFormat,
            resolution = resolution,
            frameRate = frameRate,
            bitrate = bitrate,
            decoderMode = decoderMode,
        )
    }

    private fun buildAudioTracks(
        audioGroups: List<androidx.media3.common.Tracks.Group>,
        probedAudio: List<dev.anilbeesetti.nextplayer.core.model.AudioStreamInfo>,
        externalAudioNames: List<String>,
    ): List<PlaybackAudioInfo> {
        if (audioGroups.isEmpty()) {
            return probedAudio.mapIndexed { index, stream ->
                PlaybackAudioInfo(
                    index = index,
                    isSelected = false,
                    title = stream.title?.takeIf { it.isNotBlank() },
                    codec = stream.codecName.takeIf { it.isNotBlank() },
                    sampleRate = stream.sampleRate.takeIf { it > 0 }?.let { "$it Hz" },
                    sampleFormat = stream.sampleFormat?.takeIf { it.isNotBlank() },
                    bitrate = Utils.formatBitrate(stream.bitRate),
                    channels = stream.channelLayout?.takeIf { it.isNotBlank() }
                        ?: formatChannels(stream.channels),
                    language = formatLanguageCode(stream.language),
                )
            }
        }

        var embeddedIndex = 0
        return audioGroups.mapIndexed { index, group ->
            val format = group.mediaTrackGroup.getFormat(0)
            val externalIndex = group.mediaTrackGroup.externalAudioIndex
            val probed = if (externalIndex == null) {
                probedAudio.getOrNull(embeddedIndex++)
            } else {
                null
            }
            val externalName = externalIndex?.let { externalAudioNames.getOrNull(it) }
            val rawChannels = format.channelCount.takeIf { it > 0 } ?: probed?.channels
            val rawSampleRate = format.sampleRate.takeIf { it > 0 } ?: probed?.sampleRate
            val rawBitrate = format.bitrate.takeIf { it > 0 }?.toLong() ?: probed?.bitRate ?: 0L

            PlaybackAudioInfo(
                index = index,
                isSelected = group.isSelected,
                title = externalName
                    ?: probed?.title?.takeIf { it.isNotBlank() }
                    ?: format.label?.takeIf { it.isNotBlank() },
                codec = probed?.codecName?.takeIf { it.isNotBlank() }
                    ?: formatMimeType(format.sampleMimeType),
                sampleRate = rawSampleRate?.takeIf { it > 0 }?.let { "$it Hz" },
                sampleFormat = probed?.sampleFormat?.takeIf { it.isNotBlank() },
                bitrate = Utils.formatBitrate(rawBitrate),
                channels = probed?.channelLayout?.takeIf { it.isNotBlank() }
                    ?: formatChannels(rawChannels),
                language = formatLanguageCode(probed?.language ?: format.language),
            )
        }
    }

    private fun buildSubtitleTracks(
        textGroups: List<androidx.media3.common.Tracks.Group>,
        probedSubtitles: List<dev.anilbeesetti.nextplayer.core.model.SubtitleStreamInfo>,
    ): List<PlaybackSubtitleInfo> {
        if (textGroups.isEmpty()) {
            return probedSubtitles.mapIndexed { index, stream ->
                PlaybackSubtitleInfo(
                    index = index,
                    isSelected = false,
                    title = stream.title?.takeIf { it.isNotBlank() },
                    codec = stream.codecName.takeIf { it.isNotBlank() },
                    language = formatLanguageCode(stream.language),
                )
            }
        }

        return textGroups.mapIndexed { index, group ->
            val format = group.mediaTrackGroup.getFormat(0)
            val isExternal = format.id?.startsWith(prefix = "external:") == true ||
                format.id?.contains(other = "://") == true
            val probed = if (!isExternal) probedSubtitles.getOrNull(index) else null
            val subtitleMime = if (format.sampleMimeType == MimeTypes.APPLICATION_MEDIA3_CUES) {
                format.codecs?.takeIf { it.isNotBlank() } ?: format.sampleMimeType
            } else {
                format.sampleMimeType
            }
            PlaybackSubtitleInfo(
                index = index,
                isSelected = group.isSelected,
                title = probed?.title?.takeIf { it.isNotBlank() }
                    ?: format.label?.takeIf { it.isNotBlank() },
                codec = probed?.codecName?.takeIf { it.isNotBlank() }
                    ?: formatMimeType(subtitleMime),
                language = formatLanguageCode(probed?.language ?: format.language),
            )
        }
    }

    private fun formatLocation(uri: Uri?, rawUri: String?): String? {
        if (uri == null || rawUri.isNullOrBlank()) return null
        return when (uri.scheme?.lowercase(Locale.US)) {
            "file" -> uri.path?.substringBeforeLast('/')?.takeIf { it.isNotBlank() } ?: rawUri

            "http", "https", "rtsp", "smb", "sftp", "webdav", "webdavs" ->
                uri.host?.takeIf { it.isNotBlank() } ?: rawUri

            else -> rawUri
        }
    }

    private fun formatFrameRate(fps: Double): String = if (abs(fps - fps.roundToInt()) < 0.005) {
        "${fps.roundToInt()} fps"
    } else {
        String.format(
            Locale.US,
            "%.2f fps",
            fps,
        )
    }

    private fun formatChannels(count: Int?): String? = when (count) {
        null -> null
        in Int.MIN_VALUE..0 -> null
        1 -> "Mono"
        2 -> "Stereo"
        6 -> "5.1 (6 ch)"
        8 -> "7.1 (8 ch)"
        else -> "$count ch"
    }

    private fun formatLanguageCode(language: String?): String? {
        val trimmed = language?.trim()?.takeIf {
            it.isNotBlank() && !it.equals(
                "und",
                ignoreCase = true,
            )
        } ?: return null
        return Utils.formatLanguage(trimmed) ?: trimmed
    }

    private fun formatContainerMime(mimeType: String?): String? {
        val normalized = mimeType?.lowercase(Locale.US) ?: return null
        return when (normalized) {
            MimeTypes.VIDEO_MP4, MimeTypes.AUDIO_MP4 -> "MP4"
            MimeTypes.VIDEO_MATROSKA, MimeTypes.AUDIO_MATROSKA -> "Matroska / MKV"
            MimeTypes.VIDEO_WEBM, MimeTypes.AUDIO_WEBM -> "WebM"
            MimeTypes.APPLICATION_M3U8 -> "HLS"
            MimeTypes.APPLICATION_MPD -> "DASH"
            MimeTypes.VIDEO_MP2T -> "MPEG-TS"
            MimeTypes.VIDEO_AVI -> "AVI"
            MimeTypes.VIDEO_FLV -> "FLV"
            MimeTypes.VIDEO_OGG, MimeTypes.AUDIO_OGG -> "Ogg"
            else -> mimeType.substringAfter('/').uppercase(Locale.US)
        }
    }

    private fun formatMimeType(mimeType: String?): String? {
        val normalized = mimeType?.lowercase(Locale.US) ?: return null
        return when (normalized) {
            MimeTypes.VIDEO_H264 -> "H.264"
            MimeTypes.VIDEO_H265 -> "HEVC"
            MimeTypes.VIDEO_AV1 -> "AV1"
            MimeTypes.VIDEO_VP9 -> "VP9"
            MimeTypes.VIDEO_VP8 -> "VP8"
            MimeTypes.VIDEO_DOLBY_VISION -> "Dolby Vision"
            MimeTypes.VIDEO_MP4V -> "MPEG-4"
            MimeTypes.VIDEO_MPEG2 -> "MPEG-2"
            MimeTypes.VIDEO_VC1 -> "VC-1"
            MimeTypes.AUDIO_AAC -> "AAC"
            MimeTypes.AUDIO_AC3 -> "AC-3"
            MimeTypes.AUDIO_E_AC3 -> "E-AC-3"
            MimeTypes.AUDIO_E_AC3_JOC -> "E-AC-3 JOC"
            MimeTypes.AUDIO_AC4 -> "AC-4"
            MimeTypes.AUDIO_DTS -> "DTS"
            MimeTypes.AUDIO_DTS_HD -> "DTS-HD"
            MimeTypes.AUDIO_DTS_X -> "DTS:X"
            MimeTypes.AUDIO_TRUEHD -> "TrueHD"
            MimeTypes.AUDIO_OPUS -> "Opus"
            MimeTypes.AUDIO_VORBIS -> "Vorbis"
            MimeTypes.AUDIO_FLAC -> "FLAC"
            MimeTypes.AUDIO_ALAC -> "ALAC"
            MimeTypes.AUDIO_MPEG -> "MP3"
            MimeTypes.AUDIO_RAW -> "PCM"
            MimeTypes.TEXT_SSA -> "ASS / SSA"
            MimeTypes.TEXT_VTT, MimeTypes.APPLICATION_MP4VTT -> "WebVTT"
            MimeTypes.APPLICATION_SUBRIP -> "SRT"
            MimeTypes.APPLICATION_TTML -> "TTML"
            MimeTypes.APPLICATION_TX3G -> "TX3G"
            MimeTypes.APPLICATION_CEA608 -> "CEA-608"
            MimeTypes.APPLICATION_CEA708 -> "CEA-708"
            MimeTypes.APPLICATION_PGS -> "PGS"
            MimeTypes.APPLICATION_VOBSUB -> "VobSub"
            MimeTypes.APPLICATION_DVBSUBS -> "DVB"
            else -> mimeType.substringAfter('/').uppercase(Locale.US)
        }
    }
}
