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
}
