package dev.anilbeesetti.nextplayer.feature.player.ui

import androidx.annotation.IntRange
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.core.model.PlayerControlsStyle
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.thenIf
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme

private const val NORMAL_MAX_PERCENTAGE = 100

/**
 * Vertical progress indicator for volume/brightness.
 *
 * @param value Current value (0 to maxValue)
 * @param maxValue Maximum value (100 for normal, 200 for boosted volume)
 * @param icon Icon to display at the bottom
 * @param boostColor Optional color for the boost portion (above 100%)
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun VerticalProgressView(
    useMaterialYouControls: Boolean = false,
    modifier: Modifier = Modifier,
    controlsStyle: PlayerControlsStyle = if (useMaterialYouControls) {
        PlayerControlsStyle.MATERIAL_YOU
    } else {
        PlayerControlsStyle.NORMAL
    },
    width: Dp = 32.dp,
    icon: Painter,
    @IntRange(
        from = 0,
        to = 200,
    ) value: Int,
    maxValue: Int = NORMAL_MAX_PERCENTAGE,
    boostColor: Color = Color(color = 0xFFFC6E6E),
) {
    val normalizedValue = value.coerceIn(
        minimumValue = 0,
        maximumValue = maxValue,
    )
    val rawFillFraction = normalizedValue.toFloat() / maxValue.toFloat()
    val animatedFillFraction by animateFloatAsState(
        targetValue = rawFillFraction,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "verticalProgressFill",
    )
    val isExpressive = controlsStyle == PlayerControlsStyle.MATERIAL_3_EXPRESSIVE
    val isCinema = controlsStyle == PlayerControlsStyle.CINEMA
    val fillFraction = if (isExpressive || isCinema) animatedFillFraction else rawFillFraction
    val isBoostActive = maxValue > NORMAL_MAX_PERCENTAGE && value > NORMAL_MAX_PERCENTAGE

    val colors = MaterialTheme.colorScheme
    val backgroundColor = when (controlsStyle) {
        PlayerControlsStyle.NORMAL -> Color.Black.copy(alpha = 0.5f)
        PlayerControlsStyle.MATERIAL_YOU -> colors.background
        PlayerControlsStyle.MATERIAL_3_EXPRESSIVE -> colors.surfaceContainerHigh.copy(alpha = 0.94f)
        PlayerControlsStyle.CINEMA -> Color(color = 0xFF0E1015).copy(alpha = 0.86f)
    }
    val contentColor = when (controlsStyle) {
        PlayerControlsStyle.NORMAL,
        PlayerControlsStyle.CINEMA,
        -> Color.White

        PlayerControlsStyle.MATERIAL_YOU -> colors.onBackground

        PlayerControlsStyle.MATERIAL_3_EXPRESSIVE -> colors.onSurface
    }
    val trackColor = when (controlsStyle) {
        PlayerControlsStyle.NORMAL -> Color.White.copy(alpha = 0.5f)
        PlayerControlsStyle.MATERIAL_YOU -> colors.surfaceVariant
        PlayerControlsStyle.MATERIAL_3_EXPRESSIVE -> colors.secondaryContainer
        PlayerControlsStyle.CINEMA -> Color.White.copy(alpha = 0.22f)
    }
    val trackWidth = when (controlsStyle) {
        PlayerControlsStyle.NORMAL -> 4.dp

        PlayerControlsStyle.CINEMA -> 6.dp

        PlayerControlsStyle.MATERIAL_YOU,
        PlayerControlsStyle.MATERIAL_3_EXPRESSIVE,
        -> width
    }
    val trackShape = when (controlsStyle) {
        PlayerControlsStyle.NORMAL,
        PlayerControlsStyle.CINEMA,
        -> CircleShape

        PlayerControlsStyle.MATERIAL_YOU -> MaterialTheme.shapes.medium

        PlayerControlsStyle.MATERIAL_3_EXPRESSIVE -> MaterialTheme.shapes.large
    }
    val fillColor = when {
        isBoostActive -> boostColor

        controlsStyle == PlayerControlsStyle.MATERIAL_YOU ||
            controlsStyle == PlayerControlsStyle.MATERIAL_3_EXPRESSIVE -> colors.primary

        else -> Color.White
    }
    val iconTint = when {
        (isExpressive || isCinema) && isBoostActive -> boostColor
        isExpressive && normalizedValue > 0 -> colors.primary
        else -> contentColor
    }

    Column(
        modifier = modifier
            .heightIn(max = 220.dp)
            .clip(shape = CircleShape)
            .background(backgroundColor)
            .thenIf(condition = isExpressive || isCinema) {
                border(
                    width = 1.dp,
                    color = if (isCinema) {
                        Color.White.copy(alpha = 0.18f)
                    } else {
                        colors.outlineVariant.copy(alpha = 0.5f)
                    },
                    shape = CircleShape,
                )
            }
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier.size(size = width),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = normalizedValue.toString(),
                style = MaterialTheme.typography.labelLarge.copy(
                    color = contentColor,
                    fontFeatureSettings = if (isExpressive || isCinema) "tnum" else null,
                ),
                autoSize = TextAutoSize.StepBased(
                    maxFontSize = MaterialTheme.typography.labelLarge.fontSize,
                ),
            )
        }
        Box(
            modifier = Modifier
                .weight(weight = 1f)
                .width(trackWidth)
                .clip(trackShape)
                .background(trackColor),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                modifier = Modifier
                    .width(trackWidth)
                    .fillMaxHeight(fraction = fillFraction)
                    .thenIf(condition = isExpressive) {
                        clip(
                            shape = RoundedCornerShape(
                                topStart = 8.dp,
                                topEnd = 8.dp,
                            ),
                        )
                    }
                    .background(fillColor),
            )
        }
        Box(
            modifier = Modifier.size(size = width),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = icon,
                contentDescription = null,
                tint = iconTint,
            )
        }
    }
}

@Preview
@Composable
private fun SimpleVerticalProgressPreview() {
    NextPlayerTheme {
        VerticalProgressView(
            useMaterialYouControls = false,
            value = 50,
            icon = painterResource(R.drawable.ic_volume),
        )
    }
}

@Preview
@Composable
private fun VerticalProgressBoostPreview() {
    NextPlayerTheme {
        VerticalProgressView(
            useMaterialYouControls = true,
            value = 150,
            maxValue = 200,
            icon = painterResource(R.drawable.ic_volume),
        )
    }
}

@Preview
@Composable
private fun ExpressiveVerticalProgressPreview() {
    NextPlayerTheme {
        VerticalProgressView(
            controlsStyle = PlayerControlsStyle.MATERIAL_3_EXPRESSIVE,
            value = 75,
            icon = painterResource(R.drawable.ic_volume),
        )
    }
}
