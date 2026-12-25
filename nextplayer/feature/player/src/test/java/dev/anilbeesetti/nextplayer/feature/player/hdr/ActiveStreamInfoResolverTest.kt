package dev.anilbeesetti.nextplayer.feature.player.hdr

import android.view.Display
import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import dev.anilbeesetti.nextplayer.feature.player.model.ActiveHdrFormat
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActiveStreamInfoResolverTest {

    @Test
    fun hdr10PlusPayloadParserDetectsSt209440SeiAndRejectsShortOrUnrelatedPayloads() {
        val validPayload = "4E010420B5003C000104000102030405060708".hexBytes()
        assertTrue(Hdr10PlusPayloadParser.containsHdr10PlusMetadata(validPayload))

        val shortPayload = "B5003C0001040001".hexBytes()
        assertFalse(Hdr10PlusPayloadParser.containsHdr10PlusMetadata(shortPayload))

        val unrelatedPayload = ByteArray(24) { 0x11 }
        assertFalse(Hdr10PlusPayloadParser.containsHdr10PlusMetadata(unrelatedPayload))
    }

    private fun String.hexBytes(): ByteArray = chunked(2).map {
        it.toInt(16).toByte()
    }.toByteArray()

    @Test
    fun ffmpegDecoderReportsSdrEvenForHdr10Source() {
        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H265)
            .setPeakBitrate(15_000_000)
            .setColorInfo(
                ColorInfo.Builder()
                    .setColorTransfer(C.COLOR_TRANSFER_ST2084)
                    .setColorSpace(C.COLOR_SPACE_BT2020)
                    .setColorRange(C.COLOR_RANGE_LIMITED)
                    .build(),
            )
            .build()

        val result = ActiveStreamInfoResolver.resolve(
            ActiveStreamSignals(
                activeVideoMode = DecoderMode.FFMPEG,
                decoderName = "ffmpeg0.19.0-hevc",
                playerVideoFormat = format,
                displayHdrCapabilities = DisplayHdrCapabilities(
                    setOf(
                        Display.HdrCapabilities.HDR_TYPE_HDR10,
                        DisplayHdrCapabilities.HDR_TYPE_HDR10_PLUS,
                    ),
                ),
            ),
        )

        assertEquals(
            ActiveHdrFormat.SDR,
            result.hdrFormat,
        )
        assertEquals(
            "HEVC",
            result.codecName,
        )
        assertEquals(
            15_000_000L,
            result.bitrateBps,
        )
    }

    @Test
    fun hdr10PlusDowngradesToHdr10WhenDisplayLacksHdr10Plus() {
        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H265)
            .setColorInfo(
                ColorInfo.Builder()
                    .setColorTransfer(C.COLOR_TRANSFER_ST2084)
                    .build(),
            )
            .build()

        val hdr10PlusDisplay = DisplayHdrCapabilities(
            setOf(
                Display.HdrCapabilities.HDR_TYPE_HDR10,
                DisplayHdrCapabilities.HDR_TYPE_HDR10_PLUS,
            ),
        )
        val hdr10OnlyDisplay = DisplayHdrCapabilities(
            setOf(
                Display.HdrCapabilities.HDR_TYPE_HDR10,
                Display.HdrCapabilities.HDR_TYPE_HLG,
            ),
        )
        val sdrOnlyDisplay = DisplayHdrCapabilities(emptySet())

        val probed = ProbedStreamInfo(
            hasHdr10Plus = true,
            bitrateBps = 22_000_000L,
        )

        val onHdr10Plus = ActiveStreamInfoResolver.resolve(
            ActiveStreamSignals(
                activeVideoMode = DecoderMode.HARDWARE,
                decoderName = "c2.qti.hevc.decoder",
                playerVideoFormat = format,
                displayHdrCapabilities = hdr10PlusDisplay,
                probedStreamInfo = probed,
            ),
        )
        assertEquals(
            ActiveHdrFormat.HDR10_PLUS,
            onHdr10Plus.hdrFormat,
        )
        assertEquals(
            22_000_000L,
            onHdr10Plus.bitrateBps,
        )

        val onHdr10Only = ActiveStreamInfoResolver.resolve(
            ActiveStreamSignals(
                activeVideoMode = DecoderMode.HARDWARE,
                decoderName = "c2.qti.hevc.decoder",
                playerVideoFormat = format,
                displayHdrCapabilities = hdr10OnlyDisplay,
                probedStreamInfo = probed,
            ),
        )
        assertEquals(
            ActiveHdrFormat.HDR10,
            onHdr10Only.hdrFormat,
        )

        val onSdrOnly = ActiveStreamInfoResolver.resolve(
            ActiveStreamSignals(
                activeVideoMode = DecoderMode.HARDWARE,
                decoderName = "c2.qti.hevc.decoder",
                playerVideoFormat = format,
                displayHdrCapabilities = sdrOnlyDisplay,
                probedStreamInfo = probed,
            ),
        )
        assertEquals(
            ActiveHdrFormat.SDR,
            onSdrOnly.hdrFormat,
        )
    }

    @Test
    fun dolbyVisionFallsBackToHevcHdr10WhenDecoderOrDisplayDoesNotSupportDv() {
        val dvFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_DOLBY_VISION)
            .setCodecs("dvhe.08.06")
            .setColorInfo(
                ColorInfo.Builder()
                    .setColorTransfer(C.COLOR_TRANSFER_ST2084)
                    .build(),
            )
            .build()

        val fallback = ActiveStreamInfoResolver.resolve(
            ActiveStreamSignals(
                activeVideoMode = DecoderMode.HARDWARE,
                decoderName = "c2.exynos.hevc.decoder",
                playerVideoFormat = dvFormat,
                codecInfo = ActiveCodecInfo(
                    decoderName = "c2.exynos.hevc.decoder",
                    supportedMimeTypes = setOf(MimeTypes.VIDEO_H265),
                    isHardwareAccelerated = true,
                ),
                displayHdrCapabilities = DisplayHdrCapabilities(
                    setOf(
                        Display.HdrCapabilities.HDR_TYPE_HDR10,
                        Display.HdrCapabilities.HDR_TYPE_HLG,
                    ),
                ),
            ),
        )

        assertEquals(
            ActiveHdrFormat.HDR10,
            fallback.hdrFormat,
        )
        assertEquals(
            "HEVC",
            fallback.codecName,
        )

        val activeDv = ActiveStreamInfoResolver.resolve(
            ActiveStreamSignals(
                activeVideoMode = DecoderMode.HARDWARE,
                decoderName = "c2.qti.dv.decoder",
                playerVideoFormat = dvFormat,
                codecInfo = ActiveCodecInfo(
                    decoderName = "c2.qti.dv.decoder",
                    supportedMimeTypes = setOf(MimeTypes.VIDEO_DOLBY_VISION),
                    isHardwareAccelerated = true,
                ),
                displayHdrCapabilities = DisplayHdrCapabilities(
                    setOf(
                        Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION,
                        Display.HdrCapabilities.HDR_TYPE_HDR10,
                    ),
                ),
            ),
        )

        assertEquals(
            ActiveHdrFormat.DOLBY_VISION,
            activeDv.hdrFormat,
        )
        assertEquals(
            "HEVC",
            activeDv.codecName,
        )
    }

    @Test
    fun frameOutputInfoOverridesMissingContainerMetadataAndToneMappingToSdr() {
        val untaggedFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_AV1)
            .setAverageBitrate(8_500_000)
            .build()

        val hlgResult = ActiveStreamInfoResolver.resolve(
            ActiveStreamSignals(
                activeVideoMode = DecoderMode.HARDWARE,
                playerVideoFormat = untaggedFormat,
                frameOutputInfo = FrameOutputInfo(
                    colorTransfer = C.COLOR_TRANSFER_HLG,
                ),
                displayHdrCapabilities = DisplayHdrCapabilities(
                    setOf(
                        Display.HdrCapabilities.HDR_TYPE_HDR10,
                        Display.HdrCapabilities.HDR_TYPE_HLG,
                    ),
                ),
            ),
        )
        assertEquals(
            ActiveHdrFormat.HLG,
            hlgResult.hdrFormat,
        )
        assertEquals(
            "AV1",
            hlgResult.codecName,
        )

        val toneMappedSdr = ActiveStreamInfoResolver.resolve(
            ActiveStreamSignals(
                activeVideoMode = DecoderMode.HARDWARE,
                playerVideoFormat = untaggedFormat.buildUpon()
                    .setColorInfo(
                        ColorInfo.Builder()
                            .setColorTransfer(C.COLOR_TRANSFER_ST2084)
                            .build(),
                    )
                    .build(),
                frameOutputInfo = FrameOutputInfo(
                    colorTransfer = C.COLOR_TRANSFER_SDR,
                ),
                displayHdrCapabilities = DisplayHdrCapabilities(
                    setOf(Display.HdrCapabilities.HDR_TYPE_HDR10),
                ),
            ),
        )
        assertEquals(
            ActiveHdrFormat.SDR,
            toneMappedSdr.hdrFormat,
        )
    }

    @Test
    fun emptySignalsReturnNullFields() {
        val result = ActiveStreamInfoResolver.resolve(ActiveStreamSignals())
        assertTrue(result.isEmpty)
        assertNull(result.hdrFormat)
        assertNull(result.codecName)
        assertNull(result.bitrateBps)
    }

    @Test
    fun youtubeVp9Profile2ResolvesHdr10UnderHardwareAndSdrUnderFfmpeg() {
        val vp9HdrFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_VP9)
            .setCodecs("vp09.02.51.10.01.09.16.09.00")
            .setPeakBitrate(24_000_000)
            .setColorInfo(
                ColorInfo.Builder()
                    .setColorSpace(C.COLOR_SPACE_BT2020)
                    .setColorTransfer(C.COLOR_TRANSFER_ST2084)
                    .setColorRange(C.COLOR_RANGE_LIMITED)
                    .build(),
            )
            .build()

        val hdrDisplay = DisplayHdrCapabilities(
            setOf(Display.HdrCapabilities.HDR_TYPE_HDR10),
        )

        val hwResult = ActiveStreamInfoResolver.resolve(
            ActiveStreamSignals(
                activeVideoMode = DecoderMode.HARDWARE,
                decoderName = "c2.qti.vp9.decoder",
                playerVideoFormat = vp9HdrFormat,
                displayHdrCapabilities = hdrDisplay,
            ),
        )
        assertEquals(
            ActiveHdrFormat.HDR10,
            hwResult.hdrFormat,
        )
        assertEquals(
            "VP9",
            hwResult.codecName,
        )

        val ffmpegResult = ActiveStreamInfoResolver.resolve(
            ActiveStreamSignals(
                activeVideoMode = DecoderMode.FFMPEG,
                decoderName = "ffmpeg0.19.0-vp9",
                playerVideoFormat = vp9HdrFormat,
                displayHdrCapabilities = hdrDisplay,
            ),
        )
        assertEquals(
            ActiveHdrFormat.SDR,
            ffmpegResult.hdrFormat,
        )
    }
}
