package dev.anilbeesetti.nextplayer.core.data.playlist

import android.content.Context
import android.net.Uri
import com.sun.net.httpserver.HttpServer
import dev.anilbeesetti.nextplayer.core.model.M3UPlaylistItem
import java.net.InetSocketAddress
import java.net.URI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class M3UParserTest {

    private lateinit var context: Context
    private lateinit var parser: M3UParser

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        parser = M3UParser(
            context = context,
            Dispatchers.Unconfined,
        )
    }

    @Test
    fun parsesBomCrLfPlaylistNameAndExtendedMetadata() {
        val result = parser.parseContent(
            content = "\uFEFF#EXTM3U\r\n" +
                "#PLAYLIST:World News\r\n" +
                "#EXTINF:+42 TVG-NAME='Fallback' tvg-logo=\"logos/news.png\" " +
                "GROUP-TITLE=\"News, World\",Visible title\r\n" +
                "streams/channel.ts\r\n",
            source = remoteSource(),
        ).getOrThrow()

        assertEquals(
            "World News",
            result.playlistName,
        )
        assertEquals(
            1,
            result.items.size,
        )
        assertEquals(
            "https://example.com/lists/streams/channel.ts",
            result.items.single().uri,
        )
        assertEquals(
            "Visible title",
            result.items.single().title,
        )
        assertEquals(
            "https://example.com/lists/logos/news.png",
            result.items.single().tvgLogo,
        )
        assertEquals(
            42,
            result.items.single().duration,
        )
        assertEquals(
            "News, World",
            result.items.single().groupTitle,
        )
    }

    @Test
    fun appliesTitleArtworkAndDurationFallbacks() {
        val result = parser.parseContent(
            content = """
                #EXTM3U
                #EXTINF:not-a-number tvg-name="Named" logo='https://img.example/one.png',
                https://media.example/first.ts
                #EXTINF:999999999999999999999,
                #EXTIMG:https://img.example/two.png
                https://media.example/my_second-video.mp4
            """.trimIndent(),
            source = remoteSource(),
        ).getOrThrow()

        assertEquals(
            "Named",
            result.items[0].title,
        )
        assertEquals(
            "https://img.example/one.png",
            result.items[0].tvgLogo,
        )
        assertEquals(
            M3UPlaylistItem.UNKNOWN_DURATION,
            result.items[0].duration,
        )
        assertEquals(
            "my second video",
            result.items[1].title,
        )
        assertEquals(
            "https://img.example/two.png",
            result.items[1].tvgLogo,
        )
        assertEquals(
            M3UPlaylistItem.UNKNOWN_DURATION,
            result.items[1].duration,
        )
    }

    @Test
    fun acceptsSupportedAbsoluteSchemesAndDropsInvalidArtwork() {
        val result = parser.parseContent(
            content = """
                #EXTM3U
                #EXTINF:-1 tvg-logo="rtsp://example.com/logo",Stream
                rtsp://example.com/live
                https://example.com/video
                content://provider/videos/1
                file:///storage/emulated/0/video.mp4
                ftp://example.com/not-supported
            """.trimIndent(),
            source = documentSource(),
        ).getOrThrow()

        assertEquals(
            listOf(
                "rtsp://example.com/live",
                "https://example.com/video",
                "content://provider/videos/1",
                "file:///storage/emulated/0/video.mp4",
            ),
            result.items.map { it.uri },
        )
        assertNull(result.items.first().tvgLogo)
    }

    @Test
    fun resolvesFileEntriesButRejectsTraversalAndContentRelativeEntries() {
        val fileResult = parser.parseContent(
            content = "video.mp4\n../outside.mp4",
            source = M3USource.Document(
                uri = Uri.parse("file:///tmp/playlists/list.m3u"),
                fallbackName = "list.m3u",
            ),
        ).getOrThrow()
        val contentResult = parser.parseContent(
            content = "relative.mp4\nhttps://example.com/absolute.mp4",
            source = documentSource(),
        ).getOrThrow()

        assertEquals(
            listOf(element = "file:/tmp/playlists/video.mp4"),
            fileResult.items.map { it.uri },
        )
        assertEquals(
            listOf(element = "https://example.com/absolute.mp4"),
            contentResult.items.map { it.uri },
        )
    }

    @Test
    fun deduplicatesResolvedUrisAndKeepsFirstMetadata() {
        val result = parser.parseContent(
            content = """
                #EXTINF:1,First
                https://example.com/video.mp4
                #EXTINF:2,Second
                https://example.com/video.mp4
            """.trimIndent(),
            source = remoteSource(),
        ).getOrThrow()

        assertEquals(
            1,
            result.items.size,
        )
        assertEquals(
            "First",
            result.items.single().title,
        )
        assertEquals(
            1,
            result.items.single().duration,
        )
    }

    @Test
    fun derivesDecodedSourceName() {
        val result = parser.parseContent(
            content = "https://example.com/video.mp4",
            source = M3USource.Remote(
                uri = URI("https://example.com/My%20_Favorites-list.M3U8"),
                fallbackName = "My%20_Favorites-list.M3U8",
            ),
        ).getOrThrow()

        assertEquals(
            "My  Favorites list",
            result.playlistName,
        )
    }

    @Test
    fun rejectsHlsManifestAndAllInvalidSources() {
        val hls = parser.parseContent(
            content = "#EXTM3U\n#ext-x-targetduration:10\nsegment.ts",
            source = remoteSource(),
        )
        val invalid = parser.parseContent(
            content = "#EXTM3U\nftp://example.com/video\nrelative.ts",
            source = documentSource(),
        )

        assertTrue(hls.isFailure)
        assertTrue(invalid.isFailure)
    }

    @Test
    fun allowsHlsUrlAsCatalogItem() {
        val result = parser.parseContent(
            content = "#EXTM3U\nhttps://example.com/live/master.m3u8",
            source = remoteSource(),
        )

        assertTrue(result.isSuccess)
        assertEquals(
            "https://example.com/live/master.m3u8",
            result.getOrThrow().items.single().uri,
        )
    }

    @Test
    fun parsesMoreThanTwentyThousandEntriesWithoutLimit() {
        val content = buildString {
            appendLine(value = "#EXTM3U")
            repeat(times = 20_001) { index ->
                appendLine(value = "https://example.com/video/$index")
            }
        }

        val result = parser.parseContent(
            content = content,
            source = remoteSource(),
        ).getOrThrow()

        assertEquals(
            20_001,
            result.items.size,
        )
    }

    @Test
    fun readsHttpUrlAndUsesSourceNameFallback() {
        val server = HttpServer.create(
            InetSocketAddress(0),
            0,
        )
        server.createContext("/My_List.m3u") { exchange ->
            val body = "https://media.example/live".encodeToByteArray()
            exchange.sendResponseHeaders(
                200,
                body.size.toLong(),
            )
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val result = runBlocking {
                parser.parseUrl(url = "http://127.0.0.1:${server.address.port}/My_List.m3u")
            }.getOrThrow()

            assertEquals(
                "My List",
                result.playlistName,
            )
            assertEquals(
                "https://media.example/live",
                result.items.single().uri,
            )
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun readsAbsoluteFileUri() {
        val file = kotlin.io.path.createTempFile(suffix = ".m3u").toFile()
        try {
            file.writeText(text = "#PLAYLIST:File channels\nhttps://media.example/live")

            val result = runBlocking { parser.parseUri(Uri.fromFile(file)) }.getOrThrow()

            assertEquals(
                "File channels",
                result.playlistName,
            )
            assertEquals(
                "https://media.example/live",
                result.items.single().uri,
            )
        } finally {
            file.delete()
        }
    }

    @Test
    fun cancellationIsNotConvertedToResultFailure() {
        val cancelledJob = Job().apply { cancel() }

        assertThrows(CancellationException::class.java) {
            runBlocking {
                withContext(context = cancelledJob) {
                    parser.parseUri(Uri.parse("content://provider/list.m3u"))
                }
            }
        }
    }

    @Test
    fun parsesKodiPropExtVlcOptExtHttpAndInlinePipeOptions() {
        val kodiClearKey = "#KODIPROP:inputstream.adaptive.license_key=" +
            "00112233445566778899aabbccddeeff:ffeeddccbbaa99887766554433221100"
        val kodiWidevine = "#KODIPROP:inputstream.adaptive.license_key=" +
            "https://license.example.com/wv|Authorization=Bearer xyz|R{SSM}|"
        val playlistBody = listOf(
            "#EXTM3U",
            "#EXTINF:-1,Jio Channel ClearKey",
            "#KODIPROP:inputstream.adaptive.license_type=clearkey",
            kodiClearKey,
            "#KODIPROP:inputstream.adaptive.manifest_type=mpd",
            "#EXTVLCOPT:http-user-agent=plaYtv/7.1.3",
            "#EXTVLCOPT:http-referrer=https://www.jiotv.com/",
            "#EXTHTTP:{\"cookie\":\"__hdnea__=st=1~exp=2~hmac=3\"," +
                "\"origin\":\"https://www.jiotv.com\"}",
            "https://cdn.example.com/live/ch1.mpd|X-Custom=abc",
            "",
            "#KODIPROP:inputstream.adaptive.license_type=com.widevine.alpha",
            kodiWidevine,
            "#EXTINF:-1,Widevine Before ExtInf",
            "https://cdn.example.com/live/ch2.mpd",
        ).joinToString(separator = "\n")
        val result = parser.parseContent(
            content = playlistBody,
            source = remoteSource(),
        ).getOrThrow()

        assertEquals(
            2,
            result.items.size,
        )

        val clearKeySpec = dev.anilbeesetti.nextplayer.core.model.StreamUriParser.parse(
            result.items[0].uri,
        )
        assertEquals(
            "https://cdn.example.com/live/ch1.mpd",
            clearKeySpec.streamUri,
        )
        assertEquals(
            "plaYtv/7.1.3",
            clearKeySpec.headers["User-Agent"],
        )
        assertEquals(
            "https://www.jiotv.com/",
            clearKeySpec.headers["Referer"],
        )
        assertEquals(
            "https://www.jiotv.com",
            clearKeySpec.headers["Origin"],
        )
        assertEquals(
            "__hdnea__=st=1~exp=2~hmac=3",
            clearKeySpec.headers["Cookie"],
        )
        assertEquals(
            "abc",
            clearKeySpec.headers["X-Custom"],
        )
        assertEquals(
            dev.anilbeesetti.nextplayer.core.model.StreamDrmScheme.CLEARKEY,
            clearKeySpec.drmScheme,
        )
        assertEquals(
            dev.anilbeesetti.nextplayer.core.model.StreamManifestType.DASH,
            clearKeySpec.manifestType,
        )
        assertEquals(
            1,
            clearKeySpec.clearKeyCount,
        )

        val widevineSpec = dev.anilbeesetti.nextplayer.core.model.StreamUriParser.parse(
            result.items[1].uri,
        )
        assertEquals(
            "https://cdn.example.com/live/ch2.mpd",
            widevineSpec.streamUri,
        )
        assertEquals(
            dev.anilbeesetti.nextplayer.core.model.StreamDrmScheme.WIDEVINE,
            widevineSpec.drmScheme,
        )
        assertEquals(
            "https://license.example.com/wv",
            widevineSpec.drmLicenseUri,
        )
        assertEquals(
            mapOf("Authorization" to "Bearer xyz"),
            widevineSpec.drmLicenseHeaders,
        )
    }

    @Test
    fun parseUrlForwardsHeadersAndCookiesAcrossRedirects() {
        val server = HttpServer.create(
            InetSocketAddress(0),
            0,
        )
        server.createContext("/redirect.m3u") { exchange ->
            assertEquals(
                "CustomAgent/2.0",
                exchange.requestHeaders.getFirst("User-Agent"),
            )
            exchange.responseHeaders.add(
                "Set-Cookie",
                "session=ok; Path=/",
            )
            exchange.responseHeaders.add(
                "Location",
                "/final.m3u",
            )
            exchange.sendResponseHeaders(
                302,
                -1,
            )
        }
        server.createContext("/final.m3u") { exchange ->
            val cookie = exchange.requestHeaders.getFirst("Cookie")
            assertTrue(cookie!!.contains("seed=1"))
            assertTrue(cookie.contains("session=ok"))
            val body = "https://media.example/live.m3u8".encodeToByteArray()
            exchange.sendResponseHeaders(
                200,
                body.size.toLong(),
            )
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val result = runBlocking {
                parser.parseUrl(
                    url = "http://127.0.0.1:${server.address.port}/redirect.m3u" +
                        "|User-Agent=CustomAgent/2.0&Cookie=seed=1",
                )
            }.getOrThrow()

            assertEquals(
                "https://media.example/live.m3u8",
                result.items.single().uri,
            )
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun resetsPendingStateOnCommentedStreamAndBlankLicenseProps() {
        val playlist = listOf(
            "#EXTM3U user-agent=\"FallbackUA/1.0\"",
            "#EXTINF:-1 tvg-logo=\"https://img.example/My Logo.png\",Commented Stream",
            "#KODIPROP:inputstream.adaptive.license_type=clearkey",
            "#KODIPROP:inputstream.adaptive.license_key=00112233445566778899aabbccddeeff:" +
                "ffeeddccbbaa99887766554433221100",
            "#https://commented.example.com/disabled.mpd",
            "#EXTINF:-1 tvg-logo=\"https://img.example /Two.png\",Jio Direct",
            "#KODIPROP:inputstream.adaptive.license_type=",
            "#KODIPROP:inputstream.adaptive.license_key=",
            "https://jiotvmblive.cdn.jio.com/bpk-tv/Channel/WDVLive/index.mpd" +
                "%7Ccookie=__hdnea__=st=1~exp=2~hmac=abc&User-Agent=plaYtv/7.1.3",
            "",
            "#EXTINF:-1,Hotstar Preserves Hmac",
            "#KODIPROP:inpustream.adaptive.license_type=clearkey",
            "#KODIPROP:inpustream.adaptive.license_key=https://key.example.com/key.php?id=5",
            "#EXTVLCOPT:http-user-referer=https://www.hotstar.com/",
            "#EXTHTTP:{\"headers\":{\"X-Header\":\"hdr1\"}}",
            "https://live.example.com/hotstar.mpd" +
                "|Cookie=hdntl=exp=100~acl=%2f*~hmac=z9y8&Origin=https://www.hotstar.com",
            "",
            "#EXTM3U",
            "#EXTINF:-1,Legacy Drm Stream",
            "#KODIPROP:inputstream.adaptive.drm_legacy=com.widevine.alpha|https://lic.example/wv",
            "#KODIPROP:inputstream.adaptive.manifest_headers=X-Manifest=yes",
            "https://cdn.example.com/channel with spaces.m3u8?%7C" +
                "domain=example.com&Referer=https://site.test/",
        ).joinToString(separator = "\n")

        val result = parser.parseContent(
            content = playlist,
            source = remoteSource(),
        ).getOrThrow()

        assertEquals(
            3,
            result.items.size,
        )

        val jioItem = result.items[0]
        assertEquals(
            "Jio Direct",
            jioItem.title,
        )
        assertEquals(
            "https://img.example/Two.png",
            jioItem.tvgLogo,
        )
        val jioSpec = dev.anilbeesetti.nextplayer.core.model.StreamUriParser.parse(jioItem.uri)
        assertEquals(
            "https://jiotvmblive.cdn.jio.com/bpk-tv/Channel/WDVLive/index.mpd",
            jioSpec.streamUri,
        )
        assertNull(jioSpec.drmScheme)
        assertNull(jioSpec.clearKeyJson)
        assertEquals(
            "__hdnea__=st=1~exp=2~hmac=abc",
            jioSpec.headers["Cookie"],
        )
        assertEquals(
            "plaYtv/7.1.3",
            jioSpec.headers["User-Agent"],
        )

        val hotstarSpec = dev.anilbeesetti.nextplayer.core.model.StreamUriParser.parse(
            result.items[1].uri,
        )
        assertEquals(
            dev.anilbeesetti.nextplayer.core.model.StreamDrmScheme.CLEARKEY,
            hotstarSpec.drmScheme,
        )
        assertEquals(
            "https://key.example.com/key.php?id=5",
            hotstarSpec.drmLicenseUri,
        )
        assertEquals(
            "hdntl=exp=100~acl=%2f*~hmac=z9y8",
            hotstarSpec.headers["Cookie"],
        )
        assertEquals(
            "https://www.hotstar.com/",
            hotstarSpec.headers["Referer"],
        )
        assertEquals(
            "https://www.hotstar.com",
            hotstarSpec.headers["Origin"],
        )
        assertEquals(
            "hdr1",
            hotstarSpec.headers["X-Header"],
        )
        assertEquals(
            "FallbackUA/1.0",
            hotstarSpec.headers["User-Agent"],
        )

        val legacySpec = dev.anilbeesetti.nextplayer.core.model.StreamUriParser.parse(
            result.items[2].uri,
        )
        assertEquals(
            "https://cdn.example.com/channel%20with%20spaces.m3u8",
            legacySpec.streamUri,
        )
        assertEquals(
            dev.anilbeesetti.nextplayer.core.model.StreamDrmScheme.WIDEVINE,
            legacySpec.drmScheme,
        )
        assertEquals(
            "https://lic.example/wv",
            legacySpec.drmLicenseUri,
        )
        assertEquals(
            "yes",
            legacySpec.headers["X-Manifest"],
        )
        assertEquals(
            "https://site.test/",
            legacySpec.headers["Referer"],
        )
        assertTrue(
            legacySpec.headers.keys.none {
                it.equals(
                    "domain",
                    ignoreCase = true,
                )
            },
        )
    }

    @Test
    fun parsesJioTvQuirksEncodedUserAgentTruncatedExtHttpExtraHeadersAndDummyQueryCarrier() {
        val playlist = listOf(
            "#EXTM3U",
            "#EXTINF:-1,Star Gold Thrills EncodedUA TruncatedExtHttp",
            "#EXTVLCOPT:http-user-agent=" +
                "plaYtv/7.1.5%20(Linux%3BAndroid%2015)%20ExoPlayerLib/2.11.6",
            "#EXTVLCOPT:http-extra-headers=Origin: https://www.jiotv.com",
            "#EXTHTTP:{\"cookie\":\"__hdnea__=st=1798382966~exp=1798404566~acl=/*~hmac=deadbeef",
            "https://jiotvbpkmob.cdn.jio.com/bpk-tv/Star_Gold_Thrills_MOB/WDVLive/index.mpd" +
                "?__hdnea__=st=1798382966~exp=1798404566~acl=/*~hmac=deadbeef",
            "",
            "#EXTINF:-1,Star Gold Thrills DummyQueryCarrier",
            "#EXTVLCOPT:http-user-agent=\"plaYtv/7.1.3\"",
            "https://jiotvbpkmob.cdn.jio.com/bpk-tv/Star_Gold_Thrills_MOB/WDVLive/index.mpd" +
                "?__hdnea__=st=1798382966~exp=1798404566~acl=/*~hmac=cafe1234" +
                "&xxx=%7Ccookie=__hdnea__=st=1798382966~exp=1798404566~acl=/*~hmac=cafe1234",
        ).joinToString(separator = "\n")

        val result = parser.parseContent(
            content = playlist,
            source = remoteSource(),
        ).getOrThrow()

        assertEquals(
            2,
            result.items.size,
        )

        val firstSpec = dev.anilbeesetti.nextplayer.core.model.StreamUriParser.parse(
            result.items[0].uri,
        )
        assertEquals(
            "plaYtv/7.1.5 (Linux;Android 15) ExoPlayerLib/2.11.6",
            firstSpec.headers["User-Agent"],
        )
        assertEquals(
            "https://www.jiotv.com",
            firstSpec.headers["Origin"],
        )
        assertEquals(
            "__hdnea__=st=1798382966~exp=1798404566~acl=/*~hmac=deadbeef",
            firstSpec.headers["Cookie"],
        )

        val secondSpec = dev.anilbeesetti.nextplayer.core.model.StreamUriParser.parse(
            result.items[1].uri,
        )
        assertEquals(
            "https://jiotvbpkmob.cdn.jio.com/bpk-tv/Star_Gold_Thrills_MOB/WDVLive/index.mpd" +
                "?__hdnea__=st=1798382966~exp=1798404566~acl=/*~hmac=cafe1234",
            secondSpec.streamUri,
        )
        assertEquals(
            "__hdnea__=st=1798382966~exp=1798404566~acl=/*~hmac=cafe1234",
            secondSpec.headers["Cookie"],
        )
        assertEquals(
            "plaYtv/7.1.3",
            secondSpec.headers["User-Agent"],
        )
    }

    private fun remoteSource() = M3USource.Remote(
        uri = URI("https://example.com/lists/catalog.m3u"),
        fallbackName = "catalog.m3u",
    )

    private fun documentSource() = M3USource.Document(
        uri = Uri.parse("content://provider/documents/catalog.m3u"),
        fallbackName = "catalog.m3u",
    )
}
