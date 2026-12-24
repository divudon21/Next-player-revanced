package dev.anilbeesetti.nextplayer.feature.player.hdr

import android.content.Context
import android.hardware.display.DisplayManager
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.view.Display
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import dev.anilbeesetti.nextplayer.feature.player.model.ActiveHdrFormat
import dev.anilbeesetti.nextplayer.feature.player.model.ActiveStreamInfo
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode
import java.util.Locale

internal data class FrameOutputInfo(
    val colorTransfer: Int? = null,
    val colorStandard: Int? = null,
    val hasHdrStaticInfo: Boolean = false,
    val hasHdr10PlusInfo: Boolean = false,
) {
    companion object {
        fun fromMediaFormat(mediaFormat: MediaFormat?): FrameOutputInfo? {
            if (mediaFormat == null) return null
            val colorTransfer = if (mediaFormat.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) {
                mediaFormat.getInteger(MediaFormat.KEY_COLOR_TRANSFER)
            } else {
                null
            }
            val colorStandard = if (mediaFormat.containsKey(MediaFormat.KEY_COLOR_STANDARD)) {
                mediaFormat.getInteger(MediaFormat.KEY_COLOR_STANDARD)
            } else {
                null
            }
            val hasHdrStaticInfo =
                mediaFormat.containsKey(MediaFormat.KEY_HDR_STATIC_INFO) &&
                    runCatching {
                        mediaFormat
                            .getByteBuffer(MediaFormat.KEY_HDR_STATIC_INFO)
                            ?.hasRemaining() == true
                    }.getOrDefault(false)
            val hasHdr10PlusInfo = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                mediaFormat.containsKey(MediaFormat.KEY_HDR10_PLUS_INFO) &&
                runCatching {
                    mediaFormat
                        .getByteBuffer(MediaFormat.KEY_HDR10_PLUS_INFO)
                        ?.hasRemaining() == true
                }.getOrDefault(false)

            if (colorTransfer == null &&
                colorStandard == null &&
                !hasHdrStaticInfo &&
                !hasHdr10PlusInfo
            ) {
                return null
            }
            return FrameOutputInfo(
                colorTransfer = colorTransfer,
                colorStandard = colorStandard,
                hasHdrStaticInfo = hasHdrStaticInfo,
                hasHdr10PlusInfo = hasHdr10PlusInfo,
            )
        }
    }
}

internal data class ActiveCodecInfo(
    val decoderName: String,
    val supportedMimeTypes: Set<String>,
    val isHardwareAccelerated: Boolean,
)

internal object AndroidActiveCodecInspector {
    fun inspect(decoderName: String?): ActiveCodecInfo? {
        if (decoderName.isNullOrBlank()) return null
        val codecInfos = runCatching {
            MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos
        }.getOrNull() ?: return null

        val match = codecInfos.firstOrNull { info ->
            !info.isEncoder && info.name.equals(
                decoderName,
                ignoreCase = true,
            )
        } ?: return null

        val hardwareAccelerated = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            match.isHardwareAccelerated
        } else {
            !match.name.startsWith(
                "OMX.google.",
                ignoreCase = true,
            ) &&
                !match.name.startsWith(
                    "c2.android.",
                    ignoreCase = true,
                )
        }
        return ActiveCodecInfo(
            decoderName = match.name,
            supportedMimeTypes = match.supportedTypes.map { it.lowercase(Locale.US) }.toSet(),
            isHardwareAccelerated = hardwareAccelerated,
        )
    }
}

internal data class DisplayHdrCapabilities(val supportedTypes: Set<Int>) {
    val isHdrSupported: Boolean
        get() = supportedTypes.isNotEmpty()

    val supportsDolbyVision: Boolean
        get() = supportedTypes.contains(Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION)

    val supportsHdr10: Boolean
        get() = supportedTypes.contains(Display.HdrCapabilities.HDR_TYPE_HDR10)

