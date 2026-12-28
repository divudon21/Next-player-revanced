package dev.anilbeesetti.nextplayer.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamPlaybackSpecTest {

    @Test
    fun parsesJioTvPipeUrlWithCookiePlusUserAgentRefererAndClearKey() {
        val raw = "https://cdn.example.com/live/channel.mpd?id=144" +
            "|User-Agent=plaYtv/7.1.3" +
            "&Cookie=__hdnea__=st=100~exp=200~acl=/*~hmac=ab+cd/ef==" +
            "&Referer=https://www.example.com/" +
            "&Origin=https://www.example.com" +
            "&drmScheme=clearkey" +
            "&drmLicense=01234567-89ab-cdef-0123-456789abcdef:fedcba9876543210fedcba9876543210"

        val parsed = StreamUriParser.parse(raw)

        assertEquals(
            "https://cdn.example.com/live/channel.mpd?id=144",
            parsed.streamUri,
        )
        assertEquals(
            "plaYtv/7.1.3",
            parsed.headers["User-Agent"],
        )
        assertEquals(
            "__hdnea__=st=100~exp=200~acl=/*~hmac=ab+cd/ef==",
            parsed.headers["Cookie"],
        )
        assertEquals(
            "https://www.example.com/",
            parsed.headers["Referer"],
        )
        assertEquals(
            "https://www.example.com",
            parsed.headers["Origin"],
        )
        assertEquals(
            StreamDrmScheme.CLEARKEY,
            parsed.drmScheme,
        )
        assertEquals(
            1,
            parsed.clearKeyCount,
        )
        assertNull(parsed.drmLicenseUri)
        assertTrue(parsed.clearKeyJson!!.contains("\"kty\":\"oct\""))
        assertFalse(parsed.clearKeyJson!!.contains('='))
    }

    @Test
    fun roundTripsEncodedUriAndJsonSpecLosslessly() {
        val original = StreamPlaybackSpec(
            streamUri = "https://stream.example.com/manifest.mpd?a=1&b=2",
            headers = linkedMapOf(
                "User-Agent" to "Custom Agent + 1.0",
                "Cookie" to "token=x+y=z; session=abc",
                "X-Channel" to "42",
            ),
            drmScheme = StreamDrmScheme.WIDEVINE,
            drmLicenseUri = "https://license.example.com/wv?token=foo&bar=baz",
            drmLicenseHeaders = linkedMapOf("Authorization" to "Bearer secret+token"),
            drmMultiSession = true,
            manifestType = StreamManifestType.DASH,
        )

        val encoded = original.toEncodedUriString()
        val reparsed = StreamUriParser.parse(encoded)

        assertEquals(
            original,
            reparsed,
        )

        val fromJson = StreamUriParser.fromJsonString(StreamUriParser.toJsonString(original))
        assertEquals(
            original,
            fromJson,
        )
    }

    @Test
    fun leavesLocalAndPlainNetworkUrisUntouched() {
        val contentUri = "content://media/external/video/media/42"
        val plainHttp = "https://example.com/video.mp4"

        assertEquals(
            contentUri,
            StreamUriParser.parse(contentUri).toEncodedUriString(),
        )
        assertEquals(
            plainHttp,
            StreamUriParser.parse(plainHttp).toEncodedUriString(),
        )
        assertFalse(StreamUriParser.parse(plainHttp).hasPlaybackOptions)
    }

    @Test
    fun normalizesMultiKeyClearKeyJwkDataUriAndMapShorthand() {
        val multiHex = ClearKeyParser.parse(
            "00112233445566778899aabbccddeeff:ffeeddccbbaa99887766554433221100," +
                "11111111222233334444555566667777:888888889999aaaabbbbccccddddeeee",
        )!!
        assertEquals(
            2,
            multiHex.keyCount,
        )
        assertFalse(multiHex.jwkJson.contains('+'))
        assertFalse(multiHex.jwkJson.contains('/'))
        assertFalse(multiHex.jwkJson.contains('='))

        val paddedJwk = ClearKeyParser.parse(
            """{"keys":[{"k":"+f8/AA==","kid":"ASNFZw=="}]}""",
        )!!
        assertEquals(
            1,
            paddedJwk.keyCount,
        )
        assertTrue(paddedJwk.jwkJson.contains("-f8_AA"))
        assertTrue(paddedJwk.jwkJson.contains("\"kty\":\"oct\""))

        val mapJson = ClearKeyParser.parse(
            """{"00112233445566778899aabbccddeeff":"ffeeddccbbaa99887766554433221100"}""",
        )!!
        assertEquals(
            1,
            mapJson.keyCount,
        )

        val rawDataJson = """{"keys":[{"kty":"oct","k":"AAECAwQFBgcICQoLDA0ODw",""" +
            """"kid":"EBESExQVFhcYGRobHB0eHw"}]}"""
        val dataUri = ClearKeyParser.parse(
            "data:application/json;base64," +
                java.util.Base64.getEncoder().encodeToString(
                    rawDataJson.toByteArray(Charsets.UTF_8),
                ),
        )!!
        assertEquals(
            1,
            dataUri.keyCount,
        )

        assertNull(ClearKeyParser.parse("https://license.example.com/clearkey"))
    }

    @Test
    fun parsesKodiLicenseKeyWithHeadersAndPlaceholder() {
        val parsed = StreamUriParser.parseKodiLicenseKey(
            "https://license.example.com/wv?t=1|User-Agent=Custom&X-Token=abc|R{SSM}|",
        )
        assertEquals(
            "https://license.example.com/wv?t=1",
            parsed.licenseUri,
        )
        assertEquals(
            mapOf(
                "User-Agent" to "Custom",
                "X-Token" to "abc",
            ),
            parsed.licenseHeaders,
        )
        assertNull(parsed.clearKeyPayload)
    }

    @Test
    fun mergesHeadersCaseInsensitivelyAndCombinesCookies() {
        val merged = HttpHeaderSanitizer.mergeHeaders(
            mapOf(
                "user-agent" to "OldAgent",
                "Cookie" to "a=1; b=2",
                "Bad\r\nHeader" to "ignored",
            ),
            mapOf(
                "User-Agent" to "NewAgent",
                "cookie" to "b=22; c=3",
                "Referer" to "https://example.com",
            ),
        )

        assertEquals(
            mapOf(
                "User-Agent" to "NewAgent",
                "Cookie" to "a=1; b=22; c=3",
                "Referer" to "https://example.com",
            ),
            merged,
        )
    }

    @Test
    fun playlistItemDisplayStripsPipeOptions() {
        val item = PlaylistItem(
            position = 0,
            uri = "https://cdn.example.com/live/channel.mpd|User-Agent=plaYtv&Cookie=abc=1",
            title = null,
            tvgLogo = null,
            duration = -1,
            groupTitle = null,
            video = null,
        )

        assertEquals(
            "channel",
            item.displayTitle,
        )
        assertEquals(
            "https://cdn.example.com/live/channel.mpd",
            item.supportingText,
        )
    }

    @Test
    fun splitsPercentEncodedPipeDelimitersAndPreservesRawHmacCookies() {
        val pathEncodedPipe = "https://jiotvmblive.cdn.jio.com/bpk-tv/Channel/WDVLive/index.mpd" +
            "%7Ccookie=__hdnea__=st=1~exp=2~acl=/*~hmac=abc&User-Agent=plaYtv/7.1.3"
        val pathSpec = StreamUriParser.parse(pathEncodedPipe)
        assertEquals(
            "https://jiotvmblive.cdn.jio.com/bpk-tv/Channel/WDVLive/index.mpd",
            pathSpec.streamUri,
        )
        assertEquals(
            "__hdnea__=st=1~exp=2~acl=/*~hmac=abc",
            pathSpec.headers["Cookie"],
        )
        assertEquals(
            "plaYtv/7.1.3",
            pathSpec.headers["User-Agent"],
        )

        val queryPipe = "https://cdn.example.com/live/stream.m3u8?%7c" +
            "User-Agent=\"Custom/2.0\"&domain=example.com&Referer=https://example.com/"
        val querySpec = StreamUriParser.parse(queryPipe)
        assertEquals(
            "https://cdn.example.com/live/stream.m3u8",
            querySpec.streamUri,
        )
        assertEquals(
            "Custom/2.0",
            querySpec.headers["User-Agent"],
        )
        assertEquals(
            "https://example.com/",
            querySpec.headers["Referer"],
        )
        assertFalse(
            querySpec.headers.keys.any {
                it.equals(
                    "domain",
                    ignoreCase = true,
                )
            },
        )

        val repeatedEncodedPipe = "https://cdn.example.com/live/out.mpd?mblive%7C" +
            "Cookie=hdntl=exp=100~acl=%2f*~hmac=xyz%7CUser-Agent=Hotstar%3BAndroid"
        val repeatedSpec = StreamUriParser.parse(repeatedEncodedPipe)
        assertEquals(
            "https://cdn.example.com/live/out.mpd?mblive",
            repeatedSpec.streamUri,
        )
        assertEquals(
            "hdntl=exp=100~acl=%2f*~hmac=xyz",
            repeatedSpec.headers["Cookie"],
        )
        assertEquals(
            "Hotstar;Android",
            repeatedSpec.headers["User-Agent"],
        )
    }

    @Test
    fun normalizesBomQuotedWrappedAndHexClearKeyResponses() {
        val wrapped = ClearKeyParser.parse(
            "\uFEFF'{\"data\":{\"keys\":{\"00112233445566778899aabbccddeeff\":" +
                "\"ffeeddccbbaa99887766554433221100\"}}}'",
        )!!
        assertEquals(
            1,
            wrapped.keyCount,
        )
        assertTrue(wrapped.jwkJson.contains("\"kty\":\"oct\""))

        val hexInJwk = ClearKeyParser.parse(
            """{"keys":[{"kid":"00112233-4455-6677-8899-aabbccddeeff",""" +
                """"k":"ffeeddccbbaa99887766554433221100"}]}""",
        )!!
        assertEquals(
            1,
            hexInJwk.keyCount,
        )
        assertFalse(hexInJwk.jwkJson.contains("00112233-4455"))

        val kodiPercentPipe = StreamUriParser.parseKodiLicenseKey(
            "https://key.example.com/key.php?id=9%7CUser-Agent=AgentX&Cookie=c=1%7CR{SSM}%7C",
        )
        assertEquals(
            "https://key.example.com/key.php?id=9",
            kodiPercentPipe.licenseUri,
        )
        assertEquals(
            mapOf(
                "User-Agent" to "AgentX",
                "Cookie" to "c=1",
            ),
            kodiPercentPipe.licenseHeaders,
        )

        val emptyHeaderSlot = StreamUriParser.parseKodiLicenseKey(
            "https://license.example.com/wv||post=ignored|Response",
        )
        assertEquals(
            "https://license.example.com/wv",
            emptyHeaderSlot.licenseUri,
        )
        assertTrue(emptyHeaderSlot.licenseHeaders.isEmpty())
    }

    @Test
    fun stripsDummyQueryCarrierBeforePercentPipeOptions() {
        val raw = "https://jiotvmblive.cdn.jio.com/bpk-tv/Star_Gold_Thrills_MOB/WDVLive/index.mpd" +
            "?__hdnea__=st=1798382966~exp=1798404566~acl=/*~hmac=deadbeef" +
            "&xxx=%7Ccookie=__hdnea__=st=1798382966~exp=1798404566~acl=/*~hmac=deadbeef" +
            "&User-Agent=plaYtv/7.1.5"
        val spec = StreamUriParser.parse(raw)

        assertEquals(
            "https://jiotvmblive.cdn.jio.com/bpk-tv/Star_Gold_Thrills_MOB/WDVLive/index.mpd" +
                "?__hdnea__=st=1798382966~exp=1798404566~acl=/*~hmac=deadbeef",
            spec.streamUri,
        )
        assertEquals(
            "__hdnea__=st=1798382966~exp=1798404566~acl=/*~hmac=deadbeef",
            spec.headers["Cookie"],
        )
        assertEquals(
            "plaYtv/7.1.5",
            spec.headers["User-Agent"],
        )

        val questionCarrier = StreamUriParser.parse(
            "https://cdn.example.com/live/index.mpd?xxx=%7CUser-Agent=Custom/1.0",
        )
        assertEquals(
            "https://cdn.example.com/live/index.mpd",
            questionCarrier.streamUri,
        )
        assertEquals(
            "Custom/1.0",
            questionCarrier.headers["User-Agent"],
        )
    }

    @Test
    fun decodeHeaderValueDecodesUserAgentWhilePreservingRawCookiePercentEscapes() {
        assertEquals(
            "plaYtv/7.1.5 (Linux;Android 15) ExoPlayerLib/2.11.6",
            StreamUriParser.decodeHeaderValue(
                rawValue = "\"plaYtv/7.1.5%20(Linux%3BAndroid%2015)%20ExoPlayerLib/2.11.6\"",
                headerName = "User-Agent",
            ),
        )
        assertEquals(
            "__hdnea__=st=1~acl=%2f*~hmac=abc",
            StreamUriParser.decodeHeaderValue(
                rawValue = "__hdnea__=st=1~acl=%2f*~hmac=abc",
                headerName = "Cookie",
            ),
        )
        assertEquals(
            "__hdnea__=st=1~acl=/*~hmac=abc",
            StreamUriParser.decodeHeaderValue(
                rawValue = "__hdnea__%3Dst%3D1~acl%3D/*~hmac%3Dabc",
                headerName = "Cookie",
            ),
        )
    }
}
