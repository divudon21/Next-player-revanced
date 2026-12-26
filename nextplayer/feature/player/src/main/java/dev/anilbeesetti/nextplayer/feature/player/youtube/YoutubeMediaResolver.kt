package dev.anilbeesetti.nextplayer.feature.player.youtube

import android.os.SystemClock
import dev.anilbeesetti.nextplayer.core.ui.R as coreUiR
import java.util.Locale
import org.koin.core.annotation.Single
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.services.youtube.YoutubeJavaScriptPlayerManager
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.SubtitlesStream
import org.schabi.newpipe.extractor.stream.VideoStream

interface YoutubeMediaResolver {
    suspend fun resolveStream(target: YoutubeTarget.Video): ResolvedYoutubePlayback

    suspend fun resolvePlaylist(target: YoutubeTarget.Playlist): ResolvedYoutubePlaylist
}

@Single(binds = [YoutubeMediaResolver::class])
class NewPipeYoutubeMediaResolver : YoutubeMediaResolver {

    override suspend fun resolveStream(target: YoutubeTarget.Video): ResolvedYoutubePlayback {
        YoutubeExtractorInitializer.ensureInitialized()
        val (info, initialCaptured) = try {
            YoutubeOkHttpDownloader.withInnerTubeCapture {
                StreamInfo.getInfo(target.canonicalUrl)
            }
        } catch (error: Throwable) {
            throw YoutubeErrorMapper.map(error)
        }

        val isLive = when (info.streamType) {
            StreamType.LIVE_STREAM,
            StreamType.AUDIO_LIVE_STREAM,
            StreamType.POST_LIVE_STREAM,
            StreamType.POST_LIVE_AUDIO_STREAM,
            -> true

            else -> false
        }

        val locale = Locale.getDefault()
        val countryCode = locale.country.takeIf { it.isNotBlank() } ?: "US"
        val localization = Localization.fromLocale(locale)
        val contentCountry = ContentCountry(countryCode)
        val downloader = YoutubeOkHttpDownloader.getInstance()

        val capturedResponses = initialCaptured.toMutableList()
        if (!isLive &&
            !YoutubeInnerTubeParser.hasValidVisionOsStreamingData(
                expectedVideoId = target.videoId,
                responses = capturedResponses,
            )
        ) {
            val visitorData = YoutubeInnerTubeParser.extractVisitorData(capturedResponses)
            downloader.fetchVisionOsFallbackResponse(
                videoId = target.videoId,
                localization = localization,
                contentCountry = contentCountry,
                visitorData = visitorData,
            )?.let(capturedResponses::add)
        }

        val durationMs = if (!isLive && info.duration > 0L) {
            info.duration * 1_000L
        } else {
            0L
        }
        val metadata = YoutubeStreamMetadata(
            videoId = target.videoId,
            canonicalUrl = target.canonicalUrl,
            title = info.name.takeIf { it.isNotBlank() },
            uploaderName = info.uploaderName?.takeIf { it.isNotBlank() },
            thumbnailUrl = selectBestThumbnailUrl(info.thumbnails),
            durationMs = durationMs,
            isLive = isLive,
        )

        val extractorVideoOnly = info.videoOnlyStreams.mapNotNull(::toYoutubeVideoTrack)
        var videoOnly = mergeCapturedVideoTracks(
            expectedVideoId = target.videoId,
            extractorVideoOnly = extractorVideoOnly,
            capturedResponses = capturedResponses,
        )

        if (!isLive && YoutubeInnerTubeParser.needsHighResHdrSupplement(videoOnly)) {
            val visitorData = YoutubeInnerTubeParser.extractVisitorData(capturedResponses)
                ?: downloader.resolveVisitorData(
                    localization = localization,
                    contentCountry = contentCountry,
                )
            val signatureTimestamp = runCatching {
                YoutubeJavaScriptPlayerManager.getSignatureTimestamp(target.videoId)
            }.getOrNull()
            downloader.fetchTvSamsungPlayerResponse(
                videoId = target.videoId,
                localization = localization,
                contentCountry = contentCountry,
                signatureTimestamp = signatureTimestamp,
                visitorData = visitorData,
            )?.let { tvResponse ->
                capturedResponses += tvResponse
                videoOnly = mergeCapturedVideoTracks(
                    expectedVideoId = target.videoId,
                    extractorVideoOnly = extractorVideoOnly,
                    capturedResponses = capturedResponses,
                )
            }

            if (YoutubeInnerTubeParser.needsHighResHdrSupplement(videoOnly)) {
                downloader.fetchIosPlayerResponse(
                    videoId = target.videoId,
                    localization = localization,
                    contentCountry = contentCountry,
                    visitorData = visitorData,
                )?.let { iosResponse ->
                    capturedResponses += iosResponse
                    videoOnly = mergeCapturedVideoTracks(
                        expectedVideoId = target.videoId,
                        extractorVideoOnly = extractorVideoOnly,
                        capturedResponses = capturedResponses,
                    )
                }
            }
        }
        val muxedVideos = info.videoStreams.mapNotNull(::toYoutubeMuxedTrack)
        val audioTracks = info.audioStreams.mapNotNull(::toYoutubeAudioTrack)
        val subtitles = info.subtitles.mapNotNull(::toYoutubeSubtitleTrack)
        val startTimestampMs = target.startPositionMs
            ?: info.startPosition.takeIf { it > 0L }?.times(1_000L)

        return YoutubeStreamSelection.select(
            metadata = metadata,
            videoOnlyStreams = videoOnly,
            muxedVideoStreams = muxedVideos,
            audioStreams = audioTracks,
            subtitles = subtitles,
            dashMpdUrl = info.dashMpdUrl,
            hlsUrl = info.hlsUrl,
            startTimestampMs = startTimestampMs,
            extractedAtElapsedMs = SystemClock.elapsedRealtime(),
        )
    }

