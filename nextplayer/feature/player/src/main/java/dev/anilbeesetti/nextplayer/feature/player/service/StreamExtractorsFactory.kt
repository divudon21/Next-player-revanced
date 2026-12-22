package dev.anilbeesetti.nextplayer.feature.player.service

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.ForwardingExtractor
import androidx.media3.extractor.ForwardingTrackOutput
import androidx.media3.extractor.IndexSeekMap
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.extractor.ts.TsExtractor
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegSubtitleExtractorsFactory
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException

internal const val TS_TIMESTAMP_SEARCH_BYTES = 1500 * TsExtractor.TS_PACKET_SIZE

@UnstableApi
internal fun createConfiguredDefaultExtractorsFactory(): DefaultExtractorsFactory =
    DefaultExtractorsFactory()
        .setFragmentedMp4ExtractorFlags(FragmentedMp4Extractor.FLAG_MERGE_FRAGMENTED_SIDX)
        .setConstantBitrateSeekingEnabled(true)
        .setTsExtractorTimestampSearchBytes(TS_TIMESTAMP_SEARCH_BYTES)

@UnstableApi
internal fun createStreamExtractorsFactory(
    delegate: ExtractorsFactory = FfmpegSubtitleExtractorsFactory(
        createConfiguredDefaultExtractorsFactory(),
    ),
    context: Context? = null,
): ExtractorsFactory = StreamExtractorsFactory(
    delegate = delegate,
    context = context,
)

@UnstableApi
internal fun isLocalPartialUri(uri: Uri): Boolean {
    if (uri == Uri.EMPTY) return false
    if (ContentResolver.SCHEME_CONTENT.equals(
            uri.scheme,
            ignoreCase = true,
        )
    ) {
        return true
    }
    if (!Util.isLocalFileUri(uri)) return false
    val path = uri.path
    return !path.isNullOrEmpty() && !path.startsWith(prefix = "/android_asset/")
}

@UnstableApi
internal class LiveLocalFileLengthResolver(private val context: Context?, private val uri: Uri) {
    private var resolvedFileChecked = false
    private var resolvedFile: File? = null
    private var lastSnapshotLength = C.LENGTH_UNSET.toLong()
    private var maxSeenPosition = 0L

    fun recordInputState(input: ExtractorInput) {
        if (input.length != C.LENGTH_UNSET.toLong()) {
            lastSnapshotLength = maxOf(
                lastSnapshotLength,
                input.length,
            )
        }
        if (input.position > maxSeenPosition) {
            maxSeenPosition = input.position
        }
    }

    fun availableLength(input: ExtractorInput): Long {
        recordInputState(input)
        return currentAvailableLength()
    }

    fun currentAvailableLength(): Long {
        val live = queryLiveFileLength()
        return when {
            live != C.LENGTH_UNSET.toLong() && lastSnapshotLength != C.LENGTH_UNSET.toLong() ->
                maxOf(
                    live,
                    maxOf(
                        lastSnapshotLength,
                        maxSeenPosition,
                    ),
                )

            live != C.LENGTH_UNSET.toLong() -> maxOf(
                live,
                maxSeenPosition,
            )

            lastSnapshotLength != C.LENGTH_UNSET.toLong() -> maxOf(
                lastSnapshotLength,
                maxSeenPosition,
            )

            else -> C.LENGTH_UNSET.toLong()
        }
    }

    private fun queryLiveFileLength(): Long {
        if (Util.isLocalFileUri(uri)) {
            val file = uri.path?.let(::File)?.takeIf { it.exists() }
            return file?.length() ?: C.LENGTH_UNSET.toLong()
        }
        if (!ContentResolver.SCHEME_CONTENT.equals(
                uri.scheme,
                ignoreCase = true,
            )
        ) {
            return C.LENGTH_UNSET.toLong()
        }
        val resolver = context?.contentResolver ?: return C.LENGTH_UNSET.toLong()
        if (!resolvedFileChecked) {
            resolvedFileChecked = true
            if (uri.authority == MediaStore.AUTHORITY) {
                resolvedFile = resolveMediaStoreFile(resolver = resolver)
            }
        }
        resolvedFile?.takeIf { it.exists() }?.let { return it.length() }
        return try {
            resolver.openAssetFileDescriptor(
                uri,
                "r",
            )?.use { afd ->
                afd.length.takeIf { it >= 0L } ?: C.LENGTH_UNSET.toLong()
            } ?: C.LENGTH_UNSET.toLong()
        } catch (_: Exception) {
            C.LENGTH_UNSET.toLong()
        }
    }

