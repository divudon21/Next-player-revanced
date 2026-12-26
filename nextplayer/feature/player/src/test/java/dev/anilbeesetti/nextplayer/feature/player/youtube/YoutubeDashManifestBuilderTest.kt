package dev.anilbeesetti.nextplayer.feature.player.youtube

import android.os.Handler
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Timeline
import androidx.media3.common.TrackGroup
import androidx.media3.common.util.CodecSpecificDataUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.source.MediaSource.MediaPeriodId
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.trackselection.TrackSelector
import androidx.media3.exoplayer.upstream.BandwidthMeter
import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
@UnstableApi
class YoutubeDashManifestBuilderTest {

    @Test
    fun buildsValidDashMpdParsedByMedia3WithEscapedUrlsAndMultiLanguageAudio() {
        val videoTracks = listOf(
            YoutubeVideoTrack(
                id = "248",
                itag = 248,
                url = "https://rr1.googlevideo.com/videoplayback?expire=1900000000&cpn=a&b=1",
                mimeType = "video/webm",
                codec = "vp9",
                width = 1920,
                height = 1080,
                fps = 60,
                bitrate = 2_400_000,
                initStart = 0,
                initEnd = 650,
                indexStart = 651,
                indexEnd = 1200,
                approxDurationMs = 120_000L,
                isUrl = true,
            ),
            YoutubeVideoTrack(
                id = "399",
                itag = 399,
                url = "https://rr1.googlevideo.com/videoplayback?expire=1900000000&itag=399",
                mimeType = "video/mp4",
                codec = "av01.0.08M.08",
                width = 1920,
                height = 1080,
                fps = 60,
                bitrate = 1_500_000,
                initStart = 0,
                initEnd = 700,
                indexStart = 701,
                indexEnd = 1300,
                approxDurationMs = 120_000L,
                isUrl = true,
            ),
        )
        val audioTracks = listOf(
            YoutubeAudioTrack(
                id = "140_en",
                itag = 140,
                url = "https://rr1.googlevideo.com/videoplayback?expire=1900000000&lang=en",
                mimeType = "audio/mp4",
                codec = "mp4a.40.2",
                bitrate = 129_000,
                sampleRate = 44_100,
                audioChannels = 2,
                audioTrackId = "en.4",
                audioTrackName = "English original",
                languageTag = "en",
                role = YoutubeAudioRole.ORIGINAL,
                initStart = 0,
                initEnd = 599,
                indexStart = 600,
                indexEnd = 900,
                approxDurationMs = 120_000L,
                isUrl = true,
            ),
            YoutubeAudioTrack(
                id = "140_es",
                itag = 140,
                url = "https://rr1.googlevideo.com/videoplayback?expire=1900000000&lang=es",
                mimeType = "audio/mp4",
                codec = "mp4a.40.2",
                bitrate = 129_000,
                sampleRate = 44_100,
                audioChannels = 2,
                audioTrackId = "es.3",
                audioTrackName = "Spanish (dubbed)",
                languageTag = "es",
                role = YoutubeAudioRole.DUBBED,
                initStart = 0,
                initEnd = 599,
                indexStart = 600,
                indexEnd = 900,
                approxDurationMs = 120_000L,
                isUrl = true,
            ),
        )

        val xml = YoutubeDashManifestBuilder.build(
            videoTracks = videoTracks,
            audioTracks = audioTracks,
            durationMs = 120_000L,
        )
        assertNotNull(xml)
        assertTrue(xml!!.contains("amp;b=1"))

        val manifest = DashManifestParser().parse(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ".toUri(),
            ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)),
        )

        assertFalse(manifest.dynamic)
        assertEquals(
            120_000L,
            manifest.durationMs,
        )
        val adaptationSets = manifest.getPeriod(0).adaptationSets
        assertEquals(
            4,
            adaptationSets.size,
        )
        assertEquals(
            "vp9",
            adaptationSets[0].representations[0].format.codecs,
        )
        assertEquals(
            "English original",
            adaptationSets[2].representations[0].format.label,
        )
        assertEquals(
            "Spanish (dubbed)",
            adaptationSets[3].representations[0].format.label,
        )
        assertEquals(
            44_100,
            adaptationSets[2].representations[0].format.sampleRate,
        )
        assertEquals(
            "https://rr1.googlevideo.com/videoplayback?expire=1900000000&cpn=a&b=1",
            adaptationSets[0].representations[0].baseUrls[0].url,
        )
    }

    @Test
    fun preservesPortraitShortsDimensionsAndRejectsMissingDurationOrRanges() {
        val portraitTrack = YoutubeVideoTrack(
            id = "248",
            itag = 248,
            url = "https://rr1.googlevideo.com/videoplayback?itag=248",
            mimeType = "video/webm",
            codec = "vp9",
            width = 1080,
            height = 1920,
            fps = 30,
            bitrate = 2_000_000,
            initStart = 0,
            initEnd = 500,
            indexStart = 501,
            indexEnd = 900,
            approxDurationMs = 30_000L,
            isUrl = true,
        )
        val xml = YoutubeDashManifestBuilder.build(
            videoTracks = listOf(portraitTrack),
            audioTracks = emptyList(),
            durationMs = 0L,
        )
        assertNotNull(xml)
        val manifest = DashManifestParser().parse(
            "https://www.youtube.com/shorts/abc12345678".toUri(),
            ByteArrayInputStream(xml!!.toByteArray(Charsets.UTF_8)),
        )
        val format = manifest.getPeriod(0).adaptationSets[0].representations[0].format
        assertEquals(
            1080,
            format.width,
        )
        assertEquals(
            1920,
            format.height,
        )

        val noRangeTrack = portraitTrack.copy(
            initStart = -1,
            approxDurationMs = -1L,
        )
        assertNull(
            YoutubeDashManifestBuilder.build(
                videoTracks = listOf(noRangeTrack),
                audioTracks = emptyList(),
                durationMs = 0L,
            ),
        )

        val audioWithRanges = YoutubeAudioTrack(
            id = "140",
            itag = 140,
            url = "https://rr1.googlevideo.com/videoplayback?itag=140",
            mimeType = "audio/mp4",
            codec = "mp4a.40.2",
            bitrate = 128_000,
            sampleRate = 44_100,
            audioChannels = 2,
            initStart = 0,
            initEnd = 499,
            indexStart = 500,
            indexEnd = 800,
            approxDurationMs = 30_000L,
            isUrl = true,
        )
        assertNull(
            YoutubeDashManifestBuilder.build(
                videoTracks = listOf(noRangeTrack),
                audioTracks = listOf(audioWithRanges),
                durationMs = 30_000L,
            ),
        )
        assertNotNull(
            YoutubeDashManifestBuilder.build(
                videoTracks = emptyList(),
                audioTracks = listOf(audioWithRanges),
                durationMs = 30_000L,
            ),
        )
    }

    @Test
    fun emitsCicpSupplementalPropertiesAndPrefersHdrInDefaultTrackSelector() {
        val sdr248 = YoutubeVideoTrack(
            id = "248",
            itag = 248,
            url = "https://rr1.googlevideo.com/videoplayback?itag=248",
            mimeType = "video/webm",
            codec = "vp9",
            width = 1920,
            height = 1080,
            fps = 60,
            bitrate = 4_000_000,
            initStart = 0,
            initEnd = 500,
            indexStart = 501,
            indexEnd = 900,
            approxDurationMs = 120_000L,
            isUrl = true,
            dynamicRange = YoutubeDynamicRange.SDR,
        )
        val sdr271 = sdr248.copy(
            id = "271",
            itag = 271,
            width = 2560,
            height = 1440,
            bitrate = 10_000_000,
        )
        val hdr10Vp9 = YoutubeVideoTrack(
            id = "337",
            itag = 337,
            url = "https://rr1.googlevideo.com/videoplayback?itag=337",
            mimeType = "video/webm",
            codec = "vp09.02.51.10.01.09.16.09.00",
            width = 3840,
            height = 2160,
            fps = 60,
            bitrate = 24_000_000,
            initStart = 0,
            initEnd = 700,
            indexStart = 701,
            indexEnd = 1400,
            approxDurationMs = 120_000L,
            isUrl = true,
            dynamicRange = YoutubeDynamicRange.HDR10,
            colorInfo = YoutubeColorInfo(
                primaries = "COLOR_PRIMARIES_BT2020",
                transferCharacteristics = "COLOR_TRANSFER_CHARACTERISTICS_SMPTEST2084",
                matrixCoefficients = "COLOR_MATRIX_COEFFICIENTS_BT2020_NCL",
            ),
        )
        val hlgAv1 = YoutubeVideoTrack(
            id = "701",
            itag = 701,
            url = "https://rr1.googlevideo.com/videoplayback?itag=701",
            mimeType = "video/mp4",
            codec = "av01.0.13M.10.0.110.09.18.09.0",
            width = 3840,
            height = 2160,
            fps = 60,
            bitrate = 18_000_000,
            initStart = 0,
            initEnd = 700,
            indexStart = 701,
            indexEnd = 1400,
            approxDurationMs = 120_000L,
            isUrl = true,
            dynamicRange = YoutubeDynamicRange.HLG,
            colorInfo = YoutubeColorInfo(
                primaries = "COLOR_PRIMARIES_BT2020",
                transferCharacteristics = "COLOR_TRANSFER_CHARACTERISTICS_ARIB_STD_B67",
                matrixCoefficients = "COLOR_MATRIX_COEFFICIENTS_BT2020_NCL",
            ),
        )

        val xml = YoutubeDashManifestBuilder.build(
            videoTracks = listOf(
                sdr248,
                sdr271,
                hdr10Vp9,
                hlgAv1,
            ),
            audioTracks = emptyList(),
            durationMs = 120_000L,
        )
        assertNotNull(xml)
        assertTrue(xml!!.contains("urn:mpeg:mpegB:cicp:TransferCharacteristics"))

        val manifest = DashManifestParser().parse(
            "https://www.youtube.com/watch?v=hdr12345678".toUri(),
            ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)),
        )
        val adaptationSets = manifest.getPeriod(0).adaptationSets
        assertEquals(
            3,
            adaptationSets.size,
        )

        val hdr10Format = adaptationSets
            .flatMap { it.representations }
            .first { it.format.id?.startsWith("337_") == true }
            .format
        assertEquals(
            C.COLOR_SPACE_BT2020,
            hdr10Format.colorInfo?.colorSpace,
        )
        assertEquals(
            C.COLOR_TRANSFER_ST2084,
            hdr10Format.colorInfo?.colorTransfer,
        )
        assertEquals(
            C.COLOR_RANGE_LIMITED,
            hdr10Format.colorInfo?.colorRange,
        )
        assertEquals(
            "vp09.02.51.10.01.09.16.09.00",
            hdr10Format.codecs,
        )
        assertNotNull(CodecSpecificDataUtil.getCodecProfileAndLevel(hdr10Format))
        assertTrue((hdr10Format.roleFlags and C.ROLE_FLAG_MAIN) != 0)

        val hlgFormat = adaptationSets
            .flatMap { it.representations }
            .first { it.format.id?.startsWith("701_") == true }
            .format
        assertEquals(
            C.COLOR_SPACE_BT2020,
            hlgFormat.colorInfo?.colorSpace,
        )
        assertEquals(
            C.COLOR_TRANSFER_HLG,
            hlgFormat.colorInfo?.colorTransfer,
        )
        assertTrue((hlgFormat.roleFlags and C.ROLE_FLAG_ALTERNATE) != 0)

        val sdrFormat = adaptationSets
            .flatMap { it.representations }
            .first { it.format.id?.startsWith("248_") == true }
            .format
        assertEquals(
            0,
            sdrFormat.roleFlags and C.ROLE_FLAG_MAIN,
        )
        assertTrue((sdrFormat.roleFlags and C.ROLE_FLAG_ALTERNATE) != 0)

        // Feed parsed DASH AdaptationSets directly into Media3 DefaultTrackSelector
        val bandwidthMeter = object : BandwidthMeter {
            override fun getBitrateEstimate(): Long = 50_000_000L

            override fun getTransferListener(): TransferListener? = null

            override fun addEventListener(
                eventHandler: Handler,
                eventListener: BandwidthMeter.EventListener,
            ) {
            }

            override fun removeEventListener(eventListener: BandwidthMeter.EventListener) {
            }
        }
        val invalidationListener = TrackSelector.InvalidationListener {}
        val trackSelector = DefaultTrackSelector(
            RuntimeEnvironment.getApplication(),
            DefaultTrackSelector.Parameters.Builder()
                .setConstrainAudioChannelCountToDeviceCapabilities(false)
                .build(),
        ).apply {
            init(
                invalidationListener,
                bandwidthMeter,
            )
        }
        val trackGroups = TrackGroupArray(
            *adaptationSets.map { set ->
                TrackGroup(*set.representations.map { it.format }.toTypedArray())
            }.toTypedArray(),
        )
        val videoRendererCaps = object : RendererCapabilities {
            override fun getName(): String = "TestHdrVideoRenderer"

            override fun getTrackType(): Int = C.TRACK_TYPE_VIDEO

            override fun supportsFormat(format: Format): Int = RendererCapabilities.create(
                C.FORMAT_HANDLED,
                RendererCapabilities.ADAPTIVE_SEAMLESS,
                RendererCapabilities.TUNNELING_NOT_SUPPORTED,
                RendererCapabilities.HARDWARE_ACCELERATION_SUPPORTED,
                RendererCapabilities.DECODER_SUPPORT_PRIMARY,
            )

            override fun supportsMixedMimeTypeAdaptation(): Int =
                RendererCapabilities.ADAPTIVE_SEAMLESS
        }

        val selectionResult = trackSelector.selectTracks(
            arrayOf(videoRendererCaps),
            trackGroups,
            MediaPeriodId(Object()),
            Timeline.EMPTY,
        )
        val selectedFormat = selectionResult.selections[0]?.selectedFormat
        assertNotNull(selectedFormat)
        assertEquals(
            C.COLOR_TRANSFER_ST2084,
            selectedFormat?.colorInfo?.colorTransfer,
        )
        assertTrue(selectedFormat?.id?.startsWith("337_") == true)

        // When only HLG and SDR are present, HLG promotes to ROLE_FLAG_MAIN and wins over SDR
        val hlgOnlyXml = YoutubeDashManifestBuilder.build(
            videoTracks = listOf(
                sdr248,
                sdr271,
                hlgAv1,
            ),
            audioTracks = emptyList(),
            durationMs = 120_000L,
        )!!
        val hlgOnlyManifest = DashManifestParser().parse(
            "https://www.youtube.com/watch?v=hlg12345678".toUri(),
            ByteArrayInputStream(hlgOnlyXml.toByteArray(Charsets.UTF_8)),
        )
        val hlgOnlySets = hlgOnlyManifest.getPeriod(0).adaptationSets
        val hlgOnlyGroups = TrackGroupArray(
            *hlgOnlySets.map { set ->
                TrackGroup(*set.representations.map { it.format }.toTypedArray())
            }.toTypedArray(),
        )
        val hlgSelection = trackSelector.selectTracks(
            arrayOf(videoRendererCaps),
            hlgOnlyGroups,
            MediaPeriodId(Object()),
            Timeline.EMPTY,
        ).selections[0]?.selectedFormat
        assertEquals(
            C.COLOR_TRANSFER_HLG,
            hlgSelection?.colorInfo?.colorTransfer,
        )
        assertTrue((hlgSelection?.roleFlags ?: 0) and C.ROLE_FLAG_MAIN != 0)
        trackSelector.release()
    }

    @Test
    fun buildsValid8k4320pHdr10AndSdrDashManifestAndNormalizesVp9Level6() {
        val vp9Hdr8k = YoutubeVideoTrack(
            id = "571",
            itag = 571,
            url = "https://rr1.googlevideo.com/v?itag=571",
            mimeType = "video/webm",
            codec = YoutubeHdrCodecUtils.normalizeCodecForDash(
                codec = "vp9.2",
                dynamicRange = YoutubeDynamicRange.HDR10,
                colorInfo = YoutubeColorInfo(
                    primaries = "COLOR_PRIMARIES_BT2020",
                    transferCharacteristics = "COLOR_TRANSFER_CHARACTERISTICS_SMPTEST2084",
                    matrixCoefficients = "COLOR_MATRIX_COEFFICIENTS_BT2020_NCL",
                ),
                width = 7680,
                height = 4320,
                fps = 60,
            ),
            width = 7680,
            height = 4320,
            fps = 60,
            bitrate = 48_000_000,
            initStart = 0,
            initEnd = 700,
            indexStart = 701,
            indexEnd = 1500,
            approxDurationMs = 120_000L,
            isUrl = true,
            dynamicRange = YoutubeDynamicRange.HDR10,
            colorInfo = YoutubeColorInfo(
                primaries = "COLOR_PRIMARIES_BT2020",
                transferCharacteristics = "COLOR_TRANSFER_CHARACTERISTICS_SMPTEST2084",
                matrixCoefficients = "COLOR_MATRIX_COEFFICIENTS_BT2020_NCL",
            ),
        )
        assertEquals(
            "vp09.02.61.10.01.09.16.09.00",
            vp9Hdr8k.codec,
        )

        val av18kSdr = vp9Hdr8k.copy(
            id = "402",
            itag = 402,
            url = "https://rr1.googlevideo.com/v?itag=402",
            mimeType = "video/mp4",
            codec = "av01.0.17M.08",
            bitrate = 36_000_000,
            dynamicRange = YoutubeDynamicRange.SDR,
            colorInfo = null,
        )
        val audio = YoutubeAudioTrack(
            id = "140",
            itag = 140,
            url = "https://rr1.googlevideo.com/a",
            mimeType = "audio/mp4",
            codec = "mp4a.40.2",
            bitrate = 128_000,
            sampleRate = 44_100,
            audioChannels = 2,
            initStart = 0,
            initEnd = 500,
            indexStart = 501,
            indexEnd = 800,
            approxDurationMs = 120_000L,
            isUrl = true,
        )

        val xml = YoutubeDashManifestBuilder.build(
            videoTracks = listOf(
                vp9Hdr8k,
                av18kSdr,
            ),
            audioTracks = listOf(audio),
            durationMs = 120_000L,
        )!!
        val manifest = DashManifestParser().parse(
            "https://www.youtube.com/watch?v=uhd8ktest01".toUri(),
            ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)),
        )

        val formats = manifest.getPeriod(0).adaptationSets
            .flatMap { it.representations }
            .map { it.format }
        assertTrue(formats.any { it.width == 7680 && it.height == 4320 })
        assertTrue(
            formats.any {
                it.height == 4320 && it.colorInfo?.colorTransfer == C.COLOR_TRANSFER_ST2084
            },
        )
    }
}
