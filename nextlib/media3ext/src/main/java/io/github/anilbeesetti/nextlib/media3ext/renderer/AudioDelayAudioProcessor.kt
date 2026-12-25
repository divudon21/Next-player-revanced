package io.github.anilbeesetti.nextlib.media3ext.renderer

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import kotlin.math.abs

@UnstableApi
interface AudioDelayOwner {
    var audioDelayMilliseconds: Long
}

/**
 * Controls audio synchronization delay in milliseconds relative to video/subtitle playback.
 *
 * - Positive values delay audio (prepends silence so audio plays later).
 * - Negative values advance audio (drops leading audio frames so audio plays earlier).
 * - Clamped to [-60_000, +60_000] ms.
 */
@get:UnstableApi
@set:UnstableApi
var ExoPlayer.audioDelayMilliseconds: Long
    get() {
        for (i in 0 until rendererCount) {
            if (getRendererType(i) == C.TRACK_TYPE_AUDIO) {
                (getRenderer(i) as? AudioDelayOwner)?.let { return it.audioDelayMilliseconds }
            }
        }
        return 0L
    }
    set(value) {
        for (i in 0 until rendererCount) {
            if (getRendererType(i) == C.TRACK_TYPE_AUDIO) {
                (getRenderer(i) as? AudioDelayOwner)?.audioDelayMilliseconds = value
            }
        }
    }

@UnstableApi
class AudioDelayAudioSink(
    delegate: AudioSink,
    private val processor: AudioDelayAudioProcessor,
) : ForwardingAudioSink(delegate) {

    override fun flush() {
        processor.armFullDelay()
        super.flush()
    }

    override fun reset() {
        processor.armFullDelay()
        super.reset()
    }
}

@UnstableApi
class AudioDelayAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var targetDelayMs: Long = 0L

    @Volatile
    private var pendingFullReset: Boolean = true

    private var configuredOnce: Boolean = false
    private var lastConfiguredFormat: AudioFormat = AudioFormat.NOT_SET
    private var appliedDelayMs: Long = 0L
    private var pendingSilenceBytes: Long = 0L
    private var pendingDropBytes: Long = 0L

    var delayMs: Long
        get() = targetDelayMs
        set(value) {
            targetDelayMs = value.coerceIn(-MAX_DELAY_MS, MAX_DELAY_MS)
        }

    fun armFullDelay() {
        pendingFullReset = true
        pendingSilenceBytes = 0L
        pendingDropBytes = 0L
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (!Util.isEncodingLinearPcm(inputAudioFormat.encoding)) {
            configuredOnce = false
            lastConfiguredFormat = AudioFormat.NOT_SET
            return AudioFormat.NOT_SET
        }
        if (!configuredOnce || (lastConfiguredFormat != AudioFormat.NOT_SET && inputAudioFormat != lastConfiguredFormat)) {
            configuredOnce = true
            pendingFullReset = true
        }
        lastConfiguredFormat = inputAudioFormat
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val desiredDelayMs = targetDelayMs
        if (pendingFullReset) {
            appliedDelayMs = 0L
            pendingSilenceBytes = 0L
            pendingDropBytes = 0L
            pendingFullReset = false
        }

        val deltaMs = desiredDelayMs - appliedDelayMs
        if (deltaMs != 0L) {
            val deltaBytes = msToAlignedBytes(abs(deltaMs))
            if (deltaMs > 0L) {
                if (pendingDropBytes > 0L) {
                    val cancel = minOf(pendingDropBytes, deltaBytes)
                    pendingDropBytes -= cancel
                    pendingSilenceBytes += deltaBytes - cancel
                } else {
                    pendingSilenceBytes += deltaBytes
                }
            } else {
                if (pendingSilenceBytes > 0L) {
                    val cancel = minOf(pendingSilenceBytes, deltaBytes)
                    pendingSilenceBytes -= cancel
                    pendingDropBytes += deltaBytes - cancel
                } else {
                    pendingDropBytes += deltaBytes
                }
            }
            appliedDelayMs = desiredDelayMs
        }

        val frameSize = outputAudioFormat.bytesPerFrame.coerceAtLeast(1)
        if (pendingSilenceBytes > 0L) {
            val maxChunkBytes = (SILENCE_CHUNK_FRAMES * frameSize).toLong()
            val chunkBytes = minOf(pendingSilenceBytes, maxChunkBytes).toInt()
            val out = replaceOutputBuffer(chunkBytes)
            val silenceByte: Byte = if (outputAudioFormat.encoding == C.ENCODING_PCM_8BIT) {
                0x80.toByte()
            } else {
                0
            }
            repeat(chunkBytes) { out.put(silenceByte) }
            out.flip()
            pendingSilenceBytes -= chunkBytes
            return
        }

        if (pendingDropBytes > 0L) {
            val remaining = inputBuffer.remaining()
            val alignedRemaining = (remaining / frameSize) * frameSize
            val dropNow = minOf(pendingDropBytes, alignedRemaining.toLong()).toInt()
            if (dropNow > 0) {
                inputBuffer.position(inputBuffer.position() + dropNow)
                pendingDropBytes -= dropNow
            }
            if (!inputBuffer.hasRemaining()) {
                return
            }
        }

        val remaining = inputBuffer.remaining()
        if (remaining > 0) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
        }
    }

    override fun onQueueEndOfStream() {
        pendingSilenceBytes = 0L
        pendingDropBytes = 0L
    }

    override fun onFlush(streamMetadata: StreamMetadata) {
        // Deliberately do NOT re-arm full delay here: DefaultAudioSink invokes
        // AudioProcessingPipeline.flush() on playback speed / skip-silence changes
        // without calling AudioSink.flush(). Only AudioDelayAudioSink.flush()/reset()
        // and initial onConfigure() arm pendingFullReset.
    }

    override fun onReset() {
        configuredOnce = false
        lastConfiguredFormat = AudioFormat.NOT_SET
        pendingFullReset = true
        appliedDelayMs = 0L
        pendingSilenceBytes = 0L
        pendingDropBytes = 0L
    }

    private fun msToAlignedBytes(ms: Long): Long {
        val sampleRate = outputAudioFormat.sampleRate
        val frameSize = outputAudioFormat.bytesPerFrame
        if (sampleRate <= 0 || frameSize <= 0 || ms <= 0L) return 0L
        val frames = (ms * sampleRate.toLong()) / 1000L
        return frames * frameSize.toLong()
    }

    companion object {
        const val MAX_DELAY_MS = 60_000L
        private const val SILENCE_CHUNK_FRAMES = 4096
    }
}
