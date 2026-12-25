package dev.anilbeesetti.nextplayer.feature.player.youtube

import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.source.CompositeMediaSource
import androidx.media3.exoplayer.source.ForwardingTimeline
import androidx.media3.exoplayer.source.MediaPeriod
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.Allocator
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

@UnstableApi
internal class YoutubeDeferredMediaSource(
    initialMediaItem: MediaItem,
    private val youtubeUrl: String,
    private val repository: YoutubeStreamRepository,
    private val childSourceBuilder: (MediaItem, ResolvedYoutubePlayback) -> MediaSource,
    private val onResolvedMetadata: ((MediaItem, ResolvedYoutubePlayback) -> Unit)? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : CompositeMediaSource<Int>() {

    private var currentMediaItem: MediaItem = initialMediaItem
    private var childMediaSource: MediaSource? = null
    private var lastChildTimeline: Timeline? = null
    private var pendingError: YoutubeSourceIOException? = null
    private var released = false
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private var playbackHandler: Handler? = null

    override fun getMediaItem(): MediaItem = currentMediaItem

    override fun canUpdateMediaItem(mediaItem: MediaItem): Boolean =
        mediaItem.localConfiguration?.uri == currentMediaItem.localConfiguration?.uri

    override fun updateMediaItem(mediaItem: MediaItem) {
        currentMediaItem = mediaItem
        val child = childMediaSource
        if (child != null && child.canUpdateMediaItem(mediaItem)) {
            child.updateMediaItem(mediaItem)
        }
        lastChildTimeline?.let { timeline ->
            refreshSourceInfo(
                MediaItemPreservingTimeline(
                    timeline = timeline,
                    item = mediaItem,
                ),
            )
        }
    }

    override fun prepareSourceInternal(mediaTransferListener: TransferListener?) {
        super.prepareSourceInternal(mediaTransferListener)
        released = false
        pendingError = null
        val handler = Handler(Looper.myLooper() ?: Looper.getMainLooper())
        playbackHandler = handler

        val cached = repository.getCached(youtubeUrl)
        if (cached != null) {
            attachResolvedSource(cached)
            return
        }

        scope.launch {
            try {
                val resolved = repository.resolve(
                    rawUrl = youtubeUrl,
                    forceRefresh = false,
                )
                handler.post {
                    if (!released && childMediaSource == null) {
                        attachResolvedSource(resolved)
                    }
                }
            } catch (error: Throwable) {
                val mapped = YoutubeErrorMapper.map(error)
                handler.post {
                    if (!released) {
                        pendingError = YoutubeSourceIOException(
                            userMessage = mapped.userMessage,
                            messageRes = mapped.messageRes,
                            cause = mapped,
                        )
                    }
                }
            }
        }
    }

    override fun maybeThrowSourceInfoRefreshError() {
        pendingError?.let { throw it }
        super.maybeThrowSourceInfoRefreshError()
    }

    override fun createPeriod(
        id: MediaSource.MediaPeriodId,
        allocator: Allocator,
        startPositionUs: Long,
    ): MediaPeriod {
        val child = checkNotNull(childMediaSource) {
            "Child MediaSource not attached before createPeriod"
        }
        return child.createPeriod(
            id,
            allocator,
            startPositionUs,
        )
    }

    override fun releasePeriod(mediaPeriod: MediaPeriod) {
        childMediaSource?.releasePeriod(mediaPeriod)
    }

    override fun onChildSourceInfoRefreshed(
        childSourceId: Int,
        mediaSource: MediaSource,
        newTimeline: Timeline,
    ) {
        lastChildTimeline = newTimeline
        refreshSourceInfo(
            MediaItemPreservingTimeline(
                timeline = newTimeline,
                item = currentMediaItem,
            ),
        )
    }

    override fun releaseSourceInternal() {
        released = true
        playbackHandler?.removeCallbacksAndMessages(null)
        playbackHandler = null
        scope.cancel()
        childMediaSource = null
        lastChildTimeline = null
        super.releaseSourceInternal()
    }

    private fun attachResolvedSource(resolved: ResolvedYoutubePlayback) {
        val child = childSourceBuilder(
            currentMediaItem,
            resolved,
        )
        childMediaSource = child
        prepareChildSource(
            CHILD_SOURCE_ID,
            child,
        )
        onResolvedMetadata?.let { callback ->
            Handler(Looper.getMainLooper()).post {
                callback(
                    currentMediaItem,
                    resolved,
                )
            }
        }
    }

    private class MediaItemPreservingTimeline(
        timeline: Timeline,
        private val item: MediaItem,
    ) : ForwardingTimeline(timeline) {
        override fun getWindow(
            windowIndex: Int,
            window: Window,
            defaultPositionProjectionUs: Long,
        ): Window {
            val result = super.getWindow(
                windowIndex,
                window,
                defaultPositionProjectionUs,
            )
            result.mediaItem = item
            return result
        }
    }

    private companion object {
        const val CHILD_SOURCE_ID = 0
    }
}