    override suspend fun resolvePlaylist(target: YoutubeTarget.Playlist): ResolvedYoutubePlaylist {
        YoutubeExtractorInitializer.ensureInitialized()
        val entries = mutableListOf<YoutubePlaylistEntry>()
        val seenVideoIds = hashSetOf<String>()
        var playlistTitle: String? = null

        try {
            val playlistUrl = YoutubeUrlParser.canonicalPlaylistUrl(listId = target.listId)
            val service = NewPipe.getServiceByUrl(playlistUrl)
            val info = PlaylistInfo.getInfo(
                service,
                playlistUrl,
            )
            playlistTitle = info.name.takeIf { it.isNotBlank() }

            collectPlaylistEntries(
                items = info.relatedItems,
                entries = entries,
                seenVideoIds = seenVideoIds,
            )

            var nextPage = info.nextPage
            var pageCount = 1
            while (nextPage != null &&
                entries.size < MAX_PLAYLIST_ITEMS &&
                pageCount < MAX_PLAYLIST_PAGES
            ) {
                val pageResult = runCatching {
                    PlaylistInfo.getMoreItems(
                        service,
                        playlistUrl,
                        nextPage,
                    )
                }.getOrNull() ?: break
                collectPlaylistEntries(
                    items = pageResult.items,
                    entries = entries,
                    seenVideoIds = seenVideoIds,
                )
                nextPage = pageResult.nextPage
                pageCount++
            }
        } catch (error: Throwable) {
            val seedVideoId = target.seedVideoId
            if (seedVideoId != null) {
                return ResolvedYoutubePlaylist(
                    title = null,
                    entries = listOf(
                        YoutubePlaylistEntry(
                            videoId = seedVideoId,
                            canonicalUrl = YoutubeUrlParser.canonicalVideoUrl(seedVideoId),
                        ),
                    ),
                    startIndex = 0,
                    startPositionMs = target.startPositionMs,
                )
            }
            throw YoutubeErrorMapper.map(error)
        }

        val seedVideoId = target.seedVideoId
        if (entries.isEmpty()) {
            if (seedVideoId != null) {
                return ResolvedYoutubePlaylist(
                    title = playlistTitle,
                    entries = listOf(
                        YoutubePlaylistEntry(
                            videoId = seedVideoId,
                            canonicalUrl = YoutubeUrlParser.canonicalVideoUrl(seedVideoId),
                        ),
                    ),
                    startIndex = 0,
                    startPositionMs = target.startPositionMs,
                )
            }
            throw YoutubeExtractionException(
                userMessage = "This YouTube playlist contains no playable videos.",
                messageRes = coreUiR.string.youtube_error_playlist_empty,
            )
        }

        val startIndex = if (seedVideoId != null) {
            val matchedIndex = entries.indexOfFirst { it.videoId == seedVideoId }
            if (matchedIndex >= 0) {
                matchedIndex
            } else {
                entries.add(
                    0,
                    YoutubePlaylistEntry(
                        videoId = seedVideoId,
                        canonicalUrl = YoutubeUrlParser.canonicalVideoUrl(seedVideoId),
                    ),
                )
                0
            }
        } else {
            0
        }

        return ResolvedYoutubePlaylist(
            title = playlistTitle,
            entries = entries,
            startIndex = startIndex,
            startPositionMs = target.startPositionMs,
        )
    }

    private fun collectPlaylistEntries(
        items: List<StreamInfoItem>,
        entries: MutableList<YoutubePlaylistEntry>,
        seenVideoIds: MutableSet<String>,
    ) {
        for (item in items) {
            if (entries.size >= MAX_PLAYLIST_ITEMS) break
            val parsedVideo = YoutubeUrlParser.parse(item.url) as? YoutubeTarget.Video
            val fallbackVideoId = (parsedVideo?.videoId)
                ?: (YoutubeUrlParser.parse(item.url) as? YoutubeTarget.Playlist)?.seedVideoId
                ?: continue
            if (!seenVideoIds.add(fallbackVideoId)) continue

            val canonicalUrl = YoutubeUrlParser.canonicalVideoUrl(fallbackVideoId)
            entries += YoutubePlaylistEntry(
                videoId = fallbackVideoId,
                canonicalUrl = canonicalUrl,
                title = item.name.takeIf { it.isNotBlank() },
                thumbnailUrl = selectBestThumbnailUrl(item.thumbnails),
                durationMs = item.duration.takeIf { it > 0L }?.times(1_000L),
            )
        }
    }

