package dev.anilbeesetti.nextplayer.feature.player.service

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.ForwardingExtractor
import androidx.media3.extractor.IndexSeekMap
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.extractor.ts.TsExtractor
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegSubtitleExtractorsFactory
import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException

internal const val TS_TIMESTAMP_SEARCH_BYTES = 2500 * TsExtractor.TS_PACKET_SIZE

@UnstableApi
internal fun createConfiguredDefaultExtractorsFactory(): DefaultExtractorsFactory =
    DefaultExtractorsFactory()
        .setFragmentedMp4ExtractorFlags(FragmentedMp4Extractor.FLAG_MERGE_FRAGMENTED_SIDX)
        .setConstantBitrateSeekingEnabled(true)
        .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ENABLE_HDMV_DTS_AUDIO_STREAMS)
        .setTsExtractorTimestampSearchBytes(TS_TIMESTAMP_SEARCH_BYTES)

@UnstableApi
internal fun createStreamExtractorsFactory(
    delegate: ExtractorsFactory = FfmpegSubtitleExtractorsFactory(
        createConfiguredDefaultExtractorsFactory(),
    ),
): ExtractorsFactory = StreamExtractorsFactory(delegate)

@UnstableApi
private class StreamExtractorsFactory(private val delegate: ExtractorsFactory) :
    ExtractorsFactory by delegate {
    override fun createExtractors(): Array<Extractor> = wrapExtractors(delegate.createExtractors())

    override fun createExtractors(
        uri: Uri,
        responseHeaders: Map<String, List<String>>,
    ): Array<Extractor> = wrapExtractors(
        delegate.createExtractors(
            uri,
            responseHeaders,
        ),
    )

    private fun wrapExtractors(extractors: Array<Extractor>): Array<Extractor> =
        Array(extractors.size) { index ->
            val extractor = extractors[index]
            if (extractor.underlyingImplementation is MatroskaExtractor) {
                ChainedSeekHeadMatroskaExtractor(extractor)
            } else {
                extractor
            }
        }
}

