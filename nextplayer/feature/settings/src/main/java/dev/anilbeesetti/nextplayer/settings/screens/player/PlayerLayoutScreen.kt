package dev.anilbeesetti.nextplayer.settings.screens.player

import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.anilbeesetti.nextplayer.core.common.extensions.isTelevision
import dev.anilbeesetti.nextplayer.core.model.ControlButtonsPosition
import dev.anilbeesetti.nextplayer.core.model.PlayerControlButton
import dev.anilbeesetti.nextplayer.core.model.PlayerControlLayout
import dev.anilbeesetti.nextplayer.core.model.PlayerControlsStyle
import dev.anilbeesetti.nextplayer.core.model.PlayerLayoutRegion
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.CancelButton
import dev.anilbeesetti.nextplayer.core.ui.components.NextDialog
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.core.ui.preview.DayNightPreview
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

private val PlayerPillScrim = Color.Black.copy(alpha = 0.42f)
private val RemovedTrayScrim = Color.Black.copy(alpha = 0.58f)
private const val LONG_PRESS_DRAG_TIMEOUT_MS = 220L
private const val NANOS_PER_MILLI = 1_000_000L

@Composable
fun PlayerLayoutScreen(viewModel: PlayerLayoutViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    PlayerLayoutHostEffect()
    BackHandler {
        when {
            state.showResetDialog -> viewModel.onAction(PlayerLayoutUiEvent.DismissResetDialog)
            state.selectedButton != null -> viewModel.onAction(PlayerLayoutUiEvent.ClearSelection)
            else -> viewModel.onAction(PlayerLayoutUiEvent.NavigateUp)
        }
    }
    PlayerLayoutScreenContent(
        state = state,
        onAction = viewModel::onAction,
    )
}

@Composable
private fun PlayerLayoutHostEffect() {
    val activity = LocalActivity.current ?: return
    val context = LocalContext.current
    val isTv = remember(context) { context.isTelevision }

    DisposableEffect(
        activity,
        isTv,
    ) {
        val controller = WindowCompat.getInsetsController(
            activity.window,
            activity.window.decorView,
        )
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        if (!isTv &&
            activity.requestedOrientation != ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        ) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        onDispose {
            if (!activity.isChangingConfigurations) {
                controller.show(WindowInsetsCompat.Type.systemBars())
                if (!isTv) {
                    activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
            }
        }
    }
}

private enum class LayoutDropZone {
    TOP,
    MIDDLE,
    SEEKBAR_TOP_END,
    BOTTOM,
    REMOVED,
}

private class DragCoordinator {
    var rootCoordinates: LayoutCoordinates? = null
    val regionCoordinates = mutableMapOf<PlayerLayoutRegion, LayoutCoordinates>()
    var removedCoordinates: LayoutCoordinates? = null
    val placedButtonCoordinates = mutableMapOf<PlayerControlButton, LayoutCoordinates>()

    var activeButton by mutableStateOf<PlayerControlButton?>(value = null)
    var activeFromRemoved by mutableStateOf(value = false)
    var pointerInRoot by mutableStateOf(value = Offset.Zero)

    fun regionRect(region: PlayerLayoutRegion): Rect? =
        regionCoordinates[region]?.rectInRoot(root = rootCoordinates)

    fun removedRect(): Rect? = removedCoordinates?.rectInRoot(root = rootCoordinates)

    fun buttonRect(button: PlayerControlButton): Rect? =
        placedButtonCoordinates[button]?.rectInRoot(root = rootCoordinates)
}

private fun LayoutCoordinates.rectInRoot(root: LayoutCoordinates?): Rect? {
    if (root == null || !root.isAttached || !isAttached) return null
    return root.localBoundingBoxOf(
        this,
        clipBounds = false,
    )
}

private data class DropPreview(val zone: LayoutDropZone, val insertIndex: Int = 0)

@OptIn(
    ExperimentalLayoutApi::class,
    ExperimentalMaterial3Api::class,
)
@Composable
internal fun PlayerLayoutScreenContent(
    state: PlayerLayoutUiState,
    onAction: (PlayerLayoutUiEvent) -> Unit,
) {
    NextPlayerTheme(
        darkTheme = true,
        highContrastDarkTheme = state.useHighContrastDarkTheme,
        appThemeColor = state.appThemeColor,
    ) {
        val density = LocalDensity.current
        val zoneSlopPx = with(density) { 18.dp.toPx() }
        val coordinator = remember { DragCoordinator() }
        val activeButton = coordinator.activeButton
        val latestLayout by rememberUpdatedState(newValue = state.layout)
        val dropPreview by remember(
            coordinator,
            zoneSlopPx,
        ) {
            derivedStateOf {
                if (coordinator.activeButton != null) {
                    resolveDropPreview(
                        coordinator = coordinator,
                        layout = latestLayout,
                        zoneSlopPx = zoneSlopPx,
                    )
                } else {
                    null
                }
            }
        }

        val selectedButton = state.selectedButton
        val selectedRegion = selectedButton?.let { state.layout.regionOf(button = it) }
        val selectedRegionButtons = selectedRegion?.let {
            state.layout.buttonsFor(region = it)
        }.orEmpty()
        val selectedIndex = selectedButton?.let { selectedRegionButtons.indexOf(it) } ?: -1

        val topScrollState = rememberScrollState()
        val seekbarTopEndScrollState = rememberScrollState()
        val bottomScrollState = rememberScrollState()
        val removedScrollState = rememberScrollState()

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(color = Color.Black)
                .onGloballyPositioned { coordinator.rootCoordinates = it },
        ) {
            Image(
                painter = painterResource(id = R.drawable.player_layout_preview_bg),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(height = 104.dp)
                    .align(alignment = Alignment.TopCenter)
                    .background(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.58f),
                                Color.Transparent,
                            ),
                        ),
                    ),
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(height = 180.dp)
                    .align(alignment = Alignment.BottomCenter)
                    .background(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.68f),
                            ),
                        ),
                    ),
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(
                        insets = WindowInsets.displayCutout
                            .union(insets = WindowInsets.systemBars)
                            .only(sides = WindowInsetsSides.Horizontal),
                    )
                    .padding(
                        horizontal = 16.dp,
                        vertical = 12.dp,
                    ),
            ) {
                TopPlayerPreviewBar(
                    buttons = state.layout.topButtons,
                    selectedButton = selectedButton,
                    controlsStyle = state.controlsStyle,
                    scrollState = topScrollState,
                    isHighlighted = dropPreview?.zone == LayoutDropZone.TOP,
                    isDragging = activeButton != null,
                    coordinator = coordinator,
                    layout = state.layout,
                    zoneSlopPx = zoneSlopPx,
                    onAction = onAction,
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(weight = 1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    EditorStatusOrSelectionBar(
                        selectedButton = selectedButton,
                        selectedRegion = selectedRegion,
                        canMoveLeft = selectedIndex > 0,
                        canMoveRight = selectedIndex in 0 until selectedRegionButtons.lastIndex,
                        onAction = onAction,
                    )

                    Spacer(modifier = Modifier.weight(weight = 1f))

                    MiddlePlayerPreviewBar(
                        buttons = state.layout.middleButtons,
                        selectedButton = selectedButton,
                        controlsStyle = state.controlsStyle,
                        isHighlighted = dropPreview?.zone == LayoutDropZone.MIDDLE,
                        isDragging = activeButton != null,
                        coordinator = coordinator,
                        layout = state.layout,
                        zoneSlopPx = zoneSlopPx,
                        onAction = onAction,
                    )

                    Spacer(modifier = Modifier.weight(weight = 1f))

                    RemovedButtonsOverlayTray(
                        removedButtons = state.layout.removedButtons,
                        addTargetRegion = state.addTargetRegion,
                        canReset = !state.layout.isDefault,
                        controlsStyle = state.controlsStyle,
                        scrollState = removedScrollState,
                        isDropHighlighted = dropPreview?.zone == LayoutDropZone.REMOVED,
                        coordinator = coordinator,
                        layout = state.layout,
                        zoneSlopPx = zoneSlopPx,
                        onAction = onAction,
                    )
                }

                Spacer(modifier = Modifier.height(height = 6.dp))

                BottomPlayerPreviewBar(
                    seekbarTopEndButtons = state.layout.seekbarTopEndButtons,
                    buttons = state.layout.bottomButtons,
                    selectedButton = selectedButton,
                    controlsStyle = state.controlsStyle,
                    controlsAlignment = when (state.controlButtonsPosition) {
                        ControlButtonsPosition.LEFT -> Alignment.Start
                        ControlButtonsPosition.RIGHT -> Alignment.End
                    },
                    seekbarTopEndScrollState = seekbarTopEndScrollState,
                    scrollState = bottomScrollState,
                    isSeekbarTopEndHighlighted =
                        dropPreview?.zone == LayoutDropZone.SEEKBAR_TOP_END,
                    isHighlighted = dropPreview?.zone == LayoutDropZone.BOTTOM,
                    isDragging = activeButton != null,
                    coordinator = coordinator,
                    layout = state.layout,
                    zoneSlopPx = zoneSlopPx,
                    onAction = onAction,
                )
            }

            val currentDropPreview = dropPreview
            if (activeButton != null &&
                currentDropPreview != null &&
                currentDropPreview.zone != LayoutDropZone.REMOVED
            ) {
                InsertionIndicatorOverlay(
                    region = currentDropPreview.zone.toLayoutRegion(),
                    insertIndex = currentDropPreview.insertIndex,
                    activeButton = activeButton,
                    layout = state.layout,
                    coordinator = coordinator,
                )
            }

            if (activeButton != null) {
                DragGhostOverlay(
                    button = activeButton,
                    pointerProvider = { coordinator.pointerInRoot },
                    controlsStyle = state.controlsStyle,
                )
            }
        }

        if (state.showResetDialog) {
            NextDialog(
                onDismissRequest = { onAction(PlayerLayoutUiEvent.DismissResetDialog) },
                title = {
                    Text(
                        text = stringResource(id = R.string.player_layout_reset_title),
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = { onAction(PlayerLayoutUiEvent.ResetLayout) },
                    ) {
                        Text(text = stringResource(id = R.string.reset))
                    }
                },
                dismissButton = {
                    CancelButton(
                        onClick = { onAction(PlayerLayoutUiEvent.DismissResetDialog) },
                    )
                },
                content = {
                    Text(
                        text = stringResource(id = R.string.player_layout_reset_message),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
            )
        }
    }
}

