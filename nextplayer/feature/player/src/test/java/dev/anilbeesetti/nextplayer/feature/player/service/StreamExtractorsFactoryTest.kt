package dev.anilbeesetti.nextplayer.feature.player.service

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.ts.TsExtractor
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegSubtitleExtractorsFactory
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.nio.ByteBuffer
import kotlin.math.min
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@UnstableApi
@RunWith(RobolectricTestRunner::class)
class StreamExtractorsFactoryTest {
    @Test
    fun chainedSeekHeadResolvesTrailingCuesAndMakesMatroskaSeekable() {
        val fixture = buildMatroskaWithChainedSeekHeads(hopCount = 1)
        val stockExtractor = MatroskaExtractor()
        val stockSeekMap = extractSeekMap(
            extractor = stockExtractor,
            data = fixture.bytes,
        )
        assertNotNull(stockSeekMap)
        assertFalse(stockSeekMap!!.isSeekable)

        val streamExtractors = createStreamExtractorsFactory().createExtractors()
        val matroskaWrapper = streamExtractors.first {
            it.underlyingImplementation is MatroskaExtractor
        }
        val resolvedSeekMap = extractSeekMap(
            extractor = matroskaWrapper,
            data = fixture.bytes,
        )
        assertNotNull(resolvedSeekMap)
        assertTrue(resolvedSeekMap!!.isSeekable)
        assertEquals(
            10_000_000L,
            resolvedSeekMap.durationUs,
        )
        assertEquals(
            fixture.secondClusterPosition,
            resolvedSeekMap.getSeekPoints(5_000_000L).first.position,
        )
    }

    @Test
    fun multiHopChainedSeekHeadResolvesCues() {
        val fixture = buildMatroskaWithChainedSeekHeads(hopCount = 3)
        val extractor = ChainedSeekHeadMatroskaExtractor(MatroskaExtractor())
        val seekMap = extractSeekMap(
            extractor = extractor,
            data = fixture.bytes,
        )
        assertNotNull(seekMap)
        assertTrue(seekMap!!.isSeekable)
        assertEquals(
            fixture.secondClusterPosition,
            seekMap.getSeekPoints(5_000_000L).first.position,
        )
    }

    @Test
    fun standardMatroskaWithDirectCuesRemainsSeekable() {
        val fixture = buildMatroskaWithChainedSeekHeads(hopCount = 0)
        val extractor = ChainedSeekHeadMatroskaExtractor(MatroskaExtractor())
        val seekMap = extractSeekMap(
            extractor = extractor,
            data = fixture.bytes,
        )
        assertNotNull(seekMap)
        assertTrue(seekMap!!.isSeekable)
        assertEquals(
            10_000_000L,
            seekMap.durationUs,
        )
        assertEquals(
            fixture.secondClusterPosition,
            seekMap.getSeekPoints(5_000_000L).first.position,
        )
    }

    @Test
    fun cyclicSeekHeadAndUnknownLengthFallBackToUnseekableSafely() {
        val cyclicBytes = buildMatroskaWithCyclicSeekHeads()
        val cyclicExtractor = ChainedSeekHeadMatroskaExtractor(MatroskaExtractor())
        val cyclicSeekMap = extractSeekMap(
            extractor = cyclicExtractor,
            data = cyclicBytes,
        )
        assertNotNull(cyclicSeekMap)
        assertFalse(cyclicSeekMap!!.isSeekable)
        assertEquals(
            10_000_000L,
            cyclicSeekMap.durationUs,
        )

        val unknownLengthFixture = buildMatroskaWithChainedSeekHeads(hopCount = 1)
        val unknownLengthExtractor = ChainedSeekHeadMatroskaExtractor(MatroskaExtractor())
        val unknownLengthSeekMap = extractSeekMap(
            extractor = unknownLengthExtractor,
            data = unknownLengthFixture.bytes,
            reportedLength = C.LENGTH_UNSET.toLong(),
        )
        assertNotNull(unknownLengthSeekMap)
        assertFalse(unknownLengthSeekMap!!.isSeekable)
    }

    @Test
    fun configuredExtractorsWrapMatroskaInsideFfmpegSubtitleFactory() {
        val factory = createStreamExtractorsFactory(
            FfmpegSubtitleExtractorsFactory(createConfiguredDefaultExtractorsFactory()),
        )
        val extractors = factory.createExtractors()
        val wrappedMatroska = extractors.filterIsInstance<ChainedSeekHeadMatroskaExtractor>()
        assertEquals(
            1,
            wrappedMatroska.size,
        )
        assertTrue(wrappedMatroska.first().underlyingImplementation is MatroskaExtractor)
    }

    @Test
    fun configuredDefaultExtractorsFactoryEnablesCbrSeeking() {
        val adtsBytes = buildAdtsStream(frameCount = 24)
        val stockExtractor = DefaultExtractorsFactory().createExtractors().first {
            it.sniff(
                byteArrayInput(
                    data = adtsBytes,
                    reportedLength = adtsBytes.size.toLong(),
                ),
            )
        }
        val stockSeekMap = extractSeekMap(
            extractor = stockExtractor,
            data = adtsBytes,
        )
        assertNotNull(stockSeekMap)
        assertFalse(stockSeekMap!!.isSeekable)

        val configuredExtractor = createConfiguredDefaultExtractorsFactory().createExtractors()
            .first {
                it.sniff(
                    byteArrayInput(
                        data = adtsBytes,
                        reportedLength = adtsBytes.size.toLong(),
                    ),
                )
            }
        val configuredSeekMap = extractSeekMap(
            extractor = configuredExtractor,
            data = adtsBytes,
        )
        assertNotNull(configuredSeekMap)
        assertTrue(configuredSeekMap!!.isSeekable)
    }

    @Test
    fun configuredDefaultExtractorsFactoryExtendsTsTimestampSearchWindow() {
        val tsBytes = buildTsWithSparsePcrPackets()
        val stockExtractor = DefaultExtractorsFactory().createExtractors().first {
            it.sniff(
                byteArrayInput(
                    data = tsBytes,
                    reportedLength = tsBytes.size.toLong(),
                ),
            )
        }
        val stockSeekMap = extractSeekMap(
            extractor = stockExtractor,
            data = tsBytes,
        )
        assertNotNull(stockSeekMap)
        assertFalse(stockSeekMap!!.isSeekable)

        val configuredExtractor = createConfiguredDefaultExtractorsFactory().createExtractors()
            .first {
                it.sniff(
                    byteArrayInput(
                        data = tsBytes,
                        reportedLength = tsBytes.size.toLong(),
                    ),
                )
            }
        val configuredSeekMap = extractSeekMap(
            extractor = configuredExtractor,
            data = tsBytes,
        )
        assertNotNull(configuredSeekMap)
        assertTrue(configuredSeekMap!!.isSeekable)
        assertEquals(
            10_000_000L,
            configuredSeekMap.durationUs,
        )
    }

