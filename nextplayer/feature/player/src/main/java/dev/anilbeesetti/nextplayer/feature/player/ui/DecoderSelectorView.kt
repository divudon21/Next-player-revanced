package dev.anilbeesetti.nextplayer.feature.player.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.anilbeesetti.nextplayer.core.common.Utils
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.feature.player.model.ActiveHdrFormat
import dev.anilbeesetti.nextplayer.feature.player.model.ActiveStreamInfo
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderTrackType
import dev.anilbeesetti.nextplayer.feature.player.model.descriptionRes
import dev.anilbeesetti.nextplayer.feature.player.model.labelRes
import dev.anilbeesetti.nextplayer.feature.player.model.selectableDecoderModes

@Composable
fun BoxScope.DecoderSelectorView(
    modifier: Modifier = Modifier,
    show: Boolean,
    videoMode: DecoderMode?,
    audioMode: DecoderMode?,
    activeStreamInfo: ActiveStreamInfo = ActiveStreamInfo(),
    onVideoModeSelected: (DecoderMode) -> Unit,
    onAudioModeSelected: (DecoderMode) -> Unit,
) {
    var selectedTrackType by rememberSaveable { mutableStateOf(DecoderTrackType.VIDEO) }

    OverlayView(
        modifier = modifier,
        show = show,
        title = stringResource(R.string.select_decoders),
        headerContent = if (activeStreamInfo.isEmpty) {
            null
        } else {
            {
                ActiveStreamInfoBadges(activeStreamInfo = activeStreamInfo)
            }
        },
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(state = rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            DecoderTrackTypeSelector(
                selectedTrackType = selectedTrackType,
                onTrackTypeSelected = { selectedTrackType = it },
            )
            DecoderModeGroup(
                selectedMode = when (selectedTrackType) {
                    DecoderTrackType.VIDEO -> videoMode
                    DecoderTrackType.AUDIO -> audioMode
                },
                trackType = selectedTrackType,
                onModeSelected = when (selectedTrackType) {
                    DecoderTrackType.VIDEO -> onVideoModeSelected
                    DecoderTrackType.AUDIO -> onAudioModeSelected
                },
            )
        }
    }
}

@Composable
private fun DecoderTrackTypeSelector(
    selectedTrackType: DecoderTrackType,
    onTrackTypeSelected: (DecoderTrackType) -> Unit,
) {
    val trackTypes = DecoderTrackType.entries
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        trackTypes.forEachIndexed { index, trackType ->
            SegmentedButton(
                selected = selectedTrackType == trackType,
                onClick = { onTrackTypeSelected(trackType) },
                shape = SegmentedButtonDefaults.itemShape(
                    index = index,
                    trackTypes.size,
                ),
            ) {
                Text(
                    text = stringResource(
                        id = when (trackType) {
                            DecoderTrackType.VIDEO -> R.string.video
                            DecoderTrackType.AUDIO -> R.string.audio
                        },
                    ),
                )
            }
        }
    }
}

@Composable
private fun DecoderModeGroup(
    selectedMode: DecoderMode?,
    trackType: DecoderTrackType,
    onModeSelected: (DecoderMode) -> Unit,
) {
    Column(modifier = Modifier.selectableGroup()) {
        selectableDecoderModes.filter {
            trackType == DecoderTrackType.VIDEO ||
                it != DecoderMode.HW_PLUS
        }.forEach { mode ->
            DecoderModeRow(
                mode = mode,
                selected = mode == selectedMode,
                onClick = { onModeSelected(mode) },
            )
        }
    }
}

@Composable
private fun DecoderModeRow(mode: DecoderMode, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape = RoundedCornerShape(4.dp))
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.RadioButton,
            )
            .padding(
                horizontal = 4.dp,
                vertical = 8.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
        )
        Column {
            Text(
                text = stringResource(mode.labelRes),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(mode.descriptionRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ActiveStreamInfoBadges(activeStreamInfo: ActiveStreamInfo) {
    activeStreamInfo.hdrFormat?.let { hdrFormat ->
        StreamInfoBadge(
            text = stringResource(id = hdrFormat.labelRes()),
            highlighted = hdrFormat != ActiveHdrFormat.SDR,
        )
    }
    activeStreamInfo.codecName?.let { codecName ->
        StreamInfoBadge(text = codecName)
    }
    activeStreamInfo.bitrateBps?.let { bitrateBps ->
        Utils.formatBitrate(bitrateBps)?.let { formattedBitrate ->
            StreamInfoBadge(text = formattedBitrate)
        }
    }
}

@Composable
private fun StreamInfoBadge(text: String, highlighted: Boolean = false) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        contentColor = if (highlighted) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (highlighted) {
                MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(
                horizontal = 5.dp,
                vertical = 2.dp,
            ),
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
