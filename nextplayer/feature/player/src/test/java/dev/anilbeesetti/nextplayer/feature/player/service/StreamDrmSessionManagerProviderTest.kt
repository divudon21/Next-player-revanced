package dev.anilbeesetti.nextplayer.feature.player.service

import androidx.media3.common.C
import androidx.media3.common.DrmInitData
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.drm.DrmSessionManager
import androidx.media3.extractor.mp4.PsshAtomUtil
import dev.anilbeesetti.nextplayer.core.model.ClearKeyParser
import dev.anilbeesetti.nextplayer.feature.player.utils.buildStreamMediaItem
import java.nio.ByteBuffer
import java.util.Base64
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [36],
    manifest = Config.NONE,
)
@UnstableApi
class StreamDrmSessionManagerProviderTest {

    @Test
    fun localClearKeyDefaultsToSingleSessionAndRespectsExplicitMultiSession() {
        val provider = StreamDrmSessionManagerProvider(
            httpDataSourceFactory = StreamHttpClientFactory.createHttpDataSourceFactory(
                emptyMap(),
            ),
        )
        val fiveKeyJson = fiveKeyPayloadJson()
        val singleSessionItem = buildStreamMediaItem(
            rawUri = "https://cdn.example.com/bpk-tv/ColorsHD_MOB/WDVLive/index.mpd" +
                "|drmScheme=clearkey&drmLicense=$fiveKeyJson",
        )
        val defaultManager = provider.get(singleSessionItem) as ClearKeyCompatDrmSessionManager
        assertFalse(extractDelegateMultiSession(defaultManager))

        val explicitMultiSessionItem = buildStreamMediaItem(
            rawUri = "https://cdn.example.com/bpk-tv/ColorsHD_MOB/WDVLive/index.mpd" +
                "|drmScheme=clearkey&drmLicense=$fiveKeyJson&drmmultisession=true",
        )
        val multiManager = provider.get(explicitMultiSessionItem) as ClearKeyCompatDrmSessionManager
        assertTrue(extractDelegateMultiSession(multiManager))
    }

    @Test
    fun broadpeakFiveKeyDashCanonicalizesManifestAndMoofFormatsIdentically() {
        val kids = listOf(
            UUID.fromString("e5cfe10d-95d3-5ec1-960c-f440cd9bff82"),
            UUID.fromString("61f0921e-064f-5964-9990-01fcd44db2eb"),
            UUID.fromString("bd0d1bb3-3c5d-5c85-be38-d52e991cb828"),
            UUID.fromString("9367f9b3-4e74-52b1-a4d8-71c5309e4d3d"),
            UUID.fromString("55f65668-c6f1-53d8-9183-aed5c6c253cc"),
        )
        val encoder = Base64.getUrlEncoder().withoutPadding()
        val jwk = buildString {
            append("""{"keys":[""")
            kids.forEachIndexed { index, kid ->
                if (index > 0) append(',')
                val kidBytes = ByteBuffer.allocate(16)
                    .putLong(kid.mostSignificantBits)
                    .putLong(kid.leastSignificantBits)
                    .array()
                val keyBytes = ByteArray(16) { (index * 17 + it).toByte() }
                append(
                    """{"kty":"oct","kid":"${encoder.encodeToString(kidBytes)}",""" +
                        """"k":"${encoder.encodeToString(keyBytes)}"}""",
                )
            }
            append("""],"type":"temporary"}""")
        }
        val clearKeyJson = ClearKeyParser.parse(jwk)!!.jwkJson
        val manager = ClearKeyCompatDrmSessionManager(
            delegate = DrmSessionManager.DRM_UNSUPPORTED,
            clearKeyJson = clearKeyJson,
            hasRemoteLicense = false,
        )

        val manifestVideoFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H264)
            .setDrmInitData(
                DrmInitData(
                    C.CENC_TYPE_cenc,
                    DrmInitData.SchemeData(
                        C.COMMON_PSSH_UUID,
                        MimeTypes.VIDEO_MP4,
                        PsshAtomUtil.buildPsshAtom(
                            C.COMMON_PSSH_UUID,
                            arrayOf(kids[0]),
                            null,
                        ),
                    ),
                    DrmInitData.SchemeData(
                        C.WIDEVINE_UUID,
                        MimeTypes.VIDEO_MP4,
                        PsshAtomUtil.buildPsshAtom(
                            C.WIDEVINE_UUID,
                            byteArrayOf(
                                1,
                                2,
                                3,
                            ),
                        ),
                    ),
                    DrmInitData.SchemeData(
                        C.PLAYREADY_UUID,
                        MimeTypes.VIDEO_MP4,
                        PsshAtomUtil.buildPsshAtom(
                            C.PLAYREADY_UUID,
                            byteArrayOf(
                                4,
                                5,
                            ),
                        ),
                    ),
                ),
            )
            .build()