    @Test
    fun configuredDefaultExtractorsFactoryMergesFragmentedMp4SidxBoxes() {
        val fixture = buildFragmentedMp4WithThreeSidxBoxes()
        val stockExtractor = DefaultExtractorsFactory().createExtractors().first {
            it.sniff(
                byteArrayInput(
                    data = fixture.bytes,
                    reportedLength = fixture.bytes.size.toLong(),
                ),
            )
        }
        val stockSeekMap = extractSeekMap(
            extractor = stockExtractor,
            data = fixture.bytes,
            stopOnFirstSampleWithSeekMap = true,
        )
        assertNotNull(stockSeekMap)
        assertTrue(stockSeekMap!!.isSeekable)
        assertEquals(
            10_000_000L,
            stockSeekMap.durationUs,
        )

        val configuredExtractor = createConfiguredDefaultExtractorsFactory().createExtractors()
            .first {
                it.sniff(
                    byteArrayInput(
                        data = fixture.bytes,
                        reportedLength = fixture.bytes.size.toLong(),
                    ),
                )
            }
        val configuredSeekMap = extractSeekMap(
            extractor = configuredExtractor,
            data = fixture.bytes,
            stopOnFirstSampleWithSeekMap = true,
        )
        assertNotNull(configuredSeekMap)
        assertTrue(configuredSeekMap!!.isSeekable)
        assertEquals(
            15_000_000L,
            configuredSeekMap.durationUs,
        )
        assertEquals(
            fixture.thirdFragmentOffset,
            configuredSeekMap.getSeekPoints(12_000_000L).first.position,
        )
    }

    @Test
    fun truncatedMatroskaWithMissingTrailingCuesPlaysPrefixAsUnseekable() {
        val fixture = buildMatroskaWithChainedSeekHeads(hopCount = 0)
        val truncated = fixture.bytes.copyOf(newSize = fixture.secondClusterPosition.toInt() + 28)
        val localUri = Uri.parse("file:///tmp/partial.mkv")
        val extractor = createStreamExtractorsFactory().createExtractors(
            localUri,
            emptyMap(),
        ).first { it.underlyingImplementation is MatroskaExtractor }

        val result = extractAll(
            extractor = extractor,
            data = truncated,
        )
        assertNotNull(result.seekMap)
        assertFalse(result.seekMap!!.isSeekable)
        assertTrue(result.sampleCount >= 1)
        assertTrue(result.reachedEndOfInput)
        assertTrue(result.maxSeekPosition < truncated.size.toLong())
    }

    @Test
    fun truncatedFragmentedMp4RecoversFromUpfrontSidxScanAndPlaysPrefix() {
        val fixture = buildFragmentedMp4WithThreeSidxBoxes()
        val truncated = fixture.bytes.copyOf(newSize = fixture.thirdFragmentOffset.toInt() + 12)
        val stock = createConfiguredDefaultExtractorsFactory().createExtractors().first {
            it.sniff(
                byteArrayInput(
                    data = truncated,
                    reportedLength = truncated.size.toLong(),
                ),
            )
        }
        assertThrows(EOFException::class.java) {
            extractAll(
                extractor = stock,
                data = truncated,
            )
        }

        val localUri = Uri.parse("file:///tmp/partial-fmp4.mp4")
        val extractor = createStreamExtractorsFactory().createExtractors(
            localUri,
            emptyMap(),
        ).first {
            it.sniff(
                byteArrayInput(
                    data = truncated,
                    reportedLength = truncated.size.toLong(),
                ),
            )
        }
        val result = extractAll(
            extractor = extractor,
            data = truncated,
        )
        assertNotNull(result.seekMap)
        assertTrue(result.seekMap!!.isSeekable)
        assertEquals(
            15_000_000L,
            result.seekMap.durationUs,
        )
        assertEquals(
            2,
            result.sampleCount,
        )
        assertTrue(result.reachedEndOfInput)
    }

    @Test
    fun truncatedFastStartMp4PlaysDownloadedSamplesAndClampsOutOfRangeSeek() {
        val fullMp4 = buildFastStartMp4WithThreeSamples()
        val truncated = fullMp4.copyOf(newSize = fullMp4.size - 192)
        val localUri = Uri.parse("file:///tmp/partial-faststart.mp4")
        val extractor = createStreamExtractorsFactory().createExtractors(
            localUri,
            emptyMap(),
        ).first {
            it.sniff(
                byteArrayInput(
                    data = truncated,
                    reportedLength = truncated.size.toLong(),
                ),
            )
        }
        val result = extractAll(
            extractor = extractor,
            data = truncated,
        )
        assertNotNull(result.seekMap)
        assertTrue(result.seekMap!!.isSeekable)
        assertEquals(
            2,
            result.sampleCount,
        )
        assertTrue(result.reachedEndOfInput)
        val clamped = result.seekMap.getSeekPoints(12_000_000L).first
        assertTrue(clamped.position < truncated.size.toLong())
    }

    @Test
    fun truncatedTsStreamPlaysPrefixWithoutError() {
        val fullTs = buildTsWithMultipleAdtsFrames()
        val truncated = fullTs.copyOf(newSize = fullTs.size - 50)
        val localUri = Uri.parse("file:///tmp/partial.ts")
        val extractor = createStreamExtractorsFactory().createExtractors(
            localUri,
            emptyMap(),
        ).first { it.underlyingImplementation is TsExtractor }
        val result = extractAll(
            extractor = extractor,
            data = truncated,
        )
        assertNotNull(result.seekMap)
        assertTrue(result.sampleCount >= 1)
        assertTrue(result.reachedEndOfInput)
    }

