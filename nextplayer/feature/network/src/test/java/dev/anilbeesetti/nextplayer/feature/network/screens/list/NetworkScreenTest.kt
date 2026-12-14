package dev.anilbeesetti.nextplayer.feature.network.screens.list

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import dev.anilbeesetti.nextplayer.core.model.StreamManifestType
import dev.anilbeesetti.nextplayer.core.model.StreamUriParser
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [36],
    qualifiers = "w400dp-h1400dp-port",
)
class NetworkScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun streamFormatUsesSingleChoiceSegmentedButtonsLikeMediaViewMode() {
        val openedUris = mutableListOf<Uri>()

        composeRule.setContent {
            NextPlayerTheme {
                NetworkScreenContent(
                    state = NetworkUiState(isLoading = false),
                    onAction = { action ->
                        if (action is NetworkAction.OpenStream) {
                            openedUris += action.uri
                        }
                    },
                )
            }
        }

        val urlPlaceholder = composeRule.activity.getString(R.string.example_url)
        val headersAndDrm = composeRule.activity.getString(R.string.stream_options)
        val streamFormat = composeRule.activity.getString(R.string.stream_format)
        val autoLabel = composeRule.activity.getString(R.string.stream_format_auto)
        val dashLabel = composeRule.activity.getString(R.string.stream_format_dash)
        val hlsLabel = composeRule.activity.getString(R.string.stream_format_hls)
        val openStreamLabel = composeRule.activity.getString(R.string.open_network_stream)

        composeRule.onNodeWithText(text = urlPlaceholder).performTextInput(
            text = "https://cdn.example.com/live/manifest",
        )
        composeRule.onNodeWithText(text = headersAndDrm).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(text = streamFormat).assertIsDisplayed()

        val autoSegment = composeRule.onNode(matcher = isSelectable() and hasText(autoLabel))
        val dashSegment = composeRule.onNode(matcher = isSelectable() and hasText(dashLabel))
        val hlsSegment = composeRule.onNode(matcher = isSelectable() and hasText(hlsLabel))

        autoSegment.assertIsSelected()
        dashSegment.assertIsNotSelected()
        hlsSegment.assertIsNotSelected()

        dashSegment.performClick()
        composeRule.waitForIdle()

        autoSegment.assertIsNotSelected()
        dashSegment.assertIsSelected()
        hlsSegment.assertIsNotSelected()

        hlsSegment.performClick()
        composeRule.waitForIdle()

        autoSegment.assertIsNotSelected()
        dashSegment.assertIsNotSelected()
        hlsSegment.assertIsSelected()

        composeRule.onNodeWithText(text = openStreamLabel).performScrollTo().performClick()

        val parsed = StreamUriParser.parse(openedUris.single().toString())
        assertEquals(
            "https://cdn.example.com/live/manifest",
            parsed.streamUri,
        )
        assertEquals(
            StreamManifestType.HLS,
            parsed.manifestType,
        )
    }
}