@Composable
private fun TopPlayerPreviewBar(
    buttons: List<PlayerControlButton>,
    selectedButton: PlayerControlButton?,
    controlsStyle: PlayerControlsStyle,
    scrollState: ScrollState,
    isHighlighted: Boolean,
    isDragging: Boolean,
    coordinator: DragCoordinator,
    layout: PlayerControlLayout,
    zoneSlopPx: Float,
    onAction: (PlayerLayoutUiEvent) -> Unit,
) {
    val isExpressive = controlsStyle == PlayerControlsStyle.MATERIAL_3_EXPRESSIVE
    val isCinema = controlsStyle == PlayerControlsStyle.CINEMA
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val maxButtonsWidth = maxWidth * 0.62f
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(space = 12.dp),
        ) {
            Row(
                modifier = Modifier.weight(weight = 1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(space = 12.dp),
            ) {
                PreviewStaticCircleButton(
                    controlsStyle = controlsStyle,
                    contentDescription = stringResource(id = R.string.navigate_up),
                    onClick = { onAction(PlayerLayoutUiEvent.NavigateUp) },
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_arrow_left),
                        contentDescription = null,
                        modifier = Modifier.size(size = 22.dp),
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(space = 8.dp),
                ) {
                    if (isCinema) {
                        Box(
                            modifier = Modifier
                                .width(width = 2.5.dp)
                                .height(height = 16.dp)
                                .background(
                                    color = MaterialTheme.colorScheme.primary,
                                    shape = CircleShape,
                                ),
                        )
                    }
                    Text(
                        text = stringResource(id = R.string.player_layout_sample_title),
                        style = if (isCinema) {
                            MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                            )
                        } else {
                            MaterialTheme.typography.titleMedium
                        },
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .widthIn(max = maxButtonsWidth)
                    .dropRegionHighlight(
                        isDragging = isDragging,
                        isHighlighted = isHighlighted,
                    )
                    .onGloballyPositioned { coords ->
                        coordinator.regionCoordinates[PlayerLayoutRegion.TOP] = coords
                    }
                    .padding(
                        horizontal = 4.dp,
                        vertical = 2.dp,
                    ),
            ) {
                if (buttons.isEmpty()) {
                    EmptyDropZoneLabel(
                        text = stringResource(id = R.string.player_layout_drop_here),
                        onClick = {
                            if (selectedButton != null) {
                                onAction(
                                    PlayerLayoutUiEvent.MoveSelectedToRegion(
                                        region = PlayerLayoutRegion.TOP,
                                    ),
                                )
                            }
                        },
                    )
                } else {
                    PreviewCinemaDockWrapper(enabled = isCinema) {
                        Row(
                            modifier = Modifier.horizontalScroll(state = scrollState),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(
                                space = when {
                                    isExpressive -> 3.dp
                                    isCinema -> 2.dp
                                    else -> 6.dp
                                },
                            ),
                        ) {
                            buttons.forEachIndexed { index, button ->
                                EditableCirclePlayerButton(
                                    button = button,
                                    region = PlayerLayoutRegion.TOP,
                                    isSelected = selectedButton == button,
                                    controlsStyle = controlsStyle,
                                    previewShape = previewExpressiveShape(
                                        controlsStyle = controlsStyle,
                                        index = index,
                                        count = buttons.size,
                                        button = button,
                                        region = PlayerLayoutRegion.TOP,
                                    ),
                                    isRowScrollable = scrollState.maxValue > 0,
                                    coordinator = coordinator,
                                    layout = layout,
                                    zoneSlopPx = zoneSlopPx,
                                    onAction = onAction,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MiddlePlayerPreviewBar(
    buttons: List<PlayerControlButton>,
    selectedButton: PlayerControlButton?,
    controlsStyle: PlayerControlsStyle,
    isHighlighted: Boolean,
    isDragging: Boolean,
    coordinator: DragCoordinator,
    layout: PlayerControlLayout,
    zoneSlopPx: Float,
    onAction: (PlayerLayoutUiEvent) -> Unit,
) {
    val isExpressive = controlsStyle == PlayerControlsStyle.MATERIAL_3_EXPRESSIVE
    val spacing = when {
        isExpressive -> 10.dp
        buttons.size <= 3 -> 28.dp
        buttons.size <= 5 -> 16.dp
        else -> 10.dp
    }
    Box(
        modifier = Modifier
            .dropRegionHighlight(
                isDragging = isDragging,
                isHighlighted = isHighlighted,
            )
            .onGloballyPositioned { coords ->
                coordinator.regionCoordinates[PlayerLayoutRegion.MIDDLE] = coords
            }
            .padding(
                horizontal = 12.dp,
                vertical = 6.dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (buttons.isEmpty()) {
            EmptyDropZoneLabel(
                text = stringResource(id = R.string.player_layout_empty_bar),
                onClick = {
                    if (selectedButton != null) {
                        onAction(
                            PlayerLayoutUiEvent.MoveSelectedToRegion(
                                region = PlayerLayoutRegion.MIDDLE,
                            ),
                        )
                    }
                },
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(
                    space = spacing,
                    alignment = Alignment.CenterHorizontally,
                ),
                verticalArrangement = Arrangement.spacedBy(
                    space = 8.dp,
                    alignment = Alignment.CenterVertically,
                ),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                buttons.forEachIndexed { index, button ->
                    EditableCirclePlayerButton(
                        button = button,
                        region = PlayerLayoutRegion.MIDDLE,
                        isSelected = selectedButton == button,
                        controlsStyle = controlsStyle,
                        previewShape = previewExpressiveShape(
                            controlsStyle = controlsStyle,
                            index = index,
                            count = buttons.size,
                            button = button,
                            region = PlayerLayoutRegion.MIDDLE,
                        ),
                        isRowScrollable = false,
                        coordinator = coordinator,
                        layout = layout,
                        zoneSlopPx = zoneSlopPx,
                        onAction = onAction,
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomPlayerPreviewBar(
    seekbarTopEndButtons: List<PlayerControlButton>,
    buttons: List<PlayerControlButton>,
    selectedButton: PlayerControlButton?,
    controlsStyle: PlayerControlsStyle,
    controlsAlignment: Alignment.Horizontal,
    seekbarTopEndScrollState: ScrollState,
    scrollState: ScrollState,
    isSeekbarTopEndHighlighted: Boolean,
    isHighlighted: Boolean,
    isDragging: Boolean,
    coordinator: DragCoordinator,
    layout: PlayerControlLayout,
    zoneSlopPx: Float,
    onAction: (PlayerLayoutUiEvent) -> Unit,
) {
    val isExpressive = controlsStyle == PlayerControlsStyle.MATERIAL_3_EXPRESSIVE
    val isCinema = controlsStyle == PlayerControlsStyle.CINEMA
    val rowSpacing = when {
        isExpressive -> 3.dp
        isCinema -> 2.dp
        else -> 6.dp
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(
            space = if (isExpressive || isCinema) 6.dp else 4.dp,
        ),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val maxSeekbarTopEndWidth = maxWidth * 0.62f
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(space = 8.dp),
            ) {
                Row(
                    modifier = Modifier.weight(weight = 1f),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = when {
                            isExpressive ->
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f)

                            isCinema -> PreviewCinemaObsidianSurface

                            else -> PlayerPillScrim
                        },
                        border = if (isCinema) {
                            BorderStroke(
                                width = 1.dp,
                                color = PreviewCinemaObsidianBorder,
                            )
                        } else {
                            null
                        },
                    ) {
                        Text(
                            text = "00:00 / 00:10",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFeatureSettings =
                                    if (isExpressive || isCinema) "tnum" else null,
                            ),
                            color = if (isExpressive) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                Color.White
                            },
                            modifier = Modifier.padding(
                                horizontal = if (isCinema) 12.dp else 10.dp,
                                vertical = if (isCinema) 5.dp else 3.dp,
                            ),
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .widthIn(max = maxSeekbarTopEndWidth)
                        .dropRegionHighlight(
                            isDragging = isDragging,
                            isHighlighted = isSeekbarTopEndHighlighted,
                        )
                        .onGloballyPositioned { coords ->
                            coordinator.regionCoordinates[PlayerLayoutRegion.SEEKBAR_TOP_END] =
                                coords
                        }
                        .padding(
                            horizontal = 4.dp,
                            vertical = 2.dp,
                        ),
                ) {
                    if (seekbarTopEndButtons.isEmpty()) {
                        EmptyDropZoneLabel(
                            text = stringResource(id = R.string.player_layout_drop_here),
                            onClick = {
                                if (selectedButton != null) {
                                    onAction(
                                        PlayerLayoutUiEvent.MoveSelectedToRegion(
                                            region = PlayerLayoutRegion.SEEKBAR_TOP_END,
                                        ),
                                    )
                                }
                            },
                        )
                    } else {
                        PreviewCinemaDockWrapper(enabled = isCinema) {
                            Row(
                                modifier = Modifier.horizontalScroll(
                                    state = seekbarTopEndScrollState,
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(space = rowSpacing),
                            ) {
                                seekbarTopEndButtons.forEachIndexed { index, button ->
                                    EditableCirclePlayerButton(
                                        button = button,
                                        region = PlayerLayoutRegion.SEEKBAR_TOP_END,
                                        isSelected = selectedButton == button,
                                        controlsStyle = controlsStyle,
                                        previewShape = previewExpressiveShape(
                                            controlsStyle = controlsStyle,
                                            index = index,
                                            count = seekbarTopEndButtons.size,
                                            button = button,
                                            region = PlayerLayoutRegion.SEEKBAR_TOP_END,
                                        ),
                                        isRowScrollable = seekbarTopEndScrollState.maxValue > 0,
                                        coordinator = coordinator,
                                        layout = layout,
                                        zoneSlopPx = zoneSlopPx,
                                        onAction = onAction,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        PreviewSeekbarTrack(controlsStyle = controlsStyle)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .dropRegionHighlight(
                    isDragging = isDragging,
                    isHighlighted = isHighlighted,
                )
                .onGloballyPositioned { coords ->
                    coordinator.regionCoordinates[PlayerLayoutRegion.BOTTOM] = coords
                }
                .padding(
                    horizontal = 4.dp,
                    vertical = 2.dp,
                ),
            contentAlignment = if (controlsAlignment == Alignment.End) {
                Alignment.CenterEnd
            } else {
                Alignment.CenterStart
            },
        ) {
            if (buttons.isEmpty()) {
                EmptyDropZoneLabel(
                    text = stringResource(id = R.string.player_layout_drop_here),
                    onClick = {
                        if (selectedButton != null) {
                            onAction(
                                PlayerLayoutUiEvent.MoveSelectedToRegion(
                                    region = PlayerLayoutRegion.BOTTOM,
                                ),
                            )
                        }
                    },
                )
            } else {
                PreviewCinemaDockWrapper(enabled = isCinema) {
                    Row(
                        modifier = Modifier.horizontalScroll(state = scrollState),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(space = rowSpacing),
                    ) {
                        buttons.forEachIndexed { index, button ->
                            EditableCirclePlayerButton(
                                button = button,
                                region = PlayerLayoutRegion.BOTTOM,
                                isSelected = selectedButton == button,
                                controlsStyle = controlsStyle,
                                previewShape = previewExpressiveShape(
                                    controlsStyle = controlsStyle,
                                    index = index,
                                    count = buttons.size,
                                    button = button,
                                    region = PlayerLayoutRegion.BOTTOM,
                                ),
                                isRowScrollable = scrollState.maxValue > 0,
                                coordinator = coordinator,
                                layout = layout,
                                zoneSlopPx = zoneSlopPx,
                                onAction = onAction,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorStatusOrSelectionBar(
    selectedButton: PlayerControlButton?,
    selectedRegion: PlayerLayoutRegion?,
    canMoveLeft: Boolean,
    canMoveRight: Boolean,
    onAction: (PlayerLayoutUiEvent) -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = if (selectedButton != null) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.94f)
        } else {
            PlayerPillScrim
        },
        border = BorderStroke(
            width = 1.dp,
            color = Color.White.copy(alpha = 0.16f),
        ),
    ) {
        if (selectedButton == null) {
            Text(
                text = stringResource(id = R.string.player_layout_fullscreen_hint),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.88f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(
                    horizontal = 12.dp,
                    vertical = 6.dp,
                ),
            )
        } else {
            val selectedLabel = stringResource(id = selectedButton.labelRes)
            Row(
                modifier = Modifier
                    .horizontalScroll(state = rememberScrollState())
                    .padding(
                        horizontal = 10.dp,
                        vertical = 4.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(space = 6.dp),
            ) {
                Text(
                    text = selectedLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )

                CompactBarActionChip(
                    enabled = canMoveLeft,
                    contentDescription = stringResource(id = R.string.player_layout_move_left),
                    onClick = { onAction(PlayerLayoutUiEvent.MoveSelectedButton(offset = -1)) },
                ) {
                    Icon(
                        imageVector = NextIcons.ArrowBack,
                        contentDescription = null,
                        modifier = Modifier.size(size = 16.dp),
                    )
                }

                CompactBarActionChip(
                    enabled = canMoveRight,
                    contentDescription = stringResource(id = R.string.player_layout_move_right),
                    onClick = { onAction(PlayerLayoutUiEvent.MoveSelectedButton(offset = 1)) },
                ) {
                    Icon(
                        imageVector = NextIcons.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(size = 16.dp),
                    )
                }

                PlayerLayoutRegion.entries.forEach { region ->
                    val isCurrent = selectedRegion == region
                    Surface(
                        shape = CircleShape,
                        color = if (isCurrent) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f)
                        },
                        modifier = Modifier.clickable(enabled = !isCurrent) {
                            onAction(PlayerLayoutUiEvent.MoveSelectedToRegion(region = region))
                        },
                    ) {
                        Text(
                            text = stringResource(id = region.shortLabelRes),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isCurrent) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.padding(
                                horizontal = 8.dp,
                                vertical = 4.dp,
                            ),
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.clickable {
                        onAction(PlayerLayoutUiEvent.RemoveButton(button = selectedButton))
                    },
                ) {
                    Text(
                        text = stringResource(id = R.string.player_layout_remove),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(
                            horizontal = 8.dp,
                            vertical = 4.dp,
                        ),
                    )
                }

                CompactBarActionChip(
                    enabled = true,
                    contentDescription = stringResource(id = R.string.done),
                    onClick = { onAction(PlayerLayoutUiEvent.ClearSelection) },
                ) {
                    Icon(
                        imageVector = NextIcons.Close,
                        contentDescription = null,
                        modifier = Modifier.size(size = 16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactBarActionChip(
    enabled: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(size = 28.dp)
            .clip(shape = CircleShape)
            .background(
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(
                    alpha = if (enabled) 0.9f else 0.35f,
                ),
            )
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Box(modifier = Modifier.alpha(alpha = if (enabled) 1f else 0.4f)) {
            content()
        }
    }
}

@Composable
private fun RemovedButtonsOverlayTray(
    removedButtons: List<PlayerControlButton>,
    addTargetRegion: PlayerLayoutRegion?,
    canReset: Boolean,
    controlsStyle: PlayerControlsStyle,
    scrollState: ScrollState,
    isDropHighlighted: Boolean,
    coordinator: DragCoordinator,
    layout: PlayerControlLayout,
    zoneSlopPx: Float,
    onAction: (PlayerLayoutUiEvent) -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                coordinator.removedCoordinates = coords
            },
        shape = RoundedCornerShape(size = 20.dp),
        color = if (isDropHighlighted) {
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f)
        } else {
            RemovedTrayScrim
        },
        border = BorderStroke(
            width = if (isDropHighlighted) 2.dp else 1.dp,
            color = if (isDropHighlighted) {
                MaterialTheme.colorScheme.error
            } else {
                Color.White.copy(alpha = 0.18f)
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = 10.dp,
                    vertical = 6.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(space = 8.dp),
        ) {
            Text(
                text = if (removedButtons.isEmpty()) {
                    stringResource(id = R.string.player_layout_removed_buttons)
                } else {
                    stringResource(
                        R.string.player_layout_removed_count,
                        removedButtons.size,
                    )
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (isDropHighlighted) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    Color.White
                },
            )

            AnimatedVisibility(
                visible = removedButtons.isNotEmpty() && !isDropHighlighted,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                val options: List<PlayerLayoutRegion?> = listOf(
                    null,
                    PlayerLayoutRegion.TOP,
                    PlayerLayoutRegion.MIDDLE,
                    PlayerLayoutRegion.SEEKBAR_TOP_END,
                    PlayerLayoutRegion.BOTTOM,
                )
                val targetLabel = stringResource(
                    id = addTargetRegion?.shortLabelRes
                        ?: R.string.player_layout_add_target_auto,
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f),
                    modifier = Modifier.clickable {
                        val nextIndex = (options.indexOf(addTargetRegion) + 1) % options.size
                        onAction(
                            PlayerLayoutUiEvent.UpdateAddTargetRegion(
                                region = options[nextIndex],
                            ),
                        )
                    },
                ) {
                    val addToPrefix = stringResource(id = R.string.player_layout_add_to)
                    Text(
                        text = "$addToPrefix: $targetLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(
                            horizontal = 8.dp,
                            vertical = 4.dp,
                        ),
                    )
                }
            }

            Box(
                modifier = Modifier.weight(weight = 1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                when {
                    isDropHighlighted -> Text(
                        text = stringResource(id = R.string.player_layout_drop_to_remove),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )

                    removedButtons.isEmpty() -> Text(
                        text = stringResource(id = R.string.player_layout_removed_empty),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    else -> Row(
                        modifier = Modifier.horizontalScroll(state = scrollState),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(space = 6.dp),
                    ) {
                        removedButtons.forEach { button ->
                            RemovedPlayerButtonChip(
                                button = button,
                                controlsStyle = controlsStyle,
                                isRowScrollable = scrollState.maxValue > 0,
                                coordinator = coordinator,
                                layout = layout,
                                zoneSlopPx = zoneSlopPx,
                                onAdd = {
                                    onAction(PlayerLayoutUiEvent.AddButton(button = button))
                                },
                                onAction = onAction,
                            )
                        }
                    }
                }
            }

            FilledTonalIconButton(
                onClick = { onAction(PlayerLayoutUiEvent.ShowResetDialog) },
                enabled = canReset,
                modifier = Modifier.size(size = 34.dp),
            ) {
                Icon(
                    imageVector = NextIcons.History,
                    contentDescription = stringResource(id = R.string.reset),
                    modifier = Modifier.size(size = 18.dp),
                )
            }
        }
    }
}

private fun previewExpressiveShape(
    controlsStyle: PlayerControlsStyle,
    index: Int,
    count: Int,
    button: PlayerControlButton,
    region: PlayerLayoutRegion,
): Shape {
    if (controlsStyle != PlayerControlsStyle.MATERIAL_3_EXPRESSIVE) {
        return CircleShape
    }
    if (region == PlayerLayoutRegion.MIDDLE) {
        return if (button == PlayerControlButton.PLAY_PAUSE) {
            RoundedCornerShape(size = 18.dp)
        } else {
            CircleShape
        }
    }
    if (count <= 1) {
        return CircleShape
    }
    val outer = 50.dp
    val inner = 10.dp
    return when (index) {
        0 -> RoundedCornerShape(
            topStart = outer,
            bottomStart = outer,
            topEnd = inner,
            bottomEnd = inner,
        )

        count - 1 -> RoundedCornerShape(
            topStart = inner,
            bottomStart = inner,
            topEnd = outer,
            bottomEnd = outer,
        )

        else -> RoundedCornerShape(size = inner)
    }
}

private val PreviewCinemaObsidianSurface = Color(color = 0xFF0E1015).copy(alpha = 0.78f)
private val PreviewCinemaObsidianBorder = Color.White.copy(alpha = 0.16f)

@Composable
private fun PreviewCinemaDockWrapper(enabled: Boolean, content: @Composable () -> Unit) {
    if (!enabled) {
        content()
        return
    }
    Surface(
        shape = CircleShape,
        color = PreviewCinemaObsidianSurface,
        border = BorderStroke(
            width = 1.dp,
            color = PreviewCinemaObsidianBorder,
        ),
    ) {
        Box(
            modifier = Modifier.padding(
                horizontal = 4.dp,
                vertical = 1.dp,
            ),
        ) {
            content()
        }
    }
}

@Composable
private fun PreviewStaticCircleButton(
    controlsStyle: PlayerControlsStyle,
    contentDescription: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val isTonalStyle = controlsStyle == PlayerControlsStyle.MATERIAL_YOU ||
        controlsStyle == PlayerControlsStyle.MATERIAL_3_EXPRESSIVE
    val isCinema = controlsStyle == PlayerControlsStyle.CINEMA
    val containerColor = when (controlsStyle) {
        PlayerControlsStyle.NORMAL -> PlayerPillScrim

        PlayerControlsStyle.MATERIAL_YOU ->
            IconButtonDefaults.filledTonalIconButtonColors().containerColor

        PlayerControlsStyle.MATERIAL_3_EXPRESSIVE ->
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f)

        PlayerControlsStyle.CINEMA -> PreviewCinemaObsidianSurface
    }
    val contentColor = when (controlsStyle) {
        PlayerControlsStyle.NORMAL,
        PlayerControlsStyle.CINEMA,
        -> Color.White

        PlayerControlsStyle.MATERIAL_YOU ->
            IconButtonDefaults.filledTonalIconButtonColors().contentColor

        PlayerControlsStyle.MATERIAL_3_EXPRESSIVE -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        modifier = Modifier
            .size(size = 40.dp)
            .clip(shape = CircleShape)
            .clickable(
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { this.contentDescription = contentDescription },
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
        border = when {
            isCinema -> BorderStroke(
                width = 1.dp,
                color = PreviewCinemaObsidianBorder,
            )

            isTonalStyle -> null

            else -> BorderStroke(
                width = 1.dp,
                color = Color.White.copy(alpha = 0.22f),
            )
        },
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@Composable
private fun EditableCirclePlayerButton(
    button: PlayerControlButton,
    region: PlayerLayoutRegion,
    isSelected: Boolean,
    controlsStyle: PlayerControlsStyle,
    previewShape: Shape,
    isRowScrollable: Boolean,
    coordinator: DragCoordinator,
    layout: PlayerControlLayout,
    zoneSlopPx: Float,
    onAction: (PlayerLayoutUiEvent) -> Unit,
) {
    val label = stringResource(id = button.labelRes)
    val removeDescription = stringResource(
        id = R.string.player_layout_remove_button_cd,
        label,
    )
    val isExpressive = controlsStyle == PlayerControlsStyle.MATERIAL_3_EXPRESSIVE
    val isCinema = controlsStyle == PlayerControlsStyle.CINEMA
    val isHeroPlayPause =
        isExpressive &&
            region == PlayerLayoutRegion.MIDDLE &&
            button == PlayerControlButton.PLAY_PAUSE
    val isCinemaHeroPlayPause =
        isCinema &&
            region == PlayerLayoutRegion.MIDDLE &&
            button == PlayerControlButton.PLAY_PAUSE
    val inCinemaDock = isCinema && region != PlayerLayoutRegion.MIDDLE
    val buttonHeight = when {
        region == PlayerLayoutRegion.MIDDLE && button == PlayerControlButton.PLAY_PAUSE -> 60.dp
        region == PlayerLayoutRegion.MIDDLE -> 48.dp
        else -> 40.dp
    }
    val buttonWidth = if (isHeroPlayPause) 76.dp else buttonHeight
    val iconSize = when {
        isHeroPlayPause || isCinemaHeroPlayPause -> 32.dp
        region == PlayerLayoutRegion.MIDDLE && button == PlayerControlButton.PLAY_PAUSE -> 38.dp
        region == PlayerLayoutRegion.MIDDLE -> 24.dp
        else -> 20.dp
    }
    val tonalColors = IconButtonDefaults.filledTonalIconButtonColors()
    val containerColor = when {
        isSelected -> MaterialTheme.colorScheme.primaryContainer
        isCinemaHeroPlayPause -> Color.White
        inCinemaDock -> Color.Transparent
        isCinema -> PreviewCinemaObsidianSurface
        isHeroPlayPause -> MaterialTheme.colorScheme.primaryContainer
        isExpressive -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f)
        controlsStyle == PlayerControlsStyle.MATERIAL_YOU -> tonalColors.containerColor
        else -> PlayerPillScrim
    }
    val contentColor = when {
        isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
        isCinemaHeroPlayPause -> Color(color = 0xFF0B0D11)
        isCinema -> Color.White
        isHeroPlayPause -> MaterialTheme.colorScheme.onPrimaryContainer
        isExpressive -> MaterialTheme.colorScheme.onSecondaryContainer
        controlsStyle == PlayerControlsStyle.MATERIAL_YOU -> tonalColors.contentColor
        else -> Color.White
    }
    val isDragged = coordinator.activeButton == button
    var buttonCoords by remember { mutableStateOf<LayoutCoordinates?>(value = null) }

    DisposableEffect(button) {
        onDispose {
            coordinator.placedButtonCoordinates.remove(button)
        }
    }

    Box(
        modifier = Modifier.alpha(alpha = if (isDragged) 0.25f else 1f),
    ) {
        Surface(
            modifier = Modifier
                .padding(
                    top = 5.dp,
                    end = 5.dp,
                )
                .size(
                    width = buttonWidth,
                    height = buttonHeight,
                )
                .onGloballyPositioned { coords ->
                    buttonCoords = coords
                    coordinator.placedButtonCoordinates[button] = coords
                }
                .clip(shape = previewShape)
                .clickable(
                    role = Role.Button,
                    onClick = {
                        onAction(PlayerLayoutUiEvent.SelectOrSwapButton(button = button))
                    },
                )
                .playerButtonDragGesture(
                    button = button,
                    isRemovedSource = false,
                    isRowScrollable = isRowScrollable,
                    buttonCoords = buttonCoords,
                    coordinator = coordinator,
                    layout = layout,
                    zoneSlopPx = zoneSlopPx,
                    onAction = onAction,
                )
                .semantics { contentDescription = label },
            shape = previewShape,
            color = containerColor,
            contentColor = contentColor,
            border = when {
                isSelected -> BorderStroke(
                    width = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                )

                isCinemaHeroPlayPause -> BorderStroke(
                    width = 1.5.dp,
                    color = Color.White.copy(alpha = 0.36f),
                )

                inCinemaDock -> null

                isCinema -> BorderStroke(
                    width = 1.dp,
                    color = PreviewCinemaObsidianBorder,
                )

                isHeroPlayPause -> BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.48f),
                )

                isExpressive -> BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f),
                )

                controlsStyle != PlayerControlsStyle.NORMAL -> null

                else -> BorderStroke(
                    width = 1.dp,
                    color = Color.White.copy(alpha = 0.22f),
                )
            },
        ) {
            Box(contentAlignment = Alignment.Center) {
                PlayerButtonGlyph(
                    button = button,
                    tint = contentColor,
                    iconSize = iconSize,
                )
            }
        }

        Box(
            modifier = Modifier
                .align(alignment = Alignment.TopEnd)
                .zIndex(zIndex = 2f)
                .size(size = 20.dp)
                .clip(shape = CircleShape)
                .background(color = MaterialTheme.colorScheme.error)
                .clickable(
                    role = Role.Button,
                    onClick = { onAction(PlayerLayoutUiEvent.RemoveButton(button = button)) },
                )
                .semantics { contentDescription = removeDescription },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = NextIcons.Remove,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onError,
                modifier = Modifier.size(size = 13.dp),
            )
        }
    }
}

@Composable
private fun RemovedPlayerButtonChip(
    button: PlayerControlButton,
    controlsStyle: PlayerControlsStyle,
    isRowScrollable: Boolean,
    coordinator: DragCoordinator,
    layout: PlayerControlLayout,
    zoneSlopPx: Float,
    onAdd: () -> Unit,
    onAction: (PlayerLayoutUiEvent) -> Unit,
) {
    val label = stringResource(id = button.labelRes)
    val addDescription = stringResource(
        id = R.string.player_layout_add_button_cd,
        label,
    )
    val isDragged = coordinator.activeButton == button
    var chipCoords by remember { mutableStateOf<LayoutCoordinates?>(value = null) }
    val tonalColors = IconButtonDefaults.filledTonalIconButtonColors()
    val chipTint = when (controlsStyle) {
        PlayerControlsStyle.NORMAL,
        PlayerControlsStyle.CINEMA,
        -> Color.White

        PlayerControlsStyle.MATERIAL_YOU -> tonalColors.contentColor

        PlayerControlsStyle.MATERIAL_3_EXPRESSIVE -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    val chipContainer = when (controlsStyle) {
        PlayerControlsStyle.NORMAL -> Color.White.copy(alpha = 0.14f)

        PlayerControlsStyle.CINEMA -> PreviewCinemaObsidianSurface

        PlayerControlsStyle.MATERIAL_YOU -> tonalColors.containerColor

        PlayerControlsStyle.MATERIAL_3_EXPRESSIVE ->
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f)
    }

    Box(
        modifier = Modifier
            .alpha(alpha = if (isDragged) 0.25f else 1f)
            .onGloballyPositioned { chipCoords = it }
            .clip(shape = CircleShape)
            .clickable(
                role = Role.Button,
                onClick = onAdd,
            )
            .playerButtonDragGesture(
                button = button,
                isRemovedSource = true,
                isRowScrollable = isRowScrollable,
                buttonCoords = chipCoords,
                coordinator = coordinator,
                layout = layout,
                zoneSlopPx = zoneSlopPx,
                onAction = onAction,
            )
            .semantics(mergeDescendants = true) {
                contentDescription = addDescription
            },
    ) {
        Surface(
            modifier = Modifier.padding(
                top = 4.dp,
                end = 4.dp,
            ),
            shape = CircleShape,
            color = chipContainer,
            border = BorderStroke(
                width = 1.dp,
                color = Color.White.copy(alpha = 0.22f),
            ),
        ) {
            Row(
                modifier = Modifier.padding(
                    horizontal = 10.dp,
                    vertical = 6.dp,
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(space = 6.dp),
            ) {
                PlayerButtonGlyph(
                    button = button,
                    tint = chipTint,
                    iconSize = 16.dp,
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (controlsStyle == PlayerControlsStyle.MATERIAL_3_EXPRESSIVE) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        Color.White
                    },
                    maxLines = 1,
                )
            }
        }

        Box(
            modifier = Modifier
                .align(alignment = Alignment.TopEnd)
                .zIndex(zIndex = 2f)
                .size(size = 16.dp)
                .clip(shape = CircleShape)
                .background(color = MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = NextIcons.Add,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(size = 11.dp),
            )
        }
    }
}

@Composable
private fun PreviewSeekbarTrack(controlsStyle: PlayerControlsStyle) {
    val primaryColor = MaterialTheme.colorScheme.primary
    when (controlsStyle) {
        PlayerControlsStyle.MATERIAL_3_EXPRESSIVE -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(height = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(space = 4.dp),
            ) {
                Canvas(
                    modifier = Modifier
                        .weight(weight = 0.25f)
                        .height(height = 16.dp),
                ) {
                    val centerY = size.height / 2f
                    val wavelength = 24.dp.toPx()
                    val amplitude = 3.dp.toPx()
                    val path = Path()
                    var x = 0f
                    while (x <= size.width) {
                        val y = centerY + sin((x / wavelength) * (2.0 * PI)).toFloat() * amplitude
                        if (x == 0f) {
                            path.moveTo(
                                x,
                                y,
                            )
                        } else {
                            path.lineTo(
                                x,
                                y,
                            )
                        }
                        x += 2.dp.toPx()
                    }
                    drawPath(
                        path = path,
                        color = primaryColor,
                        style = Stroke(
                            width = 5.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                }
                Box(
                    modifier = Modifier
                        .width(width = 5.dp)
                        .height(height = 24.dp)
                        .clip(shape = CircleShape)
                        .background(color = primaryColor),
                )
                Box(
                    modifier = Modifier
                        .weight(weight = 0.75f)
                        .height(height = 5.dp)
                        .clip(shape = CircleShape)
                        .background(color = primaryColor.copy(alpha = 0.34f)),
                )
            }
        }

        PlayerControlsStyle.MATERIAL_YOU -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(height = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(space = 4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(weight = 0.06f)
                        .height(height = 8.dp)
                        .clip(shape = CircleShape)
                        .background(color = primaryColor),
                )
                Box(
                    modifier = Modifier
                        .width(width = 4.dp)
                        .height(height = 20.dp)
                        .clip(shape = CircleShape)
                        .background(color = primaryColor),
                )
                Box(
                    modifier = Modifier
                        .weight(weight = 0.94f)
                        .height(height = 8.dp)
                        .clip(shape = CircleShape)
                        .background(color = primaryColor.copy(alpha = 0.38f)),
                )
            }
        }

        PlayerControlsStyle.CINEMA -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(height = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .weight(weight = 0.25f)
                        .height(height = 3.5.dp)
                        .clip(shape = CircleShape)
                        .background(color = primaryColor),
                )
                Box(
                    modifier = Modifier
                        .width(width = 3.dp)
                        .height(height = 16.dp)
                        .clip(shape = CircleShape)
                        .background(color = Color.White),
                )
                Box(
                    modifier = Modifier
                        .weight(weight = 0.75f)
                        .height(height = 3.5.dp)
                        .clip(shape = CircleShape)
                        .background(color = Color.White.copy(alpha = 0.28f)),
                )
            }
        }

        PlayerControlsStyle.NORMAL -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(height = 16.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(height = 4.dp)
                        .clip(shape = CircleShape)
                        .background(color = Color.White.copy(alpha = 0.45f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction = 0.06f)
                            .height(height = 4.dp)
                            .background(color = primaryColor),
                    )
                }
                Box(
                    modifier = Modifier
                        .offset(x = 16.dp)
                        .size(size = 12.dp)
                        .clip(shape = CircleShape)
                        .background(color = Color.White),
                )
            }
        }
    }
}

@Composable
private fun EmptyDropZoneLabel(text: String, onClick: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = Color.White.copy(alpha = 0.1f),
        border = BorderStroke(
            width = 1.dp,
            color = Color.White.copy(alpha = 0.24f),
        ),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.8f),
            modifier = Modifier.padding(
                horizontal = 12.dp,
                vertical = 8.dp,
            ),
        )
    }
}

@Composable
private fun InsertionIndicatorOverlay(
    region: PlayerLayoutRegion,
    insertIndex: Int,
    activeButton: PlayerControlButton,
    layout: PlayerControlLayout,
    coordinator: DragCoordinator,
) {
    val otherButtons = layout.buttonsFor(region = region).filter { it != activeButton }
    val regionRect = coordinator.regionRect(region = region) ?: return
    val density = LocalDensity.current
    val gapOffset = with(density) { 4.dp.toPx() }
    val barWidthPx = with(density) { 3.dp.toPx() }

    val linePosition = when {
        otherButtons.isEmpty() -> Offset(
            x = regionRect.center.x,
            y = regionRect.center.y,
        ) to regionRect.height * 0.65f

        insertIndex <= 0 -> {
            val first = coordinator.buttonRect(button = otherButtons.first()) ?: return
            Offset(
                x = first.left - gapOffset,
                y = first.center.y,
            ) to first.height
        }

        insertIndex >= otherButtons.size -> {
            val last = coordinator.buttonRect(button = otherButtons.last()) ?: return
            Offset(
                x = last.right + gapOffset,
                y = last.center.y,
            ) to last.height
        }

        else -> {
            val prev = coordinator.buttonRect(button = otherButtons[insertIndex - 1]) ?: return
            val next = coordinator.buttonRect(button = otherButtons[insertIndex]) ?: return
            val sameRow = abs(prev.center.y - next.center.y) <= prev.height * 0.6f
            if (sameRow) {
                Offset(
                    x = (prev.right + next.left) / 2f,
                    y = (prev.center.y + next.center.y) / 2f,
                ) to max(
                    prev.height,
                    next.height,
                )
            } else {
                Offset(
                    x = next.left - gapOffset,
                    y = next.center.y,
                ) to next.height
            }
        }
    }

    val center = linePosition.first
    val barHeightPx = linePosition.second
    val barHeightDp = with(density) { barHeightPx.toDp() }
    Box(
        modifier = Modifier
            .zIndex(zIndex = 15f)
            .offset {
                IntOffset(
                    x = (center.x - barWidthPx / 2f).roundToInt(),
                    y = (center.y - barHeightPx / 2f).roundToInt(),
                )
            }
            .width(width = 3.dp)
            .height(height = barHeightDp)
            .clip(shape = CircleShape)
            .background(color = MaterialTheme.colorScheme.primary),
    )
}

@Composable
private fun DragGhostOverlay(
    button: PlayerControlButton,
    pointerProvider: () -> Offset,
    controlsStyle: PlayerControlsStyle,
) {
    val density = LocalDensity.current
    val ghostSize = 48.dp
    val halfSizePx = with(density) { (ghostSize / 2).toPx() }
    val tonalColors = IconButtonDefaults.filledTonalIconButtonColors()
    val containerColor = when (controlsStyle) {
        PlayerControlsStyle.MATERIAL_YOU -> tonalColors.containerColor
        PlayerControlsStyle.MATERIAL_3_EXPRESSIVE -> MaterialTheme.colorScheme.secondaryContainer
        PlayerControlsStyle.CINEMA -> PreviewCinemaObsidianSurface
        PlayerControlsStyle.NORMAL -> MaterialTheme.colorScheme.primaryContainer
    }
    val contentColor = when (controlsStyle) {
        PlayerControlsStyle.MATERIAL_YOU -> tonalColors.contentColor
        PlayerControlsStyle.MATERIAL_3_EXPRESSIVE -> MaterialTheme.colorScheme.onSecondaryContainer
        PlayerControlsStyle.CINEMA -> Color.White
        PlayerControlsStyle.NORMAL -> MaterialTheme.colorScheme.onPrimaryContainer
    }
    val shape = if (controlsStyle == PlayerControlsStyle.MATERIAL_3_EXPRESSIVE) {
        RoundedCornerShape(size = 16.dp)
    } else {
        CircleShape
    }

    Surface(
        modifier = Modifier
            .zIndex(zIndex = 20f)
            .offset {
                val pointerInRoot = pointerProvider()
                IntOffset(
                    x = (pointerInRoot.x - halfSizePx).roundToInt(),
                    y = (pointerInRoot.y - halfSizePx).roundToInt(),
                )
            }
            .graphicsLayer {
                scaleX = 1.15f
                scaleY = 1.15f
            }
            .size(size = ghostSize),
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        shadowElevation = 8.dp,
        border = BorderStroke(
            width = 2.dp,
            color = MaterialTheme.colorScheme.primary,
        ),
    ) {
        Box(contentAlignment = Alignment.Center) {
            PlayerButtonGlyph(
                button = button,
                tint = contentColor,
                iconSize = 24.dp,
            )
        }
    }
}

@Composable
private fun Modifier.dropRegionHighlight(isDragging: Boolean, isHighlighted: Boolean): Modifier {
    val shape = RoundedCornerShape(size = 16.dp)
    return when {
        isHighlighted ->
            this
                .clip(shape = shape)
                .background(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f))
                .border(
                    width = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                    shape = shape,
                )

        isDragging ->
            this
                .clip(shape = shape)
                .border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = 0.25f),
                    shape = shape,
                )

        else -> this
    }
}

@Composable
private fun Modifier.playerButtonDragGesture(
    button: PlayerControlButton,
    isRemovedSource: Boolean,
    isRowScrollable: Boolean,
    buttonCoords: LayoutCoordinates?,
    coordinator: DragCoordinator,
    layout: PlayerControlLayout,
    zoneSlopPx: Float,
    onAction: (PlayerLayoutUiEvent) -> Unit,
): Modifier {
    val currentCoords by rememberUpdatedState(newValue = buttonCoords)
    val currentIsScrollable by rememberUpdatedState(newValue = isRowScrollable)
    val currentLayout by rememberUpdatedState(newValue = layout)
    val currentAction by rememberUpdatedState(newValue = onAction)
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val hapticFeedback = LocalHapticFeedback.current

    return pointerInput(button) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var dragStarted = false
            var lastPosition = down.position
            if (!currentIsScrollable) {
                val dragEvent = awaitTouchSlopOrCancellation(down.id) { change, _ ->
                    change.consume()
                }
                if (dragEvent != null) {
                    dragStarted = true
                    lastPosition = dragEvent.position
                }
            } else {
                val startNanos = System.nanoTime()
                while (true) {
                    val elapsedMs = (System.nanoTime() - startNanos) / NANOS_PER_MILLI
                    val remainingMs = (LONG_PRESS_DRAG_TIMEOUT_MS - elapsedMs).coerceAtLeast(
                        minimumValue = 0L,
                    )
                    val event = withTimeoutOrNull(timeMillis = remainingMs) {
                        awaitPointerEvent(pass = PointerEventPass.Main)
                    }
                    if (event == null) {
                        if (currentEvent.changes.any { it.id == down.id && it.pressed }) {
                            dragStarted = true
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        break
                    }
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed || change.isConsumed) break
                    val delta = change.position - down.position
                    if (abs(delta.y) > touchSlop && abs(delta.y) > abs(delta.x)) {
                        change.consume()
                        dragStarted = true
                        lastPosition = change.position
                        break
                    }
                    if (abs(delta.x) > touchSlop) {
                        break
                    }
                }
            }

            if (dragStarted) {
                val root = coordinator.rootCoordinates
                val startCoords = currentCoords
                val startRoot = if (root != null &&
                    root.isAttached &&
                    startCoords != null &&
                    startCoords.isAttached
                ) {
                    root.localPositionOf(
                        startCoords,
                        lastPosition,
                    )
                } else {
                    null
                }
                if (startRoot != null) {
                    var holdingDrag = true
                    try {
                        coordinator.activeButton = button
                        coordinator.activeFromRemoved = isRemovedSource
                        coordinator.pointerInRoot = startRoot
                        val finished = drag(down.id) { change ->
                            change.consume()
                            val activeRoot = coordinator.rootCoordinates
                            val coords = currentCoords
                            if (activeRoot != null &&
                                activeRoot.isAttached &&
                                coords != null &&
                                coords.isAttached
                            ) {
                                coordinator.pointerInRoot = activeRoot.localPositionOf(
                                    coords,
                                    change.position,
                                )
                            }
                        }
                        if (finished) {
                            val drop = resolveDropPreview(
                                coordinator = coordinator,
                                layout = currentLayout,
                                zoneSlopPx = zoneSlopPx,
                            )
                            when (drop?.zone) {
                                LayoutDropZone.REMOVED -> currentAction(
                                    PlayerLayoutUiEvent.RemoveButton(button = button),
                                )

                                LayoutDropZone.TOP,
                                LayoutDropZone.MIDDLE,
                                LayoutDropZone.SEEKBAR_TOP_END,
                                LayoutDropZone.BOTTOM,
                                -> currentAction(
                                    PlayerLayoutUiEvent.PlaceButtonAt(
                                        button = button,
                                        region = drop.zone.toLayoutRegion(),
                                        index = drop.insertIndex,
                                    ),
                                )

                                null -> Unit
                            }
                        }
                    } finally {
                        if (holdingDrag && coordinator.activeButton == button) {
                            coordinator.activeButton = null
                        }
                        holdingDrag = false
                    }
                }
            }
        }
    }
}

private fun resolveDropPreview(
    coordinator: DragCoordinator,
    layout: PlayerControlLayout,
    zoneSlopPx: Float,
): DropPreview? {
    val point = coordinator.pointerInRoot
    val removedRect = coordinator.removedRect()
    if (!coordinator.activeFromRemoved &&
        removedRect != null &&
        removedRect.inflate(delta = zoneSlopPx * 0.6f).contains(offset = point)
    ) {
        return DropPreview(zone = LayoutDropZone.REMOVED)
    }

    val active = coordinator.activeButton ?: return null
    val targetRegion = PlayerLayoutRegion.entries
        .mapNotNull { region ->
            val rect = coordinator.regionRect(region = region) ?: return@mapNotNull null
            val distance = rect.distanceTo(point = point)
            if (distance <= zoneSlopPx) region to distance else null
        }
        .minByOrNull { (_, distance) -> distance }
        ?.first
        ?: return null

    val otherButtons = layout.buttonsFor(region = targetRegion).filter { it != active }
    var insertIndex = 0
    for (candidate in otherButtons) {
        val rect = coordinator.buttonRect(button = candidate) ?: continue
        val rowTolerance = (rect.height * 0.55f).coerceAtLeast(minimumValue = 1f)
        val precedesPointer = when {
            point.y > rect.center.y + rowTolerance -> true
            point.y < rect.center.y - rowTolerance -> false
            else -> point.x >= rect.center.x
        }
        if (precedesPointer) {
            insertIndex++
        }
    }

    return DropPreview(
        zone = targetRegion.toDropZone(),
        insertIndex = insertIndex,
    )
}

private fun Rect.distanceTo(point: Offset): Float {
    val dx = when {
        point.x < left -> left - point.x
        point.x > right -> point.x - right
        else -> 0f
    }
    val dy = when {
        point.y < top -> top - point.y
        point.y > bottom -> point.y - bottom
        else -> 0f
    }
    return hypot(
        dx.toDouble(),
        dy.toDouble(),
    ).toFloat()
}

private fun PlayerLayoutRegion.toDropZone(): LayoutDropZone = when (this) {
    PlayerLayoutRegion.TOP -> LayoutDropZone.TOP
    PlayerLayoutRegion.MIDDLE -> LayoutDropZone.MIDDLE
    PlayerLayoutRegion.SEEKBAR_TOP_END -> LayoutDropZone.SEEKBAR_TOP_END
    PlayerLayoutRegion.BOTTOM -> LayoutDropZone.BOTTOM
}

private fun LayoutDropZone.toLayoutRegion(): PlayerLayoutRegion = when (this) {
    LayoutDropZone.TOP -> PlayerLayoutRegion.TOP
    LayoutDropZone.MIDDLE -> PlayerLayoutRegion.MIDDLE
    LayoutDropZone.SEEKBAR_TOP_END -> PlayerLayoutRegion.SEEKBAR_TOP_END
    LayoutDropZone.BOTTOM -> PlayerLayoutRegion.BOTTOM
    LayoutDropZone.REMOVED -> error("REMOVED does not map to a PlayerLayoutRegion")
}

@Composable
private fun PlayerButtonGlyph(
    button: PlayerControlButton,
    tint: Color,
    iconSize: androidx.compose.ui.unit.Dp,
) {
    when (button) {
        PlayerControlButton.DECODER -> Text(
            text = "HW",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = tint,
        )

        PlayerControlButton.PLAYBACK_SPEED -> Text(
            text = "1.0",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = tint,
        )

        PlayerControlButton.VIDEO_QUALITY -> Icon(
            imageVector = NextIcons.VideoQuality,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size = iconSize),
        )

        PlayerControlButton.INFO -> Icon(
            imageVector = NextIcons.InfoOutline,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size = iconSize),
        )

        else -> Icon(
            painter = painterResource(id = button.drawableRes),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size = iconSize),
        )
    }
}

@get:StringRes
private val PlayerControlButton.labelRes: Int
    get() = when (this) {
        PlayerControlButton.DECODER -> R.string.player_layout_button_decoder
        PlayerControlButton.VIDEO_QUALITY -> R.string.player_layout_button_video_quality
        PlayerControlButton.PLAYLIST -> R.string.player_layout_button_playlist
        PlayerControlButton.AUDIO -> R.string.player_layout_button_audio
        PlayerControlButton.SUBTITLE -> R.string.player_layout_button_subtitle
        PlayerControlButton.PREVIOUS -> R.string.player_layout_button_previous
        PlayerControlButton.PLAY_PAUSE -> R.string.player_layout_button_play_pause
        PlayerControlButton.NEXT -> R.string.player_layout_button_next
        PlayerControlButton.LOCK -> R.string.player_layout_button_lock
        PlayerControlButton.VIDEO_CONTENT_SCALE -> R.string.player_layout_button_scale
        PlayerControlButton.PIP -> R.string.player_layout_button_pip
        PlayerControlButton.BACKGROUND_PLAY -> R.string.player_layout_button_background
        PlayerControlButton.LOOP -> R.string.player_layout_button_loop
        PlayerControlButton.SHUFFLE -> R.string.player_layout_button_shuffle
        PlayerControlButton.PLAYBACK_SPEED -> R.string.player_layout_button_speed
        PlayerControlButton.ROTATE -> R.string.player_layout_button_rotate
        PlayerControlButton.INFO -> R.string.player_layout_button_info
    }

@get:DrawableRes
private val PlayerControlButton.drawableRes: Int
    get() = when (this) {
        PlayerControlButton.PLAYLIST -> R.drawable.ic_playlist
        PlayerControlButton.AUDIO -> R.drawable.ic_audio_track
        PlayerControlButton.SUBTITLE -> R.drawable.ic_subtitle_track
        PlayerControlButton.PREVIOUS -> R.drawable.ic_skip_prev
        PlayerControlButton.PLAY_PAUSE -> R.drawable.ic_play
        PlayerControlButton.NEXT -> R.drawable.ic_skip_next
        PlayerControlButton.LOCK -> R.drawable.ic_lock_open
        PlayerControlButton.VIDEO_CONTENT_SCALE -> R.drawable.ic_fit_screen
        PlayerControlButton.PIP -> R.drawable.ic_pip
        PlayerControlButton.BACKGROUND_PLAY -> R.drawable.ic_headset
        PlayerControlButton.LOOP -> R.drawable.ic_loop_off
        PlayerControlButton.SHUFFLE -> R.drawable.ic_shuffle
        PlayerControlButton.ROTATE -> R.drawable.ic_screen_rotation
        else -> R.drawable.ic_play
    }

@get:StringRes
private val PlayerLayoutRegion.shortLabelRes: Int
    get() = when (this) {
        PlayerLayoutRegion.TOP -> R.string.player_layout_region_top
        PlayerLayoutRegion.MIDDLE -> R.string.player_layout_region_middle
        PlayerLayoutRegion.SEEKBAR_TOP_END -> R.string.player_layout_region_seekbar_top_end
        PlayerLayoutRegion.BOTTOM -> R.string.player_layout_region_bottom
    }

@DayNightPreview
@Composable
private fun PlayerLayoutScreenPreview() {
    NextPlayerTheme {
        PlayerLayoutScreenContent(
            state = PlayerLayoutUiState(useMaterialYouControls = true),
            onAction = {},
        )
    }
}
