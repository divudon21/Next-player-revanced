package dev.anilbeesetti.nextplayer.feature.player.ui.controls

import androidx.annotation.OptIn
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.Chapter
import dev.anilbeesetti.nextplayer.core.model.PlayerControlsStyle
import dev.anilbeesetti.nextplayer.feature.player.buttons.rememberEffectiveControlsStyle
import dev.anilbeesetti.nextplayer.feature.player.state.currentChapterIndex
import kotlin.math.PI
import kotlin.math.sin

private const val TWO_PI = (2.0 * PI).toFloat()

@OptIn(
    ExperimentalMaterial3Api::class,
    UnstableApi::class,
)
@Composable
internal fun PlayerSeekbar(
    modifier: Modifier = Modifier,
    position: Float,
    duration: Float,
    chapters: List<Chapter>,
    onSeek: (Float) -> Unit,
    onSeekFinished: () -> Unit,
    isPlaying: Boolean = false,
) {
    val hapticFeedback = LocalHapticFeedback.current
    val currentOnSeekFinished by rememberUpdatedState(newValue = onSeekFinished)
    var isScrubbing by remember { mutableStateOf(value = false) }
    var lastSeekChapterIndex by remember(chapters) { mutableStateOf<Int?>(value = null) }
    val onValueChange: (Float) -> Unit = { value ->
        isScrubbing = true
        val chapterIndex = chapters.currentChapterIndex(value.toLong())
        val previousChapterIndex =
            lastSeekChapterIndex ?: chapters.currentChapterIndex(position.toLong())
        if (chapterIndex != previousChapterIndex) {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
        lastSeekChapterIndex = chapterIndex
        onSeek(value)
    }
    val onValueChangeFinished = {
        lastSeekChapterIndex = null
        if (isScrubbing) {
            isScrubbing = false
            currentOnSeekFinished()
        }
    }
    val controlsStyle = rememberEffectiveControlsStyle()
    DisposableEffect(key1 = controlsStyle) {
        // Controls can disappear or change style before a pointer/key release reaches the slider.
        onDispose { onValueChangeFinished() }
    }
    var isFocused by remember { mutableStateOf(value = false) }
    val focusModifier = modifier
        .fillMaxWidth()
        .onFocusChanged {
            if (isFocused && !it.isFocused) onValueChangeFinished()
            isFocused = it.isFocused
        }
    val valueRange = 0f..(duration.takeIf { it > 0 } ?: 0f)
    CompositionLocalProvider(value = LocalLayoutDirection provides LayoutDirection.Ltr) {
        when (controlsStyle) {
            PlayerControlsStyle.MATERIAL_3_EXPRESSIVE -> Material3ExpressiveSlider(
                modifier = focusModifier,
                isFocused = isFocused,
                isPlaying = isPlaying,
                chapters = chapters,
                value = position,
                valueRange = valueRange,
                onValueChange = onValueChange,
                onValueChangeFinished = onValueChangeFinished,
            )

            PlayerControlsStyle.MATERIAL_YOU -> MaterialYouSlider(
                modifier = focusModifier,
                isFocused = isFocused,
                chapters = chapters,
                value = position,
                valueRange = valueRange,
                onValueChange = onValueChange,
                onValueChangeFinished = onValueChangeFinished,
            )

            PlayerControlsStyle.CINEMA -> CinemaSlider(
                modifier = focusModifier,
                isFocused = isFocused,
                chapters = chapters,
                value = position,
                valueRange = valueRange,
                onValueChange = onValueChange,
                onValueChangeFinished = onValueChangeFinished,
            )

            PlayerControlsStyle.NORMAL -> SimpleSlider(
                modifier = focusModifier,
                isFocused = isFocused,
                chapters = chapters,
                value = position,
                valueRange = valueRange,
                onValueChange = onValueChange,
                onValueChangeFinished = onValueChangeFinished,
            )
        }
    }
}

@OptIn(UnstableApi::class)
@kotlin.OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)
@Composable
private fun Material3ExpressiveSlider(
    modifier: Modifier = Modifier,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    isFocused: Boolean = false,
    isPlaying: Boolean = false,
    chapters: List<Chapter> = emptyList(),
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isDragged by interactionSource.collectIsDraggedAsState()
    val isInteracting = isPressed || isDragged || isFocused

    val spatialSpec = MaterialTheme.motionScheme.fastSpatialSpec<Dp>()
    val thumbWidth by animateDpAsState(
        targetValue = when {
            isFocused -> 10.dp
            isInteracting -> 8.dp
            else -> 5.dp
        },
        animationSpec = spatialSpec,
        label = "expressiveThumbWidth",
    )
    val thumbHeight by animateDpAsState(
        targetValue = if (isInteracting) 30.dp else 24.dp,
        animationSpec = spatialSpec,
        label = "expressiveThumbHeight",
    )
    val amplitudeFraction by animateFloatAsState(
        targetValue = if (isPlaying && !isInteracting) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "expressiveWaveAmplitude",
    )
    val wavePhaseState: State<Float>? = if (amplitudeFraction > 0.01f) {
        val infiniteTransition = rememberInfiniteTransition(label = "expressiveWave")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = TWO_PI,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = 1200,
                    easing = LinearEasing,
                ),
            ),
            label = "expressiveWavePhase",
        )
    } else {
        null
    }
    val wavePath = remember { Path() }
    val trackPath = remember { Path() }

    Slider(
        value = value,
        valueRange = valueRange,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        interactionSource = interactionSource,
        modifier = modifier.height(height = 36.dp),
        track = { sliderState ->
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(height = 20.dp)
                    .chapterGaps(
                        chapters = chapters,
                        duration = valueRange.endInclusive,
                    ),
            ) {
                val wavePhase = wavePhaseState?.value ?: 0f
                val min = sliderState.valueRange.start
                val max = sliderState.valueRange.endInclusive
                val range = (max - min).takeIf { it > 0f } ?: 1f
                val playedFraction = ((sliderState.value - min) / range).coerceIn(
                    minimumValue = 0f,
                    maximumValue = 1f,
                )
                val playedPixels = size.width * playedFraction
                val gapHalf = (thumbWidth.toPx() + 8.dp.toPx()) / 2f
                val leftEnd = (playedPixels - gapHalf).coerceIn(
                    minimumValue = 0f,
                    maximumValue = size.width,
                )
                val rightStart = (playedPixels + gapHalf).coerceIn(
                    minimumValue = 0f,
                    maximumValue = size.width,
                )

                val trackHeightPx = 5.dp.toPx()
                val centerY = size.height / 2f
                val trackTop = centerY - trackHeightPx / 2f
                val endCornerRadius = trackHeightPx / 2f
                val insideCornerRadius = 2.dp.toPx()

                // Inactive remaining track
                if (rightStart < size.width) {
                    val remainingSize = Size(
                        width = size.width - rightStart,
                        height = trackHeightPx,
                    )
                    val remainingOffset = Offset(
                        x = rightStart,
                        y = trackTop,
                    )
                    drawRoundedRect(
                        offset = remainingOffset,
                        size = remainingSize,
                        color = Color.Black.copy(alpha = 0.24f),
                        startCornerRadius = insideCornerRadius,
                        endCornerRadius = endCornerRadius,
                        path = trackPath,
                    )
                    drawRoundedRect(
                        offset = remainingOffset,
                        size = remainingSize,
                        color = primaryColor.copy(alpha = 0.34f),
                        startCornerRadius = insideCornerRadius,
                        endCornerRadius = endCornerRadius,
                        path = trackPath,
                    )
                    if (size.width - rightStart > 10.dp.toPx()) {
                        drawCircle(
                            color = primaryColor,
                            radius = 2.dp.toPx(),
                            center = Offset(
                                x = size.width - 3.dp.toPx(),
                                y = centerY,
                            ),
                        )
                    }
                }

                // Active played track (wavy when playing, flat capsule when paused or scrubbing)
                if (leftEnd > 0f) {
                    val effectiveAmpPx = 3.dp.toPx() * amplitudeFraction
                    if (effectiveAmpPx <= 0.25f || leftEnd < 8.dp.toPx()) {
                        drawRoundedRect(
                            offset = Offset(
                                x = 0f,
                                y = trackTop,
                            ),
                            size = Size(
                                width = leftEnd,
                                height = trackHeightPx,
                            ),
                            color = primaryColor,
                            startCornerRadius = endCornerRadius,
                            endCornerRadius = insideCornerRadius,
                            path = trackPath,
                        )
                    } else {
                        val wavelengthPx = 28.dp.toPx()
                        val stepPx = 2.dp.toPx()
                        val taperPx = 8.dp.toPx()
                        val frequency = TWO_PI / wavelengthPx
                        val strokeWidthPx = trackHeightPx
                        val halfStroke = strokeWidthPx / 2f
                        val startX = halfStroke.coerceAtMost(maximumValue = leftEnd)
                        val endX = (leftEnd - halfStroke).coerceAtLeast(minimumValue = startX)
                        wavePath.reset()
                        var x = startX
                        var started = false
                        while (x <= endX) {
                            val startTaper = ((x - startX) / taperPx).coerceIn(
                                minimumValue = 0f,
                                maximumValue = 1f,
                            )
                            val endTaper = ((endX - x) / taperPx).coerceIn(
                                minimumValue = 0f,
                                maximumValue = 1f,
                            )
                            val y =
                                centerY +
                                    sin(x * frequency - wavePhase) *
                                    effectiveAmpPx *
                                    startTaper *
                                    endTaper
                            if (!started) {
                                wavePath.moveTo(
                                    x,
                                    y,
                                )
                                started = true
                            } else {
                                wavePath.lineTo(
                                    x,
                                    y,
                                )
                            }
                            x += stepPx
                        }
                        if (started && x - stepPx < endX) {
                            wavePath.lineTo(
                                endX,
                                centerY,
                            )
                        }
                        drawPath(
                            path = wavePath,
                            color = primaryColor,
                            style = Stroke(
                                width = strokeWidthPx,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )
                    }
                }
            }
        },
        thumb = {
            Box(
                modifier = Modifier
                    .width(width = thumbWidth)
                    .height(height = thumbHeight)
                    .background(
                        color = primaryColor,
                        shape = CircleShape,
                    )
                    .then(
                        other = if (isFocused) {
                            Modifier.border(
                                2.dp,
                                Color.White,
                                shape = CircleShape,
                            )
                        } else {
                            Modifier
                        },
                    ),
            )
        },
    )
}

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MaterialYouSlider(
    modifier: Modifier = Modifier,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    isFocused: Boolean = false,
    chapters: List<Chapter> = emptyList(),
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val interactionSource = remember { MutableInteractionSource() }
    val trackPath = remember { Path() }
    val trackHeight = 8.dp
    val thumbWidth = 4.dp
    val trackThumbGapWidth = 12.dp
    val focusedThumbWidth by animateDpAsState(
        targetValue = if (isFocused) 10.dp else thumbWidth,
        label = "thumbWidth",
    )
    val focusedThumbHeight by animateDpAsState(
        targetValue = if (isFocused) 24.dp else 20.dp,
        label = "thumbHeight",
    )

    Slider(
        value = value,
        valueRange = valueRange,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        interactionSource = interactionSource,
        modifier = modifier.size(24.dp),
        track = { sliderState ->
            val disabledAlpha = 0.4f

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(height = trackHeight)
                    .chapterGaps(
                        chapters = chapters,
                        valueRange.endInclusive,
                    ),
            ) {
                val min = sliderState.valueRange.start
                val max = sliderState.valueRange.endInclusive
                val range = (max - min).takeIf { it > 0f } ?: 1f
                val playedFraction = ((sliderState.value - min) / range).coerceIn(
                    minimumValue = 0f,
                    maximumValue = 1f,
                )
                val playedPixels = size.width * playedFraction

                val endCornerRadius = size.height / 2f
                val insideCornerRadius = 2.dp.toPx()
                val gapHalf = trackThumbGapWidth.toPx() / 2f
                val leftEnd = (playedPixels - gapHalf).coerceIn(
                    minimumValue = 0f,
                    size.width,
                )
                val rightStart = (playedPixels + gapHalf).coerceIn(
                    minimumValue = 0f,
                    size.width,
                )

                // Inactive track left side
                if (leftEnd > 0f) {
                    drawRoundedRect(
                        offset = Offset(
                            x = 0f,
                            y = 0f,
                        ),
                        size = Size(
                            width = leftEnd,
                            size.height,
                        ),
                        color = primaryColor.copy(alpha = disabledAlpha),
                        startCornerRadius = endCornerRadius,
                        endCornerRadius = insideCornerRadius,
                        path = trackPath,
                    )
                }

                // Inactive track right side
                if (rightStart < size.width) {
                    drawRoundedRect(
                        offset = Offset(
                            x = rightStart,
                            y = 0f,
                        ),
                        size = Size(
                            width = size.width - rightStart,
                            size.height,
                        ),
                        color = primaryColor.copy(alpha = disabledAlpha),
                        startCornerRadius = insideCornerRadius,
                        endCornerRadius = endCornerRadius,
                        path = trackPath,
                    )
                }

                // Active track
                if (leftEnd > 0f) {
                    drawRoundedRect(
                        offset = Offset(
                            x = 0f,
                            y = 0f,
                        ),
                        size = Size(
                            width = leftEnd,
                            size.height,
                        ),
                        color = primaryColor,
                        startCornerRadius = endCornerRadius,
                        endCornerRadius = insideCornerRadius,
                        path = trackPath,
                    )
                }
            }
        },
        thumb = {
            Box(
                modifier = Modifier
                    .width(width = focusedThumbWidth)
                    .height(height = focusedThumbHeight)
                    .background(
                        color = primaryColor,
                        shape = CircleShape,
                    )
                    .then(
                        other = if (isFocused) {
                            Modifier.border(
                                2.dp,
                                Color.White,
                                shape = CircleShape,
                            )
                        } else {
                            Modifier
                        },
                    ),
            )
        },
    )
}

