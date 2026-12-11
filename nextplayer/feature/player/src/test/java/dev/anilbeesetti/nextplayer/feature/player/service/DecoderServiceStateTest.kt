package dev.anilbeesetti.nextplayer.feature.player.service

import android.os.Bundle
import dev.anilbeesetti.nextplayer.feature.player.model.ActiveHdrFormat
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderRecoveryStatus
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderTrackType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    manifest = Config.NONE,
    sdk = [28],
)
class DecoderServiceStateTest {
    @Test
    fun legacySoftwareModeUsesSystemDecoding() {
        val key = CustomCommands.VIDEO_DECODER_MODE_KEY
        val extras = Bundle().apply {
            putString(
                key,
                "SOFTWARE",
            )
        }
        assertEquals(
            DecoderMode.HARDWARE,
            extras.decoderMode(key),
        )
    }

    @Test
    fun extrasCarryActiveModesAndRecoveryWithoutPlayerEvents() {
        val extras = Bundle().apply {
            putString(
                CustomCommands.VIDEO_DECODER_MODE_KEY,
                DecoderMode.FFMPEG.name,
            )
            putString(
                CustomCommands.AUDIO_DECODER_MODE_KEY,
                DecoderMode.HW_PLUS.name,
            )
            putString(
                CustomCommands.DECODER_RECOVERY_STATUS_KEY,
                DecoderRecoveryStatus.AWAITING_CONFIRMATION.name,
            )
            putString(
                CustomCommands.DECODER_RECOVERY_TRACK_TYPE_KEY,
                DecoderTrackType.VIDEO.name,
            )
            putString(
                CustomCommands.UNSUPPORTED_DECODER_MODE_KEY,
                DecoderMode.HARDWARE.name,
            )
        }
        val state = extras.decoderServiceState()
        assertEquals(
            DecoderMode.FFMPEG,
            state.videoMode,
        )
        assertEquals(
            DecoderMode.HW_PLUS,
            state.audioMode,
        )
        assertEquals(
            DecoderRecoveryStatus.AWAITING_CONFIRMATION,
            state.recoveryState.status,
        )
        assertEquals(
            DecoderTrackType.VIDEO,
            state.recoveryState.trackType,
        )
        assertEquals(
            DecoderMode.HARDWARE,
            state.recoveryState.unsupportedMode,
        )

        extras.putString(
            CustomCommands.VIDEO_DECODER_MODE_KEY,
            null,
        )
        assertNull(extras.decoderServiceState().videoMode)
        extras.putString(
            CustomCommands.AUDIO_DECODER_MODE_KEY,
            "invalid",
        )
        assertNull(extras.decoderMode(CustomCommands.AUDIO_DECODER_MODE_KEY))
    }

    @Test
    fun extrasCarryActiveStreamInfoBadges() {
        val extras = Bundle().apply {
            putString(
                CustomCommands.ACTIVE_STREAM_HDR_FORMAT_KEY,
                ActiveHdrFormat.HDR10_PLUS.name,
            )
            putString(
                CustomCommands.ACTIVE_STREAM_CODEC_NAME_KEY,
                "HEVC",
            )
            putLong(
                CustomCommands.ACTIVE_STREAM_BITRATE_BPS_KEY,
                18_500_000L,
            )
        }
        val state = extras.decoderServiceState()
        assertEquals(
            ActiveHdrFormat.HDR10_PLUS,
            state.activeStreamInfo.hdrFormat,
        )
        assertEquals(
            "HEVC",
            state.activeStreamInfo.codecName,
        )
        assertEquals(
            18_500_000L,
            state.activeStreamInfo.bitrateBps,
        )

        val emptyState = Bundle().decoderServiceState()
        assertTrue(emptyState.activeStreamInfo.isEmpty)
    }
}