    @Test
    fun remoteHttpUriDoesNotSwallowTruncatedEofException() {
        val fullMp4 = buildFastStartMp4WithThreeSamples()
        val truncated = fullMp4.copyOf(newSize = fullMp4.size - 192)
        val httpUri = Uri.parse("https://example.com/partial.mp4")
        val extractor = createStreamExtractorsFactory().createExtractors(
            httpUri,
            emptyMap(),
        ).first {
            it.sniff(
                byteArrayInput(
                    data = truncated,
                    reportedLength = truncated.size.toLong(),
                ),
            )
        }
        assertThrows(EOFException::class.java) {
            extractAll(
                extractor = extractor,
                data = truncated,
            )
        }
    }

    private data class ExtractionResult(
        val seekMap: SeekMap?,
        val sampleCount: Int,
        val reachedEndOfInput: Boolean,
        val maxSeekPosition: Long,
    )

    private fun extractAll(
        extractor: Extractor,
        data: ByteArray,
        reportedLength: Long = data.size.toLong(),
    ): ExtractionResult {
        var capturedSeekMap: SeekMap? = null
        val trackOutput = DummyTrackOutput()
        extractor.init(
            object : ExtractorOutput {
                override fun track(id: Int, type: Int): TrackOutput = trackOutput

                override fun endTracks() = Unit

                override fun seekMap(seekMap: SeekMap) {
                    capturedSeekMap = seekMap
                }
            },
        )
        var currentInput = byteArrayInput(
            data = data,
            reportedLength = reportedLength,
            startPosition = 0L,
        )
        val seekHolder = PositionHolder()
        var reachedEnd = false
        var maxSeek = 0L
        var iterations = 0
        while (iterations++ < 5000) {
            when (
                extractor.read(
                    currentInput,
                    seekHolder,
                )
            ) {
                Extractor.RESULT_CONTINUE -> Unit

                Extractor.RESULT_SEEK -> {
                    if (seekHolder.position > maxSeek) {
                        maxSeek = seekHolder.position
                    }
                    if (seekHolder.position >= data.size.toLong()) {
                        throw EOFException("Seek past EOF: ${seekHolder.position}")
                    }
                    currentInput = byteArrayInput(
                        data = data,
                        reportedLength = reportedLength,
                        startPosition = seekHolder.position,
                    )
                }

                Extractor.RESULT_END_OF_INPUT -> {
                    reachedEnd = true
                    break
                }
            }
        }
        return ExtractionResult(
            seekMap = capturedSeekMap,
            sampleCount = trackOutput.sampleCount,
            reachedEndOfInput = reachedEnd,
            maxSeekPosition = maxSeek,
        )
    }

    private fun extractSeekMap(
        extractor: Extractor,
        data: ByteArray,
        reportedLength: Long = data.size.toLong(),
        stopOnFirstSampleWithSeekMap: Boolean = false,
    ): SeekMap? {
        var capturedSeekMap: SeekMap? = null
        val trackOutput = DummyTrackOutput()
        extractor.init(
            object : ExtractorOutput {
                override fun track(id: Int, type: Int): TrackOutput = trackOutput

                override fun endTracks() = Unit

                override fun seekMap(seekMap: SeekMap) {
                    capturedSeekMap = seekMap
                }
            },
        )
        var currentInput = byteArrayInput(
            data = data,
            reportedLength = reportedLength,
            startPosition = 0L,
        )
        val seekHolder = PositionHolder()
        var iterations = 0
        while (iterations++ < 5000) {
            when (
                extractor.read(
                    currentInput,
                    seekHolder,
                )
            ) {
                Extractor.RESULT_CONTINUE -> {
                    if (stopOnFirstSampleWithSeekMap &&
                        capturedSeekMap != null &&
                        trackOutput.sampleCount > 0
                    ) {
                        break
                    }
                }

                Extractor.RESULT_SEEK -> {
                    currentInput = byteArrayInput(
                        data = data,
                        reportedLength = reportedLength,
                        startPosition = seekHolder.position,
                    )
                }

                Extractor.RESULT_END_OF_INPUT -> break
            }
        }
        return capturedSeekMap
    }

    private fun byteArrayInput(
        data: ByteArray,
        reportedLength: Long,
        startPosition: Long = 0L,
    ): ExtractorInput {
        val reader = ByteArrayDataReader(
            data = data,
            startOffset = startPosition.toInt(),
        )
        return DefaultExtractorInput(
            reader,
            startPosition,
            reportedLength,
        )
    }

