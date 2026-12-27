package dev.anilbeesetti.nextplayer.feature.player.service

import android.content.Intent
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.DrmInitData
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.drm.DrmSessionManager
import androidx.media3.exoplayer.drm.ExoMediaDrm
import androidx.media3.exoplayer.drm.MediaDrmCallbackException
import androidx.media3.extractor.mp4.PsshAtomUtil
import dev.anilbeesetti.nextplayer.core.model.ClearKeyParser
import dev.anilbeesetti.nextplayer.core.model.HttpHeaderSanitizer
import dev.anilbeesetti.nextplayer.core.model.PlaylistItemRecord
import dev.anilbeesetti.nextplayer.core.model.PlaylistRecord
import dev.anilbeesetti.nextplayer.core.model.PlaylistType
import dev.anilbeesetti.nextplayer.feature.player.utils.PlayerApi
import dev.anilbeesetti.nextplayer.feature.player.utils.apiHeaders
import dev.anilbeesetti.nextplayer.feature.player.utils.buildStreamMediaItem
import dev.anilbeesetti.nextplayer.feature.player.utils.clearKeyPayloadJson
import dev.anilbeesetti.nextplayer.feature.player.utils.toMediaQueue
import dev.anilbeesetti.nextplayer.feature.player.utils.withRestoredStreamConfiguration
import java.util.UUID
import okhttp3.Protocol
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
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
class StreamHttpClientFactoryTest {

    @Test
    fun baseClientUsesHttp11ProtocolByDefault() {
        assertEquals(
            listOf(Protocol.HTTP_1_1),
            StreamHttpClientFactory.configuredProtocols(),
        )
    }

