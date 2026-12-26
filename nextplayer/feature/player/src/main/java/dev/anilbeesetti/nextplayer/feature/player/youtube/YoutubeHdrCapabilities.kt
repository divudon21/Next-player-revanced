package dev.anilbeesetti.nextplayer.feature.player.youtube

import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.CodecSpecificDataUtil
import androidx.media3.common.util.UnstableApi
import dev.anilbeesetti.nextplayer.feature.player.hdr.AndroidDisplayHdrCapabilities
import dev.anilbeesetti.nextplayer.feature.player.hdr.DisplayHdrCapabilities
import java.util.Locale

fun interface YoutubeHdrCapabilityChecker {
    fun isHdrTrackSupported(track: YoutubeVideoTrack): Boolean

    companion object {
        val ALLOW_ALL = YoutubeHdrCapabilityChecker { true }
        val SDR_ONLY = YoutubeHdrCapabilityChecker { !it.isHdr }
    }
}

internal data class HardwareDecoderProfile(
    val mimeType: String,
    val profileLevels: List<Pair<Int, Int>>,
    val maxSupportedWidth: Int? = null,
    val maxSupportedHeight: Int? = null,
    val supportsSizeAndRate: (width: Int, height: Int, fps: Int) -> Boolean = { _, _, _ -> true },
)

internal fun interface HardwareHdrCodecInspector {
    fun hardwareDecodersForMime(mimeType: String): List<HardwareDecoderProfile>
}

internal object AndroidHardwareHdrCodecInspector : HardwareHdrCodecInspector {
    override fun hardwareDecodersForMime(mimeType: String): List<HardwareDecoderProfile> {
        val normalizedMime = mimeType.lowercase(Locale.ROOT)
        val codecInfos = runCatching {
            MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos
        }.getOrNull() ?: return emptyList()

        return codecInfos.mapNotNull { info ->
            if (info.isEncoder || !info.isHardwareDecoder()) return@mapNotNull null
            val matchedType = info.supportedTypes.firstOrNull {
                it.equals(
                    normalizedMime,
                    ignoreCase = true,
                )
            } ?: return@mapNotNull null

            val capabilities = runCatching {
                info.getCapabilitiesForType(matchedType)
            }.getOrNull() ?: return@mapNotNull null

            val profiles = capabilities.profileLevels
                ?.map { it.profile to it.level }
                .orEmpty()
            val videoCaps = capabilities.videoCapabilities
            HardwareDecoderProfile(
                mimeType = normalizedMime,
                profileLevels = profiles,
                maxSupportedWidth = videoCaps?.supportedWidths?.upper,
                maxSupportedHeight = videoCaps?.supportedHeights?.upper,
                supportsSizeAndRate = { width, height, fps ->
                    if (videoCaps == null || width <= 0 || height <= 0) {
                        true
                    } else {
                        checkVideoSizeAndRate(
                            videoCaps = videoCaps,
                            width = width,
                            height = height,
                            fps = fps,
                        )
                    }
                },
            )
        }
    }

    private fun MediaCodecInfo.isHardwareDecoder(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            isHardwareAccelerated
        } else {
            !name.startsWith(
                "OMX.google.",
                ignoreCase = true,
            ) &&
                !name.startsWith(
                    "c2.android.",
                    ignoreCase = true,
                )
        }

    private fun checkVideoSizeAndRate(
        videoCaps: MediaCodecInfo.VideoCapabilities,
        width: Int,
        height: Int,
        fps: Int,
    ): Boolean {
        if (fps > 0) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val points = videoCaps.supportedPerformancePoints
                if (!points.isNullOrEmpty()) {
                    val target = MediaCodecInfo.VideoCapabilities.PerformancePoint(
                        width,
                        height,
                        fps,
                    )
                    val rotated = if (width < height) {
                        MediaCodecInfo.VideoCapabilities.PerformancePoint(
                            height,
                            width,
                            fps,
                        )
                    } else {
                        null
                    }
                    val covered = points.any { point ->
                        point.covers(target) || (rotated != null && point.covers(rotated))
                    }
                    if (covered) return true
                }
            }
            if (videoCaps.areSizeAndRateSupported(
                    width,
                    height,
                    fps.toDouble(),
                )
            ) {
                return true
            }
            return width < height &&
                videoCaps.areSizeAndRateSupported(
                    height,
                    width,
                    fps.toDouble(),
                )
        }
        if (videoCaps.isSizeSupported(
                width,
                height,
            )
        ) {
            return true
        }
        return width < height &&
            videoCaps.isSizeSupported(
                height,
                width,
            )
    }
}

