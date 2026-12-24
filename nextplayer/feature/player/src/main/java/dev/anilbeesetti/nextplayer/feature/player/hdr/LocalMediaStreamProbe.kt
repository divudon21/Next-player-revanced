package dev.anilbeesetti.nextplayer.feature.player.hdr

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import io.github.anilbeesetti.nextlib.mediainfo.MediaInfoBuilder
import java.nio.ByteBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal object LocalMediaStreamProbe {

    private const val MAX_SAMPLES_TO_SCAN = 32
    private const val MAX_BYTES_PER_SAMPLE = 512 * 1024

    suspend fun probe(context: Context, uri: Uri): ProbedStreamInfo = withContext(Dispatchers.IO) {
        val mediaInfoResult = probeWithMediaInfo(
            context = context,
            uri = uri,
        )
        val extractorResult = probeWithMediaExtractor(
            context = context,
            uri = uri,
        )
        val fallbackBitrate = mediaInfoResult.bitrateBps ?: probeFallbackBitrate(
            context = context,
            uri = uri,
            knownAudioBitrateBps = mediaInfoResult.audioBitrateBps,
        )
        ProbedStreamInfo(
            hasHdr10Plus = extractorResult.hasHdr10Plus,
            colorTransfer = extractorResult.colorTransfer,
            hasHdrStaticInfo = extractorResult.hasHdrStaticInfo,
            bitrateBps = fallbackBitrate,
            codecName = mediaInfoResult.codecName,
            hasVideoStream = mediaInfoResult.hasVideoStream,
            hasAudioStream = mediaInfoResult.hasAudioStream,
        )
    }

    private data class MediaInfoProbeResult(
        val bitrateBps: Long? = null,
        val audioBitrateBps: Long = 0L,
        val codecName: String? = null,
        val hasVideoStream: Boolean = false,
        val hasAudioStream: Boolean = false,
    )

    private fun probeWithMediaInfo(context: Context, uri: Uri): MediaInfoProbeResult {
        val info = try {
            MediaInfoBuilder().from(
                context = context,
                uri = uri,
            ).build()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        } ?: return MediaInfoProbeResult()

        return try {
            val videoStream = info.videoStream
            val audioBitrate = info.audioStreams
                .mapNotNull { it.bitRate.takeIf { rate -> rate > 0 } }
                .sum()
            val videoBitrate = videoStream?.bitRate?.takeIf { it > 0L }
            MediaInfoProbeResult(
                bitrateBps = videoBitrate,
                audioBitrateBps = audioBitrate,
                codecName = videoStream?.codecName,
                hasVideoStream = videoStream != null,
                hasAudioStream = info.audioStreams.isNotEmpty(),
            )
        } finally {
            runCatching { info.release() }
        }
    }

    private data class ExtractorProbeResult(
        val hasHdr10Plus: Boolean = false,
        val colorTransfer: Int? = null,
        val hasHdrStaticInfo: Boolean = false,
    )

    private fun probeWithMediaExtractor(context: Context, uri: Uri): ExtractorProbeResult {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(
                context,
                uri,
                null,
            )
            var videoTrackIndex = -1
            var videoFormat: MediaFormat? = null
            for (index in 0 until extractor.trackCount) {
                val trackFormat = extractor.getTrackFormat(index)
                val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/")) {
                    videoTrackIndex = index
                    videoFormat = trackFormat
                    break
                }
            }
            if (videoTrackIndex < 0 || videoFormat == null) {
                return ExtractorProbeResult()
            }

            val trackTransfer = if (videoFormat.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) {
                videoFormat.getInteger(MediaFormat.KEY_COLOR_TRANSFER)
            } else {
                null
            }
            val trackStaticHdr = videoFormat.containsKey(MediaFormat.KEY_HDR_STATIC_INFO) &&
                runCatching {
                    videoFormat.getByteBuffer(MediaFormat.KEY_HDR_STATIC_INFO)?.hasRemaining() ==
                        true
                }.getOrDefault(false)
            val trackHdr10Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                videoFormat.containsKey(MediaFormat.KEY_HDR10_PLUS_INFO) &&
                runCatching {
                    videoFormat.getByteBuffer(MediaFormat.KEY_HDR10_PLUS_INFO)?.hasRemaining() ==
                        true
                }.getOrDefault(false)

            if (trackHdr10Plus) {
                return ExtractorProbeResult(
                    hasHdr10Plus = true,
                    colorTransfer = trackTransfer,
                    hasHdrStaticInfo = trackStaticHdr,
                )
            }

            extractor.selectTrack(videoTrackIndex)
            val maxInputSize = if (videoFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                videoFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)
                    .coerceIn(
                        4096,
                        MAX_BYTES_PER_SAMPLE,
                    )
            } else {
                MAX_BYTES_PER_SAMPLE
            }
            val buffer = ByteBuffer.allocate(maxInputSize)
            var foundHdr10Plus = false
            for (sampleIndex in 0 until MAX_SAMPLES_TO_SCAN) {
                buffer.clear()
                val sampleSize = extractor.readSampleData(
                    buffer,
                    0,
                )
                if (sampleSize <= 0) break
                val cappedSize = minOf(
                    sampleSize,
                    buffer.capacity(),
                )
                buffer.limit(cappedSize)
                buffer.position(0)
                if (Hdr10PlusPayloadParser.containsHdr10PlusMetadata(
                        buffer = buffer,
                        size = buffer.remaining(),
                    )
                ) {
                    foundHdr10Plus = true
                    break
                }
                if (!extractor.advance()) break
            }

            ExtractorProbeResult(
                hasHdr10Plus = foundHdr10Plus,
                colorTransfer = trackTransfer,
                hasHdrStaticInfo = trackStaticHdr,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            ExtractorProbeResult()
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun probeFallbackBitrate(
        context: Context,
        uri: Uri,
        knownAudioBitrateBps: Long,
    ): Long? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(
                context,
                uri,
            )
            val metadataBitrate = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toLongOrNull()
                ?.takeIf { it > 0L }
            val overallBitrate = metadataBitrate ?: run {
                val durationMs = retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()
                    ?.takeIf { it > 0L }
                    ?: return@run null
                val fileSizeBytes = context.contentResolver
                    .openAssetFileDescriptor(
                        uri,
                        "r",
                    )
                    ?.use { it.length }
                    ?.takeIf { it > 0L }
                    ?: return@run null
                (fileSizeBytes * 8_000L) / durationMs
            } ?: return null
            if (overallBitrate > knownAudioBitrateBps) {
                overallBitrate - knownAudioBitrateBps
            } else {
                overallBitrate
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}
