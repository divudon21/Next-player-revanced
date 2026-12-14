package dev.anilbeesetti.nextplayer.settings.screens.player

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.anilbeesetti.nextplayer.core.model.PlayerControlButton
import dev.anilbeesetti.nextplayer.core.model.PlayerLayoutRegion
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.CancelButton
import dev.anilbeesetti.nextplayer.core.ui.components.ListSectionTitle
import dev.anilbeesetti.nextplayer.core.ui.components.NextDialog
import dev.anilbeesetti.nextplayer.core.ui.components.NextTopAppBar
import dev.anilbeesetti.nextplayer.core.ui.components.rememberTvListFocusRequester
import dev.anilbeesetti.nextplayer.core.ui.components.tvFocusDown
import dev.anilbeesetti.nextplayer.core.ui.components.tvListFocus
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.core.ui.preview.DayNightPreview
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme

private val PreviewFrameColor = Color(color = 0xFF11141B)
private val PreviewButtonFill = Color.White.copy(alpha = 0.12f)
private val PreviewButtonBorder = Color.White.copy(alpha = 0.22f)

@Composable
fun PlayerLayoutScreen(viewModel: PlayerLayoutViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    PlayerLayoutScreenContent(
        state = state,
        onAction = viewModel::onAction,
    )
}

