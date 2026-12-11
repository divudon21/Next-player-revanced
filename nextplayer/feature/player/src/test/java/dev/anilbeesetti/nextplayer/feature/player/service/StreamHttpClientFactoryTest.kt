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
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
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
class StreamHttpClientFactoryTest {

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
}
