package dev.anilbeesetti.nextplayer.settings.screens.appearance

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.anilbeesetti.nextplayer.core.model.AppThemeColor
import dev.anilbeesetti.nextplayer.core.model.DisplayRefreshRate
import dev.anilbeesetti.nextplayer.core.model.ThemeConfig
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.ListSectionTitle
import dev.anilbeesetti.nextplayer.core.ui.components.NextTopAppBar
import dev.anilbeesetti.nextplayer.core.ui.components.PreferenceSwitch
import dev.anilbeesetti.nextplayer.core.ui.components.rememberTvListFocusRequester
import dev.anilbeesetti.nextplayer.core.ui.components.tvFocusDown
import dev.anilbeesetti.nextplayer.core.ui.components.tvListFocus
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.core.ui.display.DisplayRefreshRateCapabilities
import dev.anilbeesetti.nextplayer.core.ui.display.rememberDisplayRefreshRateCapabilities
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import dev.anilbeesetti.nextplayer.core.ui.theme.displayName
import dev.anilbeesetti.nextplayer.core.ui.theme.previewColor
import kotlinx.coroutines.delay

@Composable
fun AppearancePreferencesScreen(viewModel: AppearancePreferencesViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val refreshRateCapabilities = rememberDisplayRefreshRateCapabilities()

    LaunchedEffect(key1 = refreshRateCapabilities) {
        viewModel.onAction(
            AppearancePreferencesEvent.UpdateDisplayRefreshRateCapabilities(
                capabilities = refreshRateCapabilities,
            ),
        )
    }

    AppearancePreferencesScreenContent(
        state = state,
        onAction = viewModel::onAction,
    )
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)
@Composable
internal fun AppearancePreferencesScreenContent(
    state: AppearancePreferencesUiState,
    onAction: (AppearancePreferencesEvent) -> Unit,
) {
    val listFocusRequester = rememberTvListFocusRequester()
    Scaffold(
        topBar = {
            NextTopAppBar(
                title = stringResource(id = R.string.appearance_name),
                navigationIcon = {
                    FilledTonalIconButton(
                        onClick = {
                            onAction(AppearancePreferencesEvent.NavigateUp)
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
            ListSectionTitle(text = stringResource(id = R.string.appearance_name))
            Column(
                verticalArrangement = Arrangement.spacedBy(
                    space = ListItemDefaults.SegmentedGap,
                ),
            ) {
                ThemeModePreference(
                    selectedTheme = state.preferences.themeConfig,
                    onThemeSelected = { themeConfig ->
                        onAction(
                            AppearancePreferencesEvent.UpdateThemeConfig(
                                themeConfig = themeConfig,
                            ),
                        )
                    },
                    isFirstItem = true,
                )
                val isDarkTheme = when (state.preferences.themeConfig) {
                    ThemeConfig.SYSTEM -> isSystemInDarkTheme()
                    ThemeConfig.OFF -> false
                    ThemeConfig.ON -> true
                }
                PreferenceSwitch(
                    title = stringResource(id = R.string.high_contrast_dark_theme),
                    description = stringResource(id = R.string.high_contrast_dark_theme_desc),
                    icon = NextIcons.Contrast,
                    enabled = isDarkTheme,
                    isChecked = state.preferences.useHighContrastDarkTheme,
                    onClick = {
                        onAction(AppearancePreferencesEvent.ToggleUseHighContrastDarkTheme)
                    },
                    isLastItem = false,
                )
                AppColorPreference(
                    selectedColor = state.preferences.appThemeColor,
                    onColorSelected = { colorOption ->
                        onAction(
                            AppearancePreferencesEvent.UpdateAppThemeColor(
                                appThemeColor = colorOption,
                            ),
                        )
                    },
                    isLastItem = false,
                )
                RefreshRatePreference(
                    selectedRate = state.preferences.displayRefreshRate,
                    capabilities = state.refreshRateCapabilities,
                    unsupportedRate = state.unsupportedRefreshRate,
                    onRefreshRateSelected = { refreshRate ->
                        onAction(
                            AppearancePreferencesEvent.UpdateDisplayRefreshRate(
                                refreshRate = refreshRate,
                            ),
                        )
                    },
                    isLastItem = true,
                )
            }

            Spacer(modifier = Modifier.height(height = 16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ThemeModePreference(
    selectedTheme: ThemeConfig,
    onThemeSelected: (ThemeConfig) -> Unit,
    modifier: Modifier = Modifier,
    isFirstItem: Boolean = false,
    isLastItem: Boolean = false,
) {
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

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = cardShape,
        color = itemColors.containerColor,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(all = 16.dp),
            verticalArrangement = Arrangement.spacedBy(space = 12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(space = 16.dp),
            ) {
                Icon(
                    imageVector = NextIcons.DarkMode,
                    contentDescription = null,
                    tint = itemColors.leadingContentColor,
                    modifier = Modifier.size(size = 24.dp),
                )
                Text(
                    text = stringResource(id = R.string.theme),
                    style = MaterialTheme.typography.bodyLarge,
                    color = itemColors.contentColor,
                )
            }

            val options = ThemeConfig.entries
            ButtonGroup(
                overflowIndicator = {},
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(
                    space = ButtonGroupDefaults.ConnectedSpaceBetween,
                ),
            ) {
                options.forEachIndexed { index, themeConfig ->
                    customItem(
                        buttonGroupContent = {
                            val interactionSource = remember { MutableInteractionSource() }
                            val isSelected = selectedTheme == themeConfig
                            ToggleButton(
                                checked = isSelected,
                                onCheckedChange = {
                                    if (!isSelected) {
                                        onThemeSelected(themeConfig)
                                    }
                                },
                                modifier = Modifier
                                    .weight(weight = 1f)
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
                                    imageVector = when (themeConfig) {
                                        ThemeConfig.SYSTEM ->
                                            if (isSelected) {
                                                NextIcons.ThemeSystem
                                            } else {
                                                NextIcons.ThemeSystemOutline
                                            }

                                        ThemeConfig.OFF ->
                                            if (isSelected) {
                                                NextIcons.LightMode
                                            } else {
                                                NextIcons.LightModeOutline
                                            }

                                        ThemeConfig.ON ->
                                            if (isSelected) {
                                                NextIcons.DarkMode
                                            } else {
                                                NextIcons.DarkModeOutline
                                            }
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(size = ToggleButtonDefaults.IconSize),
                                )
                                Spacer(modifier = Modifier.size(size = 6.dp))
                                Text(
                                    text = when (themeConfig) {
                                        ThemeConfig.SYSTEM ->
                                            stringResource(id = R.string.theme_system)

                                        ThemeConfig.OFF ->
                                            stringResource(id = R.string.theme_light)

                                        ThemeConfig.ON ->
                                            stringResource(id = R.string.theme_dark)
                                    },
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AppColorPreference(
    selectedColor: AppThemeColor,
    onColorSelected: (AppThemeColor) -> Unit,
    modifier: Modifier = Modifier,
    isFirstItem: Boolean = false,
    isLastItem: Boolean = false,
) {
    var expanded by rememberSaveable { mutableStateOf(value = false) }
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    LaunchedEffect(key1 = expanded) {
        if (expanded) {
            delay(timeMillis = 280)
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
        label = "appColorChevronRotation",
    )
    val headerInteractionSource = remember { MutableInteractionSource() }
    val isHeaderFocused by headerInteractionSource.collectIsFocusedAsState()
    val expandSpec = MaterialTheme.motionScheme.slowEffectsSpec<IntSize>()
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
                        text = stringResource(id = R.string.app_color),
                        style = MaterialTheme.typography.bodyLarge,
                        color = itemColors.contentColor,
                    )
                    Text(
                        text = selectedColor.displayName(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = itemColors.supportingContentColor,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(size = 18.dp)
                        .clip(shape = CircleShape)
                        .background(color = selectedColor.previewColor())
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                            shape = CircleShape,
                        ),
                )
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
                enter = expandVertically(
                    animationSpec = expandSpec,
                    expandFrom = Alignment.Top,
                ) + fadeIn(animationSpec = effectsSpec),
                exit = shrinkVertically(
                    animationSpec = expandSpec,
                    shrinkTowards = Alignment.Top,
                ) + fadeOut(animationSpec = effectsSpec),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 16.dp,
                            top = 6.dp,
                            end = 16.dp,
                            bottom = 22.dp,
                        ),
                    verticalArrangement = Arrangement.spacedBy(space = 6.dp),
                ) {
                    val colorRows = remember { AppThemeColor.entries.chunked(size = 3) }
                    colorRows.forEach { rowColors ->
                        ButtonGroup(
                            overflowIndicator = {},
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(intrinsicSize = IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(
                                space = ButtonGroupDefaults.ConnectedSpaceBetween,
                            ),
                        ) {
                            rowColors.forEachIndexed { index, colorOption ->
                                customItem(
                                    buttonGroupContent = {
                                        val interactionSource =
                                            remember { MutableInteractionSource() }
                                        val isSelected = selectedColor == colorOption
                                        ToggleButton(
                                            checked = isSelected,
                                            onCheckedChange = {
                                                if (!isSelected) {
                                                    onColorSelected(colorOption)
                                                }
                                            },
                                            modifier = Modifier
                                                .weight(weight = 1f)
                                                .fillMaxHeight()
                                                .defaultMinSize(minHeight = 56.dp)
                                                .animateWidth(interactionSource = interactionSource)
                                                .semantics { role = Role.RadioButton },
                                            shapes = when (index) {
                                                0 ->
                                                    ButtonGroupDefaults
                                                        .connectedLeadingButtonShapes()

                                                rowColors.lastIndex ->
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
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(
                                                    space = 4.dp,
                                                    alignment = Alignment.CenterVertically,
                                                ),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(size = 22.dp)
                                                        .clip(shape = CircleShape)
                                                        .background(
                                                            color = colorOption.previewColor(),
                                                        )
                                                        .border(
                                                            width = if (isSelected) 2.dp else 1.dp,
                                                            color = if (isSelected) {
                                                                MaterialTheme.colorScheme.onPrimary
                                                            } else {
                                                                MaterialTheme.colorScheme
                                                                    .outlineVariant
                                                            },
                                                            shape = CircleShape,
                                                        ),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    if (isSelected) {
                                                        Icon(
                                                            imageVector = NextIcons.Check,
                                                            contentDescription = null,
                                                            tint = Color.White,
                                                            modifier = Modifier.size(size = 14.dp),
                                                        )
                                                    }
                                                }
                                                val labelStyle = MaterialTheme.typography
                                                    .labelMedium
                                                BasicText(
                                                    text = colorOption.displayName(),
                                                    style = labelStyle.copy(
                                                        color = LocalContentColor.current,
                                                        lineHeight = 14.sp,
                                                        letterSpacing = 0.1.sp,
                                                        textAlign = TextAlign.Center,
                                                    ),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    autoSize = TextAutoSize.StepBased(
                                                        maxFontSize = labelStyle.fontSize,
                                                        minFontSize = 8.sp,
                                                        stepSize = 0.5.sp,
                                                    ),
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RefreshRatePreference(
    selectedRate: DisplayRefreshRate,
    capabilities: DisplayRefreshRateCapabilities,
    unsupportedRate: DisplayRefreshRate?,
    onRefreshRateSelected: (DisplayRefreshRate) -> Unit,
    modifier: Modifier = Modifier,
    isFirstItem: Boolean = false,
    isLastItem: Boolean = false,
) {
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

    val effectiveSelectedRate =
        selectedRate.takeIf { it in capabilities.supportedRates } ?: DisplayRefreshRate.AUTO
    val selectedLabel = displayRefreshRateLabel(refreshRate = effectiveSelectedRate)
    val maxSupportedText = stringResource(
        id = R.string.refresh_rate_max_supported,
        capabilities.maxSupportedHz,
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = cardShape,
        color = itemColors.containerColor,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(all = 16.dp),
            verticalArrangement = Arrangement.spacedBy(space = 12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(space = 16.dp),
            ) {
                Icon(
                    imageVector = NextIcons.RefreshRate,
                    contentDescription = null,
                    tint = itemColors.leadingContentColor,
                    modifier = Modifier.size(size = 24.dp),
                )
                Column(
                    modifier = Modifier.weight(weight = 1f),
                    verticalArrangement = Arrangement.spacedBy(space = 2.dp),
                ) {
                    Text(
                        text = stringResource(id = R.string.refresh_rate),
                        style = MaterialTheme.typography.bodyLarge,
                        color = itemColors.contentColor,
                    )
                    Text(
                        text = "$selectedLabel · $maxSupportedText",
                        style = MaterialTheme.typography.bodyMedium,
                        color = itemColors.supportingContentColor,
                    )
                }
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(space = 6.dp),
            ) {
                val isAutoSelected = effectiveSelectedRate == DisplayRefreshRate.AUTO
                ToggleButton(
                    checked = isAutoSelected,
                    onCheckedChange = {
                        if (!isAutoSelected || unsupportedRate != null) {
                            onRefreshRateSelected(DisplayRefreshRate.AUTO)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { role = Role.RadioButton },
                    shapes = ToggleButtonDefaults.shapes(),
                    colors = ToggleButtonDefaults.toggleButtonColors(),
                    contentPadding = PaddingValues(
                        horizontal = 12.dp,
                        vertical = 8.dp,
                    ),
                ) {
                    Icon(
                        imageVector = if (isAutoSelected) {
                            NextIcons.ThemeSystem
                        } else {
                            NextIcons.ThemeSystemOutline
                        },
                        contentDescription = null,
                        modifier = Modifier.size(size = ToggleButtonDefaults.IconSize),
                    )
                    Spacer(modifier = Modifier.size(size = 6.dp))
                    Text(
                        text = stringResource(id = R.string.refresh_rate_auto),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                val rateOptions = remember {
                    listOf(
                        DisplayRefreshRate.HZ_60,
                        DisplayRefreshRate.HZ_90,
                        DisplayRefreshRate.HZ_120,
                        DisplayRefreshRate.HZ_144,
                    )
                }
                ButtonGroup(
                    overflowIndicator = {},
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(intrinsicSize = IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(
                        space = ButtonGroupDefaults.ConnectedSpaceBetween,
                    ),
                ) {
                    rateOptions.forEachIndexed { index, rate ->
                        customItem(
                            buttonGroupContent = {
                                val interactionSource = remember { MutableInteractionSource() }
                                val isSupported = rate in capabilities.supportedRates
                                val isSelected = isSupported && effectiveSelectedRate == rate
                                val buttonColors = if (isSupported) {
                                    ToggleButtonDefaults.toggleButtonColors()
                                } else {
                                    ToggleButtonDefaults.toggleButtonColors(
                                        containerColor = MaterialTheme.colorScheme
                                            .surfaceContainerHighest
                                            .copy(alpha = 0.5f),
                                        contentColor = MaterialTheme.colorScheme
                                            .onSurfaceVariant
                                            .copy(alpha = 0.55f),
                                    )
                                }
                                ToggleButton(
                                    checked = isSelected,
                                    onCheckedChange = {
                                        if (!isSelected || unsupportedRate != null) {
                                            onRefreshRateSelected(rate)
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(weight = 1f)
                                        .fillMaxHeight()
                                        .animateWidth(interactionSource = interactionSource)
                                        .semantics { role = Role.RadioButton },
                                    shapes = when (index) {
                                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()

                                        rateOptions.lastIndex ->
                                            ButtonGroupDefaults.connectedTrailingButtonShapes()

                                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                    },
                                    colors = buttonColors,
                                    contentPadding = PaddingValues(
                                        horizontal = 6.dp,
                                        vertical = 8.dp,
                                    ),
                                    interactionSource = interactionSource,
                                ) {
                                    val labelStyle = MaterialTheme.typography.labelLarge
                                    BasicText(
                                        text = displayRefreshRateLabel(refreshRate = rate),
                                        style = labelStyle.copy(
                                            color = LocalContentColor.current,
                                            textAlign = TextAlign.Center,
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        autoSize = TextAutoSize.StepBased(
                                            maxFontSize = labelStyle.fontSize,
                                            minFontSize = 9.sp,
                                            stepSize = 0.5.sp,
                                        ),
                                    )
                                }
                            },
                            menuContent = {},
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = unsupportedRate != null,
                enter = expandVertically(
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                ) + fadeIn(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()),
                exit = shrinkVertically(
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                ) + fadeOut(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()),
            ) {
                unsupportedRate?.hz?.let { requestedHz ->
                    val message = if (requestedHz > capabilities.maxSupportedHz) {
                        stringResource(
                            id = R.string.refresh_rate_not_supported,
                            requestedHz,
                            capabilities.maxSupportedHz,
                        )
                    } else {
                        stringResource(
                            id = R.string.refresh_rate_mode_not_supported,
                            requestedHz,
                        )
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.errorContainer,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = 12.dp,
                                    vertical = 10.dp,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(space = 10.dp),
                        ) {
                            Icon(
                                imageVector = NextIcons.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(size = 18.dp),
                            )
                            Text(
                                text = message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun displayRefreshRateLabel(refreshRate: DisplayRefreshRate): String = when (refreshRate) {
    DisplayRefreshRate.AUTO -> stringResource(id = R.string.refresh_rate_auto)

    DisplayRefreshRate.HZ_60,
    DisplayRefreshRate.HZ_90,
    DisplayRefreshRate.HZ_120,
    DisplayRefreshRate.HZ_144 -> stringResource(
        id = R.string.refresh_rate_hz,
        refreshRate.hz ?: 0,
    )
}

@PreviewLightDark
@Composable
private fun AppearancePreferencesScreenPreview() {
    NextPlayerTheme {
        AppearancePreferencesScreenContent(
            state = AppearancePreferencesUiState(),
            onAction = {},
        )
    }
}