@OptIn(
    ExperimentalLayoutApi::class,
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)
@Composable
internal fun PlayerLayoutScreenContent(
    state: PlayerLayoutUiState,
    onAction: (PlayerLayoutUiEvent) -> Unit,
) {
    val listFocusRequester = rememberTvListFocusRequester()
    val selectedButton = state.selectedButton
    val selectedRegion = selectedButton?.let { state.layout.regionOf(button = it) }
    val selectedRegionButtons = selectedRegion?.let {
        state.layout.buttonsFor(region = it)
    }.orEmpty()
    val selectedIndex = selectedButton?.let { selectedRegionButtons.indexOf(it) } ?: -1

    Scaffold(
        topBar = {
            NextTopAppBar(
                title = stringResource(id = R.string.player_layout),
                navigationIcon = {
                    FilledTonalIconButton(
                        onClick = { onAction(PlayerLayoutUiEvent.NavigateUp) },
                        modifier = Modifier.tvFocusDown(target = listFocusRequester),
                    ) {
                        Icon(
                            imageVector = NextIcons.ArrowBack,
                            contentDescription = stringResource(id = R.string.navigate_up),
                        )
                    }
                },
                actions = {
                    FilledTonalIconButton(
                        onClick = { onAction(PlayerLayoutUiEvent.ShowResetDialog) },
                        enabled = !state.layout.isDefault,
                    ) {
                        Icon(
                            imageVector = NextIcons.History,
                            contentDescription = stringResource(id = R.string.reset),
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
            verticalArrangement = Arrangement.spacedBy(space = 12.dp),
        ) {
            SelectionHintCard(
                selectedButton = selectedButton,
                selectedRegion = selectedRegion,
                canMoveLeft = selectedIndex > 0,
                canMoveRight = selectedIndex in 0 until selectedRegionButtons.lastIndex,
                onAction = onAction,
            )

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge,
                color = PreviewFrameColor,
                border = BorderStroke(
                    width = 1.dp,
                    color = Color.White.copy(alpha = 0.14f),
                ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(all = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(space = 12.dp),
                ) {
                    PreviewRegionSection(
                        title = stringResource(id = R.string.player_layout_top_bar),
                        region = PlayerLayoutRegion.TOP,
                        buttons = state.layout.topButtons,
                        selectedButton = selectedButton,
                        canMoveSelectedHere =
                            selectedButton != null && selectedRegion != PlayerLayoutRegion.TOP,
                        onAction = onAction,
                        fixedChrome = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(space = 8.dp),
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_arrow_left),
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.55f),
                                    modifier = Modifier.size(size = 18.dp),
                                )
                                Text(
                                    text = stringResource(id = R.string.player_layout_sample_title),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White.copy(alpha = 0.55f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        },
                    )

                    HorizontalDivider(color = Color.White.copy(alpha = 0.1f))

                    PreviewRegionSection(
                        title = stringResource(id = R.string.player_layout_middle_controls),
                        region = PlayerLayoutRegion.MIDDLE,
                        buttons = state.layout.middleButtons,
                        selectedButton = selectedButton,
                        canMoveSelectedHere =
                            selectedButton != null && selectedRegion != PlayerLayoutRegion.MIDDLE,
                        centerButtons = true,
                        onAction = onAction,
                    )

                    HorizontalDivider(color = Color.White.copy(alpha = 0.1f))

                    PreviewRegionSection(
                        title = stringResource(id = R.string.player_layout_bottom_bar),
                        region = PlayerLayoutRegion.BOTTOM,
                        buttons = state.layout.bottomButtons,
                        selectedButton = selectedButton,
                        canMoveSelectedHere =
                            selectedButton != null && selectedRegion != PlayerLayoutRegion.BOTTOM,
                        onAction = onAction,
                        fixedChrome = {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(space = 6.dp),
                            ) {
                                Text(
                                    text = "00:42 / 03:15",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.65f),
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(height = 4.dp)
                                        .clip(shape = CircleShape)
                                        .background(color = Color.White.copy(alpha = 0.2f)),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(fraction = 0.35f)
                                            .height(height = 4.dp)
                                            .clip(shape = CircleShape)
                                            .background(
                                                color = MaterialTheme.colorScheme.primary,
                                            ),
                                    )
                                }
                            }
                        },
                    )
                }
            }

            ListSectionTitle(text = stringResource(id = R.string.player_layout_removed_buttons))

            val removedButtons = state.layout.removedButtons
            if (removedButtons.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Text(
                        text = stringResource(id = R.string.player_layout_all_buttons_placed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(all = 16.dp),
                    )
                }
            } else {
                AddTargetSelector(
                    selectedTarget = state.addTargetRegion,
                    onTargetSelected = {
                        onAction(PlayerLayoutUiEvent.UpdateAddTargetRegion(region = it))
                    },
                )
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(space = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(space = 8.dp),
                ) {
                    removedButtons.forEach { button ->
                        RemovedPlayerButtonTile(
                            button = button,
                            onAdd = {
                                onAction(PlayerLayoutUiEvent.AddButton(button = button))
                            },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(height = 8.dp))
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SelectionHintCard(
    selectedButton: PlayerControlButton?,
    selectedRegion: PlayerLayoutRegion?,
    canMoveLeft: Boolean,
    canMoveRight: Boolean,
    onAction: (PlayerLayoutUiEvent) -> Unit,
) {
    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val selectedLabel = selectedButton?.let { stringResource(id = it.labelRes) }
    val containerColor = if (selectedButton != null) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = containerColor,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(all = 12.dp),
            verticalArrangement = Arrangement.spacedBy(space = 10.dp),
        ) {
            Text(
                text = if (selectedLabel != null) {
                    stringResource(
                        id = R.string.player_layout_selected_hint,
                        selectedLabel,
                    )
                } else {
                    stringResource(id = R.string.player_layout_hint)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (selectedButton != null) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )

            AnimatedVisibility(
                visible = selectedButton != null,
                enter = expandVertically(animationSpec = spatialSpec) +
                    fadeIn(animationSpec = effectsSpec),
                exit = shrinkVertically(animationSpec = spatialSpec) +
                    fadeOut(animationSpec = effectsSpec),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(space = 8.dp),
                ) {
                    FilledTonalIconButton(
                        onClick = { onAction(PlayerLayoutUiEvent.MoveSelectedButton(offset = -1)) },
                        enabled = canMoveLeft,
                    ) {
                        Icon(
                            imageVector = NextIcons.ArrowBack,
                            contentDescription = stringResource(
                                id = R.string.player_layout_move_left,
                            ),
                        )
                    }
                    FilledTonalIconButton(
                        onClick = { onAction(PlayerLayoutUiEvent.MoveSelectedButton(offset = 1)) },
                        enabled = canMoveRight,
                    ) {
                        Icon(
                            imageVector = NextIcons.ArrowForward,
                            contentDescription = stringResource(
                                id = R.string.player_layout_move_right,
                            ),
                        )
                    }
                    RegionMoveButtonGroup(
                        selectedRegion = selectedRegion,
                        onMoveToRegion = { region ->
                            onAction(PlayerLayoutUiEvent.MoveSelectedToRegion(region = region))
                        },
                        modifier = Modifier.weight(weight = 1f),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RegionMoveButtonGroup(
    selectedRegion: PlayerLayoutRegion?,
    onMoveToRegion: (PlayerLayoutRegion) -> Unit,
    modifier: Modifier = Modifier,
) {
    val regions = PlayerLayoutRegion.entries
    ButtonGroup(
        overflowIndicator = {},
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(
            space = ButtonGroupDefaults.ConnectedSpaceBetween,
        ),
    ) {
        regions.forEachIndexed { index, region ->
            customItem(
                buttonGroupContent = {
                    val interactionSource = remember { MutableInteractionSource() }
                    val isSelected = selectedRegion == region
                    ToggleButton(
                        checked = isSelected,
                        onCheckedChange = {
                            if (!isSelected) {
                                onMoveToRegion(region)
                            }
                        },
                        modifier = Modifier
                            .weight(weight = 1f)
                            .animateWidth(interactionSource = interactionSource)
                            .semantics { role = Role.RadioButton },
                        shapes = when (index) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            regions.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                        colors = ToggleButtonDefaults.toggleButtonColors(),
                        contentPadding = PaddingValues(
                            horizontal = 6.dp,
                            vertical = 6.dp,
                        ),
                        interactionSource = interactionSource,
                    ) {
                        Text(
                            text = stringResource(id = region.shortLabelRes),
                            style = MaterialTheme.typography.labelMedium,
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AddTargetSelector(
    selectedTarget: PlayerLayoutRegion?,
    onTargetSelected: (PlayerLayoutRegion?) -> Unit,
) {
    val options: List<PlayerLayoutRegion?> = listOf(
        null,
        PlayerLayoutRegion.TOP,
        PlayerLayoutRegion.MIDDLE,
        PlayerLayoutRegion.BOTTOM,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(space = 10.dp),
    ) {
        Text(
            text = stringResource(id = R.string.player_layout_add_to),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ButtonGroup(
            overflowIndicator = {},
            modifier = Modifier.weight(weight = 1f),
            horizontalArrangement = Arrangement.spacedBy(
                space = ButtonGroupDefaults.ConnectedSpaceBetween,
            ),
        ) {
            options.forEachIndexed { index, region ->
                customItem(
                    buttonGroupContent = {
                        val interactionSource = remember { MutableInteractionSource() }
                        val isSelected = selectedTarget == region
                        ToggleButton(
                            checked = isSelected,
                            onCheckedChange = { onTargetSelected(region) },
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
                                horizontal = 6.dp,
                                vertical = 6.dp,
                            ),
                            interactionSource = interactionSource,
                        ) {
                            Text(
                                text = stringResource(
                                    id = region?.shortLabelRes
                                        ?: R.string.player_layout_add_target_auto,
                                ),
                                style = MaterialTheme.typography.labelMedium,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreviewRegionSection(
    title: String,
    region: PlayerLayoutRegion,
    buttons: List<PlayerControlButton>,
    selectedButton: PlayerControlButton?,
    canMoveSelectedHere: Boolean,
    onAction: (PlayerLayoutUiEvent) -> Unit,
    centerButtons: Boolean = false,
    fixedChrome: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(space = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.72f),
            )
            if (canMoveSelectedHere) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.clickable {
                        onAction(PlayerLayoutUiEvent.MoveSelectedToRegion(region = region))
                    },
                ) {
                    Text(
                        text = stringResource(id = R.string.player_layout_move_here),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(
                            horizontal = 10.dp,
                            vertical = 4.dp,
                        ),
                    )
                }
            }
        }

        if (fixedChrome != null) {
            fixedChrome()
        }

        if (buttons.isEmpty()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = canMoveSelectedHere) {
                        onAction(PlayerLayoutUiEvent.MoveSelectedToRegion(region = region))
                    },
                shape = RoundedCornerShape(size = 12.dp),
                color = Color.White.copy(alpha = 0.05f),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (canMoveSelectedHere) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        Color.White.copy(alpha = 0.16f)
                    },
                ),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(id = R.string.player_layout_empty_bar),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.5f),
                    )
                }
            }
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = if (centerButtons) {
                    Arrangement.spacedBy(
                        space = 6.dp,
                        alignment = Alignment.CenterHorizontally,
                    )
                } else {
                    Arrangement.spacedBy(space = 6.dp)
                },
                verticalArrangement = Arrangement.spacedBy(space = 6.dp),
            ) {
                buttons.forEach { button ->
                    EditablePlayerButtonTile(
                        button = button,
                        isSelected = selectedButton == button,
                        onSelectOrSwap = {
                            onAction(PlayerLayoutUiEvent.SelectOrSwapButton(button = button))
                        },
                        onRemove = {
                            onAction(PlayerLayoutUiEvent.RemoveButton(button = button))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun EditablePlayerButtonTile(
    button: PlayerControlButton,
    isSelected: Boolean,
    onSelectOrSwap: () -> Unit,
    onRemove: () -> Unit,
) {
    val label = stringResource(id = button.labelRes)
    val removeDescription = stringResource(
        id = R.string.player_layout_remove_button_cd,
        label,
    )
    Box(
        modifier = Modifier.defaultMinSize(minWidth = 56.dp),
    ) {
        Surface(
            modifier = Modifier
                .padding(
                    top = 6.dp,
                    end = 6.dp,
                )
                .clip(shape = RoundedCornerShape(size = 14.dp))
                .clickable(
                    role = Role.Button,
                    onClick = onSelectOrSwap,
                ),
            shape = RoundedCornerShape(size = 14.dp),
            color = if (isSelected) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
            } else {
                PreviewButtonFill
            },
            border = BorderStroke(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    PreviewButtonBorder
                },
            ),
        ) {
            Column(
                modifier = Modifier.padding(
                    horizontal = 10.dp,
                    vertical = 8.dp,
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(space = 4.dp),
            ) {
                PlayerButtonGlyph(
                    button = button,
                    tint = Color.White,
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.88f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Box(
            modifier = Modifier
                .align(alignment = Alignment.TopEnd)
                .zIndex(zIndex = 1f)
                .size(size = 22.dp)
                .clip(shape = CircleShape)
                .background(color = MaterialTheme.colorScheme.error)
                .clickable(
                    role = Role.Button,
                    onClick = onRemove,
                )
                .semantics { contentDescription = removeDescription },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = NextIcons.Remove,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onError,
                modifier = Modifier.size(size = 14.dp),
            )
        }
    }
}

@Composable
private fun RemovedPlayerButtonTile(
    button: PlayerControlButton,
    onAdd: () -> Unit,
) {
    val label = stringResource(id = button.labelRes)
    val addDescription = stringResource(
        id = R.string.player_layout_add_button_cd,
        label,
    )
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 56.dp)
            .clip(shape = RoundedCornerShape(size = 14.dp))
            .clickable(
                role = Role.Button,
                onClick = onAdd,
            )
            .semantics(mergeDescendants = true) {
                contentDescription = addDescription
            },
    ) {
        Surface(
            modifier = Modifier.padding(
                top = 6.dp,
                end = 6.dp,
            ),
            shape = RoundedCornerShape(size = 14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            border = BorderStroke(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
            ),
        ) {
            Column(
                modifier = Modifier.padding(
                    horizontal = 10.dp,
                    vertical = 8.dp,
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(space = 4.dp),
            ) {
                PlayerButtonGlyph(
                    button = button,
                    tint = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Box(
            modifier = Modifier
                .align(alignment = Alignment.TopEnd)
                .zIndex(zIndex = 1f)
                .size(size = 22.dp)
                .clip(shape = CircleShape)
                .background(color = MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = NextIcons.Add,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(size = 14.dp),
            )
        }
    }
}

@Composable
private fun PlayerButtonGlyph(
    button: PlayerControlButton,
    tint: Color,
) {
    when (button) {
        PlayerControlButton.DECODER -> Text(
            text = "HW",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = tint,
        )

        PlayerControlButton.PLAYBACK_SPEED -> Text(
            text = "1x",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = tint,
        )

        PlayerControlButton.VIDEO_QUALITY -> Icon(
            imageVector = NextIcons.VideoQuality,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size = 20.dp),
        )

        else -> Icon(
            painter = painterResource(id = button.drawableRes),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size = 20.dp),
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
        PlayerControlButton.DECODER,
        PlayerControlButton.VIDEO_QUALITY,
        PlayerControlButton.PLAYBACK_SPEED,
        -> R.drawable.ic_play
    }

@get:StringRes
private val PlayerLayoutRegion.shortLabelRes: Int
    get() = when (this) {
        PlayerLayoutRegion.TOP -> R.string.player_layout_region_top
        PlayerLayoutRegion.MIDDLE -> R.string.player_layout_region_middle
        PlayerLayoutRegion.BOTTOM -> R.string.player_layout_region_bottom
    }

@DayNightPreview
@Composable
private fun PlayerLayoutScreenPreview() {
    NextPlayerTheme {
        PlayerLayoutScreenContent(
            state = PlayerLayoutUiState(),
            onAction = {},
        )
    }
}
