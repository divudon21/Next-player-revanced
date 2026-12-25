package dev.anilbeesetti.nextplayer.feature.player.state

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.listen
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import dev.anilbeesetti.nextplayer.feature.player.extensions.copy
import dev.anilbeesetti.nextplayer.feature.player.service.getAudioDelayMilliseconds
import dev.anilbeesetti.nextplayer.feature.player.service.setAudioDelayMilliseconds
import io.github.anilbeesetti.nextlib.media3ext.renderer.AudioDelayAudioProcessor
import io.github.anilbeesetti.nextlib.media3ext.renderer.audioDelayMilliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@UnstableApi
@Composable
fun rememberAudioOptionsState(
    player: Player,
    onEvent: (AudioOptionsEvent) -> Unit = {},
): AudioOptionsState {
    val scope = rememberCoroutineScope()
    val audioOptionsState = remember {
        AudioOptionsState(
            player = player,
            scope = scope,
            onEvent = onEvent,
        )
    }
    LaunchedEffect(key1 = player) { audioOptionsState.observe() }
    return audioOptionsState
}

@Stable
@UnstableApi
class AudioOptionsState(
    val player: Player,
    val scope: CoroutineScope,
    val onEvent: (AudioOptionsEvent) -> Unit = {},
) {

    var delayMilliseconds: Long by mutableLongStateOf(value = 0L)
        private set

    private var setRequestGeneration = 0L
    private var inFlightSetCount = 0

    fun setDelay(delayMillis: Long) {
        val clamped = delayMillis.coerceIn(
            -AudioDelayAudioProcessor.MAX_DELAY_MS,
            AudioDelayAudioProcessor.MAX_DELAY_MS,
        )
        val generation = ++setRequestGeneration
        delayMilliseconds = clamped
        inFlightSetCount++
        scope.launch {
            try {
                when (player) {
                    is MediaController -> player.setAudioDelayMilliseconds(delayMillis = clamped)
                    is ExoPlayer -> player.audioDelayMilliseconds = clamped
                    else -> return@launch
                }
                if (generation == setRequestGeneration) {
                    updateAudioDelayMilliseconds()
                    updateDelayMetadataAndSendEvent()
                }
            } finally {
                inFlightSetCount--
            }
        }
    }

    suspend fun observe() {
        if (inFlightSetCount == 0) {
            updateAudioDelayMilliseconds()
        }
        player.listen { events ->
            if (events.containsAny(
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_TRACKS_CHANGED,
                ) && inFlightSetCount == 0
            ) {
                scope.launch {
                    if (inFlightSetCount == 0) {
                        updateAudioDelayMilliseconds()
                    }
                }
            }
        }
    }

    private suspend fun updateAudioDelayMilliseconds() {
        delayMilliseconds = when (player) {
            is MediaController -> player.getAudioDelayMilliseconds()
            is ExoPlayer -> player.audioDelayMilliseconds
            else -> return
        }
    }

    private fun updateDelayMetadataAndSendEvent(delay: Long = this.delayMilliseconds) {
        val currentMediaItem = player.currentMediaItem ?: return
        player.replaceMediaItem(
            player.currentMediaItemIndex,
            currentMediaItem.copy(audioDelayMilliseconds = delay),
        )
        onEvent(
            AudioOptionsEvent.DelayChanged(
                mediaItem = currentMediaItem,
                delay = delay,
            ),
        )
    }
}

sealed interface AudioOptionsEvent {
    data class DelayChanged(val mediaItem: MediaItem, val delay: Long) : AudioOptionsEvent
}
