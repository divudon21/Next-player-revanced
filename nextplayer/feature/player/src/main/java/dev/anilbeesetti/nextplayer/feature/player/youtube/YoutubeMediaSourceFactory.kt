package dev.anilbeesetti.nextplayer.feature.player.youtube

import android.content.Context
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.FilteringMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.source.SingleSampleMediaSource
import dev.anilbeesetti.nextplayer.feature.player.service.StreamHttpClientFactory
import java.io.ByteArrayInputStream

@UnstableApi
internal class YoutubeMediaSourceFactory(
    private val context: Context,
    private val repository: YoutubeStreamRepository,
    private val httpDataSourceFactoryProvider: (Map<String, String>) -> DataSource.Factory =
        StreamHttpClientFactory::createHttpDataSourceFactory,
    private val hdrCapabilityCheckerProvider: (Context) -> YoutubeHdrCapabilityChecker =
        AndroidYoutubeHdrCapabilityChecker::fromContext,
    private val allowHdrProvider: (MediaItem) -> Boolean = { true },
    private val onResolvedMetadata: ((MediaItem, ResolvedYoutubePlayback) -> Unit)? = null,
) {
    fun createMediaSource(
        mediaItem: MediaItem,
        youtubeUrl: String,
        baseHeaders: Map<String, String> = emptyMap(),
    ): MediaSource = YoutubeDeferredMediaSource(
        initialMediaItem = mediaItem,
        youtubeUrl = youtubeUrl,
        repository = repository,
        childSourceBuilder = { item, resolved ->
            buildChildSource(
                mediaItem = item,
                resolved = resolved,
                baseHeaders = baseHeaders,
            )
        },
        onResolvedMetadata = onResolvedMetadata,
    )

    internal fun buildChildSource(
        mediaItem: MediaItem,
        resolved: ResolvedYoutubePlayback,
        baseHeaders: Map<String, String>,
    ): MediaSource {
        val effectiveResolved = YoutubeStreamSelection.selectForDevice(
            resolved = resolved,
            hdrCapabilityChecker = hdrCapabilityCheckerProvider(context),
            allowHdr = allowHdrProvider(mediaItem),
        )
        val headerFactory = YoutubeHeaderDataSourceFactory(
            delegate = httpDataSourceFactoryProvider(emptyMap()),
            baseHeaders = baseHeaders,
        )

        val primarySource = when (effectiveResolved.mode) {
            YoutubeStreamMode.SYNTHETIC_DASH -> {
                val manifestXml = checkNotNull(effectiveResolved.dashManifestXml)
                val manifestUri = effectiveResolved.metadata.canonicalUrl.toUri()
                val manifest = DashManifestParser().parse(
                    manifestUri,
                    ByteArrayInputStream(manifestXml.toByteArray(Charsets.UTF_8)),
                )
                DashMediaSource.Factory(headerFactory).createMediaSource(
                    manifest,
                    mediaItem,
                )
            }

            YoutubeStreamMode.NATIVE_DASH -> {
                val manifestUrl = checkNotNull(effectiveResolved.manifestUrl)
                val dashItem = mediaItem.buildUpon()
                    .setUri(manifestUrl.toUri())
                    .setMimeType(MimeTypes.APPLICATION_MPD)
                    .build()
                DashMediaSource.Factory(headerFactory).createMediaSource(dashItem)
            }

            YoutubeStreamMode.HLS -> {
                val manifestUrl = checkNotNull(effectiveResolved.manifestUrl)
                val hlsItem = mediaItem.buildUpon()
                    .setUri(manifestUrl.toUri())
                    .setMimeType(MimeTypes.APPLICATION_M3U8)
                    .build()
                HlsMediaSource.Factory(headerFactory).createMediaSource(hlsItem)
            }

            YoutubeStreamMode.MERGING -> {
                val videoUrl = checkNotNull(effectiveResolved.primaryVideoUrl)
                val videoItem = mediaItem.buildUpon()
                    .setUri(videoUrl.toUri())
                    .build()
                val videoSource = FilteringMediaSource(
                    ProgressiveMediaSource.Factory(headerFactory).createMediaSource(videoItem),
                    C.TRACK_TYPE_VIDEO,
                )
                val audioSources = effectiveResolved.audioTracks.map { track ->
                    val audioItem = MediaItem.Builder()
                        .setUri(track.url.toUri())
                        .build()
                    FilteringMediaSource(
                        ProgressiveMediaSource.Factory(headerFactory).createMediaSource(audioItem),
                        C.TRACK_TYPE_AUDIO,
                    )
                }
                if (audioSources.isEmpty()) {
                    videoSource
                } else {
                    MergingMediaSource(
                        true,
                        false,
                        videoSource,
                        *audioSources.toTypedArray(),
                    )
                }
            }

            YoutubeStreamMode.PROGRESSIVE -> {
                val url = checkNotNull(effectiveResolved.primaryVideoUrl)
                val streamItem = mediaItem.buildUpon()
                    .setUri(url.toUri())
                    .build()
                DefaultMediaSourceFactory(context)
                    .setDataSourceFactory(headerFactory)
                    .createMediaSource(streamItem)
            }
        }

        val subtitleDurationUs = effectiveResolved.metadata.durationMs
            .takeIf { it > 0L }
            ?.let(Util::msToUs)
            ?: return primarySource

        if (effectiveResolved.subtitles.isEmpty()) return primarySource

        val subtitleFactory = SingleSampleMediaSource.Factory(headerFactory)
            .setTreatLoadErrorsAsEndOfStream(true)
        val subtitleSources = effectiveResolved.subtitles.map { subtitle ->
            val subLabel = if (subtitle.isAutoGenerated) {
                "${subtitle.label} (Auto)"
            } else {
                subtitle.label
            }
            val subConfig = MediaItem.SubtitleConfiguration.Builder(subtitle.url.toUri())
                .setMimeType(subtitle.mimeType)
                .setLanguage(subtitle.languageTag)
                .setLabel(subLabel)
                .setSelectionFlags(0)
                .build()
            subtitleFactory.createMediaSource(
                subConfig,
                subtitleDurationUs,
            )
        }

        return MergingMediaSource(
            true,
            false,
            primarySource,
            *subtitleSources.toTypedArray(),
        )
    }
}
