package dev.anilbeesetti.nextplayer.core.datastore.serializer

import dev.anilbeesetti.nextplayer.core.model.PlayerControlsStyle
import java.io.ByteArrayInputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerPreferencesSerializerTest {

    @Test
    fun `readFrom preserves cinema style when set exclusively`() = runBlocking {
        val json = """{"useCinemaControls":true}"""

        val result = PlayerPreferencesSerializer.readFrom(
            input = ByteArrayInputStream(json.toByteArray()),
        )

        assertTrue(result.useCinemaControls)
        assertFalse(result.useMaterialYouControls)
        assertFalse(result.useMaterial3ExpressiveControls)
        assertEquals(
            PlayerControlsStyle.CINEMA,
            result.controlsStyle,
        )
    }

    @Test
    fun `readFrom normalizes mutually exclusive style flags`() = runBlocking {
        val matYouWins = PlayerPreferencesSerializer.readFrom(
            input = ByteArrayInputStream(
                """{"useMaterialYouControls":true,"useCinemaControls":true}""".toByteArray(),
            ),
        )
        assertTrue(matYouWins.useMaterialYouControls)
        assertFalse(matYouWins.useMaterial3ExpressiveControls)
        assertFalse(matYouWins.useCinemaControls)

        val expressiveWins = PlayerPreferencesSerializer.readFrom(
            input = ByteArrayInputStream(
                """{"useMaterial3ExpressiveControls":true,"useCinemaControls":true}"""
                    .toByteArray(),
            ),
        )
        assertFalse(expressiveWins.useMaterialYouControls)
        assertTrue(expressiveWins.useMaterial3ExpressiveControls)
        assertFalse(expressiveWins.useCinemaControls)
    }
}
