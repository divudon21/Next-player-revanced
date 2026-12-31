package dev.anilbeesetti.nextplayer.feature.player.buttons

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
    val isCinema = controlsStyle == PlayerControlsStyle.CINEMA
    val inCinemaDock = isCinema && LocalInCinemaDock.current
    val isPressed by interactionSource.collectIsPressedAsState()
    val buttonShape = if (isExpressive) {
        rememberExpressiveButtonShape(
            position = expressiveItem?.position ?: ExpressiveGroupPosition.STANDALONE,
            isPressed = isPressed,
            isActive = isActive,
            isHero = isHero,
        )
    } else {
        CircleShape
    }
    val cinemaPressScale by animateFloatAsState(
        targetValue = if (isCinema && isPressed) 0.92f else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "cinemaPressScale",
    )
    val liquidGlass = LocalLiquidGlassControls.current
    val glassShape = buttonShape as? CornerBasedShape
    val cinemaActiveDotColor = MaterialTheme.colorScheme.primary

    val resolvedContainerColor: Color
    val resolvedContentColor: Color
    val resolvedBorderColor: Color
    when {
        isExpressive -> {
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
        }

        isCinema -> {
            val colorScheme = MaterialTheme.colorScheme
            val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
            val targetContainer = when {
                !enabled && isHero -> CinemaHeroDisabledContainer
                !enabled && inCinemaDock -> Color.Transparent
                !enabled -> CinemaObsidianSurface.copy(alpha = 0.45f)
                isHero -> CinemaHeroContainer
                inCinemaDock && isPressed -> Color.White.copy(alpha = 0.16f)
                inCinemaDock && isActive -> colorScheme.primary.copy(alpha = 0.18f)
                inCinemaDock -> Color.Transparent
                else -> CinemaObsidianSurface
            }
            val targetContent = when {
                !enabled && isHero -> CinemaHeroContent.copy(alpha = 0.45f)
                !enabled -> Color.White.copy(alpha = 0.38f)
                isHero -> CinemaHeroContent
                isActive -> colorScheme.primary
                else -> Color.White
            }
            val targetBorder = when {
                inCinemaDock -> Color.Transparent
                !enabled -> Color.White.copy(alpha = 0.10f)
                isHero -> CinemaHeroBorder
                isActive -> colorScheme.primary.copy(alpha = 0.52f)
                else -> CinemaObsidianBorder
            }
            val animatedContainer by animateColorAsState(
                targetValue = targetContainer,
                animationSpec = effectsSpec,
                label = "cinemaContainerColor",
            )
            val animatedContent by animateColorAsState(
                targetValue = targetContent,
                animationSpec = effectsSpec,
                label = "cinemaContentColor",
            )
            val animatedBorder by animateColorAsState(
                targetValue = targetBorder,
                animationSpec = effectsSpec,
                label = "cinemaBorderColor",
            )
            resolvedContainerColor = animatedContainer
            resolvedContentColor = animatedContent
            resolvedBorderColor = animatedBorder
        }

        else -> {
            val colors = when (controlsStyle) {
                PlayerControlsStyle.MATERIAL_YOU -> IconButtonDefaults.filledTonalIconButtonColors()

                PlayerControlsStyle.NORMAL,
                PlayerControlsStyle.MATERIAL_3_EXPRESSIVE,
                PlayerControlsStyle.CINEMA,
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
            resolvedContentColor = if (enabled) {
                colors.contentColor
            } else {
                colors.disabledContentColor
            }
            resolvedBorderColor = Color.Transparent
        }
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
                .thenIf(condition = isCinema) {
                    graphicsLayer {
                        scaleX = cinemaPressScale
                        scaleY = cinemaPressScale
                    }
                }
                .thenIf(condition = isExpressive && expressiveItem != null && !isHero) {
                    defaultMinSize(
                        minWidth = 44.dp,
                        minHeight = 40.dp,
                    )
                }
                .thenIf(condition = isCinema && inCinemaDock && !isHero) {
                    defaultMinSize(
                        minWidth = 40.dp,
                        minHeight = 38.dp,
                    )
                }
                .then(
                    if (liquidGlass && glassShape != null) {
                        Modifier.liquidGlassControl(shape = glassShape)
                    } else {
                        Modifier
                            .clip(shape = buttonShape)
                            .background(color = resolvedContainerColor)
                            .thenIf(
                                condition = (isExpressive || isCinema) &&
                                    resolvedBorderColor.alpha > 0f,
                            ) {
                                border(
                                    width = 1.dp,
                                    color = resolvedBorderColor,
                                    shape = buttonShape,
                                )
                            }
                    },
                )
                .thenIf(condition = isCinema && isActive && !isHero) {
                    drawWithContent {
                        drawContent()
                        drawCircle(
                            color = cinemaActiveDotColor,
                            radius = 2.dp.toPx(),
                            center = Offset(
                                x = size.width * 0.5f,
                                y = size.height - 4.dp.toPx(),
                            ),
                        )
                    }
                }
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
