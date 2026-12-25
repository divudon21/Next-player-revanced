package dev.anilbeesetti.nextplayer.feature.player.youtube

import java.util.Locale

enum class YoutubeStreamMode {
    SYNTHETIC_DASH,
    NATIVE_DASH,
    HLS,
    MERGING,
    PROGRESSIVE,
}

enum class YoutubeAudioRole(val dashRoleValue: String) {
    ORIGINAL(dashRoleValue = "main"),
    DUBBED(dashRoleValue = "dub"),
    DESCRIPTIVE(dashRoleValue = "description"),
    SECONDARY(dashRoleValue = "alternate"),
}

enum class YoutubeDynamicRange {
    SDR,
    HDR10,
    HLG,
    HDR10_PLUS,
    DOLBY_VISION,
    ;

    val isHdr: Boolean
        get() = this != SDR

    fun toQualityTag(): String? = when (this) {
        SDR -> null
        HDR10 -> "HDR10"
        HLG -> "HLG"
        HDR10_PLUS -> "HDR10+"
        DOLBY_VISION -> "Dolby Vision"
    }
}

data class YoutubeColorInfo(
    val primaries: String? = null,
    val transferCharacteristics: String? = null,
    val matrixCoefficients: String? = null,
) {
    val cicpPrimaries: Int?
        get() = parseCicpPrimaries(primaries)

    val cicpTransfer: Int?
        get() = parseCicpTransfer(transferCharacteristics)

    val cicpMatrix: Int?
        get() = parseCicpMatrix(matrixCoefficients)

    fun toDynamicRange(): YoutubeDynamicRange = when (cicpTransfer) {
        CICP_TRANSFER_PQ -> YoutubeDynamicRange.HDR10
        CICP_TRANSFER_HLG -> YoutubeDynamicRange.HLG
        else -> YoutubeDynamicRange.SDR
    }

    companion object {
        const val CICP_PRIMARIES_BT709 = 1
        const val CICP_PRIMARIES_BT470BG = 5
        const val CICP_PRIMARIES_BT601 = 6
        const val CICP_PRIMARIES_BT2020 = 9

        const val CICP_TRANSFER_BT709 = 1
        const val CICP_TRANSFER_BT601 = 6
        const val CICP_TRANSFER_SRGB = 13
        const val CICP_TRANSFER_BT2020_10 = 14
        const val CICP_TRANSFER_PQ = 16
        const val CICP_TRANSFER_HLG = 18

        const val CICP_MATRIX_BT709 = 1
        const val CICP_MATRIX_BT470BG = 5
        const val CICP_MATRIX_BT601 = 6
        const val CICP_MATRIX_BT2020_NCL = 9
        const val CICP_MATRIX_BT2020_CL = 10

        const val CICP_RANGE_LIMITED = 0

        fun parseCicpPrimaries(raw: String?): Int? {
            val normalized = raw
                ?.trim()
                ?.uppercase(Locale.ROOT)
                ?.removePrefix("COLOR_PRIMARIES_")
                ?.takeIf { it.isNotEmpty() }
                ?: return null
            normalized.toIntOrNull()?.let { code ->
                return code.takeIf { it > 0 }
            }
            return when {
                "BT2020" in normalized -> CICP_PRIMARIES_BT2020
                "BT709" in normalized -> CICP_PRIMARIES_BT709
                "SMPTE170M" in normalized || "BT601" in normalized -> CICP_PRIMARIES_BT601
                "BT470BG" in normalized -> CICP_PRIMARIES_BT470BG
                else -> null
            }
        }

        fun parseCicpTransfer(raw: String?): Int? {
            val normalized = raw
                ?.trim()
                ?.uppercase(Locale.ROOT)
                ?.removePrefix("COLOR_TRANSFER_CHARACTERISTICS_")
                ?.takeIf { it.isNotEmpty() }
                ?: return null
            normalized.toIntOrNull()?.let { code ->
                return code.takeIf { it > 0 }
            }
            return when {
                "SMPTEST2084" in normalized || "ST2084" in normalized || normalized == "PQ" ->
                    CICP_TRANSFER_PQ

                "ARIB_STD_B67" in normalized || "B67" in normalized || normalized == "HLG" ->
                    CICP_TRANSFER_HLG

                "BT2020_10" in normalized -> CICP_TRANSFER_BT2020_10

                "BT709" in normalized -> CICP_TRANSFER_BT709

                "IEC61966" in normalized || "SRGB" in normalized -> CICP_TRANSFER_SRGB

                "SMPTE170M" in normalized || "BT601" in normalized -> CICP_TRANSFER_BT601

                else -> null
            }
        }

        fun parseCicpMatrix(raw: String?): Int? {
            val normalized = raw
                ?.trim()
                ?.uppercase(Locale.ROOT)
                ?.removePrefix("COLOR_MATRIX_COEFFICIENTS_")
                ?.takeIf { it.isNotEmpty() }
                ?: return null
            normalized.toIntOrNull()?.let { code ->
                return code.takeIf { it > 0 }
            }
            return when {
                "BT2020_CL" in normalized -> CICP_MATRIX_BT2020_CL
                "BT2020" in normalized -> CICP_MATRIX_BT2020_NCL
                "BT709" in normalized -> CICP_MATRIX_BT709
                "SMPTE170M" in normalized || "BT601" in normalized -> CICP_MATRIX_BT601
                "BT470BG" in normalized -> CICP_MATRIX_BT470BG
                else -> null
            }
        }
    }
}

