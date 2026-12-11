package dev.anilbeesetti.nextplayer.settings.screens.updates

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.anilbeesetti.nextplayer.core.model.InstalledAppVersion
import dev.anilbeesetti.nextplayer.core.model.UpdateCheckResult
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.ListSectionTitle
import dev.anilbeesetti.nextplayer.core.ui.components.NextTopAppBar
import dev.anilbeesetti.nextplayer.core.ui.components.PreferenceSwitch
import dev.anilbeesetti.nextplayer.core.ui.components.rememberTvListFocusRequester
import dev.anilbeesetti.nextplayer.core.ui.components.tvFocusDown
import dev.anilbeesetti.nextplayer.core.ui.components.tvListFocus
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.core.ui.extensions.openUriOrShowToast
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import kotlinx.coroutines.delay

@Composable
fun UpdatesPreferencesScreen(viewModel: UpdatesPreferencesViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    UpdatesPreferencesScreenContent(
        state = state,
        onAction = viewModel::onAction,
    )
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)
@Composable
internal fun UpdatesPreferencesScreenContent(
    state: UpdatesPreferencesUiState,
    onAction: (UpdatesPreferencesUiEvent) -> Unit,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val listFocusRequester = rememberTvListFocusRequester()

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        onAction(UpdatesPreferencesUiEvent.SetUpdateNotifications(enabled = granted))
    }

    Scaffold(
        topBar = {
            NextTopAppBar(
                title = stringResource(id = R.string.updates),
                navigationIcon = {
                    FilledTonalIconButton(
                        onClick = { onAction(UpdatesPreferencesUiEvent.NavigateUp) },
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
            ListSectionTitle(text = stringResource(id = R.string.updates))
            Column(
                verticalArrangement = Arrangement.spacedBy(space = ListItemDefaults.SegmentedGap),
            ) {
                CheckForUpdatesPreference(
                    isChecking = state.isChecking,
                    isExpanded = state.isExpanded,
                    installedVersion = state.installedVersion,
                    checkResult = state.checkResult,
                    onHeaderClick = {
                        onAction(UpdatesPreferencesUiEvent.ToggleCheckUpdatesExpanded)
                    },
                    onCheckAgain = {
                        onAction(UpdatesPreferencesUiEvent.CheckForUpdates)
                    },
                    onOpenUri = { uri ->
                        uriHandler.openUriOrShowToast(
                            uri = uri,
                            context = context,
                        )
                    },
                    isFirstItem = true,
                )
                PreferenceSwitch(
                    title = stringResource(id = R.string.auto_check_updates),
                    description = stringResource(id = R.string.auto_check_updates_desc),
                    icon = NextIcons.Autorenew,
                    isChecked = state.preferences.autoCheckUpdates,
                    onClick = { onAction(UpdatesPreferencesUiEvent.ToggleAutoCheckUpdates) },
                )
                PreferenceSwitch(
                    title = stringResource(id = R.string.update_notifications),
                    description = stringResource(id = R.string.update_notifications_desc),
                    icon = NextIcons.Notifications,
                    isChecked = state.preferences.updateNotificationsEnabled,
                    onClick = {
                        val currentlyEnabled = state.preferences.updateNotificationsEnabled
                        if (currentlyEnabled) {
                            onAction(
                                UpdatesPreferencesUiEvent.SetUpdateNotifications(
                                    enabled = false,
                                ),
                            )
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS,
                            ) != PackageManager.PERMISSION_GRANTED
                        ) {
                            notificationPermissionLauncher.launch(
                                Manifest.permission.POST_NOTIFICATIONS,
                            )
                        } else {
                            onAction(
                                UpdatesPreferencesUiEvent.SetUpdateNotifications(
                                    enabled = true,
                                ),
                            )
                        }
                    },
                )
                PreferenceSwitch(
                    title = stringResource(id = R.string.beta_updates),
                    description = stringResource(id = R.string.beta_updates_desc),
                    icon = NextIcons.Science,
                    isChecked = state.preferences.includeBetaUpdates,
                    onClick = { onAction(UpdatesPreferencesUiEvent.ToggleBetaUpdates) },
                )
                PreferenceSwitch(
                    title = stringResource(id = R.string.show_update_popup),
                    description = stringResource(id = R.string.show_update_popup_desc),
                    icon = NextIcons.Announcement,
                    isChecked = state.preferences.showUpdatePopup,
                    onClick = { onAction(UpdatesPreferencesUiEvent.ToggleShowUpdatePopup) },
                    isLastItem = true,
                )
            }
            Spacer(modifier = Modifier.height(height = 16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CheckForUpdatesPreference(
    isChecking: Boolean,
    isExpanded: Boolean,
    installedVersion: InstalledAppVersion,
    checkResult: UpdateCheckResult?,
    onHeaderClick: () -> Unit,
    onCheckAgain: () -> Unit,
    onOpenUri: (String) -> Unit,
    modifier: Modifier = Modifier,
    isFirstItem: Boolean = false,
    isLastItem: Boolean = false,
) {
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    LaunchedEffect(
        key1 = isExpanded,
        key2 = checkResult,
    ) {
        if (isExpanded) {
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
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "checkUpdatesChevronRotation",
    )
    val headerInteractionSource = remember { MutableInteractionSource() }
    val isHeaderFocused by headerInteractionSource.collectIsFocusedAsState()
    val expandSpec = MaterialTheme.motionScheme.slowEffectsSpec<IntSize>()
    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

    val subtitleText = when {
        isChecking -> stringResource(id = R.string.checking_for_updates)

        checkResult is UpdateCheckResult.UpToDate ->
            stringResource(id = R.string.up_to_date_title)

        checkResult is UpdateCheckResult.UpdateAvailable ->
            stringResource(
                R.string.latest_version_format,
                checkResult.release.tagName,
            )

        checkResult is UpdateCheckResult.Error ->
            stringResource(id = R.string.update_check_failed)

        else -> stringResource(id = R.string.check_for_updates_desc)
    }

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
                        onClick = onHeaderClick,
                    )
                    .padding(all = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(space = 16.dp),
            ) {
                Icon(
                    imageVector = NextIcons.Update,
                    contentDescription = null,
                    tint = itemColors.leadingContentColor,
                    modifier = Modifier.size(size = 24.dp),
                )
                Column(
                    modifier = Modifier.weight(weight = 1f),
                    verticalArrangement = Arrangement.spacedBy(space = 2.dp),
                ) {
                    Text(
                        text = stringResource(id = R.string.check_for_updates),
                        style = MaterialTheme.typography.bodyLarge,
                        color = itemColors.contentColor,
                    )
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = itemColors.supportingContentColor,
                    )
                }
                if (isChecking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(size = 20.dp),
                        strokeWidth = 2.dp,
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
                visible = isExpanded,
                enter = expandVertically(
                    animationSpec = expandSpec,
                    expandFrom = Alignment.Top,
                ) + fadeIn(animationSpec = effectsSpec),
                exit = shrinkVertically(
                    animationSpec = expandSpec,
                    shrinkTowards = Alignment.Top,
                ) + fadeOut(animationSpec = effectsSpec),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                    InlineUpdateResultContent(
                        isChecking = isChecking,
                        installedVersion = installedVersion,
                        checkResult = checkResult,
                        onCheckAgain = onCheckAgain,
                        onOpenUri = onOpenUri,
                    )
                }
            }
        }
    }
}

@Composable
private fun InlineUpdateResultContent(
    isChecking: Boolean,
    installedVersion: InstalledAppVersion,
    checkResult: UpdateCheckResult?,
    onCheckAgain: () -> Unit,
    onOpenUri: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = 16.dp,
                top = 12.dp,
                end = 16.dp,
                bottom = 16.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(space = 12.dp),
    ) {
        when {
            isChecking -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(space = 12.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(size = 20.dp),
                        strokeWidth = 2.dp,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(space = 2.dp)) {
                        Text(
                            text = stringResource(id = R.string.checking_for_updates),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = stringResource(
                                R.string.installed_version_format,
                                installedVersion.displayLabel,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            checkResult is UpdateCheckResult.UpToDate -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(space = 12.dp),
                ) {
                    Icon(
                        imageVector = NextIcons.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(space = 2.dp)) {
                        Text(
                            text = stringResource(id = R.string.up_to_date_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(
                                R.string.installed_version_format,
                                checkResult.installedVersion.displayLabel,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    FilledTonalButton(onClick = onCheckAgain) {
                        Text(text = stringResource(id = R.string.check_again))
                    }
                }
            }

            checkResult is UpdateCheckResult.UpdateAvailable -> {
                val release = checkResult.release
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(space = 12.dp),
                ) {
                    Icon(
                        imageVector = NextIcons.Update,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(space = 2.dp)) {
                        Text(
                            text = stringResource(id = R.string.update_available_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(
                                R.string.latest_version_format,
                                release.tagName,
                            ) + " · " + stringResource(
                                R.string.installed_version_format,
                                checkResult.installedVersion.displayLabel,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (release.releaseNotes.isNotBlank()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(size = 12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Column(
                            modifier = Modifier.padding(all = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(space = 4.dp),
                        ) {
                            Text(
                                text = stringResource(id = R.string.release_notes),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = release.releaseNotes,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(
                        space = 8.dp,
                        alignment = Alignment.End,
                    ),
                ) {
                    if (release.releaseUrl.isNotBlank()) {
                        TextButton(onClick = { onOpenUri(release.releaseUrl) }) {
                            Text(text = stringResource(id = R.string.open_release_page))
                        }
                    }
                    Button(onClick = { onOpenUri(release.downloadUrl) }) {
                        Text(text = stringResource(id = R.string.download))
                    }
                }
            }

            checkResult is UpdateCheckResult.Error -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(space = 12.dp),
                ) {
                    Icon(
                        imageVector = NextIcons.PriorityHigh,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(space = 2.dp)) {
                        Text(
                            text = stringResource(id = R.string.update_check_failed),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (checkResult.message.isNotBlank()) {
                            Text(
                                text = checkResult.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = stringResource(
                                R.string.installed_version_format,
                                checkResult.installedVersion.displayLabel,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    FilledTonalButton(onClick = onCheckAgain) {
                        Text(text = stringResource(id = R.string.retry))
                    }
                }
            }

            else -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            R.string.installed_version_format,
                            installedVersion.displayLabel,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FilledTonalButton(onClick = onCheckAgain) {
                        Text(text = stringResource(id = R.string.check_for_updates))
                    }
                }
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun UpdatesPreferencesScreenPreview() {
    NextPlayerTheme {
        UpdatesPreferencesScreenContent(
            state = UpdatesPreferencesUiState(),
            onAction = {},
        )
    }
}
