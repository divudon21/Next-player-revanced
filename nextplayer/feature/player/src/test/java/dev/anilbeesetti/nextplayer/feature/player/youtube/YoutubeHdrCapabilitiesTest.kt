package dev.anilbeesetti.nextplayer.feature.player.youtube

import android.media.MediaCodecInfo
import android.view.Display
import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.CodecSpecificDataUtil
import androidx.media3.common.util.UnstableApi
import dev.anilbeesetti.nextplayer.feature.player.hdr.DisplayHdrCapabilities
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@UnstableApi
class YoutubeHdrCapabilitiesTest {

    @Test
    fun normalizesVp9Profile2ForMedia3CodecProfileAndLevelDetection() {
        val hdr10Track = YoutubeVideoTrack(
            id = "337",
            itag = 337,
            url = "https://rr1.googlevideo.com/v?itag=337",
            mimeType = "video/webm",
            codec = "vp9.2",
            width = 3840,
            height = 2160,
            fps = 60,
            bitrate = 24_000_000,
            initStart = 0,
            initEnd = 700,
            indexStart = 701,
            indexEnd = 1400,
            approxDurationMs = 180_000L,
            isUrl = true,
            dynamicRange = YoutubeDynamicRange.HDR10,
            colorInfo = YoutubeColorInfo(
                primaries = "COLOR_PRIMARIES_BT2020",
                transferCharacteristics = "COLOR_TRANSFER_CHARACTERISTICS_SMPTEST2084",
                matrixCoefficients = "COLOR_MATRIX_COEFFICIENTS_BT2020_NCL",
            ),
        )

        val normalized = YoutubeHdrCodecUtils.normalizeCodecForDash(hdr10Track)
        assertEquals(
            "vp09.02.51.10.01.09.16.09.00",
            normalized,
        )

        val rawFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_VP9)
            .setCodecs("vp9.2")
            .build()
        assertNull(CodecSpecificDataUtil.getCodecProfileAndLevel(rawFormat))

        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_VP9)
            .setCodecs(normalized)
            .setColorInfo(
                ColorInfo.Builder()
                    .setColorSpace(C.COLOR_SPACE_BT2020)
                    .setColorTransfer(C.COLOR_TRANSFER_ST2084)
                    .setColorRange(C.COLOR_RANGE_LIMITED)
                    .build(),
            )
            .build()

        val profileAndLevel = CodecSpecificDataUtil.getCodecProfileAndLevel(format)
        assertNotNull(profileAndLevel)
        assertEquals(
            MediaCodecInfo.CodecProfileLevel.VP9Profile2,
            profileAndLevel!!.first,
        )
        assertEquals(
            MediaCodecInfo.CodecProfileLevel.VP9Level51,
            profileAndLevel.second,
        )

        val av1Format = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_AV1)
            .setCodecs("av01.0.13M.10.0.110.09.16.09.0")
            .setColorInfo(
                ColorInfo.Builder()
                    .setColorSpace(C.COLOR_SPACE_BT2020)
                    .setColorTransfer(C.COLOR_TRANSFER_ST2084)
                    .setColorRange(C.COLOR_RANGE_LIMITED)
                    .build(),
            )
            .build()
        val av1ProfileAndLevel = CodecSpecificDataUtil.getCodecProfileAndLevel(av1Format)
        assertNotNull(av1ProfileAndLevel)
        assertEquals(
            MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10,
            av1ProfileAndLevel!!.first,
        )
    }

    @Test
    fun gatesHdrTracksAgainstDisplayAndHardwareCodecCapabilities() {
        val vp9Hdr10 = YoutubeVideoTrack(
            id = "335",
            itag = 335,
            url = "https://rr1.googlevideo.com/v?itag=335",
            mimeType = "video/webm",
            codec = "vp09.02.41.10.01.09.16.09.00",
            width = 1920,
            height = 1080,
            fps = 60,
            bitrate = 8_000_000,
            initStart = 0,
            initEnd = 500,
            indexStart = 501,
            indexEnd = 1000,
            approxDurationMs = 180_000L,
            isUrl = true,
            dynamicRange = YoutubeDynamicRange.HDR10,
            colorInfo = YoutubeColorInfo(
                primaries = "COLOR_PRIMARIES_BT2020",
                transferCharacteristics = "COLOR_TRANSFER_CHARACTERISTICS_SMPTEST2084",
                matrixCoefficients = "COLOR_MATRIX_COEFFICIENTS_BT2020_NCL",
            ),
        )
        val vp9Hdr104k = vp9Hdr10.copy(
            id = "337",
            itag = 337,
            codec = "vp09.02.51.10.01.09.16.09.00",
            width = 3840,
            height = 2160,
        )
        val av1Hlg = YoutubeVideoTrack(
            id = "701",
            itag = 701,
            url = "https://rr1.googlevideo.com/v?itag=701",
            mimeType = "video/mp4",
            codec = "av01.0.13M.10.0.110.09.18.09.0",
            width = 1920,
            height = 1080,
            fps = 60,
            bitrate = 7_000_000,
            initStart = 0,
            initEnd = 500,
            indexStart = 501,
            indexEnd = 1000,
            approxDurationMs = 180_000L,
            isUrl = true,
            dynamicRange = YoutubeDynamicRange.HLG,
            colorInfo = YoutubeColorInfo(
                primaries = "COLOR_PRIMARIES_BT2020",
                transferCharacteristics = "COLOR_TRANSFER_CHARACTERISTICS_ARIB_STD_B67",
                matrixCoefficients = "COLOR_MATRIX_COEFFICIENTS_BT2020_NCL",
            ),
        )
        val dolbyVision = av1Hlg.copy(
            id = "999",
            itag = 999,
            codec = "dvhe.05.06",
            dynamicRange = YoutubeDynamicRange.DOLBY_VISION,
        )

        val inspector = HardwareHdrCodecInspector { mimeType ->
            if (mimeType == MimeTypes.VIDEO_VP9) {
                listOf(
                    HardwareDecoderProfile(
                        mimeType = MimeTypes.VIDEO_VP9,
                        profileLevels = listOf(
                            MediaCodecInfo.CodecProfileLevel.VP9Profile2HDR to
                                MediaCodecInfo.CodecProfileLevel.VP9Level51,
                        ),
                        maxSupportedWidth = 1920,
                        maxSupportedHeight = 1080,
                        supportsSizeAndRate = { width, height, fps ->
                            width <= 1920 && height <= 1080 && fps <= 60
                        },
                    ),
                )
            } else {
                emptyList()
            }
        }

        val hdr10DisplayOnly = AndroidYoutubeHdrCapabilityChecker(
            displayCapabilities = DisplayHdrCapabilities(
                setOf(Display.HdrCapabilities.HDR_TYPE_HDR10),
            ),
            codecInspector = inspector,
            apiLevel = 34,
        )

        assertTrue(hdr10DisplayOnly.isHdrTrackSupported(vp9Hdr10))
        assertFalse(hdr10DisplayOnly.isHdrTrackSupported(vp9Hdr104k))
        assertFalse(hdr10DisplayOnly.isHdrTrackSupported(av1Hlg))
        assertFalse(hdr10DisplayOnly.isHdrTrackSupported(dolbyVision))

        val sdrDisplayChecker = AndroidYoutubeHdrCapabilityChecker(
            displayCapabilities = DisplayHdrCapabilities(emptySet()),
            codecInspector = inspector,
            apiLevel = 34,
        )
        assertFalse(sdrDisplayChecker.isHdrTrackSupported(vp9Hdr10))
    }

    @Test
    fun rejectsUnknownHdrCodecAndAv1BeforeApi29() {
        val unknownCodecHdr = YoutubeVideoTrack(
            id = "900",
            itag = 900,
            url = "https://rr1.googlevideo.com/v?itag=900",
            mimeType = "video/mp4",
            codec = "mystery.10",
            width = 1920,
            height = 1080,
            fps = 30,
            bitrate = 5_000_000,
            initStart = 0,
            initEnd = 500,
            indexStart = 501,
            indexEnd = 1000,
            approxDurationMs = 180_000L,
            isUrl = true,
            dynamicRange = YoutubeDynamicRange.HDR10,
        )
        val av1Hdr = unknownCodecHdr.copy(
            id = "699",
            itag = 699,
            codec = "av01.0.09M.10.0.110.09.16.09.0",
            colorInfo = YoutubeColorInfo(
                primaries = "COLOR_PRIMARIES_BT2020",
                transferCharacteristics = "COLOR_TRANSFER_CHARACTERISTICS_SMPTEST2084",
                matrixCoefficients = "COLOR_MATRIX_COEFFICIENTS_BT2020_NCL",
            ),
        )
        val allCodecsInspector = HardwareHdrCodecInspector { mimeType ->
            listOf(
                HardwareDecoderProfile(
                    mimeType = mimeType,
                    profileLevels = listOf(
                        MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10 to
                            MediaCodecInfo.CodecProfileLevel.AV1Level53,
                    ),
                ),
            )
        }
        val hdr10Caps = DisplayHdrCapabilities(setOf(Display.HdrCapabilities.HDR_TYPE_HDR10))

        val api28Checker = AndroidYoutubeHdrCapabilityChecker(
            displayCapabilities = hdr10Caps,
            codecInspector = allCodecsInspector,
            apiLevel = 28,
        )
        assertFalse(api28Checker.isHdrTrackSupported(unknownCodecHdr))
        assertFalse(api28Checker.isHdrTrackSupported(av1Hdr))

        val api29Checker = AndroidYoutubeHdrCapabilityChecker(
            displayCapabilities = hdr10Caps,
            codecInspector = allCodecsInspector,
            apiLevel = 29,
        )
        assertTrue(api29Checker.isHdrTrackSupported(av1Hdr))
        assertFalse(api29Checker.isHdrTrackSupported(unknownCodecHdr))

        val av1Main10Inspector = HardwareHdrCodecInspector { mimeType ->
            if (mimeType == MimeTypes.VIDEO_AV1) {
                listOf(
                    HardwareDecoderProfile(
                        mimeType = MimeTypes.VIDEO_AV1,
                        profileLevels = listOf(
                            MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10 to
                                MediaCodecInfo.CodecProfileLevel.AV1Level53,
                        ),
                    ),
                )
            } else {
                emptyList()
            }
        }
        val main10Checker = AndroidYoutubeHdrCapabilityChecker(
            displayCapabilities = hdr10Caps,
            codecInspector = av1Main10Inspector,
            apiLevel = 34,
        )
        assertTrue(main10Checker.isHdrTrackSupported(av1Hdr))
    }
}
