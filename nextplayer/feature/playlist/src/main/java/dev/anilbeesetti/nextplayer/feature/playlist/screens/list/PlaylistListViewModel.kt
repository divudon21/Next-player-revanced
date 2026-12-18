package dev.anilbeesetti.nextplayer.feature.playlist.screens.list

import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.viewModelScope
import dev.anilbeesetti.nextplayer.core.common.service.system.SystemService
import dev.anilbeesetti.nextplayer.core.data.playlist.M3UDocumentPermissionManager
import dev.anilbeesetti.nextplayer.core.data.playlist.M3UParser
import dev.anilbeesetti.nextplayer.core.data.playlist.PersistedM3UGrant
import dev.anilbeesetti.nextplayer.core.data.repository.PlaylistRepository
import dev.anilbeesetti.nextplayer.core.media.sync.MediaSynchronizer
import dev.anilbeesetti.nextplayer.core.model.M3UPlaylist
import dev.anilbeesetti.nextplayer.core.model.PlaylistSummary
import dev.anilbeesetti.nextplayer.core.model.PlaylistType
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.base.ActionState
import dev.anilbeesetti.nextplayer.core.ui.base.DataState
import dev.anilbeesetti.nextplayer.core.ui.base.MviViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel

@KoinViewModel
class PlaylistListViewModel(
    private val playlistRepository: PlaylistRepository,
    private val m3uParser: M3UParser,
    private val documentPermissionManager: M3UDocumentPermissionManager,
    private val mediaSynchronizer: MediaSynchronizer,
    private val systemService: SystemService,
    @InjectedParam internal var output: Output,
) : MviViewModel<PlaylistListUiState, PlaylistUiAction>() {

    data class Output(val openPlaylist: (Long) -> Unit, val openSettings: () -> Unit)

    private var linkedCreationJob: Job? = null
    private var reorderJob: Job? = null

    private val stateInternal = MutableStateFlow(value = PlaylistListUiState())
    override val state: StateFlow<PlaylistListUiState> = stateInternal.asStateFlow()

    init {
        viewModelScope.launch {
            playlistRepository.observePlaylists().collect { playlists ->
                stateInternal.update { currentState ->
                    currentState.copy(
                        playlistsDataState = DataState.Success(value = playlists),
                        isReordering = currentState.isReordering && playlists.size > 1,
                    )
                }
            }
        }
    }

    override fun onAction(action: PlaylistUiAction) {
        when (action) {
            is PlaylistUiAction.Synchronize -> synchronize()

            is PlaylistUiAction.CreateM3UFile -> createM3UFile(action.uri)

            is PlaylistUiAction.OnSettingsClick -> output.openSettings()

            is PlaylistUiAction.OnPlaylistClick -> {
                if (!state.value.isReordering) {
                    output.openPlaylist(action.playlist.id)
                }
            }

            is PlaylistUiAction.EnterReorderMode -> enterReorderMode()

            is PlaylistUiAction.ExitReorderMode -> stateInternal.update {
                it.copy(isReordering = false)
            }

            is PlaylistUiAction.ReplaceOrder -> replaceOrder(
                orderedPlaylistIds = action.orderedPlaylistIds,
            )

            is PlaylistUiAction.ShowCreationChooser -> showCreationDialog(
                PlaylistCreationDialog.CHOOSER,
            )

            is PlaylistUiAction.ChooseLocalPlaylist -> showCreationDialog(
                PlaylistCreationDialog.LOCAL_NAME,
            )

            is PlaylistUiAction.ChooseM3UUrl -> showCreationDialog(PlaylistCreationDialog.M3U_URL)

            is PlaylistUiAction.DismissCreation -> {
                linkedCreationJob?.cancel()
                showCreationDialog(PlaylistCreationDialog.NONE)
            }

            is PlaylistUiAction.ShowRenameDialogFor -> stateInternal.update {
                it.copy(
                    showRenameDialogFor = action.playlist,
                    saveActionState = ActionState.Idle,
                )
            }

            is PlaylistUiAction.DismissRenameDialog -> {
                linkedCreationJob?.cancel()
                stateInternal.update {
                    it.copy(
                        showRenameDialogFor = null,
                        saveActionState = ActionState.Idle,
                    )
                }
            }

            is PlaylistUiAction.ShowDeleteDialogFor -> stateInternal.update {
                it.copy(
                    showDeleteDialogFor = action.playlist,
                    saveActionState = ActionState.Idle,
                )
            }

            is PlaylistUiAction.DismissDeleteDialog -> stateInternal.update {
                it.copy(
                    showDeleteDialogFor = null,
                    saveActionState = ActionState.Idle,
                )
            }

            is PlaylistUiAction.CreateLocal -> createLocal(action.name)

            is PlaylistUiAction.CreateM3UUrl -> createM3UUrl(
                url = action.url,
                name = action.name,
            )

            is PlaylistUiAction.Rename -> rename(
                action.playlistId,
                action.name,
            )

            is PlaylistUiAction.UpdateM3UUrl -> updateM3UUrl(
                playlistId = action.playlistId,
                name = action.name,
                url = action.url,
            )

            is PlaylistUiAction.Delete -> delete(action.playlistId)
        }
    }

    private fun enterReorderMode() {
        val playlistsCount =
            (state.value.playlistsDataState as? DataState.Success)?.value?.size ?: 0
        if (playlistsCount > 1) {
            stateInternal.update {
                it.copy(
                    isReordering = true,
                    creationDialog = PlaylistCreationDialog.NONE,
                    showRenameDialogFor = null,
                    showDeleteDialogFor = null,
                )
            }
        }
    }

    private fun replaceOrder(orderedPlaylistIds: List<Long>) {
        val previousJob = reorderJob
        reorderJob = viewModelScope.launch {
            previousJob?.join()
            try {
                playlistRepository.replacePlaylistsOrder(
                    orderedPlaylistIds = orderedPlaylistIds,
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                showToast(R.string.playlist_update_failed)
            }
        }
    }

    private fun synchronize() {
        mediaSynchronizer.startSync()
    }

    private fun createM3UFile(uri: Uri) {
        if (linkedCreationJob?.isActive == true) return
        linkedCreationJob = viewModelScope.launch {
            val grant = documentPermissionManager.acquire(uri = uri).getOrElse {
                showToast(R.string.m3u_file_permission_failed)
                return@launch
            }
            createM3U(
                type = PlaylistType.M3U_FILE,
                source = uri.toString(),
                grant = grant,
                showInlineError = false,
            ) { m3uParser.parseUri(uri = uri) }
        }
    }

    private fun showCreationDialog(dialog: PlaylistCreationDialog) {
        stateInternal.update {
            it.copy(
                creationDialog = dialog,
                saveActionState = ActionState.Idle,
            )
        }
    }

    private fun createLocal(name: String) {
        save {
            val playlistId = playlistRepository.create(name = name)
            stateInternal.update { it.copy(creationDialog = PlaylistCreationDialog.NONE) }
            output.openPlaylist(playlistId)
        }
    }

    private fun createM3UUrl(url: String, name: String? = null) {
        if (linkedCreationJob?.isActive == true) return
        val source = url.trim()
        val customName = name?.trim()?.takeIf(predicate = String::isNotEmpty)
        linkedCreationJob = viewModelScope.launch {
            createM3U(
                type = PlaylistType.M3U_URL,
                source = source,
                showInlineError = true,
            ) {
                m3uParser.parseUrl(url = source).map { playlist ->
                    if (customName != null) {
                        playlist.copy(playlistName = customName)
                    } else {
                        playlist
                    }
                }
            }
        }
    }

    private suspend fun createM3U(
        type: PlaylistType,
        source: String,
        grant: PersistedM3UGrant? = null,
        showInlineError: Boolean,
        parse: suspend () -> Result<M3UPlaylist>,
    ) {
        stateInternal.update { it.copy(saveActionState = ActionState.Running) }
        try {
            val playlist = parse().getOrThrow()
            val playlistId = playlistRepository.createM3U(
                type = type,
                source = source,
                playlist = playlist,
            )
            stateInternal.update {
                it.copy(
                    creationDialog = PlaylistCreationDialog.NONE,
                    saveActionState = ActionState.Success,
                )
            }
            output.openPlaylist(playlistId)
        } catch (cancellation: CancellationException) {
            grant?.let(block = documentPermissionManager::release)
            stateInternal.update { it.copy(saveActionState = ActionState.Idle) }
            throw cancellation
        } catch (error: Throwable) {
            grant?.let(block = documentPermissionManager::release)
            val message = error.message?.takeIf(predicate = String::isNotBlank)
                ?: systemService.getString(R.string.playlist_save_failed)
            if (showInlineError) {
                stateInternal.update {
                    it.copy(
                        saveActionState = ActionState.Failed(
                            value = Error(
                                message,
                                error,
                            ),
                        ),
                    )
                }
            } else {
                stateInternal.update {
                    it.copy(
                        creationDialog = PlaylistCreationDialog.NONE,
                        saveActionState = ActionState.Idle,
                    )
                }
                systemService.showToast(
                    text = message,
                    Toast.LENGTH_SHORT,
                )
            }
        }
    }

    private fun rename(playlistId: Long, name: String) {
        save {
            playlistRepository.rename(
                playlistId = playlistId,
                name = name,
            )
            stateInternal.update { it.copy(showRenameDialogFor = null) }
        }
    }

    private fun updateM3UUrl(playlistId: Long, name: String, url: String) {
        if (linkedCreationJob?.isActive == true || state.value.saveActionState.isRunning) return
        val cleanName = name.trim()
        val cleanSource = url.trim()
        linkedCreationJob = viewModelScope.launch {
            stateInternal.update { it.copy(saveActionState = ActionState.Running) }
            try {
                val summarySource = (state.value.playlistsDataState as? DataState.Success)
                    ?.value
                    ?.firstOrNull { it.id == playlistId }
                    ?.source
                val existingSource =
                    summarySource ?: playlistRepository.getPlaylist(playlistId = playlistId)?.source
                if (existingSource?.trim() == cleanSource) {
                    playlistRepository.rename(
                        playlistId = playlistId,
                        name = cleanName,
                    )
                } else {
                    val parsed = m3uParser.parseUrl(url = cleanSource).getOrThrow()
                    playlistRepository.updateM3UUrl(
                        playlistId = playlistId,
                        name = cleanName,
                        source = cleanSource,
                        items = parsed.items,
                    )
                }
                stateInternal.update {
                    it.copy(
                        showRenameDialogFor = null,
                        saveActionState = ActionState.Success,
                    )
                }
            } catch (cancellation: CancellationException) {
                stateInternal.update { it.copy(saveActionState = ActionState.Idle) }
                throw cancellation
            } catch (error: Throwable) {
                val message = error.message?.takeIf(predicate = String::isNotBlank)
                    ?: systemService.getString(R.string.playlist_save_failed)
                stateInternal.update {
                    it.copy(
                        saveActionState = ActionState.Failed(
                            value = Error(
                                message,
                                error,
                            ),
                        ),
                    )
                }
            }
        }
    }

    private fun delete(playlistId: Long) {
        viewModelScope.launch {
            try {
                val playlist = playlistRepository.getPlaylist(playlistId = playlistId)
                playlistRepository.delete(playlistId = playlistId)
                if (
                    playlist?.type == PlaylistType.M3U_FILE &&
                    playlistRepository.countFilePlaylistsBySource(playlist.source.orEmpty()) == 0
                ) {
                    playlist.source?.let(
                        block = Uri::parse,
                    )?.let(block = documentPermissionManager::release)
                }
                stateInternal.update { it.copy(showDeleteDialogFor = null) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                showToast(R.string.playlist_delete_failed)
            }
        }
    }

    private fun save(block: suspend () -> Unit) {
        if (state.value.saveActionState.isRunning) return
        viewModelScope.launch {
            stateInternal.update { it.copy(saveActionState = ActionState.Running) }
            try {
                block()
                stateInternal.update { it.copy(saveActionState = ActionState.Success) }
            } catch (cancellation: CancellationException) {
                stateInternal.update { it.copy(saveActionState = ActionState.Idle) }
                throw cancellation
            } catch (error: Throwable) {
                stateInternal.update {
                    it.copy(
                        saveActionState = ActionState.Failed(
                            value = Error(
                                systemService.getString(R.string.playlist_save_failed),
                                error,
                            ),
                        ),
                    )
                }
            }
        }
    }

    private fun showToast(messageRes: Int) {
        systemService.showToast(
            text = systemService.getString(stringResId = messageRes),
            duration = Toast.LENGTH_SHORT,
        )
    }
}

enum class PlaylistCreationDialog {
    NONE,
    CHOOSER,
    LOCAL_NAME,
    M3U_URL,
}

data class PlaylistListUiState(
    val playlistsDataState: DataState<List<PlaylistSummary>> = DataState.Loading,
    val saveActionState: ActionState = ActionState.Idle,
    val creationDialog: PlaylistCreationDialog = PlaylistCreationDialog.NONE,
    val showRenameDialogFor: PlaylistSummary? = null,
    val showDeleteDialogFor: PlaylistSummary? = null,
    val isReordering: Boolean = false,
)

sealed interface PlaylistUiAction {
    data object Synchronize : PlaylistUiAction
    data class CreateM3UFile(val uri: Uri) : PlaylistUiAction

    data object OnSettingsClick : PlaylistUiAction
    data class OnPlaylistClick(val playlist: PlaylistSummary) : PlaylistUiAction
    data object EnterReorderMode : PlaylistUiAction
    data object ExitReorderMode : PlaylistUiAction
    data class ReplaceOrder(val orderedPlaylistIds: List<Long>) : PlaylistUiAction
    data object ShowCreationChooser : PlaylistUiAction
    data object ChooseLocalPlaylist : PlaylistUiAction
    data object ChooseM3UUrl : PlaylistUiAction
    data object DismissCreation : PlaylistUiAction
    data class ShowRenameDialogFor(val playlist: PlaylistSummary) : PlaylistUiAction
    data object DismissRenameDialog : PlaylistUiAction
    data class ShowDeleteDialogFor(val playlist: PlaylistSummary) : PlaylistUiAction
    data object DismissDeleteDialog : PlaylistUiAction
    data class CreateLocal(val name: String) : PlaylistUiAction
    data class CreateM3UUrl(val url: String, val name: String? = null) : PlaylistUiAction
    data class Rename(val playlistId: Long, val name: String) : PlaylistUiAction
    data class UpdateM3UUrl(val playlistId: Long, val name: String, val url: String) :
        PlaylistUiAction
    data class Delete(val playlistId: Long) : PlaylistUiAction
}