    @Test
    fun okHttpSourceSendsSingleUserAgentAndPersistsSetCookieAcrossRedirectsAndRequests() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                MockResponse()
                    .setResponseCode(302)
                    .addHeader(
                        "Set-Cookie",
                        "__hdnea__=newtoken; Path=/",
                    )
                    .addHeader(
                        "Set-Cookie",
                        "edge=mumbai; Path=/",
                    )
                    .addHeader(
                        "Location",
                        "/live/master.mpd",
                    ),
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("manifest-body"),
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("license-response"),
            )

            val factory = StreamHttpClientFactory.createHttpDataSourceFactory(
                headers = mapOf(
                    "user-agent" to "plaYtv/7.1.3",
                    "Cookie" to "__hdnea__=oldtoken; client=android",
                    "Referer" to "https://www.jiotv.com/",
                    "Origin" to "https://www.jiotv.com",
                    "X-Channel-Id" to "144",
                ),
            )

            val manifestSource = factory.createDataSource()
            manifestSource.open(DataSpec(server.url("/redirect").toString().toUri()))
            manifestSource.close()

            val licenseSource = factory.createDataSource()
            licenseSource.open(
                DataSpec.Builder()
                    .setUri(server.url("/license").toString())
                    .setHttpMethod(DataSpec.HTTP_METHOD_POST)
                    .setHttpBody("challenge".toByteArray())
                    .setHttpRequestHeaders(mapOf("Authorization" to "Bearer secret"))
                    .build(),
            )
            licenseSource.close()

            val hop1 = server.takeRequest()
            assertEquals(
                listOf("plaYtv/7.1.3"),
                hop1.headers.values("User-Agent"),
            )
            assertEquals(
                "http/1.1",
                hop1.requestLine.substringAfterLast(' ').lowercase(),
            )
            assertEquals(
                "https://www.jiotv.com/",
                hop1.getHeader("Referer"),
            )
            assertEquals(
                "https://www.jiotv.com",
                hop1.getHeader("Origin"),
            )
            assertEquals(
                "144",
                hop1.getHeader("X-Channel-Id"),
            )

            val hop2 = server.takeRequest()
            assertEquals(
                listOf("plaYtv/7.1.3"),
                hop2.headers.values("User-Agent"),
            )
            val hop2Cookie = hop2.getHeader("Cookie").orEmpty()
            val mergedMap = HttpHeaderSanitizer.mergeCookieHeaders(hop2Cookie)
            assertNotNull(mergedMap)
            assertTrue(hop2Cookie.contains("__hdnea__=newtoken"))
            assertTrue(hop2Cookie.contains("client=android"))
            assertTrue(hop2Cookie.contains("edge=mumbai"))

            val licenseReq = server.takeRequest()
            assertEquals(
                "POST",
                licenseReq.method,
            )
            assertEquals(
                "Bearer secret",
                licenseReq.getHeader("Authorization"),
            )
            val licenseCookie = licenseReq.getHeader("Cookie").orEmpty()
            assertTrue(licenseCookie.contains("__hdnea__=newtoken"))
            assertTrue(licenseCookie.contains("edge=mumbai"))
            assertTrue(licenseCookie.contains("client=android"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun pipeStreamBuildsAndRestoresDrmAndHeadersAcrossMediaSessionBundling() {
        val rawUri = "https://cdn.example.com/live/ch1.mpd" +
            "|User-Agent=plaYtv/7.1.3" +
            "&Cookie=__hdnea__=st=1~exp=2" +
            "&drmScheme=clearkey" +
            "&drmLicense=00112233445566778899aabbccddeeff:ffeeddccbbaa99887766554433221100" +
            "&manifestType=mpd"

        val built = PlayerApi(
            Intent(
                Intent.ACTION_VIEW,
                rawUri.toUri(),
            ),
        ).createMediaItems(
            playlist = listOf(rawUri),
            selectedIndex = 0,
            subtitles = emptyList(),
        ).single()

        assertEquals(
            "https://cdn.example.com/live/ch1.mpd",
            built.localConfiguration!!.uri.toString(),
        )
        assertEquals(
            rawUri,
            built.mediaId,
        )
        assertEquals(
            MimeTypes.APPLICATION_MPD,
            built.localConfiguration!!.mimeType,
        )
        assertEquals(
            C.CLEARKEY_UUID,
            built.localConfiguration!!.drmConfiguration!!.scheme,
        )
        assertEquals(
            mapOf(
                "User-Agent" to "plaYtv/7.1.3",
                "Cookie" to "__hdnea__=st=1~exp=2",
            ),
            built.apiHeaders,
        )
        assertNotNull(built.clearKeyPayloadJson)

        val strippedOverIpc = MediaItem.fromBundle(
            built.toBundle(0),
            0,
        )
        assertNull(strippedOverIpc.localConfiguration)

        val restored = strippedOverIpc.withRestoredStreamConfiguration()
        assertEquals(
            "https://cdn.example.com/live/ch1.mpd",
            restored.localConfiguration!!.uri.toString(),
        )
        assertEquals(
            MimeTypes.APPLICATION_MPD,
            restored.localConfiguration!!.mimeType,
        )
        assertEquals(
            C.CLEARKEY_UUID,
            restored.localConfiguration!!.drmConfiguration!!.scheme,
        )
        assertNotNull(restored.clearKeyPayloadJson)
    }

    @Test
    fun playlistQueueBuildsStreamDrmConfigurationAndPreservesRawMediaId() {
        val rawUri = "https://cdn.example.com/wv.mpd" +
            "|User-Agent=TestUA&drmScheme=widevine&drmLicense=https://lic.example.com/wv"
        val encodedUri = buildStreamMediaItem(rawUri = rawUri).mediaId
        val record = PlaylistRecord(
            id = 7L,
            name = "Live TV",
            type = PlaylistType.M3U_URL,
            source = "https://example.com/list.m3u",
            items = listOf(
                PlaylistItemRecord(
                    position = 0,
                    uri = encodedUri,
                    title = "Channel 1",
                ),
            ),
            lastRefreshedAt = null,
        )

        val queue = record.toMediaQueue(selectedUri = encodedUri)!!
        val item = queue.mediaItems.single()
        assertEquals(
            "https://cdn.example.com/wv.mpd",
            item.localConfiguration!!.uri.toString(),
        )
        assertEquals(
            encodedUri,
            item.mediaId,
        )
        assertEquals(
            C.WIDEVINE_UUID,
            item.localConfiguration!!.drmConfiguration!!.scheme,
        )
        assertEquals(
            "https://lic.example.com/wv",
            item.localConfiguration!!.drmConfiguration!!.licenseUri.toString(),
        )
    }

    @Test
    fun autoManifestDrmManagerSkipsClearContentAndDetectsEncryptedSchemesLazily() {
        val manager = AutoManifestDrmSessionManager(
            licenseDataSourceFactory = StreamHttpClientFactory.createHttpDataSourceFactory(
                emptyMap(),
            ),
            supportedSchemeChecker = { it == C.WIDEVINE_UUID },
        )

        val clearFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H264)
            .build()
        assertEquals(
            C.CRYPTO_TYPE_NONE,
            manager.getCryptoType(clearFormat),
        )
        assertNull(
            manager.acquireSession(
                null,
                clearFormat,
            ),
        )

        val widevineFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H264)
            .setDrmInitData(
                DrmInitData(
                    DrmInitData.SchemeData(
                        C.WIDEVINE_UUID,
                        MimeTypes.VIDEO_MP4,
                        byteArrayOf(
                            1,
                            2,
                            3,
                        ),
                    ),
                ),
            )
            .build()
        assertEquals(
            C.CRYPTO_TYPE_FRAMEWORK,
            manager.getCryptoType(widevineFormat),
        )
    }

    @Test
    fun autoManifestDrmManagerPrefersSchemeWithExplicitLicenseUrl() {
        val manager = AutoManifestDrmSessionManager(
            licenseDataSourceFactory = StreamHttpClientFactory.createHttpDataSourceFactory(
                emptyMap(),
            ),
            supportedSchemeChecker = { it == C.WIDEVINE_UUID || it == C.CLEARKEY_UUID },
        )
        val initData = DrmInitData(
            DrmInitData.SchemeData(
                C.WIDEVINE_UUID,
                MimeTypes.VIDEO_MP4,
                byteArrayOf(
                    1,
                    2,
                    3,
                ),
            ),
            DrmInitData.SchemeData(
                C.CLEARKEY_UUID,
                "https://keys.example.com/clearkey",
                MimeTypes.VIDEO_MP4,
                null,
            ),
        )

        assertEquals(
            C.CLEARKEY_UUID,
            manager.selectSupportedUuid(initData),
        )
    }

    @Test
    fun clearKeyCompatSynthesizesCommonPsshWhenDefaultKidIsMissing() {
        val kid = UUID.fromString("00112233-4455-6677-8899-aabbccddeeff")
        val widevinePsshWithKid = PsshAtomUtil.buildPsshAtom(
            C.WIDEVINE_UUID,
            arrayOf(kid),
            byteArrayOf(
                1,
                2,
            ),
        )
        val wrapper = ClearKeyCompatDrmSessionManager(
            delegate = DrmSessionManager.DRM_UNSUPPORTED,
            clearKeyJson = ClearKeyParser.parse(
                "11111111222233334444555566667777:888888889999aaaabbbbccccddddeeee",
            )!!.jwkJson,
            hasRemoteLicense = false,
        )
        val formatWithoutCommonPssh = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H264)
            .setDrmInitData(
                DrmInitData(
                    "cenc",
                    DrmInitData.SchemeData(
                        C.WIDEVINE_UUID,
                        MimeTypes.VIDEO_MP4,
                        widevinePsshWithKid,
                    ),
                ),
            )
            .build()

        val patched = wrapper.withClearKeySchemeDataIfNeeded(formatWithoutCommonPssh)
        val drmInitData = patched.drmInitData!!
        val addedCommon = (0 until drmInitData.schemeDataCount)
            .map { drmInitData.get(it) }
            .firstOrNull { it.matches(C.COMMON_PSSH_UUID) }

        assertNotNull(addedCommon)
        val parsedCommon = PsshAtomUtil.parsePsshAtom(addedCommon!!.data!!)!!
        assertEquals(
            listOf(kid),
            parsedCommon.keyIds!!.toList(),
        )
    }

    @Test
    fun resilientClearKeyCallbackNormalizesPostAndFallsBackToGetOn405() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(405))
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        "{\"00112233445566778899aabbccddeeff\":" +
                            "\"ffeeddccbbaa99887766554433221100\"}",
                    ),
            )

            val licenseUrl = server.url("/key.php?id=123").toString()
            val callback = ResilientClearKeyMediaDrmCallback(
                defaultLicenseUrl = licenseUrl,
                forceDefaultLicenseUrl = true,
                dataSourceFactory = StreamHttpClientFactory.createHttpDataSourceFactory(
                    headers = mapOf(
                        "User-Agent" to "Denver1769",
                        "Cookie" to "token=ok",
                    ),
                ),
                initialProperties = mapOf("X-Key" to "1"),
            )

            val response = callback.executeKeyRequest(
                C.CLEARKEY_UUID,
                ExoMediaDrm.KeyRequest(
                    "{\"kids\":[\"ABEiM0RVZneImaq7zN3u_w\"]}".toByteArray(),
                    licenseUrl,
                ),
            )
            val body = String(
                response.data,
                Charsets.UTF_8,
            )
            assertTrue(body.contains("\"kty\":\"oct\""))
            assertFalse(body.contains('='))

            val postReq = server.takeRequest()
            assertEquals(
                "POST",
                postReq.method,
            )
            val getReq = server.takeRequest()
            assertEquals(
                "GET",
                getReq.method,
            )
            assertEquals(
                "Denver1769",
                getReq.getHeader("User-Agent"),
            )
            assertEquals(
                "token=ok",
                getReq.getHeader("Cookie"),
            )
            assertEquals(
                "1",
                getReq.getHeader("X-Key"),
            )
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun resilientClearKeyCallbackThrowsMediaDrmCallbackExceptionWhenAllMethodsFail() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(500))
            server.enqueue(MockResponse().setResponseCode(403))

            val licenseUrl = server.url("/denied").toString()
            val callback = ResilientClearKeyMediaDrmCallback(
                defaultLicenseUrl = licenseUrl,
                forceDefaultLicenseUrl = true,
                dataSourceFactory = StreamHttpClientFactory.createHttpDataSourceFactory(
                    emptyMap(),
                ),
            )

            assertThrows(MediaDrmCallbackException::class.java) {
                callback.executeKeyRequest(
                    C.CLEARKEY_UUID,
                    ExoMediaDrm.KeyRequest(
                        "{}".toByteArray(),
                        licenseUrl,
                    ),
                )
            }
        } finally {
            server.shutdown()
        }
    }
}
