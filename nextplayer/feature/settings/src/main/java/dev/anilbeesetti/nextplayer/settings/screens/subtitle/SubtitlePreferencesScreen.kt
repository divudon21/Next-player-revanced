package dev.anilbeesetti.nextplayer.settings.screens.subtitle

import android.content.Intent
import android.provider.Settings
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
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.anilbeesetti.nextplayer.core.model.Font
import dev.anilbeesetti.nextplayer.core.model.PlayerPreferences
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.ClickablePreferenceItem
import dev.anilbeesetti.nextplayer.core.ui.components.ListSectionTitle
import dev.anilbeesetti.nextplayer.core.ui.components.NextTopAppBar
import dev.anilbeesetti.nextplayer.core.ui.components.PreferenceSlider
import dev.anilbeesetti.nextplayer.core.ui.components.PreferenceSwitch
import dev.anilbeesetti.nextplayer.core.ui.components.PreferenceSwitchWithDivider
import dev.anilbeesetti.nextplayer.core.ui.components.RadioTextButton
import dev.anilbeesetti.nextplayer.core.ui.components.rememberTvListFocusRequester
import dev.anilbeesetti.nextplayer.core.ui.components.tvFocusDown
import dev.anilbeesetti.nextplayer.core.ui.components.tvListFocus
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import dev.anilbeesetti.nextplayer.settings.composables.OptionsDialog
import dev.anilbeesetti.nextplayer.settings.extensions.name
import dev.anilbeesetti.nextplayer.settings.utils.LocalesHelper
import java.nio.charset.Charset
import kotlinx.coroutines.delay

