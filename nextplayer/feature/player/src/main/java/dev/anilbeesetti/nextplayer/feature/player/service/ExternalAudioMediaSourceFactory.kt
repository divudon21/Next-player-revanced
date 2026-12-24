package dev.anilbeesetti.nextplayer.feature.player.service

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.exoplayer.FormatHolder
import androidx.media3.exoplayer.source.FilteringMediaSource
import androidx.media3.exoplayer.source.MediaPeriod
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.SampleStream
import androidx.media3.exoplayer.source.WrappingMediaSource
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator
import dev.anilbeesetti.nextplayer.feature.player.extensions.externalAudio
import java.io.IOException

internal class SidecarSourceException(
    val uri: Uri,
    cause: Throwable,
) : IOException("Sidecar source error for $uri", cause)

@UnstableApi
internal class ExternalAudioMediaSourceFactory(private val delegate: MediaSource.Factory) :
    MediaSource.Factory by delegate {
    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        val video = delegate.createMediaSource(mediaItem)
        val audio = mediaItem.mediaMetadata.externalAudio
        if (audio.isEmpty()) return video
        // Keep the video's duration even when a sidecar is shorter.
        return MergingMediaSource(
            true,
            false,
            video,
            *audio.map { uri ->
                SidecarMediaSource(
                    mediaSource = FilteringMediaSource(
                        delegate.createMediaSource(MediaItem.fromUri(uri)),
                        C.TRACK_TYPE_AUDIO,
                    ),
                    uri = uri,
                )
            }.toTypedArray(),
        )
    }
}

@UnstableApi
private class SidecarMediaSource(
    mediaSource: MediaSource,
    private val uri: Uri,
) : WrappingMediaSource(mediaSource) {
    override fun maybeThrowSourceInfoRefreshError() {
        try {
            super.maybeThrowSourceInfoRefreshError()
        } catch (error: IOException) {
            throw error.asSidecarException(uri)
        }
    }

    override fun createPeriod(
        id: MediaSource.MediaPeriodId,
        allocator: Allocator,
        startPositionUs: Long,
    ): MediaPeriod = SidecarMediaPeriod(
        delegate = super.createPeriod(
            id,
            allocator,
            startPositionUs,
        ),
        uri = uri,
    )

    override fun releasePeriod(mediaPeriod: MediaPeriod) {
        val wrapped = (mediaPeriod as? SidecarMediaPeriod)?.delegate ?: mediaPeriod
        super.releasePeriod(wrapped)
    }
}

@UnstableApi
private class SidecarMediaPeriod(
    val delegate: MediaPeriod,
    private val uri: Uri,
) : MediaPeriod by delegate,
    MediaPeriod.Callback {
    private var outerCallback: MediaPeriod.Callback? = null

    override fun prepare(callback: MediaPeriod.Callback, positionUs: Long) {
        outerCallback = callback
        delegate.prepare(
            this,
            positionUs,
        )
    }

    override fun onPrepared(mediaPeriod: MediaPeriod) {
        outerCallback?.onPrepared(this)
    }

    override fun onContinueLoadingRequested(source: MediaPeriod) {
        outerCallback?.onContinueLoadingRequested(this)
    }

    override fun maybeThrowPrepareError() {
        try {
            delegate.maybeThrowPrepareError()
        } catch (error: IOException) {
            throw error.asSidecarException(uri)
        }
    }

    override fun selectTracks(
        selections: Array<out ExoTrackSelection?>,
        mayRetainStreamFlags: BooleanArray,
        streams: Array<out SampleStream?>,
        streamResetFlags: BooleanArray,
        positionUs: Long,
    ): Long {
        @Suppress("UNCHECKED_CAST")
        val targetStreams = streams as Array<SampleStream?>
        val unwrapped = Array<SampleStream?>(targetStreams.size) { index ->
            (targetStreams[index] as? SidecarSampleStream)?.delegate ?: targetStreams[index]
        }
        val position = delegate.selectTracks(
            selections,
            mayRetainStreamFlags,
            unwrapped,
            streamResetFlags,
            positionUs,
        )
        for (index in targetStreams.indices) {
            val existing = targetStreams[index] as? SidecarSampleStream
            val inner = unwrapped[index]
            targetStreams[index] = when {
                inner == null -> null

                existing != null && existing.delegate === inner -> existing

                else -> SidecarSampleStream(
                    delegate = inner,
                    uri = uri,
                )
            }
        }
        return position
    }
}

@UnstableApi
private class SidecarSampleStream(
    val delegate: SampleStream,
    private val uri: Uri,
) : SampleStream {
    override fun isReady(): Boolean = delegate.isReady

    override fun maybeThrowError() {
        try {
            delegate.maybeThrowError()
        } catch (error: IOException) {
            throw error.asSidecarException(uri)
        }
    }

    override fun readData(
        formatHolder: FormatHolder,
        buffer: DecoderInputBuffer,
        readFlags: Int,
    ): Int = delegate.readData(
        formatHolder,
        buffer,
        readFlags,
    )

    override fun skipData(positionUs: Long): Int = delegate.skipData(positionUs)

    override fun getFlags(): Int = delegate.flags
}

private fun IOException.asSidecarException(uri: Uri): SidecarSourceException =
    this as? SidecarSourceException ?: SidecarSourceException(
        uri = uri,
        cause = this,
    )