object YoutubeHdrCodecUtils {
    private val VP9_HDR_ITAGS = 330..337
    private val AV1_HDR_ITAGS = 694..702

    fun resolveDynamicRange(
        itag: Int,
        codec: String,
        mimeType: String,
        qualityLabel: String? = null,
        colorInfo: YoutubeColorInfo? = null,
    ): YoutubeDynamicRange {
        val lowerCodec = codec.trim().lowercase(Locale.ROOT)
        val lowerMime = mimeType.trim().lowercase(Locale.ROOT)

        if (lowerMime == "video/dolby-vision" ||
            lowerCodec.startsWith("dvhe") ||
            lowerCodec.startsWith("dvh1") ||
            lowerCodec.startsWith("dav1") ||
            lowerCodec.startsWith("dvav") ||
            lowerCodec.startsWith("dva1")
        ) {
            return YoutubeDynamicRange.DOLBY_VISION
        }

        val transferFromColorInfo = colorInfo?.cicpTransfer
        if (transferFromColorInfo != null) {
            return when (transferFromColorInfo) {
                YoutubeColorInfo.CICP_TRANSFER_PQ -> YoutubeDynamicRange.HDR10
                YoutubeColorInfo.CICP_TRANSFER_HLG -> YoutubeDynamicRange.HLG
                else -> YoutubeDynamicRange.SDR
            }
        }

        val transferFromCodec = parseRfc6381Transfer(lowerCodec)
        if (transferFromCodec != null) {
            return when (transferFromCodec) {
                YoutubeColorInfo.CICP_TRANSFER_PQ -> YoutubeDynamicRange.HDR10
                YoutubeColorInfo.CICP_TRANSFER_HLG -> YoutubeDynamicRange.HLG
                else -> YoutubeDynamicRange.SDR
            }
        }

        if (itag in VP9_HDR_ITAGS || itag in AV1_HDR_ITAGS) {
            return YoutubeDynamicRange.HDR10
        }

        val hasHdrQualityLabel = qualityLabel
            ?.let {
                Regex(
                    "\\bHDR\\b",
                    RegexOption.IGNORE_CASE,
                ).containsMatchIn(it)
            } == true
        if (hasHdrQualityLabel && isTenBitCapableCodec(lowerCodec)) {
            return YoutubeDynamicRange.HDR10
        }

        return YoutubeDynamicRange.SDR
    }

