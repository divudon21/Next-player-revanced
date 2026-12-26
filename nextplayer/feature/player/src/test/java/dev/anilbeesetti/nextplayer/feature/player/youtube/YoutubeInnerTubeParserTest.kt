package dev.anilbeesetti.nextplayer.feature.player.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YoutubeInnerTubeParserTest {

    @Test
    fun parsesVisionOsHdrAdaptiveFormatsAndFiltersOtfDrmAndMismatchedVideo() {
        val visionOsJson = """
            {
              "videoDetails": {
                "videoId": "hdr12345678"
              },
              "streamingData": {
                "adaptiveFormats": [
                  {
                    "itag": 337,
                    "url": "https://rr1.googlevideo.com/videoplayback?itag=337&expire=1900000000",
                    "mimeType": "video/webm; codecs=\"vp9.2\"",
                    "bitrate": 24000000,
                    "width": 3840,
                    "height": 2160,
                    "fps": 60,
                    "qualityLabel": "2160p60 HDR",
                    "approxDurationMs": "180000",
                    "initRange": { "start": "0", "end": "700" },
                    "indexRange": { "start": "701", "end": "1400" },
                    "colorInfo": {
                      "primaries": "COLOR_PRIMARIES_BT2020",
                      "transferCharacteristics": "COLOR_TRANSFER_CHARACTERISTICS_SMPTEST2084",
                      "matrixCoefficients": "COLOR_MATRIX_COEFFICIENTS_BT2020_NCL"
                    }
                  },
                  {
                    "itag": 701,
                    "url": "https://rr1.googlevideo.com/videoplayback?itag=701&expire=1900000000",
                    "mimeType": "video/mp4; codecs=\"av01.0.13M.10.0.110.09.18.09.0\"",
                    "bitrate": 18000000,
                    "width": 3840,
                    "height": 2160,
                    "fps": 60,
                    "qualityLabel": "2160p60 HLG",
                    "approxDurationMs": "180000",
                    "initRange": { "start": "0", "end": "800" },
                    "indexRange": { "start": "801", "end": "1600" },
                    "colorInfo": {
                      "primaries": "COLOR_PRIMARIES_BT2020",
                      "transferCharacteristics": "COLOR_TRANSFER_CHARACTERISTICS_ARIB_STD_B67",
                      "matrixCoefficients": "COLOR_MATRIX_COEFFICIENTS_BT2020_NCL"
                    }
                  },
                  {
                    "itag": 335,
                    "url": "https://rr1.googlevideo.com/videoplayback?itag=335&expire=1900000000",
                    "mimeType": "video/webm; codecs=\"vp9.2\"",
                    "bitrate": 6500000,
                    "width": 1920,
                    "height": 1080,
                    "fps": 60,
                    "type": "FORMAT_STREAM_TYPE_OTF",
                    "approxDurationMs": "180000",
                    "initRange": { "start": "0", "end": "500" },
                    "indexRange": { "start": "501", "end": "1000" }
                  },
                  {
                    "itag": 334,
                    "url": "https://rr1.googlevideo.com/videoplayback?itag=334&expire=1900000000",
                    "mimeType": "video/webm; codecs=\"vp9.2\"",
                    "bitrate": 4000000,
                    "width": 1280,
                    "height": 720,
                    "fps": 60,
                    "drmFamilies": ["WIDEVINE"],
                    "approxDurationMs": "180000"
                  },
                  {
                    "itag": 140,
                    "url": "https://rr1.googlevideo.com/videoplayback?itag=140",
                    "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"",
                    "bitrate": 128000,
                    "approxDurationMs": "180000"
                  }
                ]
              }
            }
        """.trimIndent()

        val staleVideoJson = """
            {
              "videoDetails": { "videoId": "other111111" },
              "streamingData": {
                "adaptiveFormats": [
                  {
                    "itag": 248,
                    "url": "https://rr1.googlevideo.com/videoplayback?itag=248",
                    "mimeType": "video/webm; codecs=\"vp9\"",
                    "bitrate": 2400000,
                    "width": 1920,
                    "height": 1080
                  }
                ]
              }
            }
        """.trimIndent()

        val responses = listOf(
            CapturedInnerTubeResponse(
                requestUrl = "https://youtubei.googleapis.com/youtubei/v1/player",
                cpn = "testCpn123",
                clientName = "VISIONOS",
                responseBody = visionOsJson,
            ),
            CapturedInnerTubeResponse(
                requestUrl = "https://youtubei.googleapis.com/youtubei/v1/player",
                cpn = "otherCpn",
                clientName = "ANDROID",
                responseBody = staleVideoJson,
            ),
        )

        assertTrue(
            YoutubeInnerTubeParser.hasValidVisionOsStreamingData(
                expectedVideoId = "hdr12345678",
                responses = responses,
            ),
        )
        assertFalse(
            YoutubeInnerTubeParser.hasValidVisionOsStreamingData(
                expectedVideoId = "other111111",
                responses = responses,
            ),
        )

        val tracks = YoutubeInnerTubeParser.parseVideoTracks(
            expectedVideoId = "hdr12345678",
            responses = responses,
            urlFinalizer = { _, rawUrl, cpn ->
                if (cpn.isNullOrBlank()) rawUrl else "$rawUrl&cpn=$cpn"
            },
        )

        assertEquals(
            2,
            tracks.size,
        )

        val vp9Hdr = tracks.first { it.itag == 337 }
        assertEquals(
            YoutubeDynamicRange.HDR10,
            vp9Hdr.dynamicRange,
        )
        assertEquals(
            YoutubeColorInfo.CICP_PRIMARIES_BT2020,
            vp9Hdr.colorInfo?.cicpPrimaries,
        )
        assertEquals(
            YoutubeColorInfo.CICP_TRANSFER_PQ,
            vp9Hdr.colorInfo?.cicpTransfer,
        )
        assertEquals(
            YoutubeColorInfo.CICP_MATRIX_BT2020_NCL,
            vp9Hdr.colorInfo?.cicpMatrix,
        )
        assertEquals(
            "vp09.02.51.10.01.09.16.09.00",
            vp9Hdr.codec,
        )
        assertTrue(vp9Hdr.url.contains("cpn=testCpn123"))
        assertEquals(
            0,
            vp9Hdr.initStart,
        )
        assertEquals(
            700,
            vp9Hdr.initEnd,
        )
        assertEquals(
            701,
            vp9Hdr.indexStart,
        )
        assertEquals(
            1400,
            vp9Hdr.indexEnd,
        )

        val av1Hlg = tracks.first { it.itag == 701 }
        assertEquals(
            YoutubeDynamicRange.HLG,
            av1Hlg.dynamicRange,
        )
        assertEquals(
            YoutubeColorInfo.CICP_TRANSFER_HLG,
            av1Hlg.colorInfo?.cicpTransfer,
        )
    }

    @Test
    fun mergesExtractorSdrAndEnrichesMissingHdrTracksFromRawInnerTube() {
        val extractorTracks = listOf(
            YoutubeVideoTrack(
                id = "248",
                itag = 248,
                url = "https://rr1.googlevideo.com/v?itag=248",
                mimeType = "video/webm",
                codec = "vp9",
                width = 1920,
                height = 1080,
                fps = 60,
                bitrate = 2_400_000,
                initStart = 0,
                initEnd = 500,
                indexStart = 501,
                indexEnd = 900,
                approxDurationMs = 180_000L,
                isUrl = true,
            ),
        )
        val rawTracks = listOf(
            YoutubeVideoTrack(
                id = "248",
                itag = 248,
                url = "https://rr1.googlevideo.com/v?itag=248&raw=1",
                mimeType = "video/webm",
                codec = "vp9",
                width = 1920,
                height = 1080,
                fps = 60,
                bitrate = 2_400_000,
                initStart = 0,
                initEnd = 500,
                indexStart = 501,
                indexEnd = 900,
                approxDurationMs = 180_000L,
                isUrl = true,
                dynamicRange = YoutubeDynamicRange.SDR,
                colorInfo = YoutubeColorInfo(
                    primaries = "COLOR_PRIMARIES_BT709",
                    transferCharacteristics = "COLOR_TRANSFER_CHARACTERISTICS_BT709",
                    matrixCoefficients = "COLOR_MATRIX_COEFFICIENTS_BT709",
                ),
            ),
            YoutubeVideoTrack(
                id = "337",
                itag = 337,
                url = "https://rr1.googlevideo.com/v?itag=337",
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
                approxDurationMs = 180_000L,
                isUrl = true,
                dynamicRange = YoutubeDynamicRange.HDR10,
                colorInfo = YoutubeColorInfo(
                    primaries = "COLOR_PRIMARIES_BT2020",
                    transferCharacteristics = "COLOR_TRANSFER_CHARACTERISTICS_SMPTEST2084",
                    matrixCoefficients = "COLOR_MATRIX_COEFFICIENTS_BT2020_NCL",
                ),
            ),
        )

        val merged = YoutubeInnerTubeParser.mergeVideoTracks(
            extractorTracks = extractorTracks,
            rawTracks = rawTracks,
        )

        assertEquals(
            2,
            merged.size,
        )
        val sdr248 = merged.firstOrNull { it.itag == 248 }
        assertNotNull(sdr248)
        assertEquals(
            YoutubeDynamicRange.SDR,
            sdr248!!.dynamicRange,
        )
        assertEquals(
            YoutubeColorInfo.CICP_PRIMARIES_BT709,
            sdr248.colorInfo?.cicpPrimaries,
        )
        assertEquals(
            "https://rr1.googlevideo.com/v?itag=248",
            sdr248.url,
        )

        val hdr337 = merged.firstOrNull { it.itag == 337 }
        assertNotNull(hdr337)
        assertEquals(
            YoutubeDynamicRange.HDR10,
            hdr337!!.dynamicRange,
        )
    }

    @Test
    fun resolvesDynamicRangeFromVp9AndAv1Rfc6381CodecStrings() {
        val vp9HlgRange = YoutubeHdrCodecUtils.resolveDynamicRange(
            itag = 999,
            codec = "vp09.02.51.10.01.09.18.09.00",
            mimeType = "video/webm",
        )
        assertEquals(
            YoutubeDynamicRange.HLG,
            vp9HlgRange,
        )

        val av1PqRange = YoutubeHdrCodecUtils.resolveDynamicRange(
            itag = 998,
            codec = "av01.0.13M.10.0.110.09.16.09.0",
            mimeType = "video/mp4",
        )
        assertEquals(
            YoutubeDynamicRange.HDR10,
            av1PqRange,
        )
    }

    @Test
    fun parsesSignatureCipherTracksAndPrioritizesVisionOsBeforeTvSamsungAndIos() {
        val visionOsCappedJson = """
            {
              "responseContext": {
                "visitorData": "Cgt123Visitor"
              },
              "videoDetails": { "videoId": "hdr4kvideo01" },
              "streamingData": {
                "adaptiveFormats": [
                  {
                    "itag": 335,
                    "url": "https://rr1.googlevideo.com/videoplayback?itag=335&source=visionos",
                    "mimeType": "video/webm; codecs=\"vp9.2\"",
                    "bitrate": 8000000,
                    "width": 1920,
                    "height": 1080,
                    "fps": 60,
                    "initRange": { "start": "0", "end": "500" },
                    "indexRange": { "start": "501", "end": "1000" },
                    "colorInfo": {
                      "primaries": "COLOR_PRIMARIES_BT2020",
                      "transferCharacteristics": "COLOR_TRANSFER_CHARACTERISTICS_SMPTEST2084",
                      "matrixCoefficients": "COLOR_MATRIX_COEFFICIENTS_BT2020_NCL"
                    }
                  }
                ]
              }
            }
        """.trimIndent()

        val cipher1080 = "s=ENCRYPTED1080&sp=sig&url=" +
            "https%3A%2F%2Frr1.googlevideo.com%2Fvideoplayback%3Fitag%3D335%26c%3DTVHTML5"
        val cipher4k = "s=ENCRYPTED4K&sp=sig&url=" +
            "https%3A%2F%2Frr1.googlevideo.com%2Fvideoplayback%3Fitag%3D337%26c%3DTVHTML5"

        val tvSamsungJson = """
            {
              "videoDetails": { "videoId": "hdr4kvideo01" },
              "streamingData": {
                "adaptiveFormats": [
                  {
                    "itag": 335,
                    "signatureCipher": "$cipher1080",
                    "mimeType": "video/webm; codecs=\"vp9.2\"",
                    "bitrate": 8000000,
                    "width": 1920,
                    "height": 1080,
                    "fps": 60,
                    "initRange": { "start": "0", "end": "500" },
                    "indexRange": { "start": "501", "end": "1000" }
                  },
                  {
                    "itag": 337,
                    "signatureCipher": "$cipher4k",
                    "mimeType": "video/webm; codecs=\"vp9.2\"",
                    "bitrate": 24000000,
                    "width": 3840,
                    "height": 2160,
                    "fps": 60,
                    "initRange": { "start": "0", "end": "700" },
                    "indexRange": { "start": "701", "end": "1400" },
                    "colorInfo": {
                      "primaries": "COLOR_PRIMARIES_BT2020",
                      "transferCharacteristics": "COLOR_TRANSFER_CHARACTERISTICS_SMPTEST2084",
                      "matrixCoefficients": "COLOR_MATRIX_COEFFICIENTS_BT2020_NCL"
                    }
                  }
                ]
              }
            }
        """.trimIndent()

        // Intentionally list TVHTML5 first to verify VISIONOS client priority sorting
        val responses = listOf(
            CapturedInnerTubeResponse(
                requestUrl = "https://www.youtube.com/youtubei/v1/player",
                cpn = "tvCpn",
                clientName = "TVHTML5",
                responseBody = tvSamsungJson,
            ),
            CapturedInnerTubeResponse(
                requestUrl = "https://youtubei.googleapis.com/youtubei/v1/player",
                cpn = "visCpn",
                clientName = "VISIONOS",
                responseBody = visionOsCappedJson,
            ),
        )

        assertEquals(
            "Cgt123Visitor",
            YoutubeInnerTubeParser.extractVisitorData(responses),
        )

        val rawTracks = YoutubeInnerTubeParser.parseVideoTracks(
            expectedVideoId = "hdr4kvideo01",
            responses = responses,
            urlFinalizer = { _, rawUrl, cpn ->
                if (cpn.isNullOrBlank()) rawUrl else "$rawUrl&cpn=$cpn"
            },
            signatureDeobfuscator = { _, encrypted -> "DEC_$encrypted" },
        )
        val merged = YoutubeInnerTubeParser.mergeVideoTracks(
            extractorTracks = emptyList(),
            rawTracks = rawTracks,
        )

        assertEquals(
            2,
            merged.size,
        )
        val hdr1080 = merged.first { it.itag == 335 }
        assertTrue(hdr1080.url.contains("source=visionos"))

        val hdr4k = merged.first { it.itag == 337 }
        assertEquals(
            2160,
            hdr4k.height,
        )
        assertEquals(
            YoutubeDynamicRange.HDR10,
            hdr4k.dynamicRange,
        )
        assertTrue(hdr4k.url.contains("sig=DEC_ENCRYPTED4K"))
        assertTrue(hdr4k.url.contains("cpn=tvCpn"))
        assertFalse(YoutubeInnerTubeParser.needsHighResHdrSupplement(merged))
        assertTrue(
            YoutubeInnerTubeParser.needsHighResHdrSupplement(
                listOf(hdr1080),
            ),
        )
    }
}
