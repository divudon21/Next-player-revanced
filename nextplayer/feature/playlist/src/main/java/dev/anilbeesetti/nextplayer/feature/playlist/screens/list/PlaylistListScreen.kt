package dev.anilbeesetti.nextplayer.feature.playlist.screens.list

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.anilbeesetti.nextplayer.core.common.extensions.isTelevision
import dev.anilbeesetti.nextplayer.core.model.PlaylistSummary
import dev.anilbeesetti.nextplayer.core.model.PlaylistType
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.base.DataState
import dev.anilbeesetti.nextplayer.core.ui.components.BindTopLevelBottomBarVisible
import dev.anilbeesetti.nextplayer.core.ui.components.BindTopLevelFab
import dev.anilbeesetti.nextplayer.core.ui.components.LocalNavigationBottomPadding
import dev.anilbeesetti.nextplayer.core.ui.components.NextDialog
import dev.anilbeesetti.nextplayer.core.ui.components.NextOutlinedTextField
import dev.anilbeesetti.nextplayer.core.ui.components.NextSegmentedListItem
import dev.anilbeesetti.nextplayer.core.ui.components.NextTopAppBar
import dev.anilbeesetti.nextplayer.core.ui.components.TopLevelFabKey
import dev.anilbeesetti.nextplayer.core.ui.components.tvFocusRing
import dev.anilbeesetti.nextplayer.core.ui.components.tvListFocus
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.core.ui.extensions.copy
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@Composable
fun PlaylistListScreen(
    viewModel: PlaylistListViewModel,
    onAddToHomeScreen: ((PlaylistSummary) -> Unit)? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(key1 = viewModel) { viewModel.onAction(action = PlaylistUiAction.Synchronize) }

    PlaylistListScreenContent(
        state = state,
        onAction = viewModel::onAction,
        onAddToHomeScreen = onAddToHomeScreen,
    )
}