    val supportsHdr10Plus: Boolean
        get() = supportedTypes.contains(HDR_TYPE_HDR10_PLUS)

    val supportsHlg: Boolean
        get() = supportedTypes.contains(Display.HdrCapabilities.HDR_TYPE_HLG)

    companion object {
        const val HDR_TYPE_HDR10_PLUS = 4
    }
}

internal object AndroidDisplayHdrCapabilities {
    @Suppress("DEPRECATION")
    fun read(context: Context): DisplayHdrCapabilities? {
        val displayManager = context.getSystemService(DisplayManager::class.java) ?: return null
        val display = displayManager.getDisplay(Display.DEFAULT_DISPLAY) ?: return null
        val hdrCapabilities = display.hdrCapabilities ?: return DisplayHdrCapabilities(emptySet())
        return DisplayHdrCapabilities(supportedTypes = hdrCapabilities.supportedHdrTypes.toSet())
    }
}

internal data class ProbedStreamInfo(
    val hasHdr10Plus: Boolean = false,
    val colorTransfer: Int? = null,
    val hasHdrStaticInfo: Boolean = false,
    val bitrateBps: Long? = null,
    val codecName: String? = null,
    val hasVideoStream: Boolean = false,
    val hasAudioStream: Boolean = false,
)

@OptIn(UnstableApi::class)
internal data class ActiveStreamSignals(
    val activeVideoMode: DecoderMode? = null,
    val decoderName: String? = null,
    val playerVideoFormat: Format? = null,
    val selectedTrackFormat: Format? = null,
    val frameOutputInfo: FrameOutputInfo? = null,
    val codecInfo: ActiveCodecInfo? = null,
    val displayHdrCapabilities: DisplayHdrCapabilities? = null,
    val probedStreamInfo: ProbedStreamInfo? = null,
)

@OptIn(UnstableApi::class)
internal object ActiveStreamInfoResolver {