    fun normalizeCodecForDash(track: YoutubeVideoTrack): String = normalizeCodecForDash(
        codec = track.codec,
        dynamicRange = track.dynamicRange,
        colorInfo = track.colorInfo,
        width = track.width,
        height = track.height,
        fps = track.fps,
    )

    fun normalizeCodecForDash(
        codec: String,
        dynamicRange: YoutubeDynamicRange,
        colorInfo: YoutubeColorInfo?,
        width: Int,
        height: Int,
        fps: Int,
    ): String {
        val trimmed = codec.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        if (lower == "vp9.2" || (lower == "vp09.02" && dynamicRange.isHdr)) {
            val level = vp9LevelCode(
                width = width,
                height = height,
                fps = fps,
            )
            val cp = (colorInfo?.cicpPrimaries ?: YoutubeColorInfo.CICP_PRIMARIES_BT2020)
                .toString()
                .padStart(
                    2,
                    '0',
                )
            val tc = (
                colorInfo?.cicpTransfer ?: when (dynamicRange) {
                    YoutubeDynamicRange.HLG -> YoutubeColorInfo.CICP_TRANSFER_HLG
                    YoutubeDynamicRange.HDR10,
                    YoutubeDynamicRange.HDR10_PLUS,
                    -> YoutubeColorInfo.CICP_TRANSFER_PQ

                    else -> YoutubeColorInfo.CICP_TRANSFER_BT709
                }
                ).toString().padStart(
                2,
                '0',
            )
            val mc = (colorInfo?.cicpMatrix ?: YoutubeColorInfo.CICP_MATRIX_BT2020_NCL)
                .toString()
                .padStart(
                    2,
                    '0',
                )
            return "vp09.02.$level.10.01.$cp.$tc.$mc.00"
        }
        return trimmed
    }

    private fun parseRfc6381Transfer(lowerCodec: String): Int? {
        val parts = lowerCodec.split('.')
        return when {
            // vp09.PP.LL.DD.CC.cp.tc.mc.rf -> transfer is index 6
            lowerCodec.startsWith("vp09.") -> parts.getOrNull(6)?.toIntOrNull()
            // av01.P.LLT.DD.M.CCC.cp.tc.mc.F -> transfer is index 7
            lowerCodec.startsWith("av01.") -> parts.getOrNull(7)?.toIntOrNull()
            else -> null
        }
    }

    private fun isTenBitCapableCodec(lowerCodec: String): Boolean {
        if (lowerCodec.startsWith("vp09.02") || lowerCodec.startsWith("vp9.2")) return true
        if (lowerCodec.startsWith("av01.")) {
            val bitDepth = lowerCodec.split('.').getOrNull(3)?.toIntOrNull()
            return bitDepth != null && bitDepth >= 10
        }
        if (lowerCodec.startsWith("hev1.2") || lowerCodec.startsWith("hvc1.2")) return true
        return false
    }

    internal fun vp9LevelCode(width: Int, height: Int, fps: Int): String {
        val pixels = if (width > 0 && height > 0) width.toLong() * height.toLong() else 0L
        val effectiveFps = fps.takeIf { it > 0 } ?: 30
        val lumaRate = pixels * effectiveFps.toLong()

        return when {
            pixels <= 36_864L && lumaRate <= 829_440L -> "10"
            pixels <= 73_728L && lumaRate <= 2_764_800L -> "11"
            pixels <= 122_880L && lumaRate <= 4_608_000L -> "20"
            pixels <= 245_760L && lumaRate <= 9_216_000L -> "21"
            pixels <= 552_960L && lumaRate <= 20_736_000L -> "30"
            pixels <= 983_040L && lumaRate <= 36_864_000L -> "31"
            pixels <= 2_228_224L && lumaRate <= 83_558_400L -> "40"
            pixels <= 2_228_224L && lumaRate <= 160_432_128L -> "41"
            pixels <= 8_912_896L && lumaRate <= 311_951_360L -> "50"
            pixels <= 8_912_896L && lumaRate <= 588_251_136L -> "51"
            pixels <= 8_912_896L && lumaRate <= 1_176_502_272L -> "52"
            pixels <= 35_651_584L && lumaRate <= 1_176_502_272L -> "60"
            pixels <= 35_651_584L && lumaRate <= 2_353_004_544L -> "61"
            else -> "62"
        }
    }
}