    private fun resolveMediaStoreFile(resolver: ContentResolver): File? = try {
        queryWithPending(
            resolver = resolver,
            uri = uri,
            projection = arrayOf(MediaStore.MediaColumns.DATA),
        )?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val path = cursor.getString(0) ?: return@use null
            File(path).takeIf { it.exists() }
        }
    } catch (_: Exception) {
        null
    }

    private fun queryWithPending(
        resolver: ContentResolver,
        uri: Uri,
        projection: Array<String>,
    ): Cursor? = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
            val queryArgs = Bundle().apply {
                putInt(
                    MediaStore.QUERY_ARG_MATCH_PENDING,
                    MediaStore.MATCH_INCLUDE,
                )
            }
            resolver.query(
                uri,
                projection,
                queryArgs,
                null,
            )
        }

        Build.VERSION.SDK_INT == Build.VERSION_CODES.Q -> {
            @Suppress("DEPRECATION")
            val pendingUri = MediaStore.setIncludePending(uri)
            resolver.query(
                pendingUri,
                projection,
                null,
                null,
                null,
            )
        }

        else -> {
            resolver.query(
                uri,
                projection,
                null,
                null,
                null,
            )
        }
    }
}

@UnstableApi
internal class LocalBoundsSeekMap(
    private val delegate: SeekMap,
    private val availableLength: () -> Long,
) : SeekMap {
    override fun isSeekable(): Boolean = delegate.isSeekable

    override fun getDurationUs(): Long = delegate.durationUs

    override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints {
        val points = delegate.getSeekPoints(timeUs)
        val limit = availableLength()
        if (limit == C.LENGTH_UNSET.toLong() || limit <= 0L) {
            return points
        }
        if (points.first.position < limit && points.second.position < limit) {
            return points
        }
        if (points.first.position < limit) {
            return SeekMap.SeekPoints(points.first)
        }

        val zeroPoints = delegate.getSeekPoints(0L)
        if (zeroPoints.first.position >= limit) {
            return points
        }

        var lowUs = 0L
        var highUs = timeUs.coerceAtLeast(minimumValue = 0L)
        var bestPoint = zeroPoints.first
        repeat(times = SEEK_CLAMP_ITERATIONS) {
            if (lowUs > highUs) return@repeat
            val midUs = lowUs + ((highUs - lowUs) ushr 1)
            val candidate = delegate.getSeekPoints(midUs).first
            if (candidate.position < limit) {
                bestPoint = candidate
                lowUs = midUs + 1L
            } else {
                highUs = midUs - 1L
            }
        }
        return SeekMap.SeekPoints(bestPoint)
    }

    private companion object {
        const val SEEK_CLAMP_ITERATIONS = 32
    }
}

