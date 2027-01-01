package dev.anilbeesetti.nextplayer.feature.player.ui

import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.SemanticsNodeInteractionCollection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import org.junit.Assert.assertEquals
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
class SubtitleSelectorViewTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun displaysSubtitleTrackNamesWithFormatAndAccessibilityBadges() {
        val subtitleUri = Uri.parse("content://subs/Movie.en.srt")
        val externalConfig = MediaItem.SubtitleConfiguration.Builder(subtitleUri)
            .setId("content://subs/Movie.en.srt")
            .setMimeType(MimeTypes.APPLICATION_SUBRIP)
            .setLanguage("en")
            .setLabel("Movie.en.srt")
            .build()

        val pgsSdhGroup = TrackGroup(
            "sub-0",
            Format.Builder()
                .setId("0")
                .setSampleMimeType(MimeTypes.APPLICATION_PGS)
                .setLanguage("en")
                .setLabel("English (SDH)")
                .setRoleFlags(C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND)
                .build(),
        )
        val assForcedGroup = TrackGroup(
            "sub-1",
            Format.Builder()
                .setId("1")
                .setSampleMimeType(MimeTypes.TEXT_SSA)
                .setLanguage("ja")
                .setLabel("Signs & Songs")
                .setSelectionFlags(C.SELECTION_FLAG_FORCED or C.SELECTION_FLAG_DEFAULT)
                .build(),
        )
        val externalSrtGroup = TrackGroup(
            "sub-2",
            Format.Builder()
                .setId("1:content://subs/Movie.en.srt")
                .setSampleMimeType(MimeTypes.APPLICATION_MEDIA3_CUES)
                .setCodecs(MimeTypes.APPLICATION_SUBRIP)
                .setLanguage("en")
                .setLabel("Movie.en.srt")
                .build(),
        )

        val tracks = Tracks(
            listOf(
                Tracks.Group(
                    pgsSdhGroup,
                    false,
                    intArrayOf(C.FORMAT_HANDLED),
                    booleanArrayOf(true),
                ),
                Tracks.Group(
                    assForcedGroup,
                    false,
                    intArrayOf(C.FORMAT_HANDLED),
                    booleanArrayOf(false),
                ),
                Tracks.Group(
                    externalSrtGroup,
                    false,
                    intArrayOf(C.FORMAT_HANDLED),
                    booleanArrayOf(false),
                ),
            ),
        )
        val player = composeRule.runOnIdle {
            FakeSubtitlePlayer(
                tracks = tracks,
                externalSubtitles = listOf(externalConfig),
            )
        }
        var dismissCount = 0

        try {
            composeRule.setContent {
                NextPlayerTheme {
                    Box(modifier = Modifier.fillMaxSize()) {
                        SubtitleSelectorView(
                            show = true,
                            player = player,
                            onSelectSubtitleClick = {},
                            onDismiss = { dismissCount++ },
                        )
                    }
                }
            }

            composeRule.onNodeWithText(text = "English").assertIsDisplayed().assertIsSelected()
            composeRule.onNodeWithText(text = "SDH").assertIsDisplayed()
            composeRule.onNodeWithText(text = "PGS").assertIsDisplayed()

            composeRule.onNodeWithText(text = "Signs & Songs - Japanese").assertIsDisplayed()
            composeRule.onNodeWithText(text = "Forced").assertIsDisplayed()
            composeRule.onNodeWithText(text = "ASS").assertIsDisplayed()
            composeRule.onNodeWithText(text = "Default").assertIsDisplayed()

            composeRule.onNodeWithText(text = "Movie.en.srt - English")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithText(text = "SRT").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText(text = "External").performScrollTo().assertIsDisplayed()
            composeRule.onAllNodesWithText(text = "English (SDH)").assertEqualsCount(expected = 0)

            composeRule.onNodeWithText(text = "Signs & Songs - Japanese").performClick()
            composeRule.runOnIdle {
                assertEquals(
                    1,
                    dismissCount,
                )
                assertEquals(
                    setOf(assForcedGroup),
                    player.trackSelectionParameters.overrides.keys,
                )
            }
        } finally {
            composeRule.runOnIdle { player.release() }
        }
    }

    private fun SemanticsNodeInteractionCollection.assertEqualsCount(expected: Int) {
        assertEquals(
            expected,
            fetchSemanticsNodes().size,
        )
    }

    private class FakeSubtitlePlayer(
        private val tracks: Tracks,
        externalSubtitles: List<MediaItem.SubtitleConfiguration>,
    ) : SimpleBasePlayer(Looper.getMainLooper()) {
        private val mediaItem = MediaItem.Builder()
            .setMediaId("subtitle-test")
            .setUri("file:///movie.mkv")
            .setSubtitleConfigurations(externalSubtitles)
            .build()

        private var selectionParameters = TrackSelectionParameters.DEFAULT
        private var currentTracks = tracks

        override fun getState(): State = State.Builder()
            .setAvailableCommands(
                Player.Commands.Builder()
                    .addAll(
                        Player.COMMAND_GET_TIMELINE,
                        Player.COMMAND_GET_TRACKS,
                        Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                        Player.COMMAND_SET_TRACK_SELECTION_PARAMETERS,
                    )
                    .build(),
            )
            .setPlaylist(
                listOf(
                    MediaItemData.Builder("subtitle-test")
                        .setMediaItem(mediaItem)
                        .setDurationUs(60_000_000L)
                        .setTracks(currentTracks)
                        .build(),
                ),
            )
            .setTrackSelectionParameters(selectionParameters)
            .setPlaybackState(Player.STATE_READY)
            .build()

        override fun handleSetTrackSelectionParameters(
            trackSelectionParameters: TrackSelectionParameters,
        ): ListenableFuture<*> {
            selectionParameters = trackSelectionParameters
            val selectedGroup = trackSelectionParameters.overrides.values
                .firstOrNull(TrackSelectionOverride::mediaTrackGroup)
            currentTracks = Tracks(
                currentTracks.groups.map { group ->
                    val isSelected = selectedGroup == group.mediaTrackGroup
                    Tracks.Group(
                        group.mediaTrackGroup,
                        group.isAdaptiveSupported,
                        IntArray(group.length) { C.FORMAT_HANDLED },
                        BooleanArray(group.length) { isSelected },
                    )
                },
            )
            invalidateState()
            return Futures.immediateVoidFuture()
        }
    }
}