@Composable
fun SubtitlePreferencesScreen(viewModel: SubtitlePreferencesViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    SubtitlePreferencesScreenContent(
        state = state,
        onAction = viewModel::onAction,
    )
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)
@Composable
private fun SubtitlePreferencesScreenContent(
    state: SubtitlePreferencesUiState,
    onAction: (SubtitlePreferencesUiEvent) -> Unit,
) {
    val languages = remember {
        listOf(
            element = Pair(
                first = "None",
                second = "",
            ),
        ) +
            LocalesHelper.getAvailableLocales()
    }
    val charsetResource = stringArrayResource(id = R.array.charsets_list)
    val context = LocalContext.current

    val listFocusRequester = rememberTvListFocusRequester()
    Scaffold(
        topBar = {
            NextTopAppBar(
                title = stringResource(id = R.string.subtitle),
                navigationIcon = {
                    FilledTonalIconButton(
                        onClick = {
                            onAction(SubtitlePreferencesUiEvent.NavigateUp)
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
            ListSectionTitle(text = stringResource(id = R.string.playback))
            Column(
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                ClickablePreferenceItem(
                    title = stringResource(id = R.string.preferred_subtitle_lang),
                    description =
                        LocalesHelper.getLocaleDisplayLanguage(
                            state.preferences.preferredSubtitleLanguage,
                        )
                            .takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.preferred_subtitle_lang_description),
                    icon = NextIcons.Language,
                    onClick = {
                        onAction(
                            SubtitlePreferencesUiEvent.ShowDialog(
                                value = SubtitlePreferenceDialog.SubtitleLanguageDialog,
                            ),
                        )
                    },
                    isFirstItem = true,
                )
                ClickablePreferenceItem(
                    title = stringResource(R.string.subtitle_text_encoding),
                    description = charsetResource.first {
                        it.contains(state.preferences.subtitleTextEncoding)
                    },
                    icon = NextIcons.Subtitle,
                    onClick = {
                        onAction(
                            SubtitlePreferencesUiEvent.ShowDialog(
                                value = SubtitlePreferenceDialog.SubtitleEncodingDialog,
                            ),
                        )
                    },
                    isLastItem = true,
                )
            }
            ListSectionTitle(text = stringResource(id = R.string.appearance_name))
            Column(
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                PreferenceSwitchWithDivider(
                    title = stringResource(R.string.system_caption_style),
                    description = stringResource(R.string.system_caption_style_desc),
                    icon = NextIcons.Caption,
                    isChecked = state.preferences.useSystemCaptionStyle,
                    onChecked = {
                        onAction(SubtitlePreferencesUiEvent.ToggleUseSystemCaptionStyle)
                    },
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_CAPTIONING_SETTINGS))
                    },
                    isFirstItem = true,
                )
                SubtitleFontPreference(
                    selectedFont = state.preferences.subtitleFont,
                    enabled = state.preferences.useSystemCaptionStyle.not(),
                    onFontSelected = { font ->
                        onAction(SubtitlePreferencesUiEvent.UpdateSubtitleFont(value = font))
                    },
                )
                PreferenceSwitch(
                    title = stringResource(id = R.string.subtitle_text_bold),
                    description = stringResource(id = R.string.subtitle_text_bold_desc),
                    icon = NextIcons.Bold,
                    enabled = state.preferences.useSystemCaptionStyle.not(),
                    isChecked = state.preferences.subtitleTextBold,
                    onClick = { onAction(SubtitlePreferencesUiEvent.ToggleSubtitleTextBold) },
                )
                PreferenceSlider(
                    title = stringResource(id = R.string.subtitle_text_size),
                    description = state.preferences.subtitleTextSize.toString(),
                    icon = NextIcons.FontSize,
                    enabled = state.preferences.useSystemCaptionStyle.not(),
                    value = state.preferences.subtitleTextSize.toFloat(),
                    valueRange = 10f..60f,
                    onValueChange = {
                        onAction(SubtitlePreferencesUiEvent.UpdateSubtitleFontSize(it.toInt()))
                    },
                    trailingContent = {
                        FilledIconButton(
                            enabled = state.preferences.useSystemCaptionStyle.not(),
                            onClick = {
                                onAction(
                                    SubtitlePreferencesUiEvent.UpdateSubtitleFontSize(
                                        PlayerPreferences.DEFAULT_SUBTITLE_TEXT_SIZE,
                                    ),
                                )
                            },
                        ) {
                            Icon(
                                imageVector = NextIcons.History,
                                contentDescription = stringResource(
                                    id = R.string.reset_seek_increment,
                                ),
                            )
                        }
                    },
                )
                PreferenceSwitch(
                    title = stringResource(id = R.string.subtitle_background),
                    description = stringResource(id = R.string.subtitle_background_desc),
                    icon = NextIcons.Background,
                    enabled = state.preferences.useSystemCaptionStyle.not(),
                    isChecked = state.preferences.subtitleBackground,
                    onClick = { onAction(SubtitlePreferencesUiEvent.ToggleSubtitleBackground) },
                )
                PreferenceSwitch(
                    title = stringResource(R.string.embedded_styles),
                    description = stringResource(R.string.embedded_styles_desc),
                    icon = NextIcons.Style,
                    isChecked = state.preferences.applyEmbeddedStyles,
                    onClick = { onAction(SubtitlePreferencesUiEvent.ToggleApplyEmbeddedStyles) },
                )
                ClickablePreferenceItem(
                    title = stringResource(id = R.string.reset_subtitle_position),
                    description = stringResource(id = R.string.reset_subtitle_position_desc),
                    icon = NextIcons.History,
                    enabled = state.preferences.subtitleOffsetY != 0f,
                    onClick = { onAction(SubtitlePreferencesUiEvent.ResetSubtitlePosition) },
                    isLastItem = true,
                )
            }
            Spacer(modifier = Modifier.height(height = 16.dp))
        }

        state.showDialog?.let { showDialog ->
            when (showDialog) {
                SubtitlePreferenceDialog.SubtitleLanguageDialog -> {
                    OptionsDialog(
                        text = stringResource(id = R.string.preferred_subtitle_lang),
                        onDismissClick = {
                            onAction(SubtitlePreferencesUiEvent.ShowDialog(value = null))
                        },
                    ) {
                        items(items = languages) {
                            RadioTextButton(
                                text = it.first,
                                selected = it.second == state.preferences.preferredSubtitleLanguage,
                                onClick = {
                                    onAction(
                                        SubtitlePreferencesUiEvent.UpdateSubtitleLanguage(
                                            it.second,
                                        ),
                                    )
                                    onAction(SubtitlePreferencesUiEvent.ShowDialog(value = null))
                                },
                            )
                        }
                    }
                }

                SubtitlePreferenceDialog.SubtitleEncodingDialog -> {
                    OptionsDialog(
                        text = stringResource(id = R.string.subtitle_text_encoding),
                        onDismissClick = {
                            onAction(SubtitlePreferencesUiEvent.ShowDialog(value = null))
                        },
                    ) {
                        items(items = charsetResource) {
                            val currentCharset = it.substringAfterLast(
                                delimiter = "(",
                                missingDelimiterValue = "",
                            ).removeSuffix(suffix = ")")
                            if (currentCharset.isEmpty() || Charset.isSupported(currentCharset)) {
                                RadioTextButton(
                                    text = it,
                                    selected =
                                        currentCharset == state.preferences.subtitleTextEncoding,
                                    onClick = {
                                        onAction(
                                            SubtitlePreferencesUiEvent.UpdateSubtitleEncoding(
                                                value = currentCharset,
                                            ),
                                        )
                                        onAction(
                                            SubtitlePreferencesUiEvent.ShowDialog(value = null),
                                        )
                                    },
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
private fun SubtitleFontPreference(
    selectedFont: Font,
    onFontSelected: (Font) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    isFirstItem: Boolean = false,
    isLastItem: Boolean = false,
) {
    var expanded by rememberSaveable { mutableStateOf(value = false) }
    LaunchedEffect(key1 = enabled) {
        if (!enabled) {
            expanded = false
        }
    }

    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    LaunchedEffect(
        key1 = expanded,
        key2 = enabled,
    ) {
        if (expanded && enabled) {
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
        targetValue = if (expanded && enabled) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "subtitleFontChevronRotation",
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
        color = if (enabled) itemColors.containerColor else itemColors.disabledContainerColor,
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
                        enabled = enabled,
                        interactionSource = headerInteractionSource,
                        onClick = { expanded = !expanded },
                    )
                    .padding(all = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(space = 16.dp),
            ) {
                Icon(
                    imageVector = NextIcons.Font,
                    contentDescription = null,
                    tint = if (enabled) {
                        itemColors.leadingContentColor
                    } else {
                        itemColors.disabledLeadingContentColor
                    },
                    modifier = Modifier.size(size = 24.dp),
                )
                Column(
                    modifier = Modifier.weight(weight = 1f),
                    verticalArrangement = Arrangement.spacedBy(space = 2.dp),
                ) {
                    Text(
                        text = stringResource(id = R.string.subtitle_font),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (enabled) {
                            itemColors.contentColor
                        } else {
                            itemColors.disabledContentColor
                        },
                    )
                    Text(
                        text = selectedFont.name(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (enabled) {
                            itemColors.supportingContentColor
                        } else {
                            itemColors.disabledContentColor
                        },
                    )
                }
                Icon(
                    imageVector = NextIcons.ExpandMore,
                    contentDescription = null,
                    tint = if (enabled) {
                        itemColors.trailingContentColor
                    } else {
                        itemColors.disabledTrailingContentColor
                    },
                    modifier = Modifier
                        .size(size = 24.dp)
                        .rotate(degrees = chevronRotation),
                )
            }

            AnimatedVisibility(
                visible = expanded && enabled,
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
                    val fontRows = remember { Font.entries.chunked(size = 2) }
                    fontRows.forEach { rowFonts ->
                        ButtonGroup(
                            overflowIndicator = {},
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(intrinsicSize = IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(
                                space = ButtonGroupDefaults.ConnectedSpaceBetween,
                            ),
                        ) {
                            rowFonts.forEachIndexed { index, fontOption ->
                                customItem(
                                    buttonGroupContent = {
                                        val interactionSource =
                                            remember { MutableInteractionSource() }
                                        val isSelected = selectedFont == fontOption
                                        val optionFontFamily = fontOption.toComposeFontFamily()
                                        ToggleButton(
                                            checked = isSelected,
                                            enabled = enabled,
                                            onCheckedChange = {
                                                if (!isSelected) {
                                                    onFontSelected(fontOption)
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

                                                rowFonts.lastIndex ->
                                                    ButtonGroupDefaults
                                                        .connectedTrailingButtonShapes()

                                                else ->
                                                    ButtonGroupDefaults
                                                        .connectedMiddleButtonShapes()
                                            },
                                            colors = ToggleButtonDefaults.toggleButtonColors(),
                                            contentPadding = PaddingValues(
                                                horizontal = 8.dp,
                                                vertical = 8.dp,
                                            ),
                                            interactionSource = interactionSource,
                                        ) {
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(
                                                    space = 2.dp,
                                                    alignment = Alignment.CenterVertically,
                                                ),
                                            ) {
                                                Text(
                                                    text = "Aa",
                                                    style = MaterialTheme.typography.titleMedium
                                                        .copy(
                                                            fontFamily = optionFontFamily,
                                                            fontWeight = FontWeight.SemiBold,
                                                        ),
                                                )
                                                Text(
                                                    text = fontOption.name(),
                                                    style = MaterialTheme.typography.labelMedium
                                                        .copy(
                                                            fontFamily = optionFontFamily,
                                                            lineHeight = 14.sp,
                                                            letterSpacing = 0.1.sp,
                                                        ),
                                                    textAlign = TextAlign.Center,
                                                    maxLines = 1,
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

private fun Font.toComposeFontFamily(): FontFamily = when (this) {
    Font.DEFAULT -> FontFamily.Default
    Font.MONOSPACE -> FontFamily.Monospace
    Font.SANS_SERIF -> FontFamily.SansSerif
    Font.SERIF -> FontFamily.Serif
}

@PreviewLightDark
@Composable
private fun SubtitlePreferencesScreenPreview() {
    NextPlayerTheme {
        SubtitlePreferencesScreenContent(
            state = SubtitlePreferencesUiState(),
            onAction = {},
        )
    }
}
