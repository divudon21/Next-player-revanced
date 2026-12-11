package dev.anilbeesetti.nextplayer.feature.network.screens.list

import dev.anilbeesetti.nextplayer.core.model.StreamDrmScheme
import dev.anilbeesetti.nextplayer.core.model.StreamManifestType
import dev.anilbeesetti.nextplayer.core.model.StreamUriParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class NetworkStreamUriTest {

    @Test
    fun leavesPlainUrlUntouchedWhenNoOptionsEntered() {
        val result = buildNetworkStreamUri(
            rawUrl = "https://example.com/live.m3u8",
            userAgent = "",
            cookie = "",
            referer = "",
            origin = "",
            customHeaders = "",
            licenseKey = "",
            licenseHeaders = "",
            manifestType = null,
            drmScheme = null,
        )

        assertEquals(
            "https://example.com/live.m3u8",
            result,
        )
    }

    @Test
    fun mergesUrlPipeOptionsAndFormHeadersAndDrmFields() {
        val encoded = buildNetworkStreamUri(
            rawUrl = "https://cdn.example.com/live.mpd|User-Agent=PipeUA&X-Pipe=1",
            userAgent = "FormUA/1.0",
            cookie = "__hdnea__=st=1~exp=2",
            referer = "https://www.example.com/",
            origin = "https://www.example.com",
            customHeaders = "X-Custom: abc\nAuthorization: Bearer tok",
            licenseKey = "00112233445566778899aabbccddeeff:ffeeddccbbaa99887766554433221100",
            licenseHeaders = "",
            manifestType = StreamManifestType.DASH,
            drmScheme = StreamDrmScheme.CLEARKEY,
        )

        val parsed = StreamUriParser.parse(encoded)
        assertEquals(
            "https://cdn.example.com/live.mpd",
            parsed.streamUri,
        )
        assertEquals(
            "FormUA/1.0",
            parsed.headers["User-Agent"],
        )
        assertEquals(
            "1",
            parsed.headers["X-Pipe"],
        )
        assertEquals(
            "__hdnea__=st=1~exp=2",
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
            "abc",
            parsed.headers["X-Custom"],
        )
        assertEquals(
            "Bearer tok",
            parsed.headers["Authorization"],
        )
        assertEquals(
            StreamManifestType.DASH,
            parsed.manifestType,
        )
        assertEquals(
            StreamDrmScheme.CLEARKEY,
            parsed.drmScheme,
        )
        assertNotNull(parsed.clearKeyJson)
    }
}
