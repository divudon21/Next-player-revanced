package dev.anilbeesetti.nextplayer.settings.screens.player

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.anilbeesetti.nextplayer.core.common.extensions.isPipFeatureSupported
import dev.anilbeesetti.nextplayer.core.common.shizuku.SHIZUKU_MANAGER_PACKAGE_NAME
import dev.anilbeesetti.nextplayer.core.common.shizuku.ShizukuRequestOutcome
import dev.anilbeesetti.nextplayer.core.common.shizuku.ShizukuStatus
import dev.anilbeesetti.nextplayer.core.model.ControlButtonsPosition
import dev.anilbeesetti.nextplayer.core.model.PlayerControlLayout
import dev.anilbeesetti.nextplayer.core.model.PlayerControlsStyle
import dev.anilbeesetti.nextplayer.core.model.PlayerPreferences
import dev.anilbeesetti.nextplayer.core.model.Resume
import dev.anilbeesetti.nextplayer.core.model.ScreenOrientation
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.CancelButton
import dev.anilbeesetti.nextplayer.core.ui.components.ClickablePreferenceItem
import dev.anilbeesetti.nextplayer.core.ui.components.DoneButton
import dev.anilbeesetti.nextplayer.core.ui.components.ListSectionTitle
import dev.anilbeesetti.nextplayer.core.ui.components.NextDialog
import dev.anilbeesetti.nextplayer.core.ui.components.NextOutlinedTextField
import dev.anilbeesetti.nextplayer.core.ui.components.NextTopAppBar
import dev.anilbeesetti.nextplayer.core.ui.components.PreferenceItem
import dev.anilbeesetti.nextplayer.core.ui.components.PreferenceSlider
import dev.anilbeesetti.nextplayer.core.ui.components.PreferenceSwitch
import dev.anilbeesetti.nextplayer.core.ui.components.RadioTextButton
import dev.anilbeesetti.nextplayer.core.ui.components.rememberTvListFocusRequester
import dev.anilbeesetti.nextplayer.core.ui.components.tvFocusDown
import dev.anilbeesetti.nextplayer.core.ui.components.tvListFocus
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.core.ui.preview.DayNightPreview
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import dev.anilbeesetti.nextplayer.settings.composables.OptionsDialog
import dev.anilbeesetti.nextplayer.settings.extensions.name
import dev.anilbeesetti.nextplayer.settings.screens.player.PlayerPreferencesUiEvent.UpdatePreferredControlButtonsPosition
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