    fun resolve(signals: ActiveStreamSignals): ActiveStreamInfo {
        val primaryFormat = signals.playerVideoFormat ?: signals.selectedTrackFormat
        if (primaryFormat == null &&
            signals.frameOutputInfo == null &&
            signals.probedStreamInfo == null
        ) {
            return ActiveStreamInfo()
        }

        val isFfmpegDecoder = signals.activeVideoMode == DecoderMode.FFMPEG ||
            signals.decoderName?.startsWith(
                prefix = "ffmpeg",
                ignoreCase = true,
            ) == true

        val rawMime = primaryFormat?.sampleMimeType
            ?: signals.selectedTrackFormat?.sampleMimeType
            ?: primaryFormat?.codecs?.let { MimeTypes.getVideoMediaMimeType(it) }
        val codecsString = primaryFormat?.codecs ?: signals.selectedTrackFormat?.codecs

        val isDolbyVisionStream = rawMime == MimeTypes.VIDEO_DOLBY_VISION ||
            codecsString?.startsWith(
                prefix = "dv",
                ignoreCase = true,
            ) == true

        val decoderSupportsDolbyVision = when {
            isFfmpegDecoder -> false

            signals.codecInfo != null -> signals.codecInfo.supportedMimeTypes.contains(
                MimeTypes.VIDEO_DOLBY_VISION,
            )

            else -> true
        }
        val displaySupportsDolbyVision =
            signals.displayHdrCapabilities?.supportsDolbyVision != false
        val isDolbyVisionActive =
            isDolbyVisionStream && decoderSupportsDolbyVision && displaySupportsDolbyVision

        val effectiveTransfer = signals.frameOutputInfo?.colorTransfer
            ?: primaryFormat?.colorInfo?.colorTransfer
            ?: signals.selectedTrackFormat?.colorInfo?.colorTransfer
            ?: signals.probedStreamInfo?.colorTransfer

        val hasHdrStaticInfo = signals.frameOutputInfo?.hasHdrStaticInfo == true ||
            primaryFormat?.colorInfo?.hdrStaticInfo != null ||
            signals.selectedTrackFormat?.colorInfo?.hdrStaticInfo != null ||
            signals.probedStreamInfo?.hasHdrStaticInfo == true

        val hasHdr10Plus = signals.frameOutputInfo?.hasHdr10PlusInfo == true ||
            signals.probedStreamInfo?.hasHdr10Plus == true

        val decoderToneMappedToSdr =
            signals.frameOutputInfo?.colorTransfer == C.COLOR_TRANSFER_SDR &&
                !isDolbyVisionActive

        val hasPqTransfer = effectiveTransfer == C.COLOR_TRANSFER_ST2084
        val hasHlgTransfer = effectiveTransfer == C.COLOR_TRANSFER_HLG

        val rawHdrFormat = when {
            isFfmpegDecoder || decoderToneMappedToSdr -> ActiveHdrFormat.SDR

            isDolbyVisionActive -> ActiveHdrFormat.DOLBY_VISION

            hasHdr10Plus && (!hasHlgTransfer || hasPqTransfer || hasHdrStaticInfo) ->
                ActiveHdrFormat.HDR10_PLUS

            hasPqTransfer || hasHdrStaticInfo -> ActiveHdrFormat.HDR10

            hasHlgTransfer -> ActiveHdrFormat.HLG

            isDolbyVisionStream && isDolbyVisionHdr10Compatible(codecsString) ->
                ActiveHdrFormat.HDR10

            else -> ActiveHdrFormat.SDR
        }

        val resolvedHdrFormat = filterByDisplayCapabilities(
            rawHdr = rawHdrFormat,
            hasHlgFallback = hasHlgTransfer,
            displayCapabilities = signals.displayHdrCapabilities,
        )

        val resolvedCodecName = resolveCodecName(
            isDolbyVisionStream = isDolbyVisionStream,
            isDolbyVisionActive = isDolbyVisionActive,
            rawMime = rawMime,
            codecsString = codecsString,
            codecInfo = signals.codecInfo,
            probedCodecName = signals.probedStreamInfo?.codecName,
        )

        val resolvedBitrate = primaryFormat?.bitrate?.takeIf { it > 0 }?.toLong()
            ?: signals.selectedTrackFormat?.bitrate?.takeIf { it > 0 }?.toLong()
            ?: signals.probedStreamInfo?.bitrateBps?.takeIf { it > 0L }

        return ActiveStreamInfo(
            hdrFormat = resolvedHdrFormat,
            codecName = resolvedCodecName,
            bitrateBps = resolvedBitrate,
        )
    }

    private fun filterByDisplayCapabilities(
        rawHdr: ActiveHdrFormat,
        hasHlgFallback: Boolean,
        displayCapabilities: DisplayHdrCapabilities?,
    ): ActiveHdrFormat {
        if (displayCapabilities == null) return rawHdr
        if (!displayCapabilities.isHdrSupported) return ActiveHdrFormat.SDR

        return when (rawHdr) {
            ActiveHdrFormat.DOLBY_VISION -> when {
                displayCapabilities.supportsDolbyVision -> ActiveHdrFormat.DOLBY_VISION
                displayCapabilities.supportsHdr10 -> ActiveHdrFormat.HDR10
                displayCapabilities.supportsHlg && hasHlgFallback -> ActiveHdrFormat.HLG
                else -> ActiveHdrFormat.HDR
            }

            ActiveHdrFormat.HDR10_PLUS -> when {
                displayCapabilities.supportsHdr10Plus -> ActiveHdrFormat.HDR10_PLUS
                displayCapabilities.supportsHdr10 -> ActiveHdrFormat.HDR10
                else -> ActiveHdrFormat.HDR
            }

            ActiveHdrFormat.HDR10 -> when {
                displayCapabilities.supportsHdr10 -> ActiveHdrFormat.HDR10
                displayCapabilities.supportsHlg && hasHlgFallback -> ActiveHdrFormat.HLG
                else -> ActiveHdrFormat.HDR
            }

            ActiveHdrFormat.HLG -> when {
                displayCapabilities.supportsHlg -> ActiveHdrFormat.HLG
                else -> ActiveHdrFormat.HDR
            }

            ActiveHdrFormat.HDR -> ActiveHdrFormat.HDR

            ActiveHdrFormat.SDR -> ActiveHdrFormat.SDR
        }
    }

