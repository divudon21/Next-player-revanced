package dev.anilbeesetti.nextplayer.feature.player.ui

import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.state.observeState
import dev.anilbeesetti.nextplayer.core.common.extensions.getFilenameFromUri
import dev.anilbeesetti.nextplayer.core.model.MediaInfo
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.feature.player.extensions.externalAudio
import dev.anilbeesetti.nextplayer.feature.player.model.ActiveHdrFormat
import dev.anilbeesetti.nextplayer.feature.player.model.ActiveStreamInfo
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode
import dev.anilbeesetti.nextplayer.feature.player.model.PlaybackMediaInfo
import dev.anilbeesetti.nextplayer.feature.player.model.PlaybackMediaInfoBuilder
import dev.anilbeesetti.nextplayer.feature.player.model.labelRes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(UnstableApi::class)
@Composable
fun BoxScope.MediaInfoOverlayView(
    modifier: Modifier = Modifier,
    show: Boolean,
    player: Player?,
    activeStreamInfo: ActiveStreamInfo = ActiveStreamInfo(),
    videoDecoderMode: DecoderMode? = null,
    loadedMediaInfo: MediaInfo? = null,
) {
    val context = LocalContext.current
    var tracksVersion by remember(player) { mutableStateOf(value = 0) }
    var externalAudioNames by remember(player) { mutableStateOf(value = emptyList<String>()) }

    LaunchedEffect(
        player,
        show,
    ) {
        if (!show || player == null) return@LaunchedEffect
        val uris = player.currentMediaItem?.mediaMetadata?.externalAudio.orEmpty()
        externalAudioNames = if (uris.isEmpty()) {
            emptyList()
        } else {
            withContext(Dispatchers.IO) {
                uris.map { context.getFilenameFromUri(uri = it) }
            }
        }
    }

    LaunchedEffect(
        player,
        show,
    ) {
        if (!show || player == null) return@LaunchedEffect
        tracksVersion++
        player.observeState(
            Player.EVENT_TRACKS_CHANGED,
            Player.EVENT_MEDIA_ITEM_TRANSITION,
            Player.EVENT_MEDIA_METADATA_CHANGED,
            Player.EVENT_VIDEO_SIZE_CHANGED,
            Player.EVENT_PLAYBACK_STATE_CHANGED,
        ) {
            tracksVersion++
        }.observe()
    }

    val mediaInfo = remember(
        player,
        activeStreamInfo,
        videoDecoderMode,
        loadedMediaInfo,
        externalAudioNames,
        tracksVersion,
        show,
    ) {
        if (!show) {
            PlaybackMediaInfo()
        } else {
            PlaybackMediaInfoBuilder.build(
                player = player,
                activeStreamInfo = activeStreamInfo,
                videoDecoderMode = videoDecoderMode,
                loadedMediaInfo = loadedMediaInfo,
                externalAudioNames = externalAudioNames,
            )
        }
    }

    OverlayView(
        modifier = modifier,
        show = show,
        title = stringResource(id = R.string.media_info),
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(state = rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val hasFileSection = mediaInfo.fileName != null ||
                mediaInfo.location != null ||
                mediaInfo.fileSize != null ||
                mediaInfo.duration != null ||
                mediaInfo.containerFormat != null
            if (hasFileSection) {
                MediaInfoSectionHeader(title = stringResource(id = R.string.file))
                mediaInfo.fileName?.let {
                    MediaInfoKeyValueRow(
                        label = stringResource(id = R.string.file),
                        value = it,
                    )
                }
                mediaInfo.location?.let {
                    MediaInfoKeyValueRow(
                        label = stringResource(id = R.string.media_info_source),
                        value = it,
                    )
                }
                mediaInfo.fileSize?.let {
                    MediaInfoKeyValueRow(
                        label = stringResource(id = R.string.size),
                        value = it,
                    )
                }
                mediaInfo.duration?.let {
                    MediaInfoKeyValueRow(
                        label = stringResource(id = R.string.duration),
                        value = it,
                    )
                }
                mediaInfo.containerFormat?.let {
                    MediaInfoKeyValueRow(
                        label = stringResource(id = R.string.format),
                        value = it,
                    )
                }
            }

            mediaInfo.videoTrack?.let { video ->
                if (hasFileSection) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                }
                MediaInfoSectionHeader(title = stringResource(id = R.string.video_track))
                video.title?.let {
                    MediaInfoKeyValueRow(
                        label = stringResource(id = R.string.title),
                        value = it,
                    )
                }
                video.codec?.let {
                    MediaInfoKeyValueRow(
                        label = stringResource(id = R.string.codec),
                        value = it,
                    )
                }
                video.hdrFormat?.let { hdr ->
                    MediaInfoKeyValueRow(
                        label = stringResource(id = R.string.media_info_dynamic_range),
                        value = stringResource(id = hdr.labelRes()),
                    )
                }
                video.resolution?.let {
                    MediaInfoKeyValueRow(
                        label = stringResource(id = R.string.resolution),
                        value = it,
                    )
                }
                video.frameRate?.let {
                    MediaInfoKeyValueRow(
                        label = stringResource(id = R.string.frame_rate),
                        value = it,
                    )
                }
                video.bitrate?.let {
                    MediaInfoKeyValueRow(
                        label = stringResource(id = R.string.bitrate),
                        value = it,
                    )
                }
                video.decoderMode?.let { mode ->
                    MediaInfoKeyValueRow(
                        label = stringResource(id = R.string.media_info_decoder),
                        value = stringResource(id = mode.labelRes),
                    )
                }
            }

            if (hasFileSection || mediaInfo.videoTrack != null) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                )
            }
            if (mediaInfo.audioTracks.isEmpty()) {
                MediaInfoSectionHeader(title = stringResource(id = R.string.audio_track))
                Text(
                    text = stringResource(id = R.string.media_info_no_tracks),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                mediaInfo.audioTracks.forEach { audio ->
                    MediaInfoSectionHeader(
                        title = "${stringResource(id = R.string.audio_track)} #${audio.index + 1}",
                        isActive = audio.isSelected,
                    )
                    audio.title?.let {
                        MediaInfoKeyValueRow(
                            label = stringResource(id = R.string.title),
                            value = it,
                        )
                    }
                    audio.language?.let {
                        MediaInfoKeyValueRow(
                            label = stringResource(id = R.string.language),
                            value = it,
                        )
                    }
                    audio.codec?.let {
                        MediaInfoKeyValueRow(
                            label = stringResource(id = R.string.codec),
                            value = it,
                        )
                    }
                    audio.channels?.let {
                        MediaInfoKeyValueRow(
                            label = stringResource(id = R.string.channels),
                            value = it,
                        )
                    }
                    audio.sampleRate?.let {
                        MediaInfoKeyValueRow(
                            label = stringResource(id = R.string.sample_rate),
                            value = it,
                        )
                    }
                    audio.sampleFormat?.let {
                        MediaInfoKeyValueRow(
                            label = stringResource(id = R.string.sample_format),
                            value = it,
                        )
                    }
                    audio.bitrate?.let {
                        MediaInfoKeyValueRow(
                            label = stringResource(id = R.string.bitrate),
                            value = it,
                        )
                    }
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            )
            if (mediaInfo.subtitleTracks.isEmpty()) {
                MediaInfoSectionHeader(title = stringResource(id = R.string.subtitle_track))
                Text(
                    text = stringResource(id = R.string.media_info_no_tracks),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                mediaInfo.subtitleTracks.forEach { subtitle ->
                    val subtitleHeading = stringResource(id = R.string.subtitle_track)
                    MediaInfoSectionHeader(
                        title = "$subtitleHeading #${subtitle.index + 1}",
                        isActive = subtitle.isSelected,
                    )
                    subtitle.title?.let {
                        MediaInfoKeyValueRow(
                            label = stringResource(id = R.string.title),
                            value = it,
                        )
                    }
                    subtitle.language?.let {
                        MediaInfoKeyValueRow(
                            label = stringResource(id = R.string.language),
                            value = it,
                        )
                    }
                    subtitle.codec?.let {
                        MediaInfoKeyValueRow(
                            label = stringResource(id = R.string.codec),
                            value = it,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaInfoSectionHeader(title: String, isActive: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
        )
        if (isActive) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ) {
                Text(
                    text = stringResource(id = R.string.media_info_active_badge),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Medium,
                    ),
                    modifier = Modifier.padding(
                        horizontal = 6.dp,
                        vertical = 2.dp,
                    ),
                )
            }
        }
    }
}

@Composable
private fun MediaInfoKeyValueRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "$label:",
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(weight = 1f),
        )
    }
}

private fun ActiveHdrFormat.labelRes(): Int = when (this) {
    ActiveHdrFormat.DOLBY_VISION -> R.string.hdr_format_dolby_vision
    ActiveHdrFormat.HDR10_PLUS -> R.string.hdr_format_hdr10_plus
    ActiveHdrFormat.HDR10 -> R.string.hdr_format_hdr10
    ActiveHdrFormat.HLG -> R.string.hdr_format_hlg
    ActiveHdrFormat.HDR -> R.string.hdr_format_hdr
    ActiveHdrFormat.SDR -> R.string.hdr_format_sdr
}