@Composable
fun PlayerPreferencesScreen(viewModel: PlayerPreferencesViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isShizukuInstalled by remember {
        mutableStateOf(isShizukuManagerInstalled(context))
    }

    DisposableEffect(
        lifecycleOwner,
        context,
    ) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isShizukuInstalled = isShizukuManagerInstalled(context)
                viewModel.onAction(PlayerPreferencesUiEvent.RefreshShizukuStatus)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(
        viewModel,
        context,
    ) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is PlayerPreferencesUiEffect.ShizukuRequestResult -> {
                    handleShizukuRequestOutcome(
                        context = context,
                        outcome = effect.outcome,
                    )
                }
            }
        }
    }

    PlayerPreferencesScreenContent(
        state = state,
        isShizukuInstalled = isShizukuInstalled,
        onAction = viewModel::onAction,
    )
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)
@Composable
internal fun PlayerPreferencesScreenContent(
    state: PlayerPreferencesUiState,
    isShizukuInstalled: Boolean = true,
    onAction: (PlayerPreferencesUiEvent) -> Unit,
) {
    val listFocusRequester = rememberTvListFocusRequester()
    Scaffold(
        topBar = {
            NextTopAppBar(
                title = stringResource(id = R.string.player_name),
                navigationIcon = {
                    FilledTonalIconButton(
                        onClick = {
                            onAction(PlayerPreferencesUiEvent.NavigateUp)
                        },
                        modifier = Modifier.tvFocusDown(target = listFocusRequester),
                    ) {
                        Icon(
                            imageVector = NextIcons.ArrowBack,
                            contentDescription = stringResource(id = R.string.navigate_up),
                        )
                    }
                },
            )
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(state = rememberScrollState())
                .tvListFocus(focusRequester = listFocusRequester)
                .padding(paddingValues = innerPadding)
                .padding(horizontal = 16.dp),
        ) {
            ListSectionTitle(text = stringResource(id = R.string.interface_name))
            Column(
                verticalArrangement = Arrangement.spacedBy(space = ListItemDefaults.SegmentedGap),
            ) {
                PlayerAppearancePreference(
                    selectedStyle = state.preferences.controlsStyle,
                    onStyleSelected = { style ->
                        onAction(PlayerPreferencesUiEvent.UpdateControlsStyle(value = style))
                    },
                    isFirstItem = true,
                )
                PreferenceSwitch(
                    title = stringResource(id = R.string.liquid_glass),
                    description = stringResource(id = R.string.liquid_glass_description),
                    icon = NextIcons.LiquidGlass,
                    isChecked = state.preferences.liquidGlass,
                    onClick = { onAction(PlayerPreferencesUiEvent.ToggleLiquidGlass) },
                )
                val controlLayout = remember(
                    state.preferences.topControlButtons,
                    state.preferences.middleControlButtons,
                    state.preferences.bottomControlButtons,
                ) {
                    PlayerControlLayout.from(preferences = state.preferences)
                }
                ClickablePreferenceItem(
                    title = stringResource(id = R.string.player_layout),
                    description = if (controlLayout.isDefault) {
                        stringResource(id = R.string.player_layout_desc)
                    } else {
                        stringResource(
                            id = R.string.player_layout_summary,
                            controlLayout.allPlacedButtons.size,
                            controlLayout.removedButtons.size,
                        )
                    },
                    icon = NextIcons.DashBoard,
                    onClick = { onAction(PlayerPreferencesUiEvent.OpenPlayerLayout) },
                )
                PreferenceSlider(
                    title = stringResource(id = R.string.controller_timeout),
                    description = if (state.preferences.controllerAutoHideTimeout == 0) {
                        stringResource(id = R.string.off)
                    } else {
                        stringResource(
                            R.string.seconds,
                            state.preferences.controllerAutoHideTimeout,
                        )
                    },
                    icon = NextIcons.Timer,
                    value = state.preferences.controllerAutoHideTimeout.toFloat(),
                    valueRange = 0.0f..600.0f,
                    onValueChange = {
                        onAction(
                            PlayerPreferencesUiEvent.UpdateControlAutoHideTimeout(
                                value = it.toInt(),
                            ),
                        )
                    },
                    onReset = {
                        onAction(
                            PlayerPreferencesUiEvent.UpdateControlAutoHideTimeout(
                                value = PlayerPreferences.DEFAULT_CONTROLLER_AUTO_HIDE_TIMEOUT,
                            ),
                        )
                    },
                    isLastItem = true,
                    trailingContent = {
                        FilledIconButton(onClick = {
                            onAction(
                                PlayerPreferencesUiEvent.UpdateControlAutoHideTimeout(
                                    value = PlayerPreferences.DEFAULT_CONTROLLER_AUTO_HIDE_TIMEOUT,
                                ),
                            )
                        }) {
                            Icon(
                                imageVector = NextIcons.History,
                                contentDescription = stringResource(
                                    id = R.string.reset_controller_timeout,
                                ),
                            )
                        }
                    },
                )
            }

            ListSectionTitle(text = stringResource(id = R.string.playback))
            Column(
                verticalArrangement = Arrangement.spacedBy(space = ListItemDefaults.SegmentedGap),
            ) {
                PlayerResumePreference(
                    selectedResume = state.preferences.resume,
                    onResumeSelected = { resume ->
                        onAction(PlayerPreferencesUiEvent.UpdatePlaybackResume(resume = resume))
                    },
                    isFirstItem = true,
                )
                PreferenceSlider(
                    title = stringResource(id = R.string.default_playback_speed),
                    description = state.preferences.defaultPlaybackSpeed.toString(),
                    icon = NextIcons.Speed,
                    value = state.preferences.defaultPlaybackSpeed,
                    valueRange = 0.2f..4.0f,
                    onValueChange = {
                        onAction(PlayerPreferencesUiEvent.UpdateDefaultPlaybackSpeed(value = it))
                    },
                    onReset = {
                        onAction(PlayerPreferencesUiEvent.UpdateDefaultPlaybackSpeed(value = 1f))
                    },
                    trailingContent = {
                        FilledIconButton(onClick = {
                            onAction(
                                PlayerPreferencesUiEvent.UpdateDefaultPlaybackSpeed(value = 1f),
                            )
                        }) {
                            Icon(
                                imageVector = NextIcons.History,
                                contentDescription = stringResource(
                                    id = R.string.reset_default_playback_speed,
                                ),
                            )
                        }
                    },
                )
                PreferenceItem(
                    title = stringResource(id = R.string.back_buffer),
                    description = if (state.preferences.backBufferDuration == 0) {
                        stringResource(id = R.string.off)
                    } else {
                        stringResource(
                            R.string.seconds,
                            state.preferences.backBufferDuration,
                        )
                    },
                    icon = NextIcons.Storage,
                    enabled = true,
                    onClick = {
                        onAction(
                            PlayerPreferencesUiEvent.ShowDialog(
                                value = PlayerPreferenceDialog.BackBufferDialog,
                            ),
                        )
                    },
                    trailingContent = {
                        FilledIconButton(
                            onClick = {
                                onAction(
                                    PlayerPreferencesUiEvent.UpdateBackBufferDuration(
                                        value = PlayerPreferences.DEFAULT_BACK_BUFFER_DURATION,
                                    ),
                                )
                            },
                        ) {
                            Icon(
                                imageVector = NextIcons.Refresh,
                                contentDescription = stringResource(
                                    id = R.string.reset_back_buffer,
                                ),
                            )
                        }
                    },
                )
                PreferenceSwitch(
                    title = stringResource(id = R.string.autoplay_settings),
                    description = stringResource(
                        id = R.string.autoplay_settings_description,
                    ),
                    icon = NextIcons.Player,
                    isChecked = state.preferences.autoplay,
                    onClick = { onAction(PlayerPreferencesUiEvent.ToggleAutoplay) },
                )
                if (!state.shizukuStatus.isPermissionGranted) {
                    ShizukuPermissionPreference(
                        shizukuStatus = state.shizukuStatus,
                        isShizukuInstalled = isShizukuInstalled,
                        onClick = { onAction(PlayerPreferencesUiEvent.RequestShizukuPermission) },
                    )
                }
                val tunneledDescription = if (state.shizukuStatus.isPermissionGranted) {
                    stringResource(id = R.string.tunneled_playback_description)
                } else {
                    stringResource(
                        id = R.string.tunneled_playback_requires_shizuku,
                        stringResource(id = R.string.tunneled_playback_description),
                    )
                }
                PreferenceSwitch(
                    title = stringResource(id = R.string.tunneled_playback),
                    description = tunneledDescription,
                    icon = NextIcons.Decoder,
                    enabled = state.shizukuStatus.isPermissionGranted,
                    isChecked = state.preferences.enableTunneledPlayback &&
                        state.shizukuStatus.isPermissionGranted,
                    onClick = { onAction(PlayerPreferencesUiEvent.ToggleTunneledPlayback) },
                )
                if (LocalContext.current.isPipFeatureSupported) {
                    PreferenceSwitch(
                        title = stringResource(id = R.string.pip_settings),
                        description = stringResource(
                            id = R.string.pip_settings_description,
                        ),
                        icon = NextIcons.Pip,
                        isChecked = state.preferences.autoPip,
                        onClick = { onAction(PlayerPreferencesUiEvent.ToggleAutoPip) },
                    )
                }
                PreferenceSwitch(
                    title = stringResource(id = R.string.background_play),
                    description = stringResource(
                        id = R.string.background_play_description,
                    ),
                    icon = NextIcons.Headset,
                    isChecked = state.preferences.autoBackgroundPlay,
                    onClick = { onAction(PlayerPreferencesUiEvent.ToggleAutoBackgroundPlay) },
                )
                PreferenceSwitch(
                    title = stringResource(id = R.string.remember_brightness_level),
                    description = stringResource(
                        id = R.string.remember_brightness_level_description,
                    ),
                    icon = NextIcons.Brightness,
                    isChecked = state.preferences.rememberPlayerBrightness,
                    onClick = { onAction(PlayerPreferencesUiEvent.ToggleRememberBrightnessLevel) },
                )
                PreferenceSwitch(
                    title = stringResource(id = R.string.remember_selections),
                    description = stringResource(id = R.string.remember_selections_description),
                    icon = NextIcons.Selection,
                    isChecked = state.preferences.rememberSelections,
                    onClick = { onAction(PlayerPreferencesUiEvent.ToggleRememberSelections) },
                )
                PlayerScreenOrientationPreference(
                    selectedOrientation = state.preferences.playerScreenOrientation,
                    onOrientationSelected = { orientation ->
                        onAction(
                            PlayerPreferencesUiEvent.UpdatePreferredPlayerOrientation(
                                value = orientation,
                            ),
                        )
                    },
                    isLastItem = true,
                )
            }

            Spacer(modifier = Modifier.height(height = 16.dp))
        }

        state.showDialog?.let { showDialog ->
            when (showDialog) {
                PlayerPreferenceDialog.ControlButtonsDialog -> {
                    OptionsDialog(
                        text = stringResource(id = R.string.control_buttons_alignment),
                        onDismissClick = {
                            onAction(PlayerPreferencesUiEvent.ShowDialog(value = null))
                        },
                    ) {
                        items(ControlButtonsPosition.entries.toTypedArray()) {
                            RadioTextButton(
                                text = it.name(),
                                selected = it == state.preferences.controlButtonsPosition,
                                onClick = {
                                    onAction(
                                        UpdatePreferredControlButtonsPosition(
                                            value = it,
                                        ),
                                    )
                                    onAction(PlayerPreferencesUiEvent.ShowDialog(value = null))
                                },
                            )
                        }
                    }
                }

                PlayerPreferenceDialog.BackBufferDialog -> {
                    BackBufferDialog(
                        initialSeconds = state.preferences.backBufferDuration,
                        onConfirm = { seconds ->
                            onAction(
                                PlayerPreferencesUiEvent.UpdateBackBufferDuration(
                                    value = seconds,
                                ),
                            )
                            onAction(PlayerPreferencesUiEvent.ShowDialog(value = null))
                        },
                        onDismiss = {
                            onAction(PlayerPreferencesUiEvent.ShowDialog(value = null))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun BackBufferDialog(
    initialSeconds: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val minSeconds = PlayerPreferences.MIN_BACK_BUFFER_DURATION
    val maxSeconds = PlayerPreferences.MAX_BACK_BUFFER_DURATION
    val defaultSeconds = PlayerPreferences.DEFAULT_BACK_BUFFER_DURATION
    var input by rememberSaveable {
        mutableStateOf(
            value = initialSeconds
                .coerceIn(
                    minSeconds,
                    maxSeconds,
                )
                .toString(),
        )
    }
    val parsedValue = input.toIntOrNull()?.takeIf { it in minSeconds..maxSeconds }
    val isError = input.isNotEmpty() && parsedValue == null
    val sliderValue = (input.toIntOrNull() ?: initialSeconds)
        .coerceIn(
            minSeconds,
            maxSeconds,
        )
        .toFloat()

    NextDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(id = R.string.back_buffer)) },
        confirmButton = {
            DoneButton(
                enabled = parsedValue != null,
                onClick = { parsedValue?.let(onConfirm) },
            )
        },
        dismissButton = { CancelButton(onClick = onDismiss) },
        content = {
            Column(
                verticalArrangement = Arrangement.spacedBy(space = 12.dp),
            ) {
                Text(
                    text = stringResource(
                        R.string.back_buffer_description,
                        minSeconds,
                        maxSeconds,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                NextOutlinedTextField(
                    value = input,
                    onValueChange = { next ->
                        input = next.filter { it.isDigit() }.take(n = 4)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = {
                        Text(text = stringResource(id = R.string.back_buffer_input_label))
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = { input = defaultSeconds.toString() },
                        ) {
                            Icon(
                                imageVector = NextIcons.Refresh,
                                contentDescription = stringResource(id = R.string.reset),
                            )
                        }
                    },
                    supportingText = {
                        Text(
                            text = if (isError) {
                                stringResource(
                                    R.string.back_buffer_range_error,
                                    minSeconds,
                                    maxSeconds,
                                )
                            } else {
                                stringResource(
                                    R.string.back_buffer_range_hint,
                                    minSeconds,
                                    maxSeconds,
                                    defaultSeconds,
                                )
                            },
                        )
                    },
                    isError = isError,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { parsedValue?.let(onConfirm) },
                    ),
                )
                Slider(
                    value = sliderValue,
                    onValueChange = { value ->
                        input = value.roundToInt().toString()
                    },
                    valueRange = minSeconds.toFloat()..maxSeconds.toFloat(),
                )
            }
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlayerResumePreference(
    selectedResume: Resume,
    onResumeSelected: (Resume) -> Unit,
    modifier: Modifier = Modifier,
    isFirstItem: Boolean = false,
    isLastItem: Boolean = false,
) {
    var expanded by rememberSaveable { mutableStateOf(value = false) }
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    LaunchedEffect(key1 = expanded) {
        if (expanded) {
            delay(timeMillis = 220)
            bringIntoViewRequester.bringIntoView()
        }
    }

    val itemColors = ListItemDefaults.segmentedColors()
    val defaultBaseShape = ListItemDefaults.shapes().shape
    val overrideShape = MaterialTheme.shapes.large
    val cardShape = remember(
        isFirstItem,
        isLastItem,
        defaultBaseShape,
        overrideShape,
    ) {
        if (defaultBaseShape is CornerBasedShape) {
            defaultBaseShape.copy(
                topStart = overrideShape.topStart.takeIf { isFirstItem }
                    ?: defaultBaseShape.topStart,
                topEnd = overrideShape.topEnd.takeIf { isFirstItem }
                    ?: defaultBaseShape.topEnd,
                bottomStart = overrideShape.bottomStart.takeIf { isLastItem }
                    ?: defaultBaseShape.bottomStart,
                bottomEnd = overrideShape.bottomEnd.takeIf { isLastItem }
                    ?: defaultBaseShape.bottomEnd,
            )
        } else {
            defaultBaseShape
        }
    }

    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "resumeChevronRotation",
    )
    val headerInteractionSource = remember { MutableInteractionSource() }
    val isHeaderFocused by headerInteractionSource.collectIsFocusedAsState()
    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoViewRequester = bringIntoViewRequester),
        shape = cardShape,
        color = itemColors.containerColor,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        other = if (isHeaderFocused) {
                            Modifier.border(
                                width = 2.dp,
                                color = MaterialTheme.colorScheme.primary,
                                shape = overrideShape,
                            )
                        } else {
                            Modifier
                        },
                    )
                    .clickable(
                        interactionSource = headerInteractionSource,
                        onClick = { expanded = !expanded },
                    )
                    .padding(all = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(space = 16.dp),
            ) {
                Icon(
                    imageVector = NextIcons.Resume,
                    contentDescription = null,
                    tint = itemColors.leadingContentColor,
                    modifier = Modifier.size(size = 24.dp),
                )
                Column(
                    modifier = Modifier.weight(weight = 1f),
                    verticalArrangement = Arrangement.spacedBy(space = 2.dp),
                ) {
                    Text(
                        text = stringResource(id = R.string.resume),
                        style = MaterialTheme.typography.bodyLarge,
                        color = itemColors.contentColor,
                    )
                    val resumeDescription = stringResource(id = R.string.resume_description)
                    Text(
                        text = "${selectedResume.name()} · $resumeDescription",
                        style = MaterialTheme.typography.bodyMedium,
                        color = itemColors.supportingContentColor,
                    )
                }
                Icon(
                    imageVector = NextIcons.ExpandMore,
                    contentDescription = null,
                    tint = itemColors.trailingContentColor,
                    modifier = Modifier
                        .size(size = 24.dp)
                        .rotate(degrees = chevronRotation),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(animationSpec = spatialSpec) +
                    fadeIn(animationSpec = effectsSpec),
                exit = shrinkVertically(animationSpec = spatialSpec) +
                    fadeOut(animationSpec = effectsSpec),
            ) {
                val options = Resume.entries
                ButtonGroup(
                    overflowIndicator = {},
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 16.dp,
                            end = 16.dp,
                            bottom = 16.dp,
                        )
                        .height(intrinsicSize = IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(
                        space = ButtonGroupDefaults.ConnectedSpaceBetween,
                    ),
                ) {
                    options.forEachIndexed { index, option ->
                        customItem(
                            buttonGroupContent = {
                                val interactionSource =
                                    remember { MutableInteractionSource() }
                                val isSelected = selectedResume == option
                                ToggleButton(
                                    checked = isSelected,
                                    onCheckedChange = {
                                        if (!isSelected) {
                                            onResumeSelected(option)
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(weight = 1f)
                                        .fillMaxHeight()
                                        .animateWidth(interactionSource = interactionSource)
                                        .semantics { role = Role.RadioButton },
                                    shapes = when (index) {
                                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()

                                        options.lastIndex ->
                                            ButtonGroupDefaults.connectedTrailingButtonShapes()

                                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                    },
                                    colors = ToggleButtonDefaults.toggleButtonColors(),
                                    contentPadding = PaddingValues(
                                        horizontal = 8.dp,
                                        vertical = 8.dp,
                                    ),
                                    interactionSource = interactionSource,
                                ) {
                                    Icon(
                                        imageVector = when (option) {
                                            Resume.YES -> NextIcons.Check
                                            Resume.NO -> NextIcons.Close
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(
                                            size = ToggleButtonDefaults.IconSize,
                                        ),
                                    )
                                    Spacer(modifier = Modifier.size(size = 6.dp))
                                    Text(
                                        text = option.name(),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            },
                            menuContent = {},
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlayerScreenOrientationPreference(
    selectedOrientation: ScreenOrientation,
    onOrientationSelected: (ScreenOrientation) -> Unit,
    modifier: Modifier = Modifier,
    isFirstItem: Boolean = false,
    isLastItem: Boolean = false,
) {
    var expanded by rememberSaveable { mutableStateOf(value = false) }
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    LaunchedEffect(key1 = expanded) {
        if (expanded) {
            delay(timeMillis = 220)
            bringIntoViewRequester.bringIntoView()
        }
    }

    val itemColors = ListItemDefaults.segmentedColors()
    val defaultBaseShape = ListItemDefaults.shapes().shape
    val overrideShape = MaterialTheme.shapes.large
    val cardShape = remember(
        isFirstItem,
        isLastItem,
        defaultBaseShape,
        overrideShape,
    ) {
        if (defaultBaseShape is CornerBasedShape) {
            defaultBaseShape.copy(
                topStart = overrideShape.topStart.takeIf { isFirstItem }
                    ?: defaultBaseShape.topStart,
                topEnd = overrideShape.topEnd.takeIf { isFirstItem }
                    ?: defaultBaseShape.topEnd,
                bottomStart = overrideShape.bottomStart.takeIf { isLastItem }
                    ?: defaultBaseShape.bottomStart,
                bottomEnd = overrideShape.bottomEnd.takeIf { isLastItem }
                    ?: defaultBaseShape.bottomEnd,
            )
        } else {
            defaultBaseShape
        }
    }

    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "orientationChevronRotation",
    )
    val headerInteractionSource = remember { MutableInteractionSource() }
    val isHeaderFocused by headerInteractionSource.collectIsFocusedAsState()
    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoViewRequester = bringIntoViewRequester),
        shape = cardShape,
        color = itemColors.containerColor,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        other = if (isHeaderFocused) {
                            Modifier.border(
                                width = 2.dp,
                                color = MaterialTheme.colorScheme.primary,
                                shape = overrideShape,
                            )
                        } else {
                            Modifier
                        },
                    )
                    .clickable(
                        interactionSource = headerInteractionSource,
                        onClick = { expanded = !expanded },
                    )
                    .padding(all = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(space = 16.dp),
            ) {
                Icon(
                    imageVector = NextIcons.Rotation,
                    contentDescription = null,
                    tint = itemColors.leadingContentColor,
                    modifier = Modifier.size(size = 24.dp),
                )
                Column(
                    modifier = Modifier.weight(weight = 1f),
                    verticalArrangement = Arrangement.spacedBy(space = 2.dp),
                ) {
                    Text(
                        text = stringResource(id = R.string.player_screen_orientation),
                        style = MaterialTheme.typography.bodyLarge,
                        color = itemColors.contentColor,
                    )
                    Text(
                        text = selectedOrientation.name(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = itemColors.supportingContentColor,
                    )
                }
                Icon(
                    imageVector = NextIcons.ExpandMore,
                    contentDescription = null,
                    tint = itemColors.trailingContentColor,
                    modifier = Modifier
                        .size(size = 24.dp)
                        .rotate(degrees = chevronRotation),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(animationSpec = spatialSpec) +
                    fadeIn(animationSpec = effectsSpec),
                exit = shrinkVertically(animationSpec = spatialSpec) +
                    fadeOut(animationSpec = effectsSpec),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 16.dp,
                            end = 16.dp,
                            bottom = 16.dp,
                        ),
                    verticalArrangement = Arrangement.spacedBy(space = 6.dp),
                ) {
                    val orientationRows = listOf(
                        listOf(
                            ScreenOrientation.AUTOMATIC,
                            ScreenOrientation.LANDSCAPE,
                            ScreenOrientation.LANDSCAPE_REVERSE,
                        ),
                        listOf(
                            ScreenOrientation.LANDSCAPE_AUTO,
                            ScreenOrientation.PORTRAIT,
                            ScreenOrientation.VIDEO_ORIENTATION,
                        ),
                    )
                    orientationRows.forEach { rowOptions ->
                        ButtonGroup(
                            overflowIndicator = {},
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(intrinsicSize = IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(
                                space = ButtonGroupDefaults.ConnectedSpaceBetween,
                            ),
                        ) {
                            rowOptions.forEachIndexed { index, orientation ->
                                customItem(
                                    buttonGroupContent = {
                                        val interactionSource =
                                            remember { MutableInteractionSource() }
                                        val isSelected = selectedOrientation == orientation
                                        ToggleButton(
                                            checked = isSelected,
                                            onCheckedChange = {
                                                if (!isSelected) {
                                                    onOrientationSelected(orientation)
                                                }
                                            },
                                            modifier = Modifier
                                                .weight(weight = 1f)
                                                .fillMaxHeight()
                                                .defaultMinSize(minHeight = 62.dp)
                                                .animateWidth(interactionSource = interactionSource)
                                                .semantics { role = Role.RadioButton },
                                            shapes = when (index) {
                                                0 ->
                                                    ButtonGroupDefaults
                                                        .connectedLeadingButtonShapes()

                                                rowOptions.lastIndex ->
                                                    ButtonGroupDefaults
                                                        .connectedTrailingButtonShapes()

                                                else ->
                                                    ButtonGroupDefaults
                                                        .connectedMiddleButtonShapes()
                                            },
                                            colors = ToggleButtonDefaults.toggleButtonColors(),
                                            contentPadding = PaddingValues(
                                                horizontal = 6.dp,
                                                vertical = 8.dp,
                                            ),
                                            interactionSource = interactionSource,
                                        ) {
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(
                                                    space = 4.dp,
                                                    alignment = Alignment.CenterVertically,
                                                ),
                                            ) {
                                                Icon(
                                                    imageVector = orientation.toggleIcon(
                                                        selected = isSelected,
                                                    ),
                                                    contentDescription = null,
                                                    modifier = Modifier.size(
                                                        size = ToggleButtonDefaults.IconSize,
                                                    ),
                                                )
                                                Text(
                                                    text = orientation.name(),
                                                    style = MaterialTheme.typography.labelMedium
                                                        .copy(
                                                            lineHeight = 14.sp,
                                                            letterSpacing = 0.1.sp,
                                                        ),
                                                    textAlign = TextAlign.Center,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    },
                                    menuContent = {},
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun ScreenOrientation.toggleIcon(selected: Boolean): ImageVector = when (this) {
    ScreenOrientation.AUTOMATIC ->
        if (selected) NextIcons.Rotation else NextIcons.RotationOutline

    ScreenOrientation.LANDSCAPE ->
        if (selected) NextIcons.Landscape else NextIcons.LandscapeOutline

    ScreenOrientation.LANDSCAPE_REVERSE ->
        if (selected) NextIcons.LandscapeReverse else NextIcons.LandscapeReverseOutline

    ScreenOrientation.LANDSCAPE_AUTO ->
        if (selected) NextIcons.LandscapeAuto else NextIcons.LandscapeAutoOutline

    ScreenOrientation.PORTRAIT ->
        if (selected) NextIcons.Portrait else NextIcons.PortraitOutline

    ScreenOrientation.VIDEO_ORIENTATION ->
        if (selected) NextIcons.VideoOrientation else NextIcons.VideoOrientationOutline
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlayerAppearancePreference(
    selectedStyle: PlayerControlsStyle,
    onStyleSelected: (PlayerControlsStyle) -> Unit,
    modifier: Modifier = Modifier,
    isFirstItem: Boolean = false,
    isLastItem: Boolean = false,
) {
    var expanded by rememberSaveable { mutableStateOf(value = false) }
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    LaunchedEffect(key1 = expanded) {
        if (expanded) {
            delay(timeMillis = 220)
            bringIntoViewRequester.bringIntoView()
        }
    }

    val itemColors = ListItemDefaults.segmentedColors()
    val defaultBaseShape = ListItemDefaults.shapes().shape
    val overrideShape = MaterialTheme.shapes.large
    val cardShape = remember(
        isFirstItem,
        isLastItem,
        defaultBaseShape,
        overrideShape,
    ) {
        if (defaultBaseShape is CornerBasedShape) {
            defaultBaseShape.copy(
                topStart = overrideShape.topStart.takeIf { isFirstItem }
                    ?: defaultBaseShape.topStart,
                topEnd = overrideShape.topEnd.takeIf { isFirstItem }
                    ?: defaultBaseShape.topEnd,
                bottomStart = overrideShape.bottomStart.takeIf { isLastItem }
                    ?: defaultBaseShape.bottomStart,
                bottomEnd = overrideShape.bottomEnd.takeIf { isLastItem }
                    ?: defaultBaseShape.bottomEnd,
            )
        } else {
            defaultBaseShape
        }
    }

    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "playerAppearanceChevronRotation",
    )
    val headerInteractionSource = remember { MutableInteractionSource() }
    val isHeaderFocused by headerInteractionSource.collectIsFocusedAsState()
    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoViewRequester = bringIntoViewRequester),
        shape = cardShape,
        color = itemColors.containerColor,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        other = if (isHeaderFocused) {
                            Modifier.border(
                                width = 2.dp,
                                color = MaterialTheme.colorScheme.primary,
                                shape = overrideShape,
                            )
                        } else {
                            Modifier
                        },
                    )
                    .clickable(
                        interactionSource = headerInteractionSource,
                        onClick = { expanded = !expanded },
                    )
                    .padding(all = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(space = 16.dp),
            ) {
                Icon(
                    imageVector = NextIcons.Appearance,
                    contentDescription = null,
                    tint = itemColors.leadingContentColor,
                    modifier = Modifier.size(size = 24.dp),
                )
                Column(
                    modifier = Modifier.weight(weight = 1f),
                    verticalArrangement = Arrangement.spacedBy(space = 2.dp),
                ) {
                    Text(
                        text = stringResource(id = R.string.player_appearance),
                        style = MaterialTheme.typography.bodyLarge,
                        color = itemColors.contentColor,
                    )
                    Text(
                        text = selectedStyle.optionTitle(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = itemColors.supportingContentColor,
                    )
                }
                Icon(
                    imageVector = NextIcons.ExpandMore,
                    contentDescription = null,
                    tint = itemColors.trailingContentColor,
                    modifier = Modifier
                        .size(size = 24.dp)
                        .rotate(degrees = chevronRotation),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(animationSpec = spatialSpec) +
                    fadeIn(animationSpec = effectsSpec),
                exit = shrinkVertically(animationSpec = spatialSpec) +
                    fadeOut(animationSpec = effectsSpec),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 16.dp,
                            end = 16.dp,
                            bottom = 16.dp,
                        ),
                    verticalArrangement = Arrangement.spacedBy(space = 4.dp),
                ) {
                    PlayerControlsStyle.entries.forEach { style ->
                        val isSelected = selectedStyle == style
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shape = MaterialTheme.shapes.medium)
                                .selectable(
                                    selected = isSelected,
                                    role = Role.RadioButton,
                                    onClick = {
                                        if (!isSelected) {
                                            onStyleSelected(style)
                                        }
                                    },
                                )
                                .padding(
                                    horizontal = 8.dp,
                                    vertical = 10.dp,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(space = 12.dp),
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = null,
                            )
                            Column(
                                modifier = Modifier.weight(weight = 1f),
                                verticalArrangement = Arrangement.spacedBy(space = 2.dp),
                            ) {
                                Text(
                                    text = style.optionTitle(),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = itemColors.contentColor,
                                )
                                Text(
                                    text = style.optionDescription(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = itemColors.supportingContentColor,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerControlsStyle.optionTitle(): String = stringResource(
    id = when (this) {
        PlayerControlsStyle.NORMAL -> R.string.default_name
        PlayerControlsStyle.MATERIAL_YOU -> R.string.material_you_controls
        PlayerControlsStyle.MATERIAL_3_EXPRESSIVE -> R.string.material_3_expressive_controls
        PlayerControlsStyle.CINEMA -> R.string.cinema_controls
    },
)

@Composable
private fun PlayerControlsStyle.optionDescription(): String = stringResource(
    id = when (this) {
        PlayerControlsStyle.NORMAL -> R.string.player_appearance_default_description

        PlayerControlsStyle.MATERIAL_YOU -> R.string.material_you_controls_description

        PlayerControlsStyle.MATERIAL_3_EXPRESSIVE ->
            R.string.material_3_expressive_controls_description

        PlayerControlsStyle.CINEMA -> R.string.cinema_controls_description
    },
)

@Composable
private fun ShizukuPermissionPreference(
    shizukuStatus: ShizukuStatus,
    isShizukuInstalled: Boolean,
    onClick: () -> Unit,
) {
    val description = when {
        !shizukuStatus.isBinderAlive -> stringResource(
            id = if (isShizukuInstalled) {
                R.string.shizuku_permission_not_running_desc
            } else {
                R.string.shizuku_permission_not_installed_desc
            },
        )

        shizukuStatus.shouldShowRationale -> stringResource(
            id = R.string.shizuku_permission_open_manager_desc,
        )

        else -> stringResource(id = R.string.shizuku_permission_allow_desc)
    }
    val actionLabel = stringResource(
        id = when {
            !shizukuStatus.isBinderAlive && !isShizukuInstalled -> R.string.shizuku_permission_setup

            !shizukuStatus.isBinderAlive || shizukuStatus.shouldShowRationale ->
                R.string.shizuku_permission_open

            else -> R.string.shizuku_permission_allow
        },
    )
    PreferenceItem(
        title = stringResource(id = R.string.shizuku_permission),
        description = description,
        icon = NextIcons.Security,
        enabled = true,
        onClick = onClick,
        trailingContent = {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(
                        horizontal = 12.dp,
                        vertical = 6.dp,
                    ),
                )
            }
        },
    )
}

private fun isShizukuManagerInstalled(context: Context): Boolean = context.packageManager
    .getLaunchIntentForPackage(SHIZUKU_MANAGER_PACKAGE_NAME) != null

private fun handleShizukuRequestOutcome(context: Context, outcome: ShizukuRequestOutcome) {
    when (outcome) {
        ShizukuRequestOutcome.ALREADY_GRANTED,
        ShizukuRequestOutcome.REQUEST_SENT,
        -> Unit

        ShizukuRequestOutcome.BINDER_UNAVAILABLE -> {
            if (!launchShizukuManager(context)) {
                Toast.makeText(
                    context,
                    R.string.shizuku_not_installed_toast,
                    Toast.LENGTH_SHORT,
                ).show()
            } else {
                Toast.makeText(
                    context,
                    R.string.shizuku_start_service_toast,
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }

        ShizukuRequestOutcome.RATIONALE_REQUIRED -> {
            launchShizukuManager(context)
            Toast.makeText(
                context,
                R.string.shizuku_authorize_in_manager_toast,
                Toast.LENGTH_SHORT,
            ).show()
        }

        ShizukuRequestOutcome.UNSUPPORTED_VERSION -> {
            launchShizukuManager(context)
            Toast.makeText(
                context,
                R.string.shizuku_update_required_toast,
                Toast.LENGTH_SHORT,
            ).show()
        }
    }
}

private fun launchShizukuManager(context: Context): Boolean {
    val intent = context.packageManager
        .getLaunchIntentForPackage(SHIZUKU_MANAGER_PACKAGE_NAME)
        ?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ?: return false
    return runCatching {
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}

@DayNightPreview
@Composable
private fun PlayerPreferencesScreenPreview() {
    NextPlayerTheme {
        PlayerPreferencesScreenContent(
            state = PlayerPreferencesUiState(),
            onAction = {},
        )
    }
}