@UnstableApi
private class StreamExtractorsFactory(
    private val delegate: ExtractorsFactory,
    private val context: Context?,
) : ExtractorsFactory by delegate {
    private var subtitleParsers: SubtitleParser.Factory = DefaultSubtitleParserFactory()
    private var textTrackTranscodingEnabled = true

    override fun setSubtitleParserFactory(factory: SubtitleParser.Factory) = apply {
        subtitleParsers = factory
        delegate.setSubtitleParserFactory(factory)
    }

    @Deprecated("Legacy subtitle decoding is deprecated in Media3")
    override fun experimentalSetTextTrackTranscodingEnabled(enabled: Boolean) = apply {
        textTrackTranscodingEnabled = enabled
        delegate.experimentalSetTextTrackTranscodingEnabled(enabled)
    }

    override fun createExtractors(): Array<Extractor> = wrapExtractors(
        extractors = delegate.createExtractors(),
        uri = Uri.EMPTY,
        responseHeaders = emptyMap(),
    )

    override fun createExtractors(
        uri: Uri,
        responseHeaders: Map<String, List<String>>,
    ): Array<Extractor> = wrapExtractors(
        extractors = delegate.createExtractors(
            uri,
            responseHeaders,
        ),
        uri = uri,
        responseHeaders = responseHeaders,
    )

    private fun wrapExtractors(
        extractors: Array<Extractor>,
        uri: Uri,
        responseHeaders: Map<String, List<String>>,
    ): Array<Extractor> {
        val localPartialHandling = isLocalPartialUri(uri)
        val lengthResolver = if (localPartialHandling) {
            LiveLocalFileLengthResolver(
                context = context,
                uri = uri,
            )
        } else {
            null
        }
        return Array(extractors.size) { index ->
            val extractor = extractors[index]
            when {
                extractor.underlyingImplementation is MatroskaExtractor ->
                    ChainedSeekHeadMatroskaExtractor(
                        delegate = extractor,
                        fallbackExtractorFactory = {
                            createMatroskaFallbackExtractor(
                                uri = uri,
                                responseHeaders = responseHeaders,
                            )
                        },
                        localPartialHandlingEnabled = localPartialHandling,
                        lengthResolver = lengthResolver,
                    )

                localPartialHandling -> {
                    val fmp4Fallback =
                        if (extractor.underlyingImplementation is FragmentedMp4Extractor) {
                            {
                                createFragmentedMp4FallbackExtractor(
                                    uri = uri,
                                    responseHeaders = responseHeaders,
                                )
                            }
                        } else {
                            null
                        }
                    LocalPartialMediaExtractor(
                        delegate = extractor,
                        fallbackExtractorFactory = fmp4Fallback,
                        lengthResolver = requireNotNull(lengthResolver),
                    )
                }

                else -> extractor
            }
        }
    }

    private fun createMatroskaFallbackExtractor(
        uri: Uri,
        responseHeaders: Map<String, List<String>>,
    ): Extractor {
        val defaultFactory = createConfiguredDefaultExtractorsFactory().apply {
            setSubtitleParserFactory(subtitleParsers)
            if (!textTrackTranscodingEnabled) {
                @Suppress("DEPRECATION")
                experimentalSetTextTrackTranscodingEnabled(false)
            }
        }
        val subtitleFactory = FfmpegSubtitleExtractorsFactory(
            delegate = defaultFactory,
            matroskaFlags = MatroskaExtractor.FLAG_DISABLE_SEEK_FOR_CUES,
        ).apply {
            setSubtitleParserFactory(subtitleParsers)
            if (!textTrackTranscodingEnabled) {
                @Suppress("DEPRECATION")
                experimentalSetTextTrackTranscodingEnabled(false)
            }
        }
        return subtitleFactory.createExtractors(
            uri,
            responseHeaders,
        ).first { it.underlyingImplementation is MatroskaExtractor }
    }

    private fun createFragmentedMp4FallbackExtractor(
        uri: Uri,
        responseHeaders: Map<String, List<String>>,
    ): Extractor {
        val factory = DefaultExtractorsFactory()
            .setFragmentedMp4ExtractorFlags(0)
            .setConstantBitrateSeekingEnabled(true)
            .setTsExtractorTimestampSearchBytes(TS_TIMESTAMP_SEARCH_BYTES)
            .setSubtitleParserFactory(subtitleParsers)
        if (!textTrackTranscodingEnabled) {
            @Suppress("DEPRECATION")
            factory.experimentalSetTextTrackTranscodingEnabled(false)
        }
        return factory.createExtractors(
            uri,
            responseHeaders,
        ).first { it.underlyingImplementation is FragmentedMp4Extractor }
    }
}

