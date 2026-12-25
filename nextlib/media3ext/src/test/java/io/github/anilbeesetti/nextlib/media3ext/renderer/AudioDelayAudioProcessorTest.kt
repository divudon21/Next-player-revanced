package io.github.anilbeesetti.nextlib.media3ext.renderer

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@UnstableApi
class AudioDelayAudioProcessorTest {

    private fun pcmBuffer(vararg shorts: Short): ByteBuffer =
        ByteBuffer.allocateDirect(shorts.size * 2)
            .order(ByteOrder.LITTLE_ENDIAN)
            .apply {
                shorts.forEach(::putShort)
                flip()
            }

    private fun drainToShorts(processor: AudioDelayAudioProcessor, input: ByteBuffer): List<Short> {
        val out = mutableListOf<Short>()
        var guard = 0
        while (input.hasRemaining() && guard++ < 512) {
            processor.queueInput(input)
            val buf = processor.getOutput()
            while (buf.remaining() >= 2) {
                out += buf.order(ByteOrder.LITTLE_ENDIAN).getShort()
            }
        }
        assertFalse("Input should be fully consumed", input.hasRemaining())
        return out
    }

    @Test
    fun zeroDelayPassesThroughUnchanged() {
        val processor = AudioDelayAudioProcessor()
        val format = AudioFormat(1000, 1, C.ENCODING_PCM_16BIT)
        assertEquals(format, processor.configure(format))
        processor.flush(StreamMetadata.DEFAULT)

        val result = drainToShorts(processor, pcmBuffer(10, 20, 30))
        assertEquals(listOf<Short>(10, 20, 30), result)
    }

    @Test
    fun positiveDelayPrependsExactSilenceAndPreservesAudio() {
        val processor = AudioDelayAudioProcessor()
        val format = AudioFormat(1000, 1, C.ENCODING_PCM_16BIT) // 1 frame/ms, 2 bytes/frame
        processor.delayMs = 5L
        processor.configure(format)
        processor.flush(StreamMetadata.DEFAULT)

        val result = drainToShorts(processor, pcmBuffer(11, 22, 33))
        assertEquals(listOf<Short>(0, 0, 0, 0, 0, 11, 22, 33), result)
    }

    @Test
    fun negativeDelayDropsLeadingFramesAligned() {
        val processor = AudioDelayAudioProcessor()
        val format = AudioFormat(1000, 1, C.ENCODING_PCM_16BIT)
        processor.delayMs = -2L
        processor.configure(format)
        processor.flush(StreamMetadata.DEFAULT)

        val result = drainToShorts(processor, pcmBuffer(11, 22, 33, 44))
        assertEquals(listOf<Short>(33, 44), result)
    }

    @Test
    fun speedChangePipelineFlushDoesNotReapplyDelayButSinkFlushDoes() {
        val processor = AudioDelayAudioProcessor()
        val format = AudioFormat(1000, 1, C.ENCODING_PCM_16BIT)
        processor.delayMs = 3L
        processor.configure(format)
        processor.flush(StreamMetadata.DEFAULT)

        // Initial playback prepends 3 frames of silence.
        assertEquals(listOf<Short>(0, 0, 0, 100), drainToShorts(processor, pcmBuffer(100)))

        // Mid-playback pipeline flush (like playback speed / skip silence) must NOT re-inject silence.
        processor.flush(StreamMetadata.DEFAULT)
        assertEquals(listOf<Short>(200), drainToShorts(processor, pcmBuffer(200)))

        // Seek / AudioSink.flush() arms full delay again.
        processor.armFullDelay()
        processor.flush(StreamMetadata.DEFAULT)
        assertEquals(listOf<Short>(0, 0, 0, 300), drainToShorts(processor, pcmBuffer(300)))
    }

    @Test
    fun liveDelayAdjustmentAppliesDeltaOnly() {
        val processor = AudioDelayAudioProcessor()
        val format = AudioFormat(1000, 1, C.ENCODING_PCM_16BIT)
        processor.configure(format)
        processor.flush(StreamMetadata.DEFAULT)

        assertEquals(listOf<Short>(10), drainToShorts(processor, pcmBuffer(10)))

        // Increase delay mid-playback: 0 -> +2ms injects only 2 frames of silence.
        processor.delayMs = 2L
        assertEquals(listOf<Short>(0, 0, 20, 30, 40), drainToShorts(processor, pcmBuffer(20, 30, 40)))

        // Decrease delay mid-playback: +2ms -> 0ms drops 2 frames.
        processor.delayMs = 0L
        assertEquals(listOf<Short>(70), drainToShorts(processor, pcmBuffer(50, 60, 70)))
    }

    @Test
    fun clampsDelayBoundsAndUsesEightBitSilenceBias() {
        val processor = AudioDelayAudioProcessor()
        processor.delayMs = 120_000L
        assertEquals(60_000L, processor.delayMs)
        processor.delayMs = -120_000L
        assertEquals(-60_000L, processor.delayMs)

        val pcm8 = AudioFormat(1000, 1, C.ENCODING_PCM_8BIT)
        processor.delayMs = 2L
        processor.configure(pcm8)
        processor.flush(StreamMetadata.DEFAULT)
        val input = ByteBuffer.allocateDirect(1).apply { put(5); flip() }
        processor.queueInput(input)
        val out = processor.getOutput()
        assertEquals(2, out.remaining())
        assertEquals(0x80.toByte(), out.get())
        assertEquals(0x80.toByte(), out.get())
        assertTrue(input.hasRemaining())
        processor.queueInput(input)
        val tail = processor.getOutput()
        assertEquals(1, tail.remaining())
        assertEquals(5.toByte(), tail.get())
    }

    @Test
    fun formatChangeRearmsFullDelayWhileSameFormatReconfigureDoesNot() {
        val processor = AudioDelayAudioProcessor()
        val format1k = AudioFormat(1000, 1, C.ENCODING_PCM_16BIT)
        val format2k = AudioFormat(2000, 1, C.ENCODING_PCM_16BIT)
        processor.delayMs = 2L
        processor.configure(format1k)
        processor.flush(StreamMetadata.DEFAULT)
        assertEquals(listOf<Short>(0, 0, 10), drainToShorts(processor, pcmBuffer(10)))

        // Same-format reconfigure preserves appliedDelayMs.
        processor.configure(format1k)
        processor.flush(StreamMetadata.DEFAULT)
        assertEquals(listOf<Short>(20), drainToShorts(processor, pcmBuffer(20)))

        // Sample-rate change means DefaultAudioSink reopened AudioTrack -> re-arm full delay (4 frames at 2kHz).
        processor.configure(format2k)
        processor.flush(StreamMetadata.DEFAULT)
        assertEquals(listOf<Short>(0, 0, 0, 0, 30), drainToShorts(processor, pcmBuffer(30)))
    }

    @Test
    fun rejectsNonLinearPcmGracefully() {
        val processor = AudioDelayAudioProcessor()
        assertEquals(AudioFormat.NOT_SET, processor.configure(AudioFormat(48000, 2, C.ENCODING_AC3)))
        assertFalse(processor.isActive)
    }
}