    private fun resolveCodecName(
        isDolbyVisionStream: Boolean,
        isDolbyVisionActive: Boolean,
        rawMime: String?,
        codecsString: String?,
        codecInfo: ActiveCodecInfo?,
        probedCodecName: String?,
    ): String? {
        if (isDolbyVisionStream) {
            val dvBaseCodec = dolbyVisionBaseCodecName(codecsString)
            if (dvBaseCodec != null) return dvBaseCodec

            val fallbackVideoMimes = codecInfo?.supportedMimeTypes
                ?.filter { it.startsWith("video/") && it != MimeTypes.VIDEO_DOLBY_VISION }
                .orEmpty()
            if (fallbackVideoMimes.size == 1) {
                mimeDisplayName(fallbackVideoMimes.first())?.let { return it }
            }
            probedCodecName?.let { return formatProbedCodecName(it) }
            if (!isDolbyVisionActive) return "HEVC"
            return null
        }

        val mime = rawMime ?: codecInfo?.supportedMimeTypes
            ?.singleOrNull { it.startsWith("video/") }
        return mime?.let(::mimeDisplayName) ?: probedCodecName?.let(::formatProbedCodecName)
    }

    private fun isDolbyVisionHdr10Compatible(codecs: String?): Boolean {
        if (codecs.isNullOrBlank()) return false
        val normalized = codecs.lowercase(Locale.US)
        // Profile 5 uses proprietary IPTPQc2 without HDR10 compatibility layer.
        return !normalized.startsWith("dvhe.05") && !normalized.startsWith("dvh1.05")
    }

    private fun dolbyVisionBaseCodecName(codecs: String?): String? {
        if (codecs.isNullOrBlank()) return null
        val normalized = codecs.lowercase(Locale.US)
        return when {
            normalized.startsWith("dvhe") || normalized.startsWith("dvh1") -> "HEVC"
            normalized.startsWith("dav1") -> "AV1"
            normalized.startsWith("dva1") || normalized.startsWith("dvav") -> "H.264"
            else -> null
        }
    }

    private fun mimeDisplayName(mimeType: String): String? = when (mimeType.lowercase(Locale.US)) {
        MimeTypes.VIDEO_H264 -> "H.264"
        MimeTypes.VIDEO_H265 -> "HEVC"
        MimeTypes.VIDEO_AV1 -> "AV1"
        MimeTypes.VIDEO_VP9 -> "VP9"
        MimeTypes.VIDEO_VP8 -> "VP8"
        MimeTypes.VIDEO_DOLBY_VISION -> "Dolby Vision"
        MimeTypes.VIDEO_MP4V -> "MPEG-4"
        MimeTypes.VIDEO_MPEG2 -> "MPEG-2"
        MimeTypes.VIDEO_H263 -> "H.263"
        MimeTypes.VIDEO_VC1 -> "VC-1"
        else -> null
    }

    private fun formatProbedCodecName(codecName: String): String? =
        when (codecName.trim().lowercase(Locale.US)) {
            "h264", "avc", "avc1" -> "H.264"
            "hevc", "h265", "hev1", "hvc1" -> "HEVC"
            "av1", "av01" -> "AV1"
            "vp9" -> "VP9"
            "vp8" -> "VP8"
            "mpeg4", "mp4v" -> "MPEG-4"
            "mpeg2video" -> "MPEG-2"
            "vc1" -> "VC-1"
            "" -> null
            else -> codecName.trim().uppercase(Locale.US)
        }
}