@UnstableApi
internal class LocalPartialMediaExtractor(
    delegate: Extractor,
    private val fallbackExtractorFactory: (() -> Extractor)? = null,
    private val lengthResolver: LiveLocalFileLengthResolver,
) : ForwardingExtractor(delegate) {
    private var activeDelegate: Extractor = delegate
    private var wrappedOutput: ExtractorOutput? = null
    private val trackOutputs = linkedMapOf<Int, TrackOutput>()
    private var tracksEnded = false
    private var seekMapEmitted = false
    private var emittedSampleCount = 0
    private var fallbackActivated = false

    override fun getUnderlyingImplementation(): Extractor = activeDelegate.underlyingImplementation

    override fun init(output: ExtractorOutput) {
        val wrapped = object : ExtractorOutput by output {
            override fun track(id: Int, type: Int): TrackOutput = trackOutputs.getOrPut(id) {
                val base = output.track(
                    id,
                    type,
                )
                object : ForwardingTrackOutput(base) {
                    override fun sampleMetadata(
                        timeUs: Long,
                        flags: Int,
                        size: Int,
                        offset: Int,
                        cryptoData: TrackOutput.CryptoData?,
                    ) {
                        emittedSampleCount++
                        super.sampleMetadata(
                            timeUs,
                            flags,
                            size,
                            offset,
                            cryptoData,
                        )
                    }
                }
            }

            override fun endTracks() {
                if (!tracksEnded) {
                    tracksEnded = true
                    output.endTracks()
                }
            }

            override fun seekMap(seekMap: SeekMap) {
                seekMapEmitted = true
                val emitted = if (seekMap.isSeekable) {
                    LocalBoundsSeekMap(
                        delegate = seekMap,
                        availableLength = lengthResolver::currentAvailableLength,
                    )
                } else {
                    seekMap
                }
                output.seekMap(emitted)
            }
        }
        wrappedOutput = wrapped
        activeDelegate.init(wrapped)
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        lengthResolver.recordInputState(input)
        val result = try {
            activeDelegate.read(
                input,
                seekPosition,
            )
        } catch (interrupted: InterruptedIOException) {
            throw interrupted
        } catch (eof: EOFException) {
            if (!fallbackActivated &&
                !(tracksEnded && seekMapEmitted) &&
                fallbackExtractorFactory != null
            ) {
                return activateFallback(seekPosition)
            }
            if (tracksEnded && seekMapEmitted && emittedSampleCount > 0) {
                return Extractor.RESULT_END_OF_INPUT
            }
            throw eof
        }

        if (result == Extractor.RESULT_SEEK &&
            tracksEnded &&
            seekMapEmitted &&
            emittedSampleCount > 0
        ) {
            val available = lengthResolver.availableLength(input)
            if (available != C.LENGTH_UNSET.toLong() && seekPosition.position >= available) {
                return Extractor.RESULT_END_OF_INPUT
            }
        }
        return result
    }

    override fun seek(position: Long, timeUs: Long) {
        activeDelegate.seek(
            position,
            timeUs,
        )
    }

    override fun release() {
        activeDelegate.release()
    }

    private fun activateFallback(seekPosition: PositionHolder): Int {
        val output = wrappedOutput ?: return Extractor.RESULT_END_OF_INPUT
        val fallback = fallbackExtractorFactory?.invoke() ?: return Extractor.RESULT_END_OF_INPUT
        fallbackActivated = true
        activeDelegate.release()
        activeDelegate = fallback
        fallback.init(output)
        fallback.seek(
            0L,
            0L,
        )
        seekPosition.position = 0L
        return Extractor.RESULT_SEEK
    }
}