@Composable
internal fun PlaylistListScreenContent(
    state: PlaylistListUiState,
    onAction: (PlaylistUiAction) -> Unit = {},
    onAddToHomeScreen: ((PlaylistSummary) -> Unit)? = null,
) {
    val isTv = LocalContext.current.isTelevision
    val playlistList = (state.playlistsDataState as? DataState.Success)?.value.orEmpty()
    val canReorder = !isTv && playlistList.size > 1
    val isReordering = state.isReordering && canReorder

    val openM3UFileLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let { onAction(PlaylistUiAction.CreateM3UFile(uri = it)) }
        }

    LaunchedEffect(
        key1 = isTv,
        state.isReordering,
    ) {
        if (isTv && state.isReordering) {
            onAction(PlaylistUiAction.ExitReorderMode)
        }
    }
    BackHandler(enabled = isReordering) {
        onAction(PlaylistUiAction.ExitReorderMode)
    }

    BindTopLevelBottomBarVisible(visible = !isReordering)
    if (!isReordering) {
        BindTopLevelFab(
            key = TopLevelFabKey.PLAYLISTS,
            icon = NextIcons.Add,
            onClick = { onAction(PlaylistUiAction.ShowCreationChooser) },
        )
    }

    val navigationBottomPadding = LocalNavigationBottomPadding.current

    Scaffold(
        topBar = {
            NextTopAppBar(
                title = stringResource(
                    id = if (isReordering) {
                        R.string.reorder_playlists
                    } else {
                        R.string.playlists
                    },
                ),
                fontWeight = FontWeight.Bold,
                actions = {
                    if (isReordering) {
                        IconButton(
                            onClick = { onAction(PlaylistUiAction.ExitReorderMode) },
                            modifier = Modifier.tvFocusRing(),
                        ) {
                            Icon(
                                imageVector = NextIcons.Check,
                                contentDescription = stringResource(R.string.finish_reordering),
                            )
                        }
                    } else {
                        IconButton(
                            onClick = { onAction(PlaylistUiAction.OnSettingsClick) },
                            modifier = Modifier.tvFocusRing(),
                        ) {
                            Icon(
                                imageVector = NextIcons.Settings,
                                contentDescription = stringResource(R.string.settings),
                            )
                        }
                    }
                },
            )
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) { scaffoldPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(scaffoldPadding.copy(bottom = 0.dp))
                .clip(
                    shape = RoundedCornerShape(
                        topStart = 24.dp,
                        topEnd = 24.dp,
                    ),
                )
                .background(MaterialTheme.colorScheme.background),
        ) {
            when (state.playlistsDataState) {
                is DataState.Loading -> {
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                }

                is DataState.Error -> {
                    PlaylistListEmptyState(Modifier.fillMaxSize())
                }

                is DataState.Success -> {
                    if (playlistList.isEmpty()) {
                        PlaylistListEmptyState(Modifier.fillMaxSize())
                    } else {
                        PlaylistListContent(
                            playlistList = playlistList,
                            canReorder = canReorder,
                            isReordering = isReordering,
                            bottomPadding = scaffoldPadding.calculateBottomPadding() +
                                if (isReordering) 16.dp else navigationBottomPadding + 96.dp,
                            onAction = onAction,
                            onAddToHomeScreen = onAddToHomeScreen,
                        )
                    }
                }
            }
        }
    }

    when (state.creationDialog) {
        PlaylistCreationDialog.NONE -> Unit

        PlaylistCreationDialog.CHOOSER -> CreationChooserDialog(
            onDismissRequest = { onAction(PlaylistUiAction.DismissCreation) },
            onCreateLocal = { onAction(PlaylistUiAction.ChooseLocalPlaylist) },
            onCreateUrl = { onAction(PlaylistUiAction.ChooseM3UUrl) },
            onCreateFile = {
                onAction(PlaylistUiAction.DismissCreation)
                openM3UFileLauncher.launch(input = M3U_MIME_TYPES)
            },
        )

        PlaylistCreationDialog.LOCAL_NAME -> PlaylistNameDialog(
            title = stringResource(R.string.create_local_playlist),
            confirmLabel = stringResource(R.string.create),
            isSaving = state.saveActionState.isRunning,
            error = state.saveActionState.errorMessage,
            onDismissRequest = { onAction(PlaylistUiAction.DismissCreation) },
            onConfirm = { onAction(PlaylistUiAction.CreateLocal(name = it)) },
        )

        PlaylistCreationDialog.M3U_URL -> M3UUrlDialog(
            isSaving = state.saveActionState.isRunning,
            error = state.saveActionState.errorMessage,
            onDismissRequest = {
                if (!state.saveActionState.isRunning) {
                    onAction(PlaylistUiAction.DismissCreation)
                }
            },
            onConfirm = { url, name ->
                onAction(
                    PlaylistUiAction.CreateM3UUrl(
                        url = url,
                        name = name,
                    ),
                )
            },
        )
    }

    state.showRenameDialogFor?.let { playlist ->
        if (playlist.type == PlaylistType.M3U_URL) {
            EditM3UUrlPlaylistDialog(
                playlist = playlist,
                isSaving = state.saveActionState.isRunning,
                error = state.saveActionState.errorMessage,
                onDismissRequest = {
                    if (!state.saveActionState.isRunning) {
                        onAction(PlaylistUiAction.DismissRenameDialog)
                    }
                },
                onConfirm = { name, url ->
                    onAction(
                        PlaylistUiAction.UpdateM3UUrl(
                            playlistId = playlist.id,
                            name = name,
                            url = url,
                        ),
                    )
                },
            )
        } else {
            PlaylistNameDialog(
                title = stringResource(R.string.rename_playlist),
                confirmLabel = stringResource(R.string.save),
                initialName = playlist.name,
                isSaving = state.saveActionState.isRunning,
                error = state.saveActionState.errorMessage,
                onDismissRequest = { onAction(PlaylistUiAction.DismissRenameDialog) },
                onConfirm = {
                    onAction(
                        PlaylistUiAction.Rename(
                            playlist.id,
                            name = it,
                        ),
                    )
                },
            )
        }
    }

    state.showDeleteDialogFor?.let { playlist ->
        NextDialog(
            title = { Text(text = stringResource(R.string.delete_playlist)) },
            content = {
                Text(
                    text = stringResource(
                        R.string.delete_playlist_confirmation,
                        playlist.name,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { onAction(PlaylistUiAction.Delete(playlist.id)) },
                    modifier = Modifier.tvFocusRing(),
                ) { Text(text = stringResource(R.string.delete)) }
            },
            onDismissRequest = { onAction(PlaylistUiAction.DismissDeleteDialog) },
            dismissButton = {
                TextButton(
                    onClick = { onAction(PlaylistUiAction.DismissDeleteDialog) },
                    modifier = Modifier.tvFocusRing(),
                ) { Text(text = stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun CreationChooserDialog(
    onDismissRequest: () -> Unit,
    onCreateLocal: () -> Unit,
    onCreateUrl: () -> Unit,
    onCreateFile: () -> Unit,
) {
    NextDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(text = stringResource(R.string.choose_playlist_type)) },
        content = {
            Column {
                CreationChoice(
                    label = stringResource(R.string.create_local_playlist),
                    icon = NextIcons.Add,
                    onClick = onCreateLocal,
                )
                CreationChoice(
                    label = stringResource(R.string.add_m3u_url_playlist),
                    icon = NextIcons.Link,
                    onClick = onCreateUrl,
                )
                CreationChoice(
                    label = stringResource(R.string.add_m3u_file_playlist),
                    icon = NextIcons.FileOpen,
                    onClick = onCreateFile,
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismissRequest,
                modifier = Modifier.tvFocusRing(),
            ) {
                Text(text = stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
private fun CreationChoice(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(text = label) },
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
            )
        },
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun M3UUrlDialog(
    isSaving: Boolean,
    error: String?,
    onDismissRequest: () -> Unit,
    onConfirm: (url: String, name: String?) -> Unit,
) {
    var url by rememberSaveable { mutableStateOf(value = "") }
    var name by rememberSaveable { mutableStateOf(value = "") }
    val trimmedUrl = url.trim()
    val trimmedName = name.trim()
    val isValid = remember(trimmedUrl) { trimmedUrl.isHttpUrl() }

    NextDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(text = stringResource(R.string.add_m3u_url_playlist)) },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NextOutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(text = stringResource(R.string.playlist_url)) },
                    enabled = !isSaving,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    singleLine = true,
                    isError = error != null || (trimmedUrl.isNotEmpty() && !isValid),
                    supportingText = {
                        when {
                            error != null -> Text(text = error)

                            trimmedUrl.isEmpty() -> Text(
                                text = stringResource(R.string.url_required),
                            )

                            !isValid -> Text(text = stringResource(R.string.invalid_url))
                        }
                    },
                )
                NextOutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(text = stringResource(R.string.playlist_name_optional)) },
                    enabled = !isSaving,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    singleLine = true,
                )
                if (isSaving) {
                    Text(
                        text = stringResource(R.string.saving_playlist),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (isValid) {
                        onConfirm(
                            trimmedUrl,
                            trimmedName.takeIf(predicate = String::isNotEmpty),
                        )
                    }
                },
                enabled = !isSaving && isValid,
                modifier = Modifier.tvFocusRing(),
            ) { Text(text = stringResource(R.string.create)) }
        },
        dismissButton = {
            TextButton(
                onClick = onDismissRequest,
                enabled = !isSaving,
                modifier = Modifier.tvFocusRing(),
            ) { Text(text = stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun EditM3UUrlPlaylistDialog(
    playlist: PlaylistSummary,
    isSaving: Boolean,
    error: String?,
    onDismissRequest: () -> Unit,
    onConfirm: (name: String, url: String) -> Unit,
) {
    var name by rememberSaveable(
        playlist.id,
        playlist.name,
    ) {
        mutableStateOf(value = playlist.name)
    }
    var url by rememberSaveable(
        playlist.id,
        playlist.source,
    ) {
        mutableStateOf(value = playlist.source.orEmpty())
    }
    val trimmedName = name.trim()
    val trimmedUrl = url.trim()
    val isUrlValid = remember(trimmedUrl) { trimmedUrl.isHttpUrl() }
    val canSave = !isSaving && trimmedName.isNotEmpty() && isUrlValid

    NextDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(text = stringResource(R.string.rename_playlist)) },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NextOutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(text = stringResource(R.string.playlist_name)) },
                    enabled = !isSaving,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    singleLine = true,
                    isError = trimmedName.isEmpty(),
                    supportingText = if (trimmedName.isEmpty()) {
                        { Text(text = stringResource(R.string.name_required)) }
                    } else {
                        null
                    },
                )
                NextOutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(text = stringResource(R.string.playlist_url)) },
                    enabled = !isSaving,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    singleLine = true,
                    isError = error != null || (trimmedUrl.isNotEmpty() && !isUrlValid),
                    supportingText = {
                        when {
                            trimmedUrl.isEmpty() -> Text(
                                text = stringResource(R.string.url_required),
                            )

                            !isUrlValid -> Text(text = stringResource(R.string.invalid_url))

                            error != null -> Text(text = error)
                        }
                    },
                )
                if (isSaving) {
                    Text(
                        text = stringResource(R.string.saving_playlist),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (canSave) {
                        onConfirm(
                            trimmedName,
                            trimmedUrl,
                        )
                    }
                },
                enabled = canSave,
                modifier = Modifier.tvFocusRing(),
            ) { Text(text = stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(
                onClick = onDismissRequest,
                enabled = !isSaving,
                modifier = Modifier.tvFocusRing(),
            ) { Text(text = stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun PlaylistNameDialog(
    title: String,
    confirmLabel: String,
    isSaving: Boolean,
    error: String?,
    onDismissRequest: () -> Unit,
    onConfirm: (String) -> Unit,
    initialName: String = "",
) {
    var name by rememberSaveable(initialName) { mutableStateOf(value = initialName) }
    val trimmedName = name.trim()

    NextDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(text = title) },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NextOutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(text = stringResource(R.string.playlist_name)) },
                    enabled = !isSaving,
                    singleLine = true,
                    isError = error != null && trimmedName.isEmpty(),
                    supportingText = {
                        when {
                            error != null -> Text(text = error)

                            trimmedName.isEmpty() ->
                                Text(text = stringResource(R.string.name_required))
                        }
                    },
                )
                if (isSaving) {
                    Text(
                        text = stringResource(R.string.saving_playlist),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (trimmedName.isNotEmpty()) onConfirm(trimmedName)
                },
                enabled = !isSaving && trimmedName.isNotEmpty(),
                modifier = Modifier.tvFocusRing(),
            ) { Text(text = confirmLabel) }
        },
        dismissButton = {
            TextButton(
                onClick = onDismissRequest,
                enabled = !isSaving,
                modifier = Modifier.tvFocusRing(),
            ) { Text(text = stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun PlaylistListContent(
    playlistList: List<PlaylistSummary>,
    canReorder: Boolean,
    isReordering: Boolean,
    bottomPadding: Dp,
    onAction: (PlaylistUiAction) -> Unit,
    onAddToHomeScreen: ((PlaylistSummary) -> Unit)?,
) {
    var displayedPlaylists by remember { mutableStateOf(value = playlistList) }
    var isDragging by remember { mutableStateOf(value = false) }
    val latestPlaylists by rememberUpdatedState(newValue = playlistList)
    val listState = rememberLazyListState()
    val hapticFeedback = LocalHapticFeedback.current

    LaunchedEffect(
        playlistList,
        isReordering,
    ) {
        if (!isDragging) displayedPlaylists = playlistList
    }

    val reorderState = rememberReorderableLazyListState(lazyListState = listState) { from, to ->
        displayedPlaylists = displayedPlaylists.toMutableList().apply {
            add(
                to.index,
                element = removeAt(from.index),
            )
        }
        hapticFeedback.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .tvListFocus(),
        state = listState,
        contentPadding = PaddingValues(8.dp).copy(bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        itemsIndexed(
            items = displayedPlaylists,
            key = { _, playlist -> playlist.id },
        ) { index, playlist ->
            val isFirstItem = index == 0
            val isLastItem = index == displayedPlaylists.lastIndex

            if (isReordering) {
                ReorderableItem(
                    state = reorderState,
                    key = playlist.id,
                ) { isItemDragging ->
                    PlaylistRow(
                        playlist = playlist,
                        isFirstItem = isFirstItem,
                        isLastItem = isLastItem,
                        isReordering = true,
                        isDragging = isItemDragging,
                        onClick = {},
                        onLongClick = null,
                        onRename = {},
                        onDelete = {},
                        onAddToHomeScreen = null,
                        dragHandle = {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .draggableHandle(
                                        onDragStarted = {
                                            isDragging = true
                                            hapticFeedback.performHapticFeedback(
                                                HapticFeedbackType.GestureThresholdActivate,
                                            )
                                        },
                                        onDragStopped = {
                                            isDragging = false
                                            val reorderedIds = displayedPlaylists.map { it.id }
                                            if (reorderedIds != latestPlaylists.map { it.id }) {
                                                onAction(
                                                    PlaylistUiAction.ReplaceOrder(
                                                        orderedPlaylistIds = reorderedIds,
                                                    ),
                                                )
                                            }
                                            hapticFeedback.performHapticFeedback(
                                                HapticFeedbackType.GestureEnd,
                                            )
                                        },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = NextIcons.DragHandle,
                                    contentDescription = stringResource(
                                        R.string.drag_to_reorder_playlist,
                                        playlist.name,
                                    ),
                                    tint = if (isItemDragging) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        },
                    )
                }
            } else {
                PlaylistRow(
                    playlist = playlist,
                    isFirstItem = isFirstItem,
                    isLastItem = isLastItem,
                    isReordering = false,
                    isDragging = false,
                    onClick = {
                        onAction(
                            PlaylistUiAction.OnPlaylistClick(playlist = playlist),
                        )
                    },
                    onLongClick = if (canReorder) {
                        {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            onAction(PlaylistUiAction.EnterReorderMode)
                        }
                    } else {
                        null
                    },
                    onRename = {
                        onAction(
                            PlaylistUiAction.ShowRenameDialogFor(playlist = playlist),
                        )
                    },
                    onDelete = {
                        onAction(
                            PlaylistUiAction.ShowDeleteDialogFor(playlist = playlist),
                        )
                    },
                    onAddToHomeScreen = onAddToHomeScreen?.let { { it(playlist) } },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlaylistRow(
    playlist: PlaylistSummary,
    isFirstItem: Boolean,
    isLastItem: Boolean,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onAddToHomeScreen: (() -> Unit)?,
    modifier: Modifier = Modifier,
    isReordering: Boolean = false,
    isDragging: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    dragHandle: (@Composable () -> Unit)? = null,
) {
    var menuExpanded by rememberSaveable { mutableStateOf(value = false) }
    val videoCount = pluralStringResource(
        R.plurals.playlist_video_count,
        playlist.itemCount,
        playlist.itemCount,
    )

    LaunchedEffect(isReordering) {
        if (isReordering) menuExpanded = false
    }

    NextSegmentedListItem(
        modifier = modifier,
        selected = isDragging,
        isFirstItem = isFirstItem,
        isLastItem = isLastItem,
        onClick = onClick,
        onLongClick = onLongClick,
        colors = ListItemDefaults.segmentedColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
        ),
        contentPadding = PaddingValues(12.dp),
        leadingContent = {
            Icon(
                imageVector = NextIcons.Playlist,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        },
        content = {
            Text(
                text = playlist.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Text(
                text = "${playlist.type.label()} · $videoCount",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            if (isReordering) {
                dragHandle?.invoke()
            } else {
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.tvFocusRing(),
                    ) {
                        Icon(
                            imageVector = NextIcons.MoreVert,
                            contentDescription = stringResource(R.string.playlist_actions),
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        onAddToHomeScreen?.let { addShortcut ->
                            DropdownMenuItem(
                                text = {
                                    Text(text = stringResource(R.string.add_to_home_screen))
                                },
                                leadingIcon = {
                                    Icon(
                                        NextIcons.Home,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    addShortcut()
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(text = stringResource(R.string.rename_playlist)) },
                            leadingIcon = {
                                Icon(
                                    NextIcons.Edit,
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onRename()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(text = stringResource(R.string.delete)) },
                            leadingIcon = {
                                Icon(
                                    NextIcons.Delete,
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            },
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun PlaylistType.label(): String = stringResource(
    id = when (this) {
        PlaylistType.LOCAL -> R.string.local_playlist
        PlaylistType.M3U_URL -> R.string.m3u_url_playlist
        PlaylistType.M3U_FILE -> R.string.m3u_file_playlist
    },
)

private fun String.isHttpUrl(): Boolean = runCatching {
    val uri = Uri.parse(this)
    (
        uri.scheme.equals(
            other = "http",
            ignoreCase = true,
        ) ||
            uri.scheme.equals(
                other = "https",
                ignoreCase = true,
            )
        ) && !uri.host.isNullOrBlank()
}.getOrDefault(defaultValue = false)

private val M3U_MIME_TYPES = arrayOf(
    "application/vnd.apple.mpegurl",
    "application/x-mpegURL",
    "audio/mpegurl",
    "audio/x-mpegurl",
    "text/plain",
    "application/octet-stream",
)

@Composable
private fun PlaylistListEmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = NextIcons.Playlist,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(48.dp),
        )
        Spacer(Modifier.size(16.dp))
        Text(
            text = stringResource(R.string.no_playlists_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.size(8.dp))
        Text(
            text = stringResource(R.string.no_playlists_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