internal class AndroidYoutubeHdrCapabilityChecker(
    private val displayCapabilities: DisplayHdrCapabilities?,
    private val codecInspector: HardwareHdrCodecInspector = AndroidHardwareHdrCodecInspector,
    private val apiLevel: Int = Build.VERSION.SDK_INT,
) : YoutubeHdrCapabilityChecker {

    override fun isHdrTrackSupported(track: YoutubeVideoTrack): Boolean {
        if (!track.isHdr) return true
        if (!isDisplayHdrSupported(track.dynamicRange)) return false
        return isHardwareDecoderSupported(track)
    }

    private fun isDisplayHdrSupported(dynamicRange: YoutubeDynamicRange): Boolean {
        val display = displayCapabilities ?: return false
        if (!display.isHdrSupported) return false
        return when (dynamicRange) {
            YoutubeDynamicRange.SDR -> true
            YoutubeDynamicRange.HDR10 -> display.supportsHdr10 || display.supportsHdr10Plus
            YoutubeDynamicRange.HDR10_PLUS -> display.supportsHdr10Plus || display.supportsHdr10
            YoutubeDynamicRange.HLG -> display.supportsHlg
            YoutubeDynamicRange.DOLBY_VISION -> display.supportsDolbyVision
        }
    }

    @OptIn(UnstableApi::class)
    private fun isHardwareDecoderSupported(track: YoutubeVideoTrack): Boolean {
        val sampleMime = resolveSampleMimeType(track) ?: return false
        val decoders = codecInspector.hardwareDecodersForMime(sampleMime)
        if (decoders.isEmpty()) return false

        val normalizedCodec = YoutubeHdrCodecUtils.normalizeCodecForDash(track)
            .takeIf { it.isNotBlank() }
        val format = Format.Builder()
            .setSampleMimeType(sampleMime)
            .setCodecs(normalizedCodec)
            .setWidth(track.width.takeIf { it > 0 } ?: Format.NO_VALUE)
            .setHeight(track.height.takeIf { it > 0 } ?: Format.NO_VALUE)
            .setFrameRate(track.fps.takeIf { it > 0 }?.toFloat() ?: Format.NO_VALUE.toFloat())
            .setColorInfo(buildTrackColorInfo(track))
            .build()

        val parsedProfileLevel = CodecSpecificDataUtil.getMediaCodecProfileAndLevel(format)
        if (parsedProfileLevel != null && !parsedProfileLevel.isSupportableByMediaCodec()) {
            return false
        }

        val acceptedProfiles = acceptedHdrProfilesForMime(
            sampleMime = sampleMime,
            dynamicRange = track.dynamicRange,
            parsedProfile = parsedProfileLevel?.profile,
        ) ?: return false
        val requiredLevel = parsedProfileLevel?.level ?: 0

        return decoders.any { decoder ->
            val profileSupported = decoder.profileLevels.any { (profile, level) ->
                profile in acceptedProfiles && (requiredLevel == 0 || level >= requiredLevel)
            }
            profileSupported && decoder.supportsSizeAndRate(
                track.width,
                track.height,
                track.fps,
            )
        }
    }

    @OptIn(UnstableApi::class)
    private fun resolveSampleMimeType(track: YoutubeVideoTrack): String? {
        val codecMime = MimeTypes.getVideoMediaMimeType(track.codec)
        if (codecMime != null) return codecMime
        val lowerCodec = track.codec.lowercase(Locale.ROOT)
        return when {
            lowerCodec.startsWith("vp9") || lowerCodec.startsWith("vp09") -> MimeTypes.VIDEO_VP9
            lowerCodec.startsWith("av01") -> MimeTypes.VIDEO_AV1
            lowerCodec.startsWith("hev1") || lowerCodec.startsWith("hvc1") -> MimeTypes.VIDEO_H265
            lowerCodec.startsWith("avc") -> MimeTypes.VIDEO_H264
            else -> null
        }
    }

    @OptIn(UnstableApi::class)
    private fun buildTrackColorInfo(track: YoutubeVideoTrack): ColorInfo {
        val transfer = when (track.dynamicRange) {
            YoutubeDynamicRange.HLG -> C.COLOR_TRANSFER_HLG

            YoutubeDynamicRange.HDR10,
            YoutubeDynamicRange.HDR10_PLUS,
            YoutubeDynamicRange.DOLBY_VISION,
            -> C.COLOR_TRANSFER_ST2084

            YoutubeDynamicRange.SDR -> C.COLOR_TRANSFER_SDR
        }
        val colorSpace = when (track.colorInfo?.cicpPrimaries) {
            YoutubeColorInfo.CICP_PRIMARIES_BT709 -> C.COLOR_SPACE_BT709

            YoutubeColorInfo.CICP_PRIMARIES_BT601,
            YoutubeColorInfo.CICP_PRIMARIES_BT470BG,
            -> C.COLOR_SPACE_BT601

            else -> if (track.isHdr) C.COLOR_SPACE_BT2020 else Format.NO_VALUE
        }
        return ColorInfo.Builder()
            .setColorSpace(colorSpace)
            .setColorTransfer(transfer)
            .setColorRange(C.COLOR_RANGE_LIMITED)
            .build()
    }

    private fun acceptedHdrProfilesForMime(
        sampleMime: String,
        dynamicRange: YoutubeDynamicRange,
        parsedProfile: Int?,
    ): Set<Int>? = when (sampleMime) {
        MimeTypes.VIDEO_VP9 -> buildSet {
            add(MediaCodecInfo.CodecProfileLevel.VP9Profile2)
            add(MediaCodecInfo.CodecProfileLevel.VP9Profile2HDR)
            if (apiLevel >= Build.VERSION_CODES.Q) {
                add(MediaCodecInfo.CodecProfileLevel.VP9Profile2HDR10Plus)
            }
            if (parsedProfile == MediaCodecInfo.CodecProfileLevel.VP9Profile3) {
                add(MediaCodecInfo.CodecProfileLevel.VP9Profile3)
                add(MediaCodecInfo.CodecProfileLevel.VP9Profile3HDR)
                if (apiLevel >= Build.VERSION_CODES.Q) {
                    add(MediaCodecInfo.CodecProfileLevel.VP9Profile3HDR10Plus)
                }
            }
        }

        MimeTypes.VIDEO_AV1 -> if (apiLevel >= Build.VERSION_CODES.Q) {
            buildSet {
                add(MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10)
                add(MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10Plus)
                add(MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10)
            }
        } else {
            null
        }

        MimeTypes.VIDEO_H265 -> buildSet {
            add(MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10)
            if (apiLevel >= Build.VERSION_CODES.Q) {
                add(MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10Plus)
            }
            if (dynamicRange == YoutubeDynamicRange.HLG) {
                add(MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10)
            }
        }

        MimeTypes.VIDEO_DOLBY_VISION -> parsedProfile?.let(::setOf)

        else -> null
    }

    companion object {
        fun fromContext(context: Context): AndroidYoutubeHdrCapabilityChecker =
            AndroidYoutubeHdrCapabilityChecker(
                displayCapabilities = AndroidDisplayHdrCapabilities.read(context),
                codecInspector = AndroidHardwareHdrCodecInspector,
            )
    }
}