@UnstableApi
internal class ChainedSeekHeadMatroskaExtractor(private val delegate: Extractor) :
    ForwardingExtractor(delegate) {
    private enum class ResolutionPhase {
        IDLE,
        SCAN_SEGMENT_HEAD,
        READ_SEEK_HEAD,
        READ_TRACKS,
        READ_CUES,
    }

    private data class CueEntry(val timeUs: Long, val clusterPosition: Long)

    private var realOutput: ExtractorOutput? = null
    private var pendingUnseekableSeekMap: SeekMap? = null
    private var resolved = false
    private var phase = ResolutionPhase.IDLE

    private var resumePosition = C.INDEX_UNSET.toLong()
    private var resumeResult = Extractor.RESULT_CONTINUE
    private var segmentContentPosition = C.INDEX_UNSET.toLong()
    private var segmentEndPosition = Long.MAX_VALUE
    private var timecodeScale = DEFAULT_TIMECODE_SCALE
    private var cuesPosition = C.INDEX_UNSET.toLong()
    private var tracksPosition = C.INDEX_UNSET.toLong()
    private var currentSeekHeadTarget = C.INDEX_UNSET.toLong()

    private var defaultVideoTrackNumber = C.INDEX_UNSET
    private var firstVideoTrackNumber = C.INDEX_UNSET
    private var defaultAudioTrackNumber = C.INDEX_UNSET
    private var firstAudioTrackNumber = C.INDEX_UNSET
    private var firstAnyTrackNumber = C.INDEX_UNSET

    private val scratch = ByteArray(8)
    private val visitedSeekHeads = linkedSetOf<Long>()
    private val pendingSeekHeads = ArrayDeque<Long>()
    private val perTrackCues = linkedMapOf<Int, MutableList<CueEntry>>()

    override fun init(output: ExtractorOutput) {
        realOutput = output
        delegate.init(
            object : ExtractorOutput by output {
                override fun seekMap(seekMap: SeekMap) {
                    if (resolved || seekMap.isSeekable) {
                        resolved = true
                        pendingUnseekableSeekMap = null
                        output.seekMap(seekMap)
                    } else {
                        pendingUnseekableSeekMap = seekMap
                    }
                }
            },
        )
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        if (phase != ResolutionPhase.IDLE) {
            return stepResolveCues(
                input,
                seekPosition,
            )
        }
        val result = delegate.read(
            input,
            seekPosition,
        )
        val fallbackSeekMap = pendingUnseekableSeekMap
        if (!resolved && fallbackSeekMap != null && result != Extractor.RESULT_SEEK) {
            if (input.length == C.LENGTH_UNSET.toLong() ||
                fallbackSeekMap.durationUs == C.TIME_UNSET
            ) {
                resolved = true
                pendingUnseekableSeekMap = null
                realOutput?.seekMap(fallbackSeekMap)
                return result
            }
            resetResolutionState(input.length)
            resumePosition = input.position
            resumeResult = result
            phase = ResolutionPhase.SCAN_SEGMENT_HEAD
            seekPosition.position = 0L
            return Extractor.RESULT_SEEK
        }
        return result
    }

    override fun seek(position: Long, timeUs: Long) {
        if (!resolved) {
            pendingUnseekableSeekMap = null
            phase = ResolutionPhase.IDLE
        }
        delegate.seek(
            position,
            timeUs,
        )
    }

    private fun resetResolutionState(inputLength: Long) {
        segmentContentPosition = C.INDEX_UNSET.toLong()
        segmentEndPosition = inputLength
        timecodeScale = DEFAULT_TIMECODE_SCALE
        cuesPosition = C.INDEX_UNSET.toLong()
        tracksPosition = C.INDEX_UNSET.toLong()
        currentSeekHeadTarget = C.INDEX_UNSET.toLong()
        defaultVideoTrackNumber = C.INDEX_UNSET
        firstVideoTrackNumber = C.INDEX_UNSET
        defaultAudioTrackNumber = C.INDEX_UNSET
        firstAudioTrackNumber = C.INDEX_UNSET
        firstAnyTrackNumber = C.INDEX_UNSET
        visitedSeekHeads.clear()
        pendingSeekHeads.clear()
        perTrackCues.clear()
    }

    private fun stepResolveCues(input: ExtractorInput, seekPosition: PositionHolder): Int = try {
        when (phase) {
            ResolutionPhase.SCAN_SEGMENT_HEAD -> scanSegmentHead(
                input,
                seekPosition,
            )

            ResolutionPhase.READ_SEEK_HEAD -> readSeekHeadStep(
                input,
                seekPosition,
            )

            ResolutionPhase.READ_TRACKS -> readTracksStep(
                input,
                seekPosition,
            )

            ResolutionPhase.READ_CUES -> readCuesStep(
                input,
                seekPosition,
            )

            ResolutionPhase.IDLE -> Extractor.RESULT_CONTINUE
        }
    } catch (interrupted: InterruptedIOException) {
        throw interrupted
    } catch (_: IOException) {
        finishWithFallback(seekPosition)
    }

    private fun scanSegmentHead(input: ExtractorInput, seekPosition: PositionHolder): Int {
        if (input.position != 0L) {
            seekPosition.position = 0L
            return Extractor.RESULT_SEEK
        }
        val inputLength = input.length
        while (input.position < inputLength) {
            val id = readEbmlId(
                input,
                inputLength,
            )
            if (id == RESULT_EOF) {
                return finishWithFallback(seekPosition)
            }
            val size = readEbmlSize(
                input,
                inputLength,
                allowUnknownSize = id == ID_SEGMENT,
            )
            if (id == ID_SEGMENT) {
                segmentContentPosition = input.position
                segmentEndPosition = if (size == C.LENGTH_UNSET.toLong() ||
                    size > inputLength - segmentContentPosition
                ) {
                    inputLength
                } else {
                    segmentContentPosition + size
                }
                break
            }
            if (size < 0L || size > inputLength - input.position) {
                return finishWithFallback(seekPosition)
            }
            skipFully(
                input,
                size,
            )
        }
        if (segmentContentPosition == C.INDEX_UNSET.toLong()) {
            return finishWithFallback(seekPosition)
        }
        while (input.position < segmentEndPosition) {
            val elementStart = input.position
            val id = readEbmlId(
                input,
                segmentEndPosition,
            )
            if (id == RESULT_EOF) {
                break
            }
            val size = readEbmlSize(
                input,
                segmentEndPosition,
                allowUnknownSize = id == ID_CLUSTER,
            )
            if (id == ID_CLUSTER) {
                break
            }
            if (size < 0L || size > segmentEndPosition - input.position) {
                break
            }
            val elementEnd = input.position + size
            when (id) {
                ID_SEEK_HEAD -> {
                    visitedSeekHeads.add(elementStart)
                    parseSeekHead(
                        input,
                        elementEnd,
                    )
                }

                ID_INFO -> parseInfo(
                    input,
                    elementEnd,
                )

                ID_TRACKS -> parseTracks(
                    input,
                    elementEnd,
                )

                ID_CUES -> {
                    if (cuesPosition == C.INDEX_UNSET.toLong()) {
                        cuesPosition = elementStart
                    }
                    skipFully(
                        input,
                        elementEnd - input.position,
                    )
                }

                else -> skipFully(
                    input,
                    elementEnd - input.position,
                )
            }
        }
        return advanceAfterSeekHead(seekPosition)
    }

    private fun readSeekHeadStep(input: ExtractorInput, seekPosition: PositionHolder): Int {
        if (input.position != currentSeekHeadTarget) {
            seekPosition.position = currentSeekHeadTarget
            return Extractor.RESULT_SEEK
        }
        val id = readEbmlId(
            input,
            segmentEndPosition,
        )
        if (id != ID_SEEK_HEAD) {
            return advanceAfterSeekHead(seekPosition)
        }
        val size = readEbmlSize(
            input,
            segmentEndPosition,
            allowUnknownSize = false,
        )
        if (size < 0L || size > segmentEndPosition - input.position) {
            return advanceAfterSeekHead(seekPosition)
        }
        parseSeekHead(
            input,
            input.position + size,
        )
        return advanceAfterSeekHead(seekPosition)
    }

    private fun readTracksStep(input: ExtractorInput, seekPosition: PositionHolder): Int {
        if (input.position != tracksPosition) {
            seekPosition.position = tracksPosition
            return Extractor.RESULT_SEEK
        }
        val id = readEbmlId(
            input,
            segmentEndPosition,
        )
        if (id == ID_TRACKS) {
            val size = readEbmlSize(
                input,
                segmentEndPosition,
                allowUnknownSize = false,
            )
            if (size >= 0L && size <= segmentEndPosition - input.position) {
                parseTracks(
                    input,
                    input.position + size,
                )
            }
        }
        tracksPosition = C.INDEX_UNSET.toLong()
        phase = ResolutionPhase.READ_CUES
        seekPosition.position = cuesPosition
        return Extractor.RESULT_SEEK
    }

    private fun readCuesStep(input: ExtractorInput, seekPosition: PositionHolder): Int {
        if (input.position != cuesPosition) {
            seekPosition.position = cuesPosition
            return Extractor.RESULT_SEEK
        }
        val id = readEbmlId(
            input,
            segmentEndPosition,
        )
        if (id != ID_CUES) {
            return finishWithFallback(seekPosition)
        }
        val size = readEbmlSize(
            input,
            segmentEndPosition,
            allowUnknownSize = false,
        )
        if (size < 0L || size > segmentEndPosition - input.position) {
            return finishWithFallback(seekPosition)
        }
        parseCues(
            input,
            input.position + size,
        )
        return finishWithBuiltSeekMap(seekPosition)
    }

    private fun advanceAfterSeekHead(seekPosition: PositionHolder): Int {
        if (isWithinSegment(cuesPosition)) {
            if (primarySeekTrackNumber() == C.INDEX_UNSET &&
                isWithinSegment(tracksPosition)
            ) {
                phase = ResolutionPhase.READ_TRACKS
                seekPosition.position = tracksPosition
                return Extractor.RESULT_SEEK
            }
            phase = ResolutionPhase.READ_CUES
            seekPosition.position = cuesPosition
            return Extractor.RESULT_SEEK
        }
        while (pendingSeekHeads.isNotEmpty()) {
            val nextTarget = pendingSeekHeads.removeFirst()
            if (isWithinSegment(nextTarget)) {
                currentSeekHeadTarget = nextTarget
                phase = ResolutionPhase.READ_SEEK_HEAD
                seekPosition.position = nextTarget
                return Extractor.RESULT_SEEK
            }
        }
        return finishWithFallback(seekPosition)
    }

    private fun parseSeekHead(input: ExtractorInput, seekHeadEnd: Long) {
        while (input.position < seekHeadEnd) {
            val id = readEbmlId(
                input,
                seekHeadEnd,
            )
            if (id == RESULT_EOF) break
            val size = readEbmlSize(
                input,
                seekHeadEnd,
                allowUnknownSize = false,
            )
            if (size < 0L || size > seekHeadEnd - input.position) throw EOFException()
            val childEnd = input.position + size
            if (id == ID_SEEK) {
                var seekEntryId = C.INDEX_UNSET
                var seekEntryPosition = C.INDEX_UNSET.toLong()
                while (input.position < childEnd) {
                    val subId = readEbmlId(
                        input,
                        childEnd,
                    )
                    if (subId == RESULT_EOF) break
                    val subSize = readEbmlSize(
                        input,
                        childEnd,
                        allowUnknownSize = false,
                    )
                    if (subSize < 0L || subSize > childEnd - input.position) throw EOFException()
                    val subEnd = input.position + subSize
                    when (subId) {
                        ID_SEEK_ID -> seekEntryId = readSeekId(
                            input,
                            subSize.toInt(),
                        )

                        ID_SEEK_POSITION -> seekEntryPosition = readUnsignedInt(
                            input,
                            subSize.toInt(),
                        )

                        else -> skipFully(
                            input,
                            subEnd - input.position,
                        )
                    }
                }
                if (seekEntryPosition >= 0L) {
                    val absPosition = segmentContentPosition + seekEntryPosition
                    if (isWithinSegment(absPosition)) {
                        when (seekEntryId) {
                            ID_SEEK_HEAD -> {
                                if (visitedSeekHeads.size < MAX_SEEK_HEADS &&
                                    visitedSeekHeads.add(absPosition)
                                ) {
                                    pendingSeekHeads.addLast(absPosition)
                                }
                            }

                            ID_CUES -> {
                                if (cuesPosition == C.INDEX_UNSET.toLong()) {
                                    cuesPosition = absPosition
                                }
                            }

                            ID_TRACKS -> {
                                if (tracksPosition == C.INDEX_UNSET.toLong()) {
                                    tracksPosition = absPosition
                                }
                            }
                        }
                    }
                }
            } else {
                skipFully(
                    input,
                    childEnd - input.position,
                )
            }
        }
    }

    private fun parseInfo(input: ExtractorInput, infoEnd: Long) {
        while (input.position < infoEnd) {
            val id = readEbmlId(
                input,
                infoEnd,
            )
            if (id == RESULT_EOF) break
            val size = readEbmlSize(
                input,
                infoEnd,
                allowUnknownSize = false,
            )
            if (size < 0L || size > infoEnd - input.position) throw EOFException()
            val childEnd = input.position + size
            if (id == ID_TIMECODE_SCALE) {
                val parsed = readUnsignedInt(
                    input,
                    size.toInt(),
                )
                if (parsed > 0L) {
                    timecodeScale = parsed
                }
            } else {
                skipFully(
                    input,
                    childEnd - input.position,
                )
            }
        }
    }

    private fun parseTracks(input: ExtractorInput, tracksEnd: Long) {
        while (input.position < tracksEnd) {
            val id = readEbmlId(
                input,
                tracksEnd,
            )
            if (id == RESULT_EOF) break
            val size = readEbmlSize(
                input,
                tracksEnd,
                allowUnknownSize = false,
            )
            if (size < 0L || size > tracksEnd - input.position) throw EOFException()
            val entryEnd = input.position + size
            if (id == ID_TRACK_ENTRY) {
                var trackNumber = C.INDEX_UNSET
                var trackType = C.TRACK_TYPE_UNKNOWN
                var flagDefault = true
                while (input.position < entryEnd) {
                    val subId = readEbmlId(
                        input,
                        entryEnd,
                    )
                    if (subId == RESULT_EOF) break
                    val subSize = readEbmlSize(
                        input,
                        entryEnd,
                        allowUnknownSize = false,
                    )
                    if (subSize < 0L || subSize > entryEnd - input.position) throw EOFException()
                    val subEnd = input.position + subSize
                    when (subId) {
                        ID_TRACK_NUMBER -> trackNumber = readUnsignedInt(
                            input,
                            subSize.toInt(),
                        ).toInt()

                        ID_TRACK_TYPE -> trackType = when (
                            readUnsignedInt(
                                input,
                                subSize.toInt(),
                            ).toInt()
                        ) {
                            1 -> C.TRACK_TYPE_VIDEO
                            2 -> C.TRACK_TYPE_AUDIO
                            17 -> C.TRACK_TYPE_TEXT
                            33 -> C.TRACK_TYPE_METADATA
                            else -> C.TRACK_TYPE_UNKNOWN
                        }

                        ID_FLAG_DEFAULT -> flagDefault = readUnsignedInt(
                            input,
                            subSize.toInt(),
                        ) == 1L

                        else -> skipFully(
                            input,
                            subEnd - input.position,
                        )
                    }
                }
                if (trackNumber != C.INDEX_UNSET) {
                    if (firstAnyTrackNumber == C.INDEX_UNSET) {
                        firstAnyTrackNumber = trackNumber
                    }
                    when (trackType) {
                        C.TRACK_TYPE_VIDEO -> {
                            if (flagDefault) defaultVideoTrackNumber = trackNumber
                            if (firstVideoTrackNumber == C.INDEX_UNSET) {
                                firstVideoTrackNumber = trackNumber
                            }
                        }

                        C.TRACK_TYPE_AUDIO -> {
                            if (flagDefault) defaultAudioTrackNumber = trackNumber
                            if (firstAudioTrackNumber == C.INDEX_UNSET) {
                                firstAudioTrackNumber = trackNumber
                            }
                        }
                    }
                }
            } else {
                skipFully(
                    input,
                    entryEnd - input.position,
                )
            }
        }
    }

    private fun parseCues(input: ExtractorInput, cuesEnd: Long) {
        while (input.position < cuesEnd) {
            val id = readEbmlId(
                input,
                cuesEnd,
            )
            if (id == RESULT_EOF) break
            val size = readEbmlSize(
                input,
                cuesEnd,
                allowUnknownSize = false,
            )
            if (size < 0L || size > cuesEnd - input.position) throw EOFException()
            val pointEnd = input.position + size
            if (id == ID_CUE_POINT) {
                var cueTimeUs = C.TIME_UNSET
                while (input.position < pointEnd) {
                    val subId = readEbmlId(
                        input,
                        pointEnd,
                    )
                    if (subId == RESULT_EOF) break
                    val subSize = readEbmlSize(
                        input,
                        pointEnd,
                        allowUnknownSize = false,
                    )
                    if (subSize < 0L || subSize > pointEnd - input.position) throw EOFException()
                    val subEnd = input.position + subSize
                    when (subId) {
                        ID_CUE_TIME -> {
                            val rawTime = readUnsignedInt(
                                input,
                                subSize.toInt(),
                            )
                            cueTimeUs = Util.scaleLargeTimestamp(
                                rawTime,
                                timecodeScale,
                                1000L,
                            )
                        }

                        ID_CUE_TRACK_POSITIONS -> {
                            var cueTrack = C.INDEX_UNSET
                            var cueClusterPosition = C.INDEX_UNSET.toLong()
                            while (input.position < subEnd) {
                                val posId = readEbmlId(
                                    input,
                                    subEnd,
                                )
                                if (posId == RESULT_EOF) break
                                val posSize = readEbmlSize(
                                    input,
                                    subEnd,
                                    allowUnknownSize = false,
                                )
                                if (posSize < 0L || posSize > subEnd - input.position) {
                                    throw EOFException()
                                }
                                val posFieldEnd = input.position + posSize
                                when (posId) {
                                    ID_CUE_TRACK -> cueTrack = readUnsignedInt(
                                        input,
                                        posSize.toInt(),
                                    ).toInt()

                                    ID_CUE_CLUSTER_POSITION -> {
                                        if (cueClusterPosition == C.INDEX_UNSET.toLong()) {
                                            cueClusterPosition = readUnsignedInt(
                                                input,
                                                posSize.toInt(),
                                            )
                                        } else {
                                            skipFully(
                                                input,
                                                posFieldEnd - input.position,
                                            )
                                        }
                                    }

                                    else -> skipFully(
                                        input,
                                        posFieldEnd - input.position,
                                    )
                                }
                            }
                            if (cueTimeUs != C.TIME_UNSET &&
                                cueTrack != C.INDEX_UNSET &&
                                cueClusterPosition >= 0L
                            ) {
                                val absPosition = segmentContentPosition + cueClusterPosition
                                if (isWithinSegment(absPosition)) {
                                    perTrackCues.getOrPut(cueTrack) { mutableListOf() }.add(
                                        CueEntry(
                                            timeUs = cueTimeUs,
                                            clusterPosition = absPosition,
                                        ),
                                    )
                                }
                            }
                        }

                        else -> skipFully(
                            input,
                            subEnd - input.position,
                        )
                    }
                }
            } else {
                skipFully(
                    input,
                    pointEnd - input.position,
                )
            }
        }
    }

    private fun isWithinSegment(position: Long): Boolean =
        position in segmentContentPosition until segmentEndPosition

    private fun primarySeekTrackNumber(): Int = when {
        defaultVideoTrackNumber != C.INDEX_UNSET -> defaultVideoTrackNumber
        firstVideoTrackNumber != C.INDEX_UNSET -> firstVideoTrackNumber
        defaultAudioTrackNumber != C.INDEX_UNSET -> defaultAudioTrackNumber
        firstAudioTrackNumber != C.INDEX_UNSET -> firstAudioTrackNumber
        else -> firstAnyTrackNumber
    }

    private fun finishWithBuiltSeekMap(seekPosition: PositionHolder): Int {
        val fallbackSeekMap = pendingUnseekableSeekMap
        val durationUs = fallbackSeekMap?.durationUs ?: C.TIME_UNSET
        val primaryTrack = primarySeekTrackNumber()
        val selectedCues = perTrackCues[primaryTrack]?.takeIf { it.isNotEmpty() }
            ?: perTrackCues.values.firstOrNull { it.isNotEmpty() }
        if (selectedCues == null || durationUs == C.TIME_UNSET) {
            return finishWithFallback(seekPosition)
        }
        selectedCues.sortBy { it.timeUs }
        val positions = LongArray(selectedCues.size) { selectedCues[it].clusterPosition }
        val timesUs = LongArray(selectedCues.size) { selectedCues[it].timeUs }
        val seekMap = IndexSeekMap(
            positions,
            timesUs,
            durationUs,
        )
        return completeResolution(
            seekMap,
            seekPosition,
        )
    }

    private fun finishWithFallback(seekPosition: PositionHolder): Int {
        val fallbackSeekMap = pendingUnseekableSeekMap
        return if (fallbackSeekMap != null) {
            completeResolution(
                fallbackSeekMap,
                seekPosition,
            )
        } else {
            resolved = true
            phase = ResolutionPhase.IDLE
            if (resumeResult == Extractor.RESULT_END_OF_INPUT) {
                Extractor.RESULT_END_OF_INPUT
            } else {
                seekPosition.position = resumePosition
                Extractor.RESULT_SEEK
            }
        }
    }

    private fun completeResolution(seekMap: SeekMap, seekPosition: PositionHolder): Int {
        resolved = true
        pendingUnseekableSeekMap = null
        phase = ResolutionPhase.IDLE
        realOutput?.seekMap(seekMap)
        if (resumeResult == Extractor.RESULT_END_OF_INPUT) {
            return Extractor.RESULT_END_OF_INPUT
        }
        seekPosition.position = resumePosition
        return Extractor.RESULT_SEEK
    }

    private fun readEbmlId(input: ExtractorInput, limit: Long): Int {
        if (input.position >= limit) return RESULT_EOF
        input.readFully(
            scratch,
            0,
            1,
        )
        val first = scratch[0].toInt() and 0xFF
        if (first == 0) throw EOFException()
        val length = Integer.numberOfLeadingZeros(first) - 23
        if (length !in 1..4 || length - 1 > limit - input.position) {
            throw EOFException()
        }
        if (length > 1) {
            input.readFully(
                scratch,
                1,
                length - 1,
            )
        }
        var value = first
        for (i in 1 until length) {
            value = (value shl 8) or (scratch[i].toInt() and 0xFF)
        }
        return value
    }

    private fun readEbmlSize(input: ExtractorInput, limit: Long, allowUnknownSize: Boolean): Long {
        if (input.position >= limit) throw EOFException()
        input.readFully(
            scratch,
            0,
            1,
        )
        val first = scratch[0].toInt() and 0xFF
        if (first == 0) throw EOFException()
        val length = Integer.numberOfLeadingZeros(first) - 23
        if (length !in 1..8 || length - 1 > limit - input.position) {
            throw EOFException()
        }
        if (length > 1) {
            input.readFully(
                scratch,
                1,
                length - 1,
            )
        }
        var value = (first and (0xFF shr length)).toLong()
        for (i in 1 until length) {
            value = (value shl 8) or (scratch[i].toLong() and 0xFFL)
        }
        val unknownSize = (1L shl (7 * length)) - 1L
        if (value == unknownSize) {
            if (allowUnknownSize) return C.LENGTH_UNSET.toLong()
            throw EOFException()
        }
        return value
    }

    private fun readUnsignedInt(input: ExtractorInput, size: Int): Long {
        if (size == 0) return 0L
        if (size !in 1..8) throw EOFException()
        input.readFully(
            scratch,
            0,
            size,
        )
        var value = 0L
        for (i in 0 until size) {
            value = (value shl 8) or (scratch[i].toLong() and 0xFFL)
        }
        return value
    }

    private fun readSeekId(input: ExtractorInput, size: Int): Int {
        if (size !in 1..4) {
            skipFully(
                input,
                size.toLong(),
            )
            return C.INDEX_UNSET
        }
        input.readFully(
            scratch,
            0,
            size,
        )
        var value = 0
        for (i in 0 until size) {
            value = (value shl 8) or (scratch[i].toInt() and 0xFF)
        }
        return value
    }

    private fun skipFully(input: ExtractorInput, byteCount: Long) {
        var remaining = byteCount
        while (remaining > 0L) {
            val chunk = minOf(
                remaining,
                Int.MAX_VALUE.toLong(),
            ).toInt()
            input.skipFully(chunk)
            remaining -= chunk
        }
    }

    private companion object {
        const val RESULT_EOF = -1
        const val DEFAULT_TIMECODE_SCALE = 1_000_000L
        const val MAX_SEEK_HEADS = 16

        const val ID_SEGMENT = 0x18538067
        const val ID_SEEK_HEAD = 0x114D9B74
        const val ID_SEEK = 0x4DBB
        const val ID_SEEK_ID = 0x53AB
        const val ID_SEEK_POSITION = 0x53AC
        const val ID_INFO = 0x1549A966
        const val ID_TIMECODE_SCALE = 0x2AD7B1
        const val ID_CLUSTER = 0x1F43B675
        const val ID_TRACKS = 0x1654AE6B
        const val ID_TRACK_ENTRY = 0xAE
        const val ID_TRACK_NUMBER = 0xD7
        const val ID_TRACK_TYPE = 0x83
        const val ID_FLAG_DEFAULT = 0x88
        const val ID_CUES = 0x1C53BB6B
        const val ID_CUE_POINT = 0xBB
        const val ID_CUE_TIME = 0xB3
        const val ID_CUE_TRACK_POSITIONS = 0xB7
        const val ID_CUE_TRACK = 0xF7
        const val ID_CUE_CLUSTER_POSITION = 0xF1
    }
}
