package dev.anilbeesetti.nextplayer.feature.player.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.media3.common.PlaybackException
import dev.anilbeesetti.nextplayer.core.ui.R as coreUiR
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderRecoveryState
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderRecoveryStatus
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderTrackType
import dev.anilbeesetti.nextplayer.feature.player.model.labelRes

@Composable
internal fun PlayerErrorDialogs(
    decoderRecoveryState: DecoderRecoveryState,
    playbackError: PlaybackException?,
    hasNextMediaItem: Boolean,
    onTryDecoderFallback: () -> Unit,
    onPlayNextVideo: () -> Unit,
    onExit: () -> Unit,
    currentMediaUri: String? = null,
    currentRequestHeaders: Map<String, String> = emptyMap(),
    canRefreshPlaylist: Boolean = false,
    onRetryPlayback: (() -> Unit)? = null,
    youtubePlaylistErrorMessage: String? = null,
    onRetryYoutubePlaylist: (() -> Unit)? = null,
) {
    if (youtubePlaylistErrorMessage != null) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(text = stringResource(coreUiR.string.error_playing_video)) },
            text = { Text(text = youtubePlaylistErrorMessage) },
            confirmButton = {
                if (onRetryYoutubePlaylist != null) {
                    TextButton(onClick = onRetryYoutubePlaylist) {
                        Text(text = stringResource(coreUiR.string.retry))
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = onExit) { Text(text = stringResource(coreUiR.string.exit)) }
            },
        )
        return
    }
    val unsupportedMode = decoderRecoveryState.unsupportedMode
    val recoveryTrackType = decoderRecoveryState.trackType
    if (
        decoderRecoveryState.status == DecoderRecoveryStatus.AWAITING_CONFIRMATION &&
        unsupportedMode != null &&
        recoveryTrackType != null
    ) {
        AlertDialog(
            onDismissRequest = {
                if (recoveryTrackType == DecoderTrackType.VIDEO) onTryDecoderFallback()
            },
            title = { Text(text = stringResource(coreUiR.string.decoder)) },
            text = {
                Text(
                    text = stringResource(
                        id = when (recoveryTrackType) {
                            DecoderTrackType.VIDEO ->
                                coreUiR.string.video_decoder_mode_not_supported

                            DecoderTrackType.AUDIO ->
                                coreUiR.string.audio_decoder_mode_not_supported
                        },
                        stringResource(unsupportedMode.labelRes),
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = onTryDecoderFallback) {
                    Text(text = stringResource(coreUiR.string.okay))
                }
            },
        )
    }

    val allDecoderModesFailed = decoderRecoveryState.status == DecoderRecoveryStatus.FAILED
    val showPlayerError = allDecoderModesFailed ||
        (
            decoderRecoveryState.status == DecoderRecoveryStatus.NONE &&
                playbackError != null
            )
    if (showPlayerError) {
        val context = LocalContext.current
        val fallbackSummary = stringResource(
            id = if (allDecoderModesFailed) {
                coreUiR.string.no_supported_decoder
            } else {
                coreUiR.string.unknown_error
            },
        )
        val appVersion = remember(context) {
            runCatching {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    0,
                ).versionName
            }.getOrNull()
        }
        val formattedError = remember(
            playbackError,
            currentMediaUri,
            currentRequestHeaders,
            fallbackSummary,
            appVersion,
        ) {
            PlaybackErrorDiagnostics.format(
                error = playbackError,
                mediaUri = currentMediaUri,
                requestHeaders = currentRequestHeaders,
                fallbackMessage = fallbackSummary,
                appVersion = appVersion,
                androidVersion = "${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
                deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            )
        }
        val primaryMessage = when {
            allDecoderModesFailed -> fallbackSummary
            formattedError != null -> formattedError.summary
            else -> fallbackSummary
        }

        AlertDialog(
            onDismissRequest = {},
            title = { Text(text = stringResource(coreUiR.string.error_playing_video)) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(text = primaryMessage)
                    val hasTechnicalDetails =
                        formattedError != null && formattedError.technicalDetails.isNotBlank()
                    val showRetryAction = !allDecoderModesFailed && onRetryPlayback != null
                    if (hasTechnicalDetails) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 220.dp)
                                    .verticalScroll(rememberScrollState())
                                    .padding(10.dp),
                            ) {
                                SelectionContainer {
                                    Text(
                                        text = formattedError.technicalDetails,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    if (hasTechnicalDetails || showRetryAction) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (hasTechnicalDetails) {
                                TextButton(
                                    onClick = {
                                        copyErrorToClipboard(
                                            context = context,
                                            report = formattedError.clipboardReport,
                                        )
                                    },
                                ) {
                                    Text(text = stringResource(coreUiR.string.copy_error_details))
                                }
                            }
                            if (showRetryAction) {
                                TextButton(onClick = onRetryPlayback) {
                                    Text(
                                        text = stringResource(
                                            id = if (canRefreshPlaylist) {
                                                coreUiR.string.refresh_playlist
                                            } else {
                                                coreUiR.string.retry
                                            },
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (hasNextMediaItem) {
                    TextButton(onClick = onPlayNextVideo) {
                        Text(text = stringResource(coreUiR.string.play_next_video))
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = onExit) { Text(text = stringResource(coreUiR.string.exit)) }
            },
        )
    }
}

private fun copyErrorToClipboard(context: Context, report: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(
        ClipData.newPlainText(
            "Next Player error",
            report,
        ),
    )
    Toast.makeText(
        context,
        coreUiR.string.copied_error_details,
        Toast.LENGTH_SHORT,
    ).show()
}
