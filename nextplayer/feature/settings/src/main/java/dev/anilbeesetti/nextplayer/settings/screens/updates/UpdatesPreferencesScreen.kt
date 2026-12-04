package dev.anilbeesetti.nextplayer.settings.screens.updates

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.anilbeesetti.nextplayer.core.model.UpdateCheckResult
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.CancelButton
import dev.anilbeesetti.nextplayer.core.ui.components.ListSectionTitle
import dev.anilbeesetti.nextplayer.core.ui.components.NextDialog
import dev.anilbeesetti.nextplayer.core.ui.components.NextTopAppBar
import dev.anilbeesetti.nextplayer.core.ui.components.PreferenceItem
import dev.anilbeesetti.nextplayer.core.ui.components.PreferenceSwitch
import dev.anilbeesetti.nextplayer.core.ui.components.UpdateAvailableDialog
import dev.anilbeesetti.nextplayer.core.ui.components.rememberTvListFocusRequester
import dev.anilbeesetti.nextplayer.core.ui.components.tvFocusDown
import dev.anilbeesetti.nextplayer.core.ui.components.tvListFocus
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.core.ui.extensions.openUriOrShowToast
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme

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
private fun UpdatesPreferencesScreenContent(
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
                PreferenceItem(
                    title = stringResource(id = R.string.check_for_updates),
                    description = if (state.isChecking) {
                        stringResource(id = R.string.checking_for_updates)
                    } else {
                        stringResource(id = R.string.check_for_updates_desc)
                    },
                    icon = NextIcons.Update,
                    enabled = !state.isChecking,
                    onClick = { onAction(UpdatesPreferencesUiEvent.CheckForUpdates) },
                    isFirstItem = true,
                    trailingContent = {
                        if (state.isChecking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(size = 20.dp),
                                strokeWidth = 2.dp,
                            )
                        }
                    },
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

        state.dialogResult?.let { result ->
            UpdateCheckResultDialog(
                result = result,
                onDismiss = { onAction(UpdatesPreferencesUiEvent.DismissCheckDialog) },
                onRetry = {
                    onAction(UpdatesPreferencesUiEvent.DismissCheckDialog)
                    onAction(UpdatesPreferencesUiEvent.CheckForUpdates)
                },
                onDownload = { url ->
                    onAction(UpdatesPreferencesUiEvent.DismissCheckDialog)
                    uriHandler.openUriOrShowToast(
                        uri = url,
                        context = context,
                    )
                },
            )
        }
    }
}

@Composable
private fun UpdateCheckResultDialog(
    result: UpdateCheckResult,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onDownload: (String) -> Unit,
) {
    when (result) {
        is UpdateCheckResult.UpToDate -> {
            NextDialog(
                onDismissRequest = onDismiss,
                title = {
                    Text(
                        text = stringResource(id = R.string.up_to_date_title),
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                confirmButton = {
                    TextButton(onClick = onDismiss) {
                        Text(text = stringResource(id = R.string.okay))
                    }
                },
                content = {
                    Text(
                        text = stringResource(
                            R.string.installed_version_format,
                            result.installedVersion.displayLabel,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
            )
        }

        is UpdateCheckResult.UpdateAvailable -> {
            UpdateAvailableDialog(
                release = result.release,
                installedVersion = result.installedVersion,
                onDismiss = onDismiss,
                onDownload = onDownload,
            )
        }

        is UpdateCheckResult.Error -> {
            NextDialog(
                onDismissRequest = onDismiss,
                title = {
                    Text(
                        text = stringResource(id = R.string.update_check_failed),
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                confirmButton = {
                    TextButton(onClick = onRetry) {
                        Text(text = stringResource(id = R.string.retry))
                    }
                },
                dismissButton = {
                    CancelButton(onClick = onDismiss)
                },
                content = {
                    Column(verticalArrangement = Arrangement.spacedBy(space = 8.dp)) {
                        if (result.message.isNotBlank()) {
                            Text(
                                text = result.message,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        Text(
                            text = stringResource(
                                R.string.installed_version_format,
                                result.installedVersion.displayLabel,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )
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
