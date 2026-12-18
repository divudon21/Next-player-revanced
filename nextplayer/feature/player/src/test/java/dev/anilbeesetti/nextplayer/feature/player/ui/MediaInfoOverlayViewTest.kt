package dev.anilbeesetti.nextplayer.feature.player.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.media3.common.util.UnstableApi
import dev.anilbeesetti.nextplayer.core.model.AudioStreamInfo
import dev.anilbeesetti.nextplayer.core.model.MediaInfo
import dev.anilbeesetti.nextplayer.core.model.SubtitleStreamInfo
import dev.anilbeesetti.nextplayer.core.model.Video
import dev.anilbeesetti.nextplayer.core.model.VideoStreamInfo
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import dev.anilbeesetti.nextplayer.feature.player.model.ActiveHdrFormat
import dev.anilbeesetti.nextplayer.feature.player.model.ActiveStreamInfo
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode
import dev.anilbeesetti.nextplayer.feature.player.ui.preview.rememberPreviewPlayer
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MediaInfoOverlayViewTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    @Config(qualifiers = "w800dp-h400dp-land")
    fun displaysFileVideoAudioAndSubtitleMetadataSections() {
        val loadedMediaInfo = MediaInfo(
            video = Video(
                id = 1L,
                path = "/Movies/example.mp4",
                parentPath = "/Movies",
                duration = 3_600_000L,
                uriString = "content://media/1",
                nameWithExtension = "example.mp4",
                width = 1920,
                height = 1080,
                size = 524_288_000L,
                format = "MPEG-4",
            ),
            videoStream = VideoStreamInfo(
                index = 0,
                title = "Main Video",
                codecName = "h264",
                language = "en",
                disposition = 0,
                bitRate = 4_500_000L,
                frameRate = 24.0,
                frameWidth = 1920,
                frameHeight = 1080,
            ),
            audioStreams = listOf(
                AudioStreamInfo(
                    index = 1,
                    title = "English Stereo",
                    codecName = "aac",
                    language = "en",
                    disposition = 0,
                    bitRate = 192_000L,
                    sampleFormat = "fltp",
                    sampleRate = 48_000,
                    channels = 2,
                    channelLayout = "stereo",
                ),
            ),
            subtitleStreams = listOf(
                SubtitleStreamInfo(
                    index = 2,
                    title = "English CC",
                    codecName = "subrip",
                    language = "en",
                    disposition = 0,
                ),
            ),
        )

        composeRule.setContent {
            NextPlayerTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    MediaInfoOverlayView(
                        show = true,
                        player = rememberPreviewPlayer(),
                        activeStreamInfo = ActiveStreamInfo(
                            hdrFormat = ActiveHdrFormat.SDR,
                            codecName = "H.264",
                            bitrateBps = 4_500_000L,
                        ),
                        videoDecoderMode = DecoderMode.HW_PLUS,
                        loadedMediaInfo = loadedMediaInfo,
                    )
                }
            }
        }

        composeRule.onNodeWithText(
            composeRule.activity.getString(R.string.media_info),
        ).assertIsDisplayed()
        composeRule.onNodeWithText("example.mp4").assertIsDisplayed()
        composeRule.onNodeWithText("1920 x 1080").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("H.264").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("SDR").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("24 fps").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("English Stereo").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("English CC").performScrollTo().assertIsDisplayed()
    }
}
