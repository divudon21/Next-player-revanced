package dev.anilbeesetti.nextplayer.feature.player.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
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
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [36],
    qualifiers = "w600dp-h800dp-port",
)
class VideoQualitySelectorViewTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun displaysAutoNoneAndRealQualitiesAndSwitchesSelections() {
        val f1080 = Format.Builder()
            .setId("1080")
            .setSampleMimeType(MimeTypes.VIDEO_H264)
            .setWidth(1920)
            .setHeight(1080)
            .setPeakBitrate(5_000_000)
            .build()
        val f720 = Format.Builder()
            .setId("720")
            .setSampleMimeType(MimeTypes.VIDEO_H264)
            .setWidth(1280)
            .setHeight(720)
            .setPeakBitrate(2_500_000)
            .build()
        val videoGroup = TrackGroup(
            "video-0",
            f1080,
            f720,
        )
        val tracks = Tracks(
            listOf(
                Tracks.Group(
                    videoGroup,
                    true,
                    intArrayOf(
                        C.FORMAT_HANDLED,
                        C.FORMAT_HANDLED,
                    ),
                    booleanArrayOf(
                        true,
                        false,
                    ),
                ),
            ),
        )
        val player = composeRule.runOnIdle { FakeVideoQualityPlayer(tracks = tracks) }
        var dismissCount = 0

        try {
            composeRule.setContent {
                NextPlayerTheme {
                    Box(modifier = Modifier.fillMaxSize()) {
                        VideoQualitySelectorView(
                            show = true,
                            player = player,
                            onDismiss = { dismissCount++ },
                        )
                    }
                }
            }

            val autoLabel = composeRule.activity.getString(R.string.auto)
            val noneLabel = composeRule.activity.getString(R.string.none)
            val label1080 = "1920 x 1080, 5.00 Mbps"
            val label720 = "1280 x 720, 2.50 Mbps"

            composeRule.onNodeWithText(autoLabel)
                .performScrollTo()
                .assertIsDisplayed()
                .assertIsSelected()
            composeRule.onNodeWithText(label1080)
                .performScrollTo()
                .assertIsDisplayed()
                .assertIsNotSelected()
            composeRule.onNodeWithText(label720)
                .performScrollTo()
                .assertIsDisplayed()
                .assertIsNotSelected()
            composeRule.onNodeWithText(noneLabel)
                .performScrollTo()
                .assertIsDisplayed()
                .assertIsNotSelected()

            composeRule.onNodeWithText(label720).performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText(label720).assertIsSelected()
            composeRule.onNodeWithText(autoLabel).assertIsNotSelected()
            composeRule.runOnIdle {
                assertEquals(
                    1,
                    dismissCount,
                )
                assertEquals(
                    TrackSelectionOverride(
                        videoGroup,
                        1,
                    ),
                    player.trackSelectionParameters.overrides[videoGroup],
                )
            }

            composeRule.onNodeWithText(noneLabel).performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText(noneLabel).assertIsSelected()
            composeRule.onNodeWithText(label720).assertIsNotSelected()
            composeRule.runOnIdle {
                assertEquals(
                    2,
                    dismissCount,
                )
                assertTrue(
                    player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO),
                )
            }

            composeRule.onNodeWithText(autoLabel).performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText(autoLabel).assertIsSelected()
            composeRule.onNodeWithText(noneLabel).assertIsNotSelected()
            composeRule.runOnIdle {
                assertEquals(
                    3,
                    dismissCount,
                )
                assertFalse(
                    player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO),
                )
                assertTrue(
                    player.trackSelectionParameters.overrides.values.none {
                        it.type == C.TRACK_TYPE_VIDEO
                    },
                )
            }
        } finally {
            composeRule.runOnIdle { player.release() }
        }
    }

    private class FakeVideoQualityPlayer(tracks: Tracks) :
        SimpleBasePlayer(Looper.getMainLooper()) {
        private var currentState = State.Builder()
            .setAvailableCommands(
                Player.Commands.Builder()
                    .addAll(
                        Player.COMMAND_GET_TIMELINE,
                        Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                        Player.COMMAND_GET_TRACKS,
                        Player.COMMAND_SET_TRACK_SELECTION_PARAMETERS,
                    )
                    .build(),
            )
            .setPlaylist(
                listOf(
                    MediaItemData.Builder("stream")
                        .setMediaItem(
                            MediaItem.Builder()
                                .setMediaId("stream")
                                .setUri("https://example.com/master.m3u8")
                                .build(),
                        )
                        .setTracks(tracks)
                        .build(),
                ),
            )
            .setPlaybackState(Player.STATE_READY)
            .build()

        override fun getState(): State = currentState

        override fun handleSetTrackSelectionParameters(
            trackSelectionParameters: TrackSelectionParameters,
        ): ListenableFuture<*> {
            currentState = currentState.buildUpon()
                .setTrackSelectionParameters(trackSelectionParameters)
                .build()
            return Futures.immediateVoidFuture()
        }
    }
}
