package dev.anilbeesetti.nextplayer.feature.player.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import dev.anilbeesetti.nextplayer.core.common.Utils
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import dev.anilbeesetti.nextplayer.feature.player.model.ActiveHdrFormat
import dev.anilbeesetti.nextplayer.feature.player.model.ActiveStreamInfo
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [36],
    qualifiers = "w412dp-h900dp-port",
)
class DecoderSelectorViewTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun displaysLiveStreamBadgesBesideSelectDecodersAndUpdatesDynamically() {
        var streamInfo by mutableStateOf(
            ActiveStreamInfo(
                hdrFormat = ActiveHdrFormat.HDR10_PLUS,
                codecName = "HEVC",
                bitrateBps = 18_500_000L,
            ),
        )

        composeRule.setContent {
            NextPlayerTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    DecoderSelectorView(
                        show = true,
                        videoMode = DecoderMode.HARDWARE,
                        audioMode = DecoderMode.HARDWARE,
                        activeStreamInfo = streamInfo,
                        onVideoModeSelected = {},
                        onAudioModeSelected = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText(composeRule.activity.getString(R.string.select_decoders))
            .assertIsDisplayed()
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.hdr_format_hdr10_plus))
            .assertIsDisplayed()
        composeRule.onNodeWithText("HEVC").assertIsDisplayed()
        composeRule.onNodeWithText(Utils.formatBitrate(18_500_000L)!!).assertIsDisplayed()

        streamInfo = ActiveStreamInfo(
            hdrFormat = ActiveHdrFormat.SDR,
            codecName = "H.264",
            bitrateBps = 4_200_000L,
        )
        composeRule.waitForIdle()

        composeRule.onNodeWithText(composeRule.activity.getString(R.string.hdr_format_sdr))
            .assertIsDisplayed()
        composeRule.onNodeWithText("H.264").assertIsDisplayed()
        composeRule.onNodeWithText(Utils.formatBitrate(4_200_000L)!!).assertIsDisplayed()

        streamInfo = ActiveStreamInfo()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("H.264").assertDoesNotExist()
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.hdr_format_sdr))
            .assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun keepsAllThreeBadgesOnSameRowBesideSelectDecodersInLandscape() {
        val formattedBitrate = Utils.formatBitrate(2_500_000L)!!
        composeRule.setContent {
            NextPlayerTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    DecoderSelectorView(
                        show = true,
                        videoMode = DecoderMode.HARDWARE,
                        audioMode = DecoderMode.HARDWARE,
                        activeStreamInfo = ActiveStreamInfo(
                            hdrFormat = ActiveHdrFormat.SDR,
                            codecName = "H.264",
                            bitrateBps = 2_500_000L,
                        ),
                        onVideoModeSelected = {},
                        onAudioModeSelected = {},
                    )
                }
            }
        }

        val titleNode = composeRule.onNodeWithText(
            composeRule.activity.getString(R.string.select_decoders),
        ).assertIsDisplayed()
        val sdrNode = composeRule.onNodeWithText(
            composeRule.activity.getString(R.string.hdr_format_sdr),
        ).assertIsDisplayed()
        val codecNode = composeRule.onNodeWithText("H.264").assertIsDisplayed()
        val bitrateNode = composeRule.onNodeWithText(formattedBitrate).assertIsDisplayed()

        val titleBounds = titleNode.fetchSemanticsNode().boundsInRoot
        val sdrBounds = sdrNode.fetchSemanticsNode().boundsInRoot
        val codecBounds = codecNode.fetchSemanticsNode().boundsInRoot
        val bitrateBounds = bitrateNode.fetchSemanticsNode().boundsInRoot

        assertTrue(sdrBounds.center.y in titleBounds.top..titleBounds.bottom)
        assertTrue(codecBounds.center.y in titleBounds.top..titleBounds.bottom)
        assertTrue(bitrateBounds.center.y in titleBounds.top..titleBounds.bottom)
        assertTrue(bitrateBounds.left >= codecBounds.right)
    }
}