    private fun mergeCapturedVideoTracks(
        expectedVideoId: String,
        extractorVideoOnly: List<YoutubeVideoTrack>,
        capturedResponses: List<CapturedInnerTubeResponse>,
    ): List<YoutubeVideoTrack> {
        val rawVideoOnly = YoutubeInnerTubeParser.parseVideoTracks(
            expectedVideoId = expectedVideoId,
            responses = capturedResponses,
        )
        return YoutubeInnerTubeParser.mergeVideoTracks(
            extractorTracks = extractorVideoOnly,
            rawTracks = rawVideoOnly,
        )
    }

    private fun toYoutubeVideoTrack(stream: VideoStream): YoutubeVideoTrack? {
        if (!stream.isUrl) return null
        val content = stream.content
        if (content.isBlank()) return null
        val mimeType = stream.format?.mimeType
            ?: return null
        val itagItem = stream.itagItem
        return YoutubeVideoTrack(
            id = stream.id,
            itag = stream.itag,
            url = content,
            mimeType = mimeType,
            codec = stream.codec.orEmpty(),
            width = stream.width,
            height = stream.height,
            fps = stream.fps,
            bitrate = stream.bitrate,
            initStart = stream.initStart,
            initEnd = stream.initEnd,
            indexStart = stream.indexStart,
            indexEnd = stream.indexEnd,
            approxDurationMs = itagItem?.approxDurationMs ?: -1L,
            isUrl = stream.isUrl,
        )
    }

    private fun toYoutubeMuxedTrack(stream: VideoStream): YoutubeMuxedTrack? {
        if (!stream.isUrl) return null
        val content = stream.content
        if (content.isBlank()) return null
        return YoutubeMuxedTrack(
            url = content,
            height = stream.height,
            bitrate = stream.bitrate,
            codec = stream.codec.orEmpty(),
        )
    }

    private fun toYoutubeAudioTrack(stream: AudioStream): YoutubeAudioTrack? {
        if (!stream.isUrl) return null
        val content = stream.content
        if (content.isBlank()) return null
        val mimeType = stream.format?.mimeType
            ?: return null
        val itagItem = stream.itagItem
        val role = when (stream.audioTrackType) {
            AudioTrackType.ORIGINAL -> YoutubeAudioRole.ORIGINAL
            AudioTrackType.DUBBED -> YoutubeAudioRole.DUBBED
            AudioTrackType.DESCRIPTIVE -> YoutubeAudioRole.DESCRIPTIVE
            AudioTrackType.SECONDARY -> YoutubeAudioRole.SECONDARY
            null -> YoutubeAudioRole.ORIGINAL
        }
        return YoutubeAudioTrack(
            id = stream.id,
            itag = stream.itag,
            url = content,
            mimeType = mimeType,
            codec = stream.codec.orEmpty(),
            bitrate = stream.bitrate.takeIf { it > 0 } ?: stream.averageBitrate,
            sampleRate = itagItem?.sampleRate ?: -1,
            audioChannels = itagItem?.audioChannels ?: 2,
            audioTrackId = stream.audioTrackId,
            audioTrackName = stream.audioTrackName,
            languageTag = stream.audioLocale?.toLanguageTag(),
            role = role,
            initStart = stream.initStart,
            initEnd = stream.initEnd,
            indexStart = stream.indexStart,
            indexEnd = stream.indexEnd,
            approxDurationMs = itagItem?.approxDurationMs ?: -1L,
            isUrl = stream.isUrl,
        )
    }

    private fun toYoutubeSubtitleTrack(stream: SubtitlesStream): YoutubeSubtitleTrack? {
        if (!stream.isUrl) return null
        val content = stream.content
        if (content.isBlank()) return null
        val mimeType = when (stream.format) {
            MediaFormat.VTT -> "text/vtt"
            MediaFormat.TTML -> "application/ttml+xml"
            MediaFormat.SRT -> "application/x-subrip"
            else -> return null
        }
        val label = stream.displayLanguageName.takeIf { it.isNotBlank() }
            ?: stream.languageTag.uppercase(Locale.ROOT)
        return YoutubeSubtitleTrack(
            url = content,
            mimeType = mimeType,
            languageTag = stream.languageTag.takeIf { it.isNotBlank() },
            label = label,
            isAutoGenerated = stream.isAutoGenerated,
        )
    }

    private fun selectBestThumbnailUrl(images: List<Image>): String? {
        if (images.isEmpty()) return null
        return images.maxByOrNull { image ->
            val w = image.width.coerceAtLeast(1)
            val h = image.height.coerceAtLeast(1)
            w.toLong() * h.toLong()
        }?.url ?: images.lastOrNull()?.url
    }

    companion object {
        const val MAX_PLAYLIST_ITEMS = 200
        private const val MAX_PLAYLIST_PAGES = 10
    }
}