        val manifestAudioFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_AAC)
            .setDrmInitData(
                DrmInitData(
                    C.CENC_TYPE_cenc,
                    DrmInitData.SchemeData(
                        C.COMMON_PSSH_UUID,
                        MimeTypes.VIDEO_MP4,
                        PsshAtomUtil.buildPsshAtom(
                            C.COMMON_PSSH_UUID,
                            arrayOf(kids[1]),
                            null,
                        ),
                    ),
                    DrmInitData.SchemeData(
                        C.CLEARKEY_UUID,
                        MimeTypes.VIDEO_MP4,
                        null,
                    ),
                ),
            )
            .build()

        val moofRotatedFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H264)
            .setDrmInitData(
                DrmInitData(
                    C.CENC_TYPE_cenc,
                    DrmInitData.SchemeData(
                        C.WIDEVINE_UUID,
                        MimeTypes.VIDEO_MP4,
                        PsshAtomUtil.buildPsshAtom(
                            C.WIDEVINE_UUID,
                            arrayOf(kids[3]),
                            byteArrayOf(9),
                        ),
                    ),
                ),
            )
            .build()

        val patchedVideo = manager.withClearKeySchemeDataIfNeeded(manifestVideoFormat)
        val patchedAudio = manager.withClearKeySchemeDataIfNeeded(manifestAudioFormat)
        val patchedMoof = manager.withClearKeySchemeDataIfNeeded(moofRotatedFormat)

        assertEquals(
            patchedVideo.drmInitData,
            patchedAudio.drmInitData,
        )
        assertEquals(
            patchedVideo.drmInitData,
            patchedMoof.drmInitData,
        )
        val initData = patchedVideo.drmInitData!!
        assertEquals(
            1,
            initData.schemeDataCount,
        )
        assertEquals(
            C.COMMON_PSSH_UUID,
            initData.get(0).uuid,
        )
        val parsedKids = PsshAtomUtil.parsePsshAtom(initData.get(0).data!!)!!.keyIds!!.toList()
        assertEquals(
            kids,
            parsedKids,
        )
    }

    @Test
    fun remoteClearKeyReplacesNullOrEmptySchemeDataAndPreservesLicenseUrl() {
        val kid = UUID.fromString("12345678-1234-5678-1234-567812345678")
        val manager = ClearKeyCompatDrmSessionManager(
            delegate = DrmSessionManager.DRM_UNSUPPORTED,
            clearKeyJson = null,
            hasRemoteLicense = true,
        )
        val brokenFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H264)
            .setDrmInitData(
                DrmInitData(
                    C.CENC_TYPE_cenc,
                    DrmInitData.SchemeData(
                        C.CLEARKEY_UUID,
                        "https://license.example.com/clearkey",
                        MimeTypes.VIDEO_MP4,
                        null,
                    ),
                    DrmInitData.SchemeData(
                        C.COMMON_PSSH_UUID,
                        MimeTypes.VIDEO_MP4,
                        PsshAtomUtil.buildPsshAtom(
                            C.COMMON_PSSH_UUID,
                            emptyArray(),
                            null,
                        ),
                    ),
                    DrmInitData.SchemeData(
                        C.WIDEVINE_UUID,
                        MimeTypes.VIDEO_MP4,
                        PsshAtomUtil.buildPsshAtom(
                            C.WIDEVINE_UUID,
                            arrayOf(kid),
                            null,
                        ),
                    ),
                ),
            )
            .build()

        val patched = manager.withClearKeySchemeDataIfNeeded(brokenFormat)
        val schemes = (0 until patched.drmInitData!!.schemeDataCount).map {
            patched.drmInitData!!.get(it)
        }
        val common = schemes.firstOrNull { it.matches(C.COMMON_PSSH_UUID) }
        assertNotNull(common)
        assertEquals(
            "https://license.example.com/clearkey",
            common!!.licenseServerUrl,
        )
        assertEquals(
            listOf(kid),
            PsshAtomUtil.parsePsshAtom(common.data!!)!!.keyIds!!.toList(),
        )
        assertTrue(
            schemes.none { it.data == null },
        )
    }

    @Test
    fun localClearKeyInjectsDrmInitDataForVideoAndAudioWithoutContentProtectionAndSkipsText() {
        val kidHex = "00112233445566778899aabbccddeeff"
        val keyHex = "ffeeddccbbaa99887766554433221100"
        val clearKeyJson = ClearKeyParser.parse("$kidHex:$keyHex")!!.jwkJson
        val manager = ClearKeyCompatDrmSessionManager(
            delegate = DrmSessionManager.DRM_UNSUPPORTED,
            clearKeyJson = clearKeyJson,
            hasRemoteLicense = false,
        )

        val videoFormat = Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H264).build()
        val audioFormat = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AAC).build()
        val textFormat = Format.Builder().setSampleMimeType(MimeTypes.TEXT_VTT).build()

        val patchedVideo = manager.withClearKeySchemeDataIfNeeded(videoFormat)
        val patchedAudio = manager.withClearKeySchemeDataIfNeeded(audioFormat)
        val untouchedText = manager.withClearKeySchemeDataIfNeeded(textFormat)

        assertNotNull(patchedVideo.drmInitData)
        assertEquals(
            patchedVideo.drmInitData,
            patchedAudio.drmInitData,
        )
        assertNull(untouchedText.drmInitData)
    }

    @Test
    fun standardBase64KidsInClearKeyJsonAreExtractedProperly() {
        val stdBase64Json =
            """{"keys":[{"kty":"oct","kid":"ABEiM0RVZneImaq7zN3u/w==",""" +
                """"k":"/+7dzLuqmYh3ZlVEMyIRAA=="}],"type":"temporary"}"""
        val manager = ClearKeyCompatDrmSessionManager(
            delegate = DrmSessionManager.DRM_UNSUPPORTED,
            clearKeyJson = stdBase64Json,
            hasRemoteLicense = false,
        )
        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H264)
            .setDrmInitData(
                DrmInitData(
                    C.CENC_TYPE_cenc,
                    DrmInitData.SchemeData(
                        C.WIDEVINE_UUID,
                        MimeTypes.VIDEO_MP4,
                        PsshAtomUtil.buildPsshAtom(
                            C.WIDEVINE_UUID,
                            byteArrayOf(1),
                        ),
                    ),
                ),
            )
            .build()

        val patched = manager.withClearKeySchemeDataIfNeeded(format)
        val common = patched.drmInitData!!.get(0)
        val parsedKids = PsshAtomUtil.parsePsshAtom(common.data!!)!!.keyIds!!.toList()
        assertEquals(
            listOf(UUID.fromString("00112233-4455-6677-8899-aabbccddeeff")),
            parsedKids,
        )
    }

    private fun extractDelegateMultiSession(wrapper: ClearKeyCompatDrmSessionManager): Boolean {
        val delegate = ClearKeyCompatDrmSessionManager::class.java
            .getDeclaredField("delegate")
            .apply { isAccessible = true }
            .get(wrapper) as DefaultDrmSessionManager
        return DefaultDrmSessionManager::class.java
            .getDeclaredField("multiSession")
            .apply { isAccessible = true }
            .getBoolean(delegate)
    }

    private fun fiveKeyPayloadJson(): String =
        """{"keys":[{"kty":"oct","kid":"5c_eDZXTXsGWDPRAzZv_gg","k":"0Id402oljzyAbHzCBcPY_Q"},""" +
            """{"kty":"oct","kid":"YfCSHgZPWWSZkAH81E2y6w","k":"B0-PgG5RDFTXZojiAsU0pw"},""" +
            """{"kty":"oct","kid":"vQ0bszxdXIW-ONUumRy4KA","k":"8XcsUqg2etOmkxYOuxm8pg"},""" +
            """{"kty":"oct","kid":"k2f5s050UrGk2HHFMJ5NPQ","k":"sWoo_hBn3u2ZChcS9zKWkw"},""" +
            """{"kty":"oct","kid":"VfZWaMbxU9iRg67VxsJTzA","k":"82kili7DEgqNm81yMI0bhA"}],""" +
            """"type":"temporary"}"""
}