    private class ByteArrayDataReader(private val data: ByteArray, startOffset: Int) : DataReader {
        private var offset = startOffset

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (this.offset >= data.size) return C.RESULT_END_OF_INPUT
            val toRead = min(
                length,
                data.size - this.offset,
            )
            System.arraycopy(
                data,
                this.offset,
                buffer,
                offset,
                toRead,
            )
            this.offset += toRead
            return toRead
        }
    }

    private class DummyTrackOutput : TrackOutput {
        var sampleCount = 0
            private set

        override fun format(format: Format) = Unit

        override fun sampleData(
            input: DataReader,
            length: Int,
            allowEndOfInput: Boolean,
            sampleDataPart: Int,
        ): Int {
            val bufferSize = min(
                length,
                4096,
            )
            val buffer = ByteArray(bufferSize)
            val read = input.read(
                buffer,
                0,
                buffer.size,
            )
            if (read == C.RESULT_END_OF_INPUT) {
                if (allowEndOfInput) return C.RESULT_END_OF_INPUT
                throw EOFException()
            }
            return read
        }

        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
            data.skipBytes(length)
        }

        override fun sampleMetadata(
            timeUs: Long,
            flags: Int,
            size: Int,
            offset: Int,
            cryptoData: TrackOutput.CryptoData?,
        ) {
            sampleCount++
        }
    }

    private data class MatroskaFixture(val bytes: ByteArray, val secondClusterPosition: Long)

    private data class FragmentedMp4Fixture(val bytes: ByteArray, val thirdFragmentOffset: Long)

    private fun buildMatroskaWithChainedSeekHeads(hopCount: Int): MatroskaFixture {
        val infoBytes = ebmlMaster(
            0x1549A966,
            ebmlUInt(
                0x2AD7B1,
                1_000_000L,
            ) + ebmlFloat64(
                0x4489,
                10_000.0,
            ),
        )
        val videoBytes = ebmlMaster(
            0xE0,
            ebmlUInt(
                0xB0,
                640L,
            ) + ebmlUInt(
                0xBA,
                360L,
            ),
        )
        val trackEntryBytes = ebmlMaster(
            0xAE,
            ebmlUInt(
                0xD7,
                1L,
            ) + ebmlUInt(
                0x83,
                1L,
            ) + ebmlUInt(
                0x88,
                1L,
            ) + ebmlString(
                0x86,
                "V_VP8",
            ) + videoBytes,
        )
        val tracksBytes = ebmlMaster(
            0x1654AE6B,
            trackEntryBytes,
        )
        val cluster1Bytes = ebmlCluster(timecode = 0L)
        val cluster2Bytes = ebmlCluster(timecode = 5_000L)

        fun buildSeekHead(entries: List<Pair<Int, Long>>): ByteArray {
            val children = ByteArrayOutputStream()
            for ((targetId, relPos) in entries) {
                val entryPayload = ebmlSeekId(targetId) + ebmlUIntFixed(
                    0x53AC,
                    relPos,
                )
                children.write(
                    ebmlMaster(
                        0x4DBB,
                        entryPayload,
                    ),
                )
            }
            return ebmlMaster(
                0x114D9B74,
                children.toByteArray(),
            )
        }

        val placeholderSeekHead1 = buildSeekHead(
            listOf(
                0x1549A966 to 0L,
                0x1654AE6B to 0L,
                0x114D9B74 to 0L,
            ),
        )
        val placeholderChainedSeekHead = buildSeekHead(listOf(0x114D9B74 to 0L))
        val infoRel = placeholderSeekHead1.size.toLong()
        val tracksRel = infoRel + infoBytes.size
        val cluster1Rel = tracksRel + tracksBytes.size
        val cluster2Rel = cluster1Rel + cluster1Bytes.size
        var cursorRel = cluster2Rel + cluster2Bytes.size

        val chainedSeekHeadsRel = mutableListOf<Long>()
        for (i in 0 until hopCount) {
            chainedSeekHeadsRel += cursorRel
            cursorRel += placeholderChainedSeekHead.size
        }
        val cuesRel = cursorRel

        val thirdSeekTarget = if (hopCount == 0) {
            0x1C53BB6B to cuesRel
        } else {
            0x114D9B74 to chainedSeekHeadsRel.first()
        }
        val seekHead1 = buildSeekHead(
            listOf(
                0x1549A966 to infoRel,
                0x1654AE6B to tracksRel,
                thirdSeekTarget,
            ),
        )
        val chainedHeads = (0 until hopCount).map { index ->
            if (index < hopCount - 1) {
                buildSeekHead(listOf(0x114D9B74 to chainedSeekHeadsRel[index + 1]))
            } else {
                buildSeekHead(listOf(0x1C53BB6B to cuesRel))
            }
        }
        val cue1 = ebmlMaster(
            0xBB,
            ebmlUInt(
                0xB3,
                0L,
            ) + ebmlMaster(
                0xB7,
                ebmlUInt(
                    0xF7,
                    1L,
                ) + ebmlUIntFixed(
                    0xF1,
                    cluster1Rel,
                ),
            ),
        )
        val cue2 = ebmlMaster(
            0xBB,
            ebmlUInt(
                0xB3,
                5_000L,
            ) + ebmlMaster(
                0xB7,
                ebmlUInt(
                    0xF7,
                    1L,
                ) + ebmlUIntFixed(
                    0xF1,
                    cluster2Rel,
                ),
            ),
        )
        val cuesBytes = ebmlMaster(
            0x1C53BB6B,
            cue1 + cue2,
        )

        val segmentBody = ByteArrayOutputStream().apply {
            write(seekHead1)
            write(infoBytes)
            write(tracksBytes)
            write(cluster1Bytes)
            write(cluster2Bytes)
            chainedHeads.forEach { write(it) }
            write(cuesBytes)
        }.toByteArray()

        val ebmlHeader = ebmlHeaderBytes()
        val segmentPrefix = ebmlIdBytes(0x18538067) + ebmlFixedSize8(segmentBody.size.toLong())
        val segmentContentOffset = (ebmlHeader.size + segmentPrefix.size).toLong()
        val fullBytes = ebmlHeader + segmentPrefix + segmentBody
        return MatroskaFixture(
            bytes = fullBytes,
            secondClusterPosition = segmentContentOffset + cluster2Rel,
        )
    }

    private fun buildMatroskaWithCyclicSeekHeads(): ByteArray {
        val infoBytes = ebmlMaster(
            0x1549A966,
            ebmlUInt(
                0x2AD7B1,
                1_000_000L,
            ) + ebmlFloat64(
                0x4489,
                10_000.0,
            ),
        )
        val videoBytes = ebmlMaster(
            0xE0,
            ebmlUInt(
                0xB0,
                640L,
            ) + ebmlUInt(
                0xBA,
                360L,
            ),
        )
        val tracksBytes = ebmlMaster(
            0x1654AE6B,
            ebmlMaster(
                0xAE,
                ebmlUInt(
                    0xD7,
                    1L,
                ) + ebmlUInt(
                    0x83,
                    1L,
                ) + ebmlString(
                    0x86,
                    "V_VP8",
                ) + videoBytes,
            ),
        )
        val clusterBytes = ebmlCluster(timecode = 0L)

        fun seekHeadSingle(targetOffset: Long): ByteArray = ebmlMaster(
            0x114D9B74,
            ebmlMaster(
                0x4DBB,
                ebmlSeekId(0x114D9B74) + ebmlUIntFixed(
                    0x53AC,
                    targetOffset,
                ),
            ),
        )

        val dummy = seekHeadSingle(0L)
        val seekHead2Rel = (dummy.size + infoBytes.size + tracksBytes.size + clusterBytes.size)
            .toLong()
        val seekHead1 = seekHeadSingle(seekHead2Rel)
        val seekHead2 = seekHeadSingle(0L)
        val segmentBody = seekHead1 + infoBytes + tracksBytes + clusterBytes + seekHead2
        val ebmlHeader = ebmlHeaderBytes()
        val segmentPrefix = ebmlIdBytes(0x18538067) + ebmlFixedSize8(segmentBody.size.toLong())
        return ebmlHeader + segmentPrefix + segmentBody
    }

    private fun ebmlHeaderBytes(): ByteArray = ebmlMaster(
        0x1A45DFA3,
        ebmlUInt(
            0x4286,
            1L,
        ) + ebmlString(
            0x4282,
            "matroska",
        ) + ebmlUInt(
            0x4287,
            2L,
        ) + ebmlUInt(
            0x4285,
            2L,
        ),
    )

    private fun ebmlCluster(timecode: Long): ByteArray {
        val simpleBlockPayload = byteArrayOf(
            0x81.toByte(),
            0x00,
            0x00,
            0x80.toByte(),
            0x00,
            0x01,
            0x02,
            0x03,
        )
        val blockElement = ebmlIdBytes(0xA3) +
            ebmlFixedSize8(simpleBlockPayload.size.toLong()) +
            simpleBlockPayload
        return ebmlMaster(
            0x1F43B675,
            ebmlUInt(
                0xE7,
                timecode,
            ) + blockElement,
        )
    }

    private fun ebmlMaster(id: Int, payload: ByteArray): ByteArray =
        ebmlIdBytes(id) + ebmlFixedSize8(payload.size.toLong()) + payload

    private fun ebmlString(id: Int, value: String): ByteArray {
        val bytes = value.toByteArray(Charsets.US_ASCII)
        return ebmlIdBytes(id) + ebmlFixedSize8(bytes.size.toLong()) + bytes
    }

    private fun ebmlSeekId(targetId: Int): ByteArray {
        val idBytes = ebmlIdBytes(targetId)
        return ebmlIdBytes(0x53AB) + ebmlFixedSize8(idBytes.size.toLong()) + idBytes
    }

    private fun ebmlUInt(id: Int, value: Long): ByteArray =
        ebmlIdBytes(id) + ebmlFixedSize8(8L) + ByteBuffer.allocate(8).putLong(value).array()

    private fun ebmlUIntFixed(id: Int, value: Long): ByteArray = ebmlUInt(
        id,
        value,
    )

    private fun ebmlFloat64(id: Int, value: Double): ByteArray =
        ebmlIdBytes(id) + ebmlFixedSize8(8L) + ByteBuffer.allocate(8).putDouble(value).array()

    private fun ebmlIdBytes(id: Int): ByteArray = when {
        id <= 0xFF -> byteArrayOf(id.toByte())

        id <= 0xFFFF -> byteArrayOf(
            (id ushr 8).toByte(),
            id.toByte(),
        )

        id <= 0xFFFFFF -> byteArrayOf(
            (id ushr 16).toByte(),
            (id ushr 8).toByte(),
            id.toByte(),
        )

        else -> byteArrayOf(
            (id ushr 24).toByte(),
            (id ushr 16).toByte(),
            (id ushr 8).toByte(),
            id.toByte(),
        )
    }

    private fun ebmlFixedSize8(size: Long): ByteArray = ByteBuffer.allocate(8)
        .putLong(0x0100_0000_0000_0000L or size)
        .array()

    private fun buildAdtsStream(frameCount: Int): ByteArray {
        val frameSize = 128
        val out = ByteArrayOutputStream(frameCount * frameSize)
        repeat(frameCount) {
            val frame = ByteArray(frameSize)
            frame[0] = 0xFF.toByte()
            frame[1] = 0xF1.toByte()
            frame[2] = 0x50.toByte()
            frame[3] = (0x80 or ((frameSize ushr 11) and 0x03)).toByte()
            frame[4] = ((frameSize ushr 3) and 0xFF).toByte()
            frame[5] = (((frameSize and 0x07) shl 5) or 0x1F).toByte()
            frame[6] = 0xFC.toByte()
            out.write(frame)
        }
        return out.toByteArray()
    }

    private fun buildTsWithSparsePcrPackets(): ByteArray {
        val packetSize = TsExtractor.TS_PACKET_SIZE
        val totalPackets = 2400
        val out = ByteArrayOutputStream(totalPackets * packetSize)
        val patSection = byteArrayOf(
            0x00,
            0xB0.toByte(),
            0x0D,
            0x00,
            0x01,
            0xC1.toByte(),
            0x00,
            0x00,
            0x00,
            0x01,
            0xF0.toByte(),
            0x00,
        )
        val pmtSection = byteArrayOf(
            0x02,
            0xB0.toByte(),
            0x12,
            0x00,
            0x01,
            0xC1.toByte(),
            0x00,
            0x00,
            0xE1.toByte(),
            0x00,
            0xF0.toByte(),
            0x00,
            0x0F,
            0xE1.toByte(),
            0x01,
            0xF0.toByte(),
            0x00,
        )
        val adtsPesPayload = byteArrayOf(
            0x00,
            0x00,
            0x01,
            0xC0.toByte(),
            0x00,
            0x10,
            0x80.toByte(),
            0x80.toByte(),
            0x05,
            0x21,
            0x00,
            0x01,
            0x00,
            0x01,
            0xFF.toByte(),
            0xF1.toByte(),
            0x50.toByte(),
            0x80.toByte(),
            0x01,
            0x1F,
            0xFC.toByte(),
            0x00,
        )
        val firstPcrIndex = 800
        val lastPcrIndex = totalPackets - 800
        for (index in 0 until totalPackets) {
            val packet = when (index) {
                0 -> buildTsSectionPacket(
                    pid = 0x0000,
                    sectionWithoutCrc = patSection,
                )

                1 -> buildTsSectionPacket(
                    pid = 0x1000,
                    sectionWithoutCrc = pmtSection,
                )

                2 -> buildTsPesPacket(
                    pid = 0x0101,
                    payload = adtsPesPayload,
                )

                firstPcrIndex -> buildTsPcrPacket(
                    pid = 0x0100,
                    pcrBase90kHz = 0L,
                )

                lastPcrIndex -> buildTsPcrPacket(
                    pid = 0x0100,
                    pcrBase90kHz = 900_000L,
                )

                else -> buildTsNullPacket()
            }
            out.write(packet)
        }
        return out.toByteArray()
    }

    private fun buildTsWithMultipleAdtsFrames(): ByteArray {
        val packetSize = TsExtractor.TS_PACKET_SIZE
        val totalPackets = 12
        val out = ByteArrayOutputStream(totalPackets * packetSize)
        val patSection = byteArrayOf(
            0x00,
            0xB0.toByte(),
            0x0D,
            0x00,
            0x01,
            0xC1.toByte(),
            0x00,
            0x00,
            0x00,
            0x01,
            0xF0.toByte(),
            0x00,
        )
        val pmtSection = byteArrayOf(
            0x02,
            0xB0.toByte(),
            0x12,
            0x00,
            0x01,
            0xC1.toByte(),
            0x00,
            0x00,
            0xE1.toByte(),
            0x00,
            0xF0.toByte(),
            0x00,
            0x0F,
            0xE1.toByte(),
            0x01,
            0xF0.toByte(),
            0x00,
        )
        val singleAdtsFrame = byteArrayOf(
            0xFF.toByte(),
            0xF1.toByte(),
            0x50.toByte(),
            0x80.toByte(),
            0x01,
            0x1F,
            0xFC.toByte(),
            0x00,
        )
        val pesHeader = byteArrayOf(
            0x00,
            0x00,
            0x01,
            0xC0.toByte(),
            0x00,
            0x28,
            0x80.toByte(),
            0x80.toByte(),
            0x05,
            0x21,
            0x00,
            0x01,
            0x00,
            0x01,
        )
        val adtsPesPayload = ByteArrayOutputStream().apply {
            write(pesHeader)
            repeat(4) { write(singleAdtsFrame) }
        }.toByteArray()
        for (index in 0 until totalPackets) {
            val packet = when (index) {
                0 -> buildTsSectionPacket(
                    pid = 0x0000,
                    sectionWithoutCrc = patSection,
                )

                1 -> buildTsSectionPacket(
                    pid = 0x1000,
                    sectionWithoutCrc = pmtSection,
                )

                2, 3, 4 -> buildTsPesPacket(
                    pid = 0x0101,
                    payload = adtsPesPayload,
                )

                5 -> buildTsPcrPacket(
                    pid = 0x0100,
                    pcrBase90kHz = 0L,
                )

                10 -> buildTsPcrPacket(
                    pid = 0x0100,
                    pcrBase90kHz = 450_000L,
                )

                else -> buildTsNullPacket()
            }
            out.write(packet)
        }
        return out.toByteArray()
    }

    private fun buildTsSectionPacket(pid: Int, sectionWithoutCrc: ByteArray): ByteArray {
        val packet = ByteArray(TsExtractor.TS_PACKET_SIZE) { 0xFF.toByte() }
        packet[0] = TsExtractor.TS_SYNC_BYTE.toByte()
        packet[1] = (0x40 or ((pid ushr 8) and 0x1F)).toByte()
        packet[2] = (pid and 0xFF).toByte()
        packet[3] = 0x10
        packet[4] = 0x00
        System.arraycopy(
            sectionWithoutCrc,
            0,
            packet,
            5,
            sectionWithoutCrc.size,
        )
        val crc = Util.crc32(
            sectionWithoutCrc,
            0,
            sectionWithoutCrc.size,
            -1,
        )
        val crcOffset = 5 + sectionWithoutCrc.size
        packet[crcOffset] = (crc ushr 24).toByte()
        packet[crcOffset + 1] = (crc ushr 16).toByte()
        packet[crcOffset + 2] = (crc ushr 8).toByte()
        packet[crcOffset + 3] = crc.toByte()
        return packet
    }

    private fun buildTsPesPacket(pid: Int, payload: ByteArray): ByteArray {
        val packet = ByteArray(TsExtractor.TS_PACKET_SIZE) { 0xFF.toByte() }
        packet[0] = TsExtractor.TS_SYNC_BYTE.toByte()
        packet[1] = (0x40 or ((pid ushr 8) and 0x1F)).toByte()
        packet[2] = (pid and 0xFF).toByte()
        packet[3] = 0x30
        val adaptationLength = TsExtractor.TS_PACKET_SIZE - 5 - payload.size
        packet[4] = adaptationLength.toByte()
        packet[5] = 0x00
        System.arraycopy(
            payload,
            0,
            packet,
            TsExtractor.TS_PACKET_SIZE - payload.size,
            payload.size,
        )
        return packet
    }

    private fun buildTsPcrPacket(pid: Int, pcrBase90kHz: Long): ByteArray {
        val packet = ByteArray(TsExtractor.TS_PACKET_SIZE) { 0xFF.toByte() }
        packet[0] = TsExtractor.TS_SYNC_BYTE.toByte()
        packet[1] = ((pid ushr 8) and 0x1F).toByte()
        packet[2] = (pid and 0xFF).toByte()
        packet[3] = 0x20
        packet[4] = 183.toByte()
        packet[5] = 0x10
        packet[6] = ((pcrBase90kHz ushr 25) and 0xFF).toByte()
        packet[7] = ((pcrBase90kHz ushr 17) and 0xFF).toByte()
        packet[8] = ((pcrBase90kHz ushr 9) and 0xFF).toByte()
        packet[9] = ((pcrBase90kHz ushr 1) and 0xFF).toByte()
        packet[10] = (((pcrBase90kHz and 1L) shl 7) or 0x7E).toByte()
        packet[11] = 0x00
        return packet
    }

    private fun buildTsNullPacket(): ByteArray {
        val packet = ByteArray(TsExtractor.TS_PACKET_SIZE) { 0xFF.toByte() }
        packet[0] = TsExtractor.TS_SYNC_BYTE.toByte()
        packet[1] = 0x1F
        packet[2] = 0xFF.toByte()
        packet[3] = 0x10
        return packet
    }

    private fun buildFragmentedMp4WithThreeSidxBoxes(): FragmentedMp4Fixture {
        val ftyp = mp4Box(
            "ftyp",
            "isom".toByteArray() + ByteBuffer.allocate(4).putInt(0x200).array() +
                "isomiso6".toByteArray(),
        )
        val mvhd = mp4FullBox(
            "mvhd",
            0,
            0,
            ByteBuffer.allocate(96).apply {
                putInt(0)
                putInt(0)
                putInt(1000)
                putInt(0)
                putInt(0x00010000)
                putShort(0x0100)
                position(position() + 10)
                putInt(0x00010000)
                position(position() + 12)
                putInt(0x00010000)
                position(position() + 12)
                putInt(0x40000000)
                position(position() + 24)
                putInt(2)
            }.array(),
        )
        val tkhd = mp4FullBox(
            "tkhd",
            0,
            3,
            ByteBuffer.allocate(80).apply {
                putInt(0)
                putInt(0)
                putInt(1)
                putInt(0)
                putInt(0)
                position(position() + 16)
                putInt(0x00010000)
                position(position() + 12)
                putInt(0x00010000)
                position(position() + 12)
                putInt(0x40000000)
                putInt(640 shl 16)
                putInt(360 shl 16)
            }.array(),
        )
        val mdhd = mp4FullBox(
            "mdhd",
            0,
            0,
            ByteBuffer.allocate(20).apply {
                putInt(0)
                putInt(0)
                putInt(1000)
                putInt(0)
                putShort(0x55C4)
                putShort(0)
            }.array(),
        )
        val hdlr = mp4FullBox(
            "hdlr",
            0,
            0,
            ByteBuffer.allocate(25).apply {
                putInt(0)
                put("vide".toByteArray())
                putInt(0)
                putInt(0)
                putInt(0)
                put(0)
            }.array(),
        )
        val vmhd = mp4FullBox(
            "vmhd",
            0,
            1,
            ByteArray(8),
        )
        val dref = mp4FullBox(
            "dref",
            0,
            0,
            ByteBuffer.allocate(4).putInt(1).array() + mp4FullBox(
                "url ",
                0,
                1,
                ByteArray(0),
            ),
        )
        val dinf = mp4Box(
            "dinf",
            dref,
        )
        val avcC = mp4Box(
            "avcC",
            byteArrayOf(
                1,
                0x42,
                0xE0.toByte(),
                0x1E,
                0xFF.toByte(),
                0xE0.toByte(),
                0x00,
            ),
        )
        val avc1Body = ByteBuffer.allocate(78).apply {
            position(6)
            putShort(1)
            position(24)
            putShort(640)
            putShort(360)
            putInt(0x00480000)
            putInt(0x00480000)
            position(40)
            putShort(1)
            position(74)
            putShort(24)
            putShort(-1)
        }.array() + avcC
        val stsd = mp4FullBox(
            "stsd",
            0,
            0,
            ByteBuffer.allocate(4).putInt(1).array() + mp4Box(
                "avc1",
                avc1Body,
            ),
        )
        val emptyTable = ByteBuffer.allocate(4).putInt(0).array()
        val stbl = mp4Box(
            "stbl",
            stsd +
                mp4FullBox(
                    "stts",
                    0,
                    0,
                    emptyTable,
                ) +
                mp4FullBox(
                    "stsc",
                    0,
                    0,
                    emptyTable,
                ) +
                mp4FullBox(
                    "stsz",
                    0,
                    0,
                    ByteArray(8),
                ) +
                mp4FullBox(
                    "stco",
                    0,
                    0,
                    emptyTable,
                ),
        )
        val minf = mp4Box(
            "minf",
            vmhd + dinf + stbl,
        )
        val mdia = mp4Box(
            "mdia",
            mdhd + hdlr + minf,
        )
        val trak = mp4Box(
            "trak",
            tkhd + mdia,
        )
        val trex = mp4FullBox(
            "trex",
            0,
            0,
            ByteBuffer.allocate(20).apply {
                putInt(1)
                putInt(1)
                putInt(1000)
                putInt(0)
                putInt(0)
            }.array(),
        )
        val mvex = mp4Box(
            "mvex",
            trex,
        )
        val moov = mp4Box(
            "moov",
            mvhd + trak + mvex,
        )
        val fragment1 = buildMp4Fragment(sequenceNumber = 1)
        val fragment2 = buildMp4Fragment(sequenceNumber = 2)
        val fragment3 = buildMp4Fragment(sequenceNumber = 3)
        val sidxSize = buildSidxBox(
            earliestPresentationTime = 0,
            firstOffset = 0,
            subsegmentDuration = 5000,
            referencedSize = fragment1.size,
        ).size
        val sidx1 = buildSidxBox(
            earliestPresentationTime = 0,
            firstOffset = sidxSize,
            subsegmentDuration = 5000,
            referencedSize = fragment1.size,
        )
        val sidx2 = buildSidxBox(
            earliestPresentationTime = 5000,
            firstOffset = fragment1.size,
            subsegmentDuration = 5000,
            referencedSize = fragment2.size,
        )
        val sidx3 = buildSidxBox(
            earliestPresentationTime = 10000,
            firstOffset = 0,
            subsegmentDuration = 5000,
            referencedSize = fragment3.size,
        )
        val bytes = ftyp + moov + sidx1 + sidx2 + fragment1 + fragment2 + sidx3 + fragment3
        val thirdFragmentOffset = (bytes.size - fragment3.size).toLong()
        return FragmentedMp4Fixture(
            bytes = bytes,
            thirdFragmentOffset = thirdFragmentOffset,
        )
    }

    private fun buildMp4Fragment(sequenceNumber: Int): ByteArray {
        val samplePayload = byteArrayOf(
            0x00,
            0x00,
            0x00,
            0x04,
            0x65,
            0x88.toByte(),
            0x84.toByte(),
            0x21,
        )
        val mfhd = mp4FullBox(
            "mfhd",
            0,
            0,
            ByteBuffer.allocate(4).putInt(sequenceNumber).array(),
        )
        val tfhd = mp4FullBox(
            "tfhd",
            0,
            0x020000,
            ByteBuffer.allocate(4).putInt(1).array(),
        )
        val mdat = mp4Box(
            "mdat",
            samplePayload,
        )
        val trunPlaceholder = mp4FullBox(
            "trun",
            0,
            0x000301,
            ByteBuffer.allocate(16).apply {
                putInt(1)
                putInt(0)
                putInt(5000)
                putInt(samplePayload.size)
            }.array(),
        )
        val trafPlaceholder = mp4Box(
            "traf",
            tfhd + trunPlaceholder,
        )
        val moofSize = 8 + mfhd.size + trafPlaceholder.size
        val trun = mp4FullBox(
            "trun",
            0,
            0x000301,
            ByteBuffer.allocate(16).apply {
                putInt(1)
                putInt(moofSize + 8)
                putInt(5000)
                putInt(samplePayload.size)
            }.array(),
        )
        val moof = mp4Box(
            "moof",
            mfhd + mp4Box(
                "traf",
                tfhd + trun,
            ),
        )
        return moof + mdat
    }

    private fun buildSidxBox(
        earliestPresentationTime: Int,
        firstOffset: Int,
        subsegmentDuration: Int,
        referencedSize: Int,
    ): ByteArray = mp4FullBox(
        "sidx",
        0,
        0,
        ByteBuffer.allocate(32).apply {
            putInt(1)
            putInt(1000)
            putInt(earliestPresentationTime)
            putInt(firstOffset)
            putShort(0)
            putShort(1)
            putInt(referencedSize)
            putInt(subsegmentDuration)
            putInt(0)
        }.array(),
    )

    private fun buildFastStartMp4WithThreeSamples(): ByteArray {
        val ftyp = mp4Box(
            "ftyp",
            "isom".toByteArray() + ByteBuffer.allocate(4).putInt(0x200).array() +
                "isomiso2".toByteArray(),
        )
        val mvhd = mp4FullBox(
            "mvhd",
            0,
            0,
            ByteBuffer.allocate(96).apply {
                putInt(0)
                putInt(0)
                putInt(1000)
                putInt(15000)
                putInt(0x00010000)
                putShort(0x0100)
                position(position() + 10)
                putInt(0x00010000)
                position(position() + 12)
                putInt(0x00010000)
                position(position() + 12)
                putInt(0x40000000)
                position(position() + 24)
                putInt(2)
            }.array(),
        )
        val tkhd = mp4FullBox(
            "tkhd",
            0,
            3,
            ByteBuffer.allocate(80).apply {
                putInt(0)
                putInt(0)
                putInt(1)
                putInt(0)
                putInt(15000)
                position(position() + 16)
                putInt(0x00010000)
                position(position() + 12)
                putInt(0x00010000)
                position(position() + 12)
                putInt(0x40000000)
                putInt(640 shl 16)
                putInt(360 shl 16)
            }.array(),
        )
        val mdhd = mp4FullBox(
            "mdhd",
            0,
            0,
            ByteBuffer.allocate(20).apply {
                putInt(0)
                putInt(0)
                putInt(1000)
                putInt(15000)
                putShort(0x55C4)
                putShort(0)
            }.array(),
        )
        val hdlr = mp4FullBox(
            "hdlr",
            0,
            0,
            ByteBuffer.allocate(25).apply {
                putInt(0)
                put("vide".toByteArray())
                putInt(0)
                putInt(0)
                putInt(0)
                put(0)
            }.array(),
        )
        val vmhd = mp4FullBox(
            "vmhd",
            0,
            1,
            ByteArray(8),
        )
        val dref = mp4FullBox(
            "dref",
            0,
            0,
            ByteBuffer.allocate(4).putInt(1).array() + mp4FullBox(
                "url ",
                0,
                1,
                ByteArray(0),
            ),
        )
        val dinf = mp4Box(
            "dinf",
            dref,
        )
        val avcC = mp4Box(
            "avcC",
            byteArrayOf(
                1,
                0x42,
                0xE0.toByte(),
                0x1E,
                0xFF.toByte(),
                0xE0.toByte(),
                0x00,
            ),
        )
        val avc1Body = ByteBuffer.allocate(78).apply {
            position(6)
            putShort(1)
            position(24)
            putShort(640)
            putShort(360)
            putInt(0x00480000)
            putInt(0x00480000)
            position(40)
            putShort(1)
            position(74)
            putShort(24)
            putShort(-1)
        }.array() + avcC
        val stsd = mp4FullBox(
            "stsd",
            0,
            0,
            ByteBuffer.allocate(4).putInt(1).array() + mp4Box(
                "avc1",
                avc1Body,
            ),
        )
        val stts = mp4FullBox(
            "stts",
            0,
            0,
            ByteBuffer.allocate(12).apply {
                putInt(1)
                putInt(3)
                putInt(5000)
            }.array(),
        )
        val stsc = mp4FullBox(
            "stsc",
            0,
            0,
            ByteBuffer.allocate(16).apply {
                putInt(1)
                putInt(1)
                putInt(1)
                putInt(1)
            }.array(),
        )
        val sampleSize = 256
        val stsz = mp4FullBox(
            "stsz",
            0,
            0,
            ByteBuffer.allocate(8).apply {
                putInt(sampleSize)
                putInt(3)
            }.array(),
        )
        val stss = mp4FullBox(
            "stss",
            0,
            0,
            ByteBuffer.allocate(16).apply {
                putInt(3)
                putInt(1)
                putInt(2)
                putInt(3)
            }.array(),
        )

        fun buildMoov(chunkOffsets: IntArray): ByteArray {
            val stco = mp4FullBox(
                "stco",
                0,
                0,
                ByteBuffer.allocate(4 + chunkOffsets.size * 4).apply {
                    putInt(chunkOffsets.size)
                    chunkOffsets.forEach(::putInt)
                }.array(),
            )
            val stbl = mp4Box(
                "stbl",
                stsd + stts + stsc + stsz + stss + stco,
            )
            val minf = mp4Box(
                "minf",
                vmhd + dinf + stbl,
            )
            val mdia = mp4Box(
                "mdia",
                mdhd + hdlr + minf,
            )
            val trak = mp4Box(
                "trak",
                tkhd + mdia,
            )
            return mp4Box(
                "moov",
                mvhd + trak,
            )
        }

        val placeholderMoov = buildMoov(
            intArrayOf(
                0,
                0,
                0,
            ),
        )
        val mdatDataStart = ftyp.size + placeholderMoov.size + 8
        val moov = buildMoov(
            intArrayOf(
                mdatDataStart,
                mdatDataStart + sampleSize,
                mdatDataStart + sampleSize * 2,
            ),
        )
        val sampleBytes = ByteBuffer.allocate(sampleSize * 3).apply {
            repeat(3) {
                putInt(sampleSize - 4)
                put(0x65.toByte())
                position(position() + sampleSize - 5)
            }
        }.array()
        val mdat = mp4Box(
            "mdat",
            sampleBytes,
        )
        return ftyp + moov + mdat
    }

    private fun mp4FullBox(type: String, version: Int, flags: Int, payload: ByteArray): ByteArray {
        val full = ByteBuffer.allocate(4 + payload.size).apply {
            putInt((version shl 24) or (flags and 0x00FFFFFF))
            put(payload)
        }.array()
        return mp4Box(
            type,
            full,
        )
    }

    private fun mp4Box(type: String, payload: ByteArray): ByteArray =
        ByteBuffer.allocate(8 + payload.size).apply {
            putInt(8 + payload.size)
            put(type.toByteArray(Charsets.US_ASCII))
            put(payload)
        }.array()
}
