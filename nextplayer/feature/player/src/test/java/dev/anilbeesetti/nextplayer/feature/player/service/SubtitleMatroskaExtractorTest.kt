package dev.anilbeesetti.nextplayer.feature.player.service

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.DiscardingTrackOutput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.mkv.MatroskaExtractor
import dev.anilbeesetti.nextplayer.feature.player.extensions.toSubtitleDisplayInfo
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegSubtitleExtractorsFactory
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SubtitleMatroskaExtractorTest {

    @Test
    fun parsesMatroskaAccessibilityRoleFlagsInBothTranscodedAndNativeModes() {
        val mkvBytes = buildMinimalMatroskaWithSubtitleFlags()

        val transcodedFormats = extractFormats(
            mkvBytes = mkvBytes,
            transcode = true,
        )
        assertEquals(
            4,
            transcodedFormats.size,
        )

        val pgsTranscoded = transcodedFormats[1]!!
        assertEquals(
            MimeTypes.APPLICATION_MEDIA3_CUES,
            pgsTranscoded.sampleMimeType,
        )
        assertEquals(
            MimeTypes.APPLICATION_PGS,
            pgsTranscoded.codecs,
        )
        assertTrue((pgsTranscoded.roleFlags and C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND) != 0)
        assertTrue((pgsTranscoded.selectionFlags and C.SELECTION_FLAG_DEFAULT) != 0)
        assertEquals(
            listOf(
                "SDH",
                "PGS",
                "Default",
            ),
            pgsTranscoded.toSubtitleDisplayInfo(index = 0).badges.map { it.label },
        )

        val assTranscoded = transcodedFormats[2]!!
        assertTrue((assTranscoded.roleFlags and C.ROLE_FLAG_COMMENTARY) != 0)
        assertTrue((assTranscoded.selectionFlags and C.SELECTION_FLAG_FORCED) != 0)
        assertEquals(
            listOf(
                "Forced",
                "Commentary",
                "ASS",
            ),
            assTranscoded.toSubtitleDisplayInfo(index = 1).badges.map { it.label },
        )

        val srtTranscoded = transcodedFormats[3]!!
        assertTrue((srtTranscoded.roleFlags and C.ROLE_FLAG_DESCRIBES_VIDEO) != 0)
        assertTrue((srtTranscoded.roleFlags and C.ROLE_FLAG_TRANSCRIBES_DIALOG) != 0)
        assertEquals(
            listOf(
                "AD",
                "Descriptions",
                "SRT",
            ),
            srtTranscoded.toSubtitleDisplayInfo(index = 2).badges.map { it.label },
        )

        val nativeFormats = extractFormats(
            mkvBytes = mkvBytes,
            transcode = false,
        )
        assertEquals(
            MimeTypes.APPLICATION_PGS,
            nativeFormats[1]!!.sampleMimeType,
        )
        assertTrue((nativeFormats[1]!!.roleFlags and C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND) != 0)
        assertEquals(
            MimeTypes.TEXT_SSA,
            nativeFormats[2]!!.sampleMimeType,
        )
        assertTrue((nativeFormats[2]!!.roleFlags and C.ROLE_FLAG_COMMENTARY) != 0)
    }

    @Suppress("DEPRECATION")
    private fun extractFormats(mkvBytes: ByteArray, transcode: Boolean): Map<Int, Format> {
        val factory = FfmpegSubtitleExtractorsFactory(
            delegate = DefaultExtractorsFactory(),
            matroskaFlags = MatroskaExtractor.FLAG_DISABLE_SEEK_FOR_CUES,
        ).experimentalSetTextTrackTranscodingEnabled(transcode)
        val extractor = factory.createExtractors(
            Uri.EMPTY,
            emptyMap(),
        ).first { it.underlyingImplementation is MatroskaExtractor }

        val emitted = linkedMapOf<Int, Format>()
        val discard = DiscardingTrackOutput()
        extractor.init(
            object : ExtractorOutput {
                override fun track(id: Int, type: Int): TrackOutput = object : TrackOutput {
                    override fun format(format: Format) {
                        emitted[id] = format
                    }

                    override fun sampleData(
                        input: DataReader,
                        length: Int,
                        allowEndOfInput: Boolean,
                        sampleDataPart: Int,
                    ): Int = discard.sampleData(
                        input,
                        length,
                        allowEndOfInput,
                        sampleDataPart,
                    )

                    override fun sampleData(
                        data: ParsableByteArray,
                        length: Int,
                        sampleDataPart: Int,
                    ) = discard.sampleData(
                        data,
                        length,
                        sampleDataPart,
                    )

                    override fun sampleMetadata(
                        timeUs: Long,
                        flags: Int,
                        size: Int,
                        offset: Int,
                        cryptoData: TrackOutput.CryptoData?,
                    ) = discard.sampleMetadata(
                        timeUs,
                        flags,
                        size,
                        offset,
                        cryptoData,
                    )
                }

                override fun endTracks() = Unit

                override fun seekMap(seekMap: SeekMap) = Unit
            },
        )

        var readPosition = 0
        fun newInput(startPos: Int): DefaultExtractorInput {
            readPosition = startPos
            return DefaultExtractorInput(
                DataReader { buffer, offset, readLength ->
                    val remaining = mkvBytes.size - readPosition
                    if (remaining <= 0) return@DataReader C.RESULT_END_OF_INPUT
                    val toRead = minOf(
                        readLength,
                        remaining,
                    )
                    System.arraycopy(
                        mkvBytes,
                        readPosition,
                        buffer,
                        offset,
                        toRead,
                    )
                    readPosition += toRead
                    toRead
                },
                startPos.toLong(),
                mkvBytes.size.toLong(),
            )
        }
        var input = newInput(startPos = 0)
        val positionHolder = PositionHolder()
        var iterations = 0
        try {
            while (iterations++ < 20) {
                val res = extractor.read(
                    input,
                    positionHolder,
                )
                if (res == Extractor.RESULT_SEEK) {
                    input = newInput(startPos = positionHolder.position.toInt())
                    continue
                }
                if (res != Extractor.RESULT_CONTINUE) break
            }
        } finally {
            extractor.release()
        }
        return emitted
    }

    private fun buildMinimalMatroskaWithSubtitleFlags(): ByteArray {
        val ebmlHeader = ebmlElement(
            id = 0x1A45DFA3,
            payload = concat(
                ebmlUint(
                    id = 0x4286,
                    value = 1,
                ),
                ebmlUint(
                    id = 0x42F7,
                    value = 1,
                ),
                ebmlUint(
                    id = 0x42F2,
                    value = 4,
                ),
                ebmlUint(
                    id = 0x42F3,
                    value = 8,
                ),
                ebmlString(
                    id = 0x4282,
                    value = "matroska",
                ),
                ebmlUint(
                    id = 0x4287,
                    value = 4,
                ),
                ebmlUint(
                    id = 0x4285,
                    value = 2,
                ),
            ),
        )

        val info = ebmlElement(
            id = 0x1549A966,
            payload = ebmlUint(
                id = 0x2AD7B1,
                value = 1_000_000,
            ),
        )

        val videoTrack = ebmlElement(
            id = 0xAE,
            payload = concat(
                ebmlUint(
                    id = 0xD7,
                    value = 0,
                ),
                ebmlUint(
                    id = 0x73C5,
                    value = 100,
                ),
                ebmlUint(
                    id = 0x83,
                    value = 1,
                ),
                ebmlString(
                    id = 0x86,
                    value = "V_VP8",
                ),
                ebmlElement(
                    id = 0xE0,
                    payload = concat(
                        ebmlUint(
                            id = 0xB0,
                            value = 1280,
                        ),
                        ebmlUint(
                            id = 0xBA,
                            value = 720,
                        ),
                    ),
                ),
            ),
        )

        val pgsSdhTrack = ebmlElement(
            id = 0xAE,
            payload = concat(
                ebmlUint(
                    id = 0xD7,
                    value = 1,
                ),
                ebmlUint(
                    id = 0x73C5,
                    value = 101,
                ),
                ebmlUint(
                    id = 0x83,
                    value = 17,
                ),
                ebmlString(
                    id = 0x86,
                    value = "S_HDMV/PGS",
                ),
                ebmlString(
                    id = 0x22B59C,
                    value = "eng",
                ),
                ebmlUint(
                    id = 0x88,
                    value = 1,
                ),
                ebmlUint(
                    id = 0x55AB,
                    value = 1,
                ),
            ),
        )

        val assHeader = "[Script Info]\nScriptType: v4.00+\n[V4+ Styles]\n"
        val assCommentaryTrack = ebmlElement(
            id = 0xAE,
            payload = concat(
                ebmlUint(
                    id = 0xD7,
                    value = 2,
                ),
                ebmlUint(
                    id = 0x73C5,
                    value = 102,
                ),
                ebmlUint(
                    id = 0x83,
                    value = 17,
                ),
                ebmlString(
                    id = 0x86,
                    value = "S_TEXT/ASS",
                ),
                ebmlString(
                    id = 0x22B59C,
                    value = "eng",
                ),
                ebmlString(
                    id = 0x536E,
                    value = "Directors",
                ),
                ebmlUint(
                    id = 0x88,
                    value = 0,
                ),
                ebmlUint(
                    id = 0x55AA,
                    value = 1,
                ),
                ebmlUint(
                    id = 0x55AF,
                    value = 1,
                ),
                ebmlElement(
                    id = 0x63A2,
                    payload = assHeader.toByteArray(),
                ),
            ),
        )

        val srtDescriptionsTrack = ebmlElement(
            id = 0xAE,
            payload = concat(
                ebmlUint(
                    id = 0xD7,
                    value = 3,
                ),
                ebmlUint(
                    id = 0x73C5,
                    value = 103,
                ),
                ebmlUint(
                    id = 0x83,
                    value = 17,
                ),
                ebmlString(
                    id = 0x86,
                    value = "S_TEXT/UTF8",
                ),
                ebmlString(
                    id = 0x22B59C,
                    value = "eng",
                ),
                ebmlUint(
                    id = 0x88,
                    value = 0,
                ),
                ebmlUint(
                    id = 0x55AC,
                    value = 1,
                ),
                ebmlUint(
                    id = 0x55AD,
                    value = 1,
                ),
            ),
        )

        val tracks = ebmlElement(
            id = 0x1654AE6B,
            payload = concat(
                videoTrack,
                pgsSdhTrack,
                assCommentaryTrack,
                srtDescriptionsTrack,
            ),
        )

        val cluster = ebmlElement(
            id = 0x1F43B675,
            payload = ebmlUint(
                id = 0xE7,
                value = 0,
            ),
        )

        val segment = ebmlElement(
            id = 0x18538067,
            payload = concat(
                info,
                tracks,
                cluster,
            ),
        )
        return concat(
            ebmlHeader,
            segment,
        )
    }

    private fun ebmlElement(id: Int, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(encodeId(id = id))
        out.write(encodeSize(size = payload.size.toLong()))
        out.write(payload)
        return out.toByteArray()
    }

    private fun ebmlUint(id: Int, value: Long): ByteArray {
        val byteCount = when {
            value <= 0xFFL -> 1
            value <= 0xFFFFL -> 2
            value <= 0xFFFFFFL -> 3
            else -> 4
        }
        val bytes = ByteArray(byteCount) { idx ->
            ((value shr (8 * (byteCount - 1 - idx))) and 0xFFL).toByte()
        }
        return ebmlElement(
            id = id,
            payload = bytes,
        )
    }

    private fun ebmlString(id: Int, value: String): ByteArray = ebmlElement(
        id = id,
        payload = value.toByteArray(Charsets.UTF_8),
    )

    private fun encodeId(id: Int): ByteArray {
        val bytes = mutableListOf<Byte>()
        var started = false
        val shifts = intArrayOf(
            24,
            16,
            8,
            0,
        )
        for (shift in shifts) {
            val b = (id ushr shift) and 0xFF
            if (b != 0 || started) {
                started = true
                bytes += b.toByte()
            }
        }
        return bytes.toByteArray()
    }

    private fun encodeSize(size: Long): ByteArray = when {
        size < 0x7FL -> byteArrayOf((0x80L or size).toByte())

        else -> byteArrayOf(
            (0x40L or (size shr 8)).toByte(),
            (size and 0xFFL).toByte(),
        )
    }

    private fun concat(vararg parts: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        parts.forEach(out::write)
        return out.toByteArray()
    }
}