private fun DrawScope.drawRoundedRect(
    offset: Offset,
    size: Size,
    color: Color,
    startCornerRadius: Float,
    endCornerRadius: Float,
    path: Path = Path(),
) {
    val startCorner = CornerRadius(
        x = startCornerRadius,
        y = startCornerRadius,
    )
    val endCorner = CornerRadius(
        x = endCornerRadius,
        y = endCornerRadius,
    )
    val track = RoundRect(
        rect = Rect(
            offset = Offset(
                offset.x,
                offset.y,
            ),
            size = Size(
                size.width,
                size.height,
            ),
        ),
        topLeft = startCorner,
        topRight = endCorner,
        bottomRight = endCorner,
        bottomLeft = startCorner,
    )
    path.rewind()
    path.addRoundRect(roundRect = track)
    drawPath(
        path = path,
        color = color,
    )
}

@OptIn(UnstableApi::class)
@kotlin.OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)
@Composable
private fun CinemaSlider(
    modifier: Modifier = Modifier,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    isFocused: Boolean = false,
    chapters: List<Chapter> = emptyList(),
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val backingColor = remember { Color.Black.copy(alpha = 0.28f) }
    val trackColor = remember { Color.White.copy(alpha = 0.28f) }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isDragged by interactionSource.collectIsDraggedAsState()
    val isInteracting = isFocused || isPressed || isDragged
    val spatialSpec = MaterialTheme.motionScheme.fastSpatialSpec<Dp>()
    val trackHeight by animateDpAsState(
        targetValue = if (isInteracting) 6.5.dp else 3.5.dp,
        animationSpec = spatialSpec,
        label = "cinemaTrackHeight",
    )
    val playheadWidth by animateDpAsState(
        targetValue = if (isInteracting) 4.5.dp else 3.dp,
        animationSpec = spatialSpec,
        label = "cinemaPlayheadWidth",
    )
    val playheadHeight by animateDpAsState(
        targetValue = if (isInteracting) 22.dp else 15.dp,
        animationSpec = spatialSpec,
        label = "cinemaPlayheadHeight",
    )

    Slider(
        value = value,
        valueRange = valueRange,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        interactionSource = interactionSource,
        modifier = modifier.height(height = 32.dp),
        thumb = {
            Box(
                modifier = Modifier
                    .width(width = playheadWidth)
                    .height(height = playheadHeight)
                    .background(
                        color = Color.White,
                        shape = CircleShape,
                    )
                    .border(
                        width = if (isFocused) 2.dp else 0.75.dp,
                        color = if (isFocused) primaryColor else Color.Black.copy(alpha = 0.35f),
                        shape = CircleShape,
                    ),
            )
        },
        track = { sliderState ->
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(height = trackHeight)
                    .chapterGaps(
                        chapters = chapters,
                        duration = valueRange.endInclusive,
                    )
                    .clip(shape = CircleShape),
            ) {
                drawRect(color = backingColor)
                drawRect(color = trackColor)
                val min = sliderState.valueRange.start
                val max = sliderState.valueRange.endInclusive
                val range = max - min
                if (range > 0f) {
                    val fraction = ((sliderState.value - min) / range).coerceIn(
                        minimumValue = 0f,
                        maximumValue = 1f,
                    )
                    if (fraction > 0f) {
                        val cornerRadius = size.height * 0.5f
                        drawRoundRect(
                            color = primaryColor,
                            size = Size(
                                width = size.width * fraction,
                                height = size.height,
                            ),
                            cornerRadius = CornerRadius(
                                x = cornerRadius,
                                y = cornerRadius,
                            ),
                        )
                    }
                }
            }
        },
    )
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SimpleSlider(
    modifier: Modifier = Modifier,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    isFocused: Boolean = false,
    chapters: List<Chapter> = emptyList(),
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val trackColor = remember { Color.White.copy(alpha = 0.5f) }
    val interactionSource = remember { MutableInteractionSource() }
    val thumbSize by animateDpAsState(
        targetValue = if (isFocused) 22.dp else 16.dp,
        label = "thumbSize",
    )
    Slider(
        value = value,
        valueRange = valueRange,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        interactionSource = interactionSource,
        modifier = modifier.height(24.dp),
        thumb = {
            SimpleSliderThumb(
                thumbSize = thumbSize,
                isFocused = isFocused,
                focusBorderColor = primaryColor,
            )
        },
        track = { sliderState ->
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .chapterGaps(
                        chapters = chapters,
                        duration = valueRange.endInclusive,
                    )
                    .clip(MaterialTheme.shapes.extraSmall),
            ) {
                drawRect(color = trackColor)
                val min = sliderState.valueRange.start
                val max = sliderState.valueRange.endInclusive
                val range = max - min
                if (range > 0f) {
                    val fraction = ((sliderState.value - min) / range).coerceIn(
                        minimumValue = 0f,
                        maximumValue = 1f,
                    )
                    if (fraction > 0f) {
                        drawRect(
                            color = primaryColor,
                            size = Size(
                                width = size.width * fraction,
                                height = size.height,
                            ),
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun SimpleSliderThumb(thumbSize: Dp, isFocused: Boolean, focusBorderColor: Color) {
    Box(
        modifier = Modifier
            .size(size = thumbSize)
            .drawWithCache {
                val radius = size.minDimension * 0.5f + 4.dp.toPx()
                val center = Offset(
                    x = size.width * 0.5f,
                    y = size.height * 0.5f + 1.5.dp.toPx(),
                )
                val brush = Brush.radialGradient(
                    0f to Color.Black.copy(alpha = 0.24f),
                    0.55f to Color.Black.copy(alpha = 0.14f),
                    1f to Color.Transparent,
                    center = center,
                    radius = radius,
                )
                onDrawBehind {
                    drawCircle(
                        brush = brush,
                        radius = radius,
                        center = center,
                    )
                }
            }
            .background(
                color = Color.White,
                shape = CircleShape,
            )
            .then(
                other = if (isFocused) {
                    Modifier.border(
                        2.dp,
                        focusBorderColor,
                        shape = CircleShape,
                    )
                } else {
                    Modifier
                },
            ),
    )
}

@OptIn(UnstableApi::class)
private fun Modifier.chapterGaps(chapters: List<Chapter>, duration: Float): Modifier {
    if (chapters.isEmpty() || duration <= 0f) return this
    return drawWithCache {
        val gaps = Path()
        val halfGap = 1.5.dp.toPx()
        chapters.forEach { chapter ->
            if (chapter.startTimeMs > 0 && chapter.startTimeMs < duration) {
                val x = size.width * (chapter.startTimeMs / duration)
                gaps.addRect(
                    rect = Rect(
                        left = x - halfGap,
                        top = 0f,
                        right = x + halfGap,
                        size.height,
                    ),
                )
            }
        }
        if (gaps.isEmpty) {
            onDrawWithContent { drawContent() }
        } else {
            onDrawWithContent {
                clipPath(
                    path = gaps,
                    ClipOp.Difference,
                ) { this@onDrawWithContent.drawContent() }
            }
        }
    }
}
