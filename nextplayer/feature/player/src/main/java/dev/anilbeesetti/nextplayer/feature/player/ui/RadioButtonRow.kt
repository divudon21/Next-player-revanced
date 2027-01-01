package dev.anilbeesetti.nextplayer.feature.player.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.anilbeesetti.nextplayer.feature.player.extensions.SubtitleBadgeKind
import dev.anilbeesetti.nextplayer.feature.player.extensions.SubtitleTrackBadge

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RadioButtonRow(
    modifier: Modifier = Modifier,
    selected: Boolean,
    text: String,
    badges: List<SubtitleTrackBadge> = emptyList(),
    onClick: () -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape = RoundedCornerShape(4.dp))
            .selectable(
                selected = selected,
                onClick = onClick,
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
        if (badges.isEmpty()) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            FlowRow(
                modifier = Modifier.weight(weight = 1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                badges.forEach { badge ->
                    SubtitleTrackBadgeChip(badge = badge)
                }
            }
        }
    }
}

@Composable
private fun SubtitleTrackBadgeChip(badge: SubtitleTrackBadge) {
    val colors = MaterialTheme.colorScheme
    val (containerColor, contentColor) = when (badge.kind) {
        SubtitleBadgeKind.ACCESSIBILITY -> colors.primaryContainer to colors.onPrimaryContainer

        SubtitleBadgeKind.FORCED -> colors.tertiaryContainer to colors.onTertiaryContainer

        SubtitleBadgeKind.ROLE -> colors.secondaryContainer to colors.onSecondaryContainer

        SubtitleBadgeKind.FORMAT -> colors.surfaceContainerHighest to colors.onSurfaceVariant

        SubtitleBadgeKind.STATUS ->
            colors.secondaryContainer.copy(alpha = 0.65f) to colors.onSecondaryContainer
    }
    val border = if (badge.kind == SubtitleBadgeKind.FORMAT) {
        BorderStroke(
            width = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant,
        )
    } else {
        null
    }

    Surface(
        shape = RoundedCornerShape(6.dp),
        color = containerColor,
        contentColor = contentColor,
        border = border,
    ) {
        Text(
            text = badge.label,
            modifier = Modifier.padding(
                horizontal = 6.dp,
                vertical = 2.dp,
            ),
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp,
                lineHeight = 12.sp,
            ),
            maxLines = 1,
        )
    }
}