data class YoutubeVideoTrack(
    val id: String,
    val itag: Int,
    val url: String,
    val mimeType: String,
    val codec: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val bitrate: Int,
    val initStart: Int,
    val initEnd: Int,
    val indexStart: Int,
    val indexEnd: Int,
    val approxDurationMs: Long,
    val isUrl: Boolean,
    val dynamicRange: YoutubeDynamicRange = YoutubeDynamicRange.SDR,
    val colorInfo: YoutubeColorInfo? = null,
) {
    val isHdr: Boolean
        get() = dynamicRange.isHdr

    val hasDashByteRanges: Boolean
        get() = isUrl &&
            url.isNotBlank() &&
            initStart >= 0 &&
            initEnd >= initStart &&
            indexStart >= 0 &&
            indexEnd >= indexStart &&
            bitrate > 0 &&
            width > 0 &&
            height > 0 &&
            codec.isNotBlank() &&
            mimeType.isNotBlank()
}

data class YoutubeAudioTrack(
    val id: String,
    val itag: Int,
    val url: String,
    val mimeType: String,
    val codec: String,
    val bitrate: Int,
    val sampleRate: Int,
    val audioChannels: Int,
    val audioTrackId: String? = null,
    val audioTrackName: String? = null,
    val languageTag: String? = null,
    val role: YoutubeAudioRole = YoutubeAudioRole.ORIGINAL,
    val initStart: Int = -1,
    val initEnd: Int = -1,
    val indexStart: Int = -1,
    val indexEnd: Int = -1,
    val approxDurationMs: Long = -1L,
    val isUrl: Boolean = true,
) {
    val hasDashByteRanges: Boolean
        get() = isUrl &&
            url.isNotBlank() &&
            initStart >= 0 &&
            initEnd >= initStart &&
            indexStart >= 0 &&
            indexEnd >= indexStart &&
            bitrate > 0 &&
            codec.isNotBlank() &&
            mimeType.isNotBlank()
}

data class YoutubeMuxedTrack(val url: String, val height: Int, val bitrate: Int, val codec: String)

data class YoutubeSubtitleTrack(
    val url: String,
    val mimeType: String,
    val languageTag: String? = null,
    val label: String,
    val isAutoGenerated: Boolean = false,
)

data class YoutubeStreamMetadata(
    val videoId: String,
    val canonicalUrl: String,
    val title: String? = null,
    val uploaderName: String? = null,
    val thumbnailUrl: String? = null,
    val durationMs: Long = 0L,
    val isLive: Boolean = false,
)

data class ResolvedYoutubePlayback(
    val metadata: YoutubeStreamMetadata,
    val mode: YoutubeStreamMode,
    val dashManifestXml: String? = null,
    val manifestUrl: String? = null,
    val primaryVideoUrl: String? = null,
    val audioTracks: List<YoutubeAudioTrack> = emptyList(),
    val subtitles: List<YoutubeSubtitleTrack> = emptyList(),
    val expiresAtEpochMs: Long? = null,
    val extractedAtElapsedMs: Long = 0L,
    val startTimestampMs: Long? = null,
    val videoTracks: List<YoutubeVideoTrack> = emptyList(),
    val adaptiveAudioTracks: List<YoutubeAudioTrack> = emptyList(),
)

data class YoutubePlaylistEntry(
    val videoId: String,
    val canonicalUrl: String,
    val title: String? = null,
    val thumbnailUrl: String? = null,
    val durationMs: Long? = null,
)

data class ResolvedYoutubePlaylist(
    val title: String? = null,
    val entries: List<YoutubePlaylistEntry>,
    val startIndex: Int = 0,
    val startPositionMs: Long? = null,
)
