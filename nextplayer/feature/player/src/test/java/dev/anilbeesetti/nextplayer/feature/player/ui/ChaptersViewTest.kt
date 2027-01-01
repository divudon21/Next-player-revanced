package dev.anilbeesetti.nextplayer.feature.player.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Label
import androidx.media3.common.Metadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.Chapter
import androidx.media3.ui.compose.state.rememberProgressStateWithTickInterval
import dev.anilbeesetti.nextplayer.core.model.VideoContentScale
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import dev.anilbeesetti.nextplayer.feature.player.state.rememberChaptersState
import dev.anilbeesetti.nextplayer.feature.player.ui.controls.ControlsBottomView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [36],
    qualifiers = "w600dp-h800dp-port",
)
class ChaptersViewTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun displayTitleOrNullFallsBackForRawTimestampsAndKeepsRealTitles() {
        val rawTimestamps = listOf(
            0L to null,
            0L to "",
            0L to "   ",
            0L to "00:00:00.000",
            563_688L to "00:09:23.688",
            563_688L to "0:09:23.688",
            563_688L to "00:09:23,688",
            563_000L to "00:09:23",
            563_688L to "09:23.688",
            563_688L to "[00:09:23.688]",
            563_688L to "(00:09:23.688)",
            563_000L to "09:23",
        )
        rawTimestamps.forEach { (startMs, rawTitle) ->
            val chapter = Chapter.Builder()
                .setStartTimeMs(startMs)
                .apply {
                    if (rawTitle != null) {
                        setTitle(
                            Label(
                                null,
                                rawTitle,
                            ),
                        )
                    }
                }
                .build()
            assertNull(
                "Expected timestamp fallback for '$rawTitle'",
                chapter.displayTitleOrNull(),
            )
        }

        val realTitles = listOf(
            0L to "Prologue",
            330_000L to "11:11",
            563_000L to "00:09:23.688 - Climactic Scene",
            900_000L to "1999",
        )
        realTitles.forEach { (startMs, rawTitle) ->
            val chapter = Chapter.Builder()
                .setStartTimeMs(startMs)
                .setTitle(
                    Label(
                        null,
                        rawTitle,
                    ),
                )
                .build()
            assertEquals(
                rawTitle,
                chapter.displayTitleOrNull(),
            )
        }
    }

    @Test
    fun chaptersViewShowsFallbackChapterNumbersForTimestampTitlesAndKeepsNames() {
        val chapters = listOf(
            Chapter.Builder()
                .setStartTimeMs(0L)
                .setTitle(
                    Label(
                        null,
                        "00:00:00.000",
                    ),
                )
                .build(),
            Chapter.Builder()
                .setStartTimeMs(563_688L)
                .setTitle(
                    Label(
                        null,
                        "00:09:23.688",
                    ),
                )
                .build(),
            Chapter.Builder()
                .setStartTimeMs(900_000L)
                .setTitle(
                    Label(
                        null,
                        "Finale",
                    ),
                )
                .build(),
        )
        var selected: Chapter? = null

        composeRule.setContent {
            NextPlayerTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    ChaptersView(
                        show = true,
                        chapters = chapters,
                        currentChapterIndex = 1,
                        onChapterSelected = { selected = it },
                    )
                }
            }
        }

        composeRule.onNodeWithText(text = "Chapter 1").assertIsDisplayed()
        composeRule.onNodeWithText(text = "00:00").assertIsDisplayed()
        composeRule.onNodeWithText(text = "Chapter 2").assertIsDisplayed()
        composeRule.onNodeWithText(text = "09:23").assertIsDisplayed()
        composeRule.onNodeWithText(text = "Finale").assertIsDisplayed()
        composeRule.onAllNodesWithText(text = "00:09:23.688").assertCountEquals(0)
        composeRule.onAllNodesWithText(text = "00:00:00.000").assertCountEquals(0)

        composeRule.onNodeWithText(text = "Chapter 2").performClick()
        assertEquals(
            chapters[1],
            selected,
        )
    }

    @Test
    fun controlsBottomViewChapterPillUsesChapterNumberFallbackForTimestampTitle() {
        val chapters = listOf(
            Chapter.Builder()
                .setStartTimeMs(0L)
                .setTitle(
                    Label(
                        null,
                        "00:00:00.000",
                    ),
                )
                .build(),
            Chapter.Builder()
                .setStartTimeMs(563_688L)
                .setTitle(
                    Label(
                        null,
                        "00:09:23.688",
                    ),
                )
                .build(),
        )
        val player = composeRule.runOnIdle { TestChapterPlayer(chapters = chapters) }

        try {
            composeRule.setContent {
                NextPlayerTheme {
                    val progress = rememberProgressStateWithTickInterval(player = player)
                    var showRemaining by remember { mutableStateOf(value = false) }
                    ControlsBottomView(
                        player = player,
                        progressState = progress,
                        chaptersState = rememberChaptersState(
                            player = player,
                            progressState = progress,
                        ),
                        controlsAlignment = Alignment.Start,
                        videoContentScale = VideoContentScale.BEST_FIT,
                        isPipSupported = true,
                        showRemainingTime = showRemaining,
                        onToggleTimeDisplay = { showRemaining = !showRemaining },
                        onChaptersClick = {},
                        onVideoContentScaleClick = {},
                        onVideoContentScaleLongClick = {},
                        onLockControlsClick = {},
                        onPictureInPictureClick = {},
                        onPlaybackSpeedClick = {},
                        onPlayInBackgroundClick = {},
                        onSeek = {},
                        onSeekEnd = {},
                    )
                }
            }

            composeRule.onNodeWithText(text = "Chapter 2").assertIsDisplayed()
            composeRule.onAllNodesWithText(text = "00:09:23.688").assertCountEquals(0)
        } finally {
            composeRule.runOnIdle { player.release() }
        }
    }

    private class TestChapterPlayer(chapters: List<Chapter>) :
        SimpleBasePlayer(Looper.getMainLooper()) {
        private val tracks = Tracks(
            listOf(
                Tracks.Group(
                    TrackGroup(
                        Format.Builder()
                            .setSampleMimeType(MimeTypes.VIDEO_H264)
                            .setMetadata(Metadata(chapters))
                            .build(),
                    ),
                    false,
                    intArrayOf(C.FORMAT_HANDLED),
                    booleanArrayOf(true),
                ),
            ),
        )

        private val playerState = State.Builder()
            .setAvailableCommands(
                Player.Commands.Builder()
                    .addAll(
                        Player.COMMAND_GET_TIMELINE,
                        Player.COMMAND_GET_TRACKS,
                        Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                    )
                    .build(),
            )
            .setPlaylist(
                listOf(
                    MediaItemData.Builder("chapters")
                        .setDurationUs(1_800_000_000L)
                        .setTracks(tracks)
                        .build(),
                ),
            )
            .setContentPositionMs(600_000L)
            .setPlaybackState(Player.STATE_READY)
            .build()

        override fun getState(): State = playerState
    }
}
