package dev.anilbeesetti.nextplayer.feature.player.utils

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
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
class StreamMediaItemTest {

    @Test
    fun localClearKeyStreamDefaultsToSingleSessionAndPreservesHeadersAcrossIpcRestore() {
        val fiveKeyJson =
            """{"keys":[{"kty":"oct","kid":"5c_eDZXTXsGWDPRAzZv_gg",""" +
                """"k":"0Id402oljzyAbHzCBcPY_Q"},""" +
                """{"kty":"oct","kid":"YfCSHgZPWWSZkAH81E2y6w","k":"B0-PgG5RDFTXZojiAsU0pw"},""" +
                """{"kty":"oct","kid":"vQ0bszxdXIW-ONUumRy4KA","k":"8XcsUqg2etOmkxYOuxm8pg"},""" +
                """{"kty":"oct","kid":"k2f5s050UrGk2HHFMJ5NPQ","k":"sWoo_hBn3u2ZChcS9zKWkw"},""" +
                """{"kty":"oct","kid":"VfZWaMbxU9iRg67VxsJTzA","k":"82kili7DEgqNm81yMI0bhA"}],""" +
                """"type":"temporary"}"""
        val rawUri = "https://jiotvbpkmob.cdn.jio.com/bpk-tv/ColorsHD_MOB/WDVLive/index.mpd" +
            "?__hdnea__=st=1~exp=2~acl=/*~hmac=abc" +
            "|User-Agent=plaYtv/7.1.4%20(Linux;Android%2010)%201.0" +
            "&Cookie=__hdnea__%3Dst%3D1~exp%3D2~acl%3D/*~hmac%3Dabc" +
            "&drmscheme=clearkey" +
            "&drmlicense=$fiveKeyJson"

        val built = buildStreamMediaItem(rawUri = rawUri)
        val drmConfig = built.localConfiguration!!.drmConfiguration!!
        assertEquals(
            C.CLEARKEY_UUID,
            drmConfig.scheme,
        )
        assertFalse(drmConfig.multiSession)
        assertTrue(drmConfig.playClearContentWithoutKey)
        assertEquals(
            5,
            built.clearKeyCount,
        )
        assertNotNull(built.clearKeyPayloadJson)
        assertEquals(
            mapOf(
                "User-Agent" to "plaYtv/7.1.4 (Linux;Android 10) 1.0",
                "Cookie" to "__hdnea__=st=1~exp=2~acl=/*~hmac=abc",
            ),
            built.apiHeaders,
        )

        val stripped = MediaItem.fromBundle(
            built.toBundle(0),
            0,
        )
        assertNull(stripped.localConfiguration)

        val restored = stripped.withRestoredStreamConfiguration()
        val restoredDrm = restored.localConfiguration!!.drmConfiguration!!
        assertEquals(
            C.CLEARKEY_UUID,
            restoredDrm.scheme,
        )
        assertFalse(restoredDrm.multiSession)
        assertEquals(
            5,
            restored.clearKeyCount,
        )
        assertEquals(
            built.apiHeaders,
            restored.apiHeaders,
        )
    }

    @Test
    fun explicitDrmMultiSessionFlagOverridesLocalClearKeyDefault() {
        val rawUri = "https://cdn.example.com/live/stream.mpd" +
            "|drmscheme=clearkey" +
            "&drmlicense=00112233445566778899aabbccddeeff:ffeeddccbbaa99887766554433221100" +
            "&drmmultisession=true"

        val built = buildStreamMediaItem(rawUri = rawUri)
        assertTrue(built.localConfiguration!!.drmConfiguration!!.multiSession)
    }

    @Test
    fun remoteLicenseDrmKeepsMultiSessionEnabledByDefault() {
        val widevineItem = buildStreamMediaItem(
            rawUri = "https://cdn.example.com/wv.mpd" +
                "|drmscheme=widevine&drmlicense=https://lic.example.com/wv",
        )
        val wvDrm = widevineItem.localConfiguration!!.drmConfiguration!!
        assertEquals(
            C.WIDEVINE_UUID,
            wvDrm.scheme,
        )
        assertTrue(wvDrm.multiSession)
        assertTrue(wvDrm.forceDefaultLicenseUri)

        val remoteClearKeyItem = buildStreamMediaItem(
            rawUri = "https://cdn.example.com/ck.mpd" +
                "|drmscheme=clearkey&drmlicense=https://lic.example.com/ck",
        )
        val ckDrm = remoteClearKeyItem.localConfiguration!!.drmConfiguration!!
        assertEquals(
            C.CLEARKEY_UUID,
            ckDrm.scheme,
        )
        assertTrue(ckDrm.multiSession)
        assertTrue(ckDrm.forceDefaultLicenseUri)
    }
}
