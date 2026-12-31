package dev.anilbeesetti.nextplayer.feature.player.buttons

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.core.common.extensions.isTelevision
import dev.anilbeesetti.nextplayer.core.model.PlayerControlsStyle
import dev.anilbeesetti.nextplayer.core.ui.components.thenIf
import dev.anilbeesetti.nextplayer.core.ui.components.tvFocusRing
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.LocalLiquidGlassControls
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.liquidGlassControl
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

val PlayerButtonBlackAlpha = Color.Black.copy(alpha = 0.3f)

private val NormalPlayerRippleConfiguration = RippleConfiguration(
    color = Color.White,
    rippleAlpha = RippleAlpha(
        pressedAlpha = 0.5f,
        focusedAlpha = 0.5f,
        draggedAlpha = 0.5f,
        hoveredAlpha = 0.5f,
    ),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlayerButton(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    containerColor: Color = Color.Transparent,
    contentPadding: PaddingValues = PaddingValues(8.dp),
    isActive: Boolean = false,
    isHero: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val controlsStyle = rememberEffectiveControlsStyle()
    val expressiveItem = LocalExpressiveButtonItem.current
    val interactionSource =
        expressiveItem?.interactionSource ?: remember { MutableInteractionSource() }
    val viewConfiguration = LocalViewConfiguration.current
    val hapticFeedback = LocalHapticFeedback.current
    val context = LocalContext.current
    val isTv = remember { context.isTelevision }
    val currentOnClick by rememberUpdatedState(newValue = onClick)
    val currentOnLongClick by rememberUpdatedState(newValue = onLongClick)

    LaunchedEffect(key1 = interactionSource) {
        var isLongPressClicked = false
        interactionSource.interactions.collectLatest { interaction ->
            when (interaction) {
                is PressInteraction.Press -> {
                    isLongPressClicked = false
                    delay(viewConfiguration.longPressTimeoutMillis.milliseconds)
                    currentOnLongClick?.let {
                        isLongPressClicked = true
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        it.invoke()
                    }
                }

                is PressInteraction.Release -> {
                    if (!isLongPressClicked) {
                        currentOnClick()
                    }
                }
            }
        }
    }

    val isExpressive = controlsStyle == PlayerControlsStyle.MATERIAL_3_EXPRESSIVE
    val buttonShape = if (isExpressive) {
        val isPressed by interactionSource.collectIsPressedAsState()
        rememberExpressiveButtonShape(
            position = expressiveItem?.position ?: ExpressiveGroupPosition.STANDALONE,
            isPressed = isPressed,
            isActive = isActive,
            isHero = isHero,
        )
    } else {
        CircleShape
    }
    val liquidGlass = LocalLiquidGlassControls.current
    val glassShape = buttonShape as? CornerBasedShape

    val resolvedContainerColor: Color
    val resolvedContentColor: Color
    val resolvedBorderColor: Color
    if (isExpressive) {
        val colorScheme = MaterialTheme.colorScheme
        val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
        val targetContainer = when {
            !enabled -> colorScheme.secondaryContainer.copy(alpha = 0.38f)
            isHero && isActive -> colorScheme.primary
            isHero -> colorScheme.primaryContainer
            isActive -> colorScheme.primary
            else -> colorScheme.secondaryContainer.copy(alpha = 0.92f)
        }
        val targetContent = when {
            !enabled -> colorScheme.onSecondaryContainer.copy(alpha = 0.38f)
            isHero && isActive -> colorScheme.onPrimary
            isHero -> colorScheme.onPrimaryContainer
            isActive -> colorScheme.onPrimary
            else -> colorScheme.onSecondaryContainer
        }
        val targetBorder = when {
            !enabled -> colorScheme.outlineVariant.copy(alpha = 0.16f)
            isHero && !isActive -> colorScheme.primary.copy(alpha = 0.48f)
            isActive -> Color.Transparent
            else -> colorScheme.outlineVariant.copy(alpha = 0.28f)
        }
        val animatedContainer by animateColorAsState(
            targetValue = targetContainer,
            animationSpec = effectsSpec,
            label = "expressiveContainerColor",
        )
        val animatedContent by animateColorAsState(
            targetValue = targetContent,
            animationSpec = effectsSpec,
            label = "expressiveContentColor",
        )
        val animatedBorder by animateColorAsState(
            targetValue = targetBorder,
            animationSpec = effectsSpec,
            label = "expressiveBorderColor",
        )
        resolvedContainerColor = animatedContainer
        resolvedContentColor = animatedContent
        resolvedBorderColor = animatedBorder
    } else {
        val colors = when (controlsStyle) {
            PlayerControlsStyle.MATERIAL_YOU -> IconButtonDefaults.filledTonalIconButtonColors()

            PlayerControlsStyle.NORMAL,
            PlayerControlsStyle.MATERIAL_3_EXPRESSIVE,
            -> IconButtonDefaults.iconButtonColors(
                contentColor = Color.White,
                containerColor = containerColor,
            )
        }
        resolvedContainerColor = if (enabled) {
            colors.containerColor
        } else {
            colors.disabledContainerColor
        }
        resolvedContentColor = if (enabled) colors.contentColor else colors.disabledContentColor
        resolvedBorderColor = Color.Transparent
    }

    val contentColor = if (liquidGlass && glassShape != null) {
        if (enabled) Color.White else Color.White.copy(alpha = 0.38f)
    } else {
        resolvedContentColor
    }

    val rippleConfiguration = if (controlsStyle != PlayerControlsStyle.NORMAL) {
        LocalRippleConfiguration.current
    } else {
        NormalPlayerRippleConfiguration
    }

    CompositionLocalProvider(
        LocalContentColor provides contentColor,
        LocalRippleConfiguration provides rippleConfiguration,
    ) {
        Box(
            modifier = modifier
                .thenIf(condition = isExpressive && expressiveItem != null && !isHero) {
                    defaultMinSize(
                        minWidth = 44.dp,
                        minHeight = 40.dp,
                    )
                }
                .then(
                    if (liquidGlass && glassShape != null) {
                        Modifier.liquidGlassControl(shape = glassShape)
                    } else {
                        Modifier
                            .clip(shape = buttonShape)
                            .background(color = resolvedContainerColor)
                            .thenIf(condition = isExpressive && resolvedBorderColor.alpha > 0f) {
                                border(
                                    width = 1.dp,
                                    color = resolvedBorderColor,
                                    shape = buttonShape,
                                )
                            }
                    },
                )
                .clickable(
                    interactionSource = interactionSource,
                    enabled = enabled,
                    onClick = {},
                )
                .padding(paddingValues = contentPadding)
                .tvFocusRing(isTv = isTv),
            contentAlignment = Alignment.Center,
            content = content,
        )
    }
}