@UnstableApi
internal class ChainedSeekHeadMatroskaExtractor(
    delegate: Extractor,
    private val fallbackExtractorFactory: (() -> Extractor)? = {
        MatroskaExtractor(
            DefaultSubtitleParserFactory(),
            MatroskaExtractor.FLAG_DISABLE_SEEK_FOR_CUES,
        )
    },
    private val localPartialHandlingEnabled: Boolean = false,
    private val lengthResolver: LiveLocalFileLengthResolver? = null,
) : ForwardingExtractor(delegate) {
    private enum class ResolutionPhase {
        IDLE,
        SCAN_SEGMENT_HEAD,
        READ_SEEK_HEAD,
        READ_TRACKS,
        READ_CUES,
    }

    private data class CueEntry(val timeUs: Long, val clusterPosition: Long)

    private var activeDelegate: Extractor = delegate
    private var realOutput: ExtractorOutput? = null
    private var wrappedOutput: ExtractorOutput? = null
    private val trackOutputs = linkedMapOf<Int, TrackOutput>()
    private var tracksEnded = false
    private var seekMapEmitted = false
    private var emittedSampleCount = 0
    private var fallbackActivated = false
    private var inOutOfBandSeek = false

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

    override fun getUnderlyingImplementation(): Extractor = activeDelegate.underlyingImplementation

    override fun init(output: ExtractorOutput) {
        realOutput = output
        val wrapped = object : ExtractorOutput by output {
            override fun track(id: Int, type: Int): TrackOutput = trackOutputs.getOrPut(id) {
                val base = output.track(
                    id,
                    type,
                )
                object : ForwardingTrackOutput(base) {
                    override fun sampleMetadata(
                        timeUs: Long,
                        flags: Int,
                        size: Int,
                        offset: Int,
                        cryptoData: TrackOutput.CryptoData?,
                    ) {
                        emittedSampleCount++
                        super.sampleMetadata(
                            timeUs,
                            flags,
                            size,
                            offset,
                            cryptoData,
                        )
                    }
                }
            }

            override fun endTracks() {
                if (!tracksEnded) {
                    tracksEnded = true
                    output.endTracks()
                }
            }

            override fun seekMap(seekMap: SeekMap) {
                if (resolved || seekMap.isSeekable) {
                    resolved = true
                    pendingUnseekableSeekMap = null
                    emitSeekMap(
                        output = output,
                        seekMap = seekMap,
                    )
                } else {
                    pendingUnseekableSeekMap = seekMap
                }
            }
        }
        wrappedOutput = wrapped
        activeDelegate.init(wrapped)
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        lengthResolver?.recordInputState(input)
        if (phase != ResolutionPhase.IDLE) {
            return stepResolveCues(
                input,
                seekPosition,
            )
        }
        val result = try {
            activeDelegate.read(
                input,
                seekPosition,
            )
        } catch (interrupted: InterruptedIOException) {
            throw interrupted
        } catch (eof: EOFException) {
            if (!resolved &&
                !fallbackActivated &&
                inOutOfBandSeek &&
                fallbackExtractorFactory != null
            ) {
                return activateNoCuesFallback(seekPosition)
            }
            if (localPartialHandlingEnabled &&
                tracksEnded &&
                seekMapEmitted &&
                emittedSampleCount > 0
            ) {
                return Extractor.RESULT_END_OF_INPUT
            }
            throw eof
        }

        val availableLen = currentAvailableLength(input)
        if (result == Extractor.RESULT_SEEK) {
            if (!resolved &&
                !fallbackActivated &&
                fallbackExtractorFactory != null &&
                availableLen != C.LENGTH_UNSET.toLong() &&
                seekPosition.position >= availableLen
            ) {
                return activateNoCuesFallback(seekPosition)
            }
            if (localPartialHandlingEnabled &&
                tracksEnded &&
                seekMapEmitted &&
                emittedSampleCount > 0 &&
                availableLen != C.LENGTH_UNSET.toLong() &&
                seekPosition.position >= availableLen
            ) {
                return Extractor.RESULT_END_OF_INPUT
            }
            if (!resolved && seekPosition.position > input.position) {
                inOutOfBandSeek = true
            }
            return result
        }

        inOutOfBandSeek = false
        val fallbackSeekMap = pendingUnseekableSeekMap
        if (!resolved && fallbackSeekMap != null) {
            if (availableLen == C.LENGTH_UNSET.toLong() ||
                fallbackSeekMap.durationUs == C.TIME_UNSET
            ) {
                resolved = true
                pendingUnseekableSeekMap = null
                realOutput?.let {
                    emitSeekMap(
                        output = it,
                        seekMap = fallbackSeekMap,
                    )
                }
                return result
            }
            resetResolutionState(availableLen)
            resumePosition = input.position
            resumeResult = result
            phase = ResolutionPhase.SCAN_SEGMENT_HEAD
            seekPosition.position = 0L
            return Extractor.RESULT_SEEK
        }
        return result
    }

    override fun seek(position: Long, timeUs: Long) {
        inOutOfBandSeek = false
        if (!resolved) {
            pendingUnseekableSeekMap = null
            phase = ResolutionPhase.IDLE
        }
        activeDelegate.seek(
            position,
            timeUs,
        )
    }

    override fun release() {
        activeDelegate.release()
    }

    private fun currentAvailableLength(input: ExtractorInput): Long =
        lengthResolver?.availableLength(input) ?: input.length

    private fun emitSeekMap(output: ExtractorOutput, seekMap: SeekMap) {
        seekMapEmitted = true
        val emitted = if (localPartialHandlingEnabled &&
            seekMap.isSeekable &&
            lengthResolver != null
        ) {
            LocalBoundsSeekMap(
                delegate = seekMap,
                availableLength = lengthResolver::currentAvailableLength,
            )
        } else {
            seekMap
        }
        output.seekMap(emitted)
    }

    private fun activateNoCuesFallback(seekPosition: PositionHolder): Int {
        val output = wrappedOutput ?: return Extractor.RESULT_END_OF_INPUT
        val fallback = fallbackExtractorFactory?.invoke() ?: return Extractor.RESULT_END_OF_INPUT
        fallbackActivated = true
        inOutOfBandSeek = false
        pendingUnseekableSeekMap = null
        phase = ResolutionPhase.IDLE
        activeDelegate.release()
        activeDelegate = fallback
        fallback.init(output)
        fallback.seek(
            0L,
            0L,
        )
        seekPosition.position = 0L
        return Extractor.RESULT_SEEK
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
        val inputLength = currentAvailableLength(input)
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
        realOutput?.let {
            emitSeekMap(
                output = it,
                seekMap = seekMap,
            )
        }
        if (resumeResult == Extractor.RESULT_END_OF_INPUT) {
            return Extractor.RESULT_END_OF_INPUT
        }
        val availableLen = lengthResolver?.currentAvailableLength() ?: C.LENGTH_UNSET.toLong()
        if (localPartialHandlingEnabled &&
            emittedSampleCount > 0 &&
            availableLen != C.LENGTH_UNSET.toLong() &&
            resumePosition >= availableLen
        ) {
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
