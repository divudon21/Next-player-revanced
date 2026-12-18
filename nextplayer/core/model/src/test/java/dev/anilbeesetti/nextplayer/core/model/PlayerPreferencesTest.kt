package dev.anilbeesetti.nextplayer.core.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerPreferencesTest {
    @Test
    fun `existing preferences keep tunneled playback disabled`() {
        val preferences = Json.decodeFromString<PlayerPreferences>(
            string = """{"autoplay":false,"preferredAudioLanguage":"en"}""",
        )

        assertFalse(preferences.enableTunneledPlayback)
        assertFalse(preferences.autoplay)
        assertEquals(
            "en",
            preferences.preferredAudioLanguage,
        )
    }

    @Test
    fun `tunneled playback survives serialization`() {
        val preferences = PlayerPreferences(enableTunneledPlayback = true)
        val restored = Json.decodeFromString<PlayerPreferences>(
            Json.encodeToString(value = preferences),
        )

        assertTrue(restored.enableTunneledPlayback)
        assertEquals(
            preferences,
            restored,
        )
    }

    @Test
    fun `missing back buffer preference defaults to 30 seconds`() {
        val preferences = Json.decodeFromString<PlayerPreferences>(
            string = """{"autoplay":true}""",
        )

        assertEquals(
            PlayerPreferences.DEFAULT_BACK_BUFFER_DURATION,
            preferences.backBufferDuration,
        )
    }

    @Test
    fun `custom back buffer survives serialization`() {
        val preferences = PlayerPreferences(backBufferDuration = 120)
        val restored = Json.decodeFromString<PlayerPreferences>(
            Json.encodeToString(value = preferences),
        )

        assertEquals(
            120,
            restored.backBufferDuration,
        )
    }

    @Test
    fun `missing control layout fields default to seekbar top end and info in bottom`() {
        val preferences = Json.decodeFromString<PlayerPreferences>(
            string = """{"autoplay":true}""",
        )

        assertEquals(
            PlayerControlLayout.DEFAULT_SEEKBAR_TOP_END_BUTTONS,
            preferences.seekbarTopEndControlButtons,
        )
        assertTrue(PlayerControlButton.INFO in preferences.bottomControlButtons)
    }
}
