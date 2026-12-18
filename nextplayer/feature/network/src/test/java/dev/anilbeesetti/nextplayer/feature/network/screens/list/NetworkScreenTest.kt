package dev.anilbeesetti.nextplayer.feature.network.screens.list

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.core.model.StreamDrmScheme
import dev.anilbeesetti.nextplayer.core.model.StreamManifestType
import dev.anilbeesetti.nextplayer.core.model.StreamUriParser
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
    qualifiers = "w400dp-h1400dp-port",
)
class NetworkScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun streamFormatAndDrmSchemeUseSegmentedButtonsAndEnterUrlPromptIsRemoved() {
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

        val enterUrlPrompt = composeRule.activity.getString(R.string.enter_a_network_url)
        val urlPlaceholder = composeRule.activity.getString(R.string.example_url)
        val headersAndDrm = composeRule.activity.getString(R.string.stream_options)
        val streamFormat = composeRule.activity.getString(R.string.stream_format)
        val drmScheme = composeRule.activity.getString(R.string.stream_drm_scheme)
        val autoLabel = composeRule.activity.getString(R.string.stream_format_auto)
        val dashLabel = composeRule.activity.getString(R.string.stream_format_dash)
        val hlsLabel = composeRule.activity.getString(R.string.stream_format_hls)
        val widevineLabel = composeRule.activity.getString(R.string.stream_drm_widevine)
        val clearKeyLabel = composeRule.activity.getString(R.string.stream_drm_clearkey)
        val playReadyLabel = composeRule.activity.getString(R.string.stream_drm_playready)
        val openStreamLabel = composeRule.activity.getString(R.string.open_network_stream)

        composeRule.onNodeWithText(text = enterUrlPrompt).assertDoesNotExist()
        composeRule.onNodeWithText(text = urlPlaceholder).performTextInput(
            text = "https://cdn.example.com/live/manifest",
        )
        composeRule.onNodeWithText(text = headersAndDrm).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(text = streamFormat).assertIsDisplayed()
        composeRule.onNodeWithText(text = drmScheme).assertIsDisplayed()

        val autoSegments = composeRule.onAllNodes(matcher = isSelectable() and hasText(autoLabel))
        autoSegments.assertCountEquals(2)
        val formatAuto = autoSegments[0]
        val drmAuto = autoSegments[1]

        val dashSegment = composeRule.onNode(matcher = isSelectable() and hasText(dashLabel))
        val hlsSegment = composeRule.onNode(matcher = isSelectable() and hasText(hlsLabel))
        val widevineSegment =
            composeRule.onNode(matcher = isSelectable() and hasText(widevineLabel))
        val clearKeySegment =
            composeRule.onNode(matcher = isSelectable() and hasText(clearKeyLabel))
        val playReadySegment =
            composeRule.onNode(matcher = isSelectable() and hasText(playReadyLabel))

        formatAuto.assertIsSelected()
        dashSegment.assertIsNotSelected()
        hlsSegment.assertIsNotSelected()

        dashSegment.performClick()
        composeRule.waitForIdle()

        formatAuto.assertIsNotSelected()
        dashSegment.assertIsSelected()
        hlsSegment.assertIsNotSelected()

        hlsSegment.performClick()
        composeRule.waitForIdle()

        formatAuto.assertIsNotSelected()
        dashSegment.assertIsNotSelected()
        hlsSegment.assertIsSelected()

        drmAuto.assertIsSelected()
        widevineSegment.assertIsNotSelected()
        clearKeySegment.assertIsNotSelected()
        playReadySegment.assertIsNotSelected()

        widevineSegment.performClick()
        composeRule.waitForIdle()

        drmAuto.assertIsNotSelected()
        widevineSegment.assertIsSelected()
        clearKeySegment.assertIsNotSelected()
        playReadySegment.assertIsNotSelected()

        clearKeySegment.performClick()
        composeRule.waitForIdle()

        clearKeySegment.assertIsSelected()
        widevineSegment.assertIsNotSelected()

        playReadySegment.performClick()
        composeRule.waitForIdle()

        playReadySegment.assertIsSelected()
        clearKeySegment.assertIsNotSelected()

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
        assertEquals(
            StreamDrmScheme.PLAYREADY,
            parsed.drmScheme,
        )
    }

    @Test
    fun drmSchemeSegmentsFitWithoutTruncationOnCompactPhoneWidth() {
        composeRule.setContent {
            NextPlayerTheme {
                Box(modifier = Modifier.requiredWidth(340.dp)) {
                    NetworkScreenContent(
                        state = NetworkUiState(isLoading = false),
                        onAction = {},
                    )
                }
            }
        }

        val headersAndDrm = composeRule.activity.getString(R.string.stream_options)
        val autoLabel = composeRule.activity.getString(R.string.stream_format_auto)
        val widevineLabel = composeRule.activity.getString(R.string.stream_drm_widevine)
        val clearKeyLabel = composeRule.activity.getString(R.string.stream_drm_clearkey)
        val playReadyLabel = composeRule.activity.getString(R.string.stream_drm_playready)

        composeRule.onNodeWithText(text = headersAndDrm).performClick()
        composeRule.waitForIdle()

        val drmAuto = composeRule.onAllNodes(matcher = isSelectable() and hasText(autoLabel))[1]
        val widevineSegment =
            composeRule.onNode(matcher = isSelectable() and hasText(widevineLabel))
        val clearKeySegment =
            composeRule.onNode(matcher = isSelectable() and hasText(clearKeyLabel))
        val playReadySegment =
            composeRule.onNode(matcher = isSelectable() and hasText(playReadyLabel))

        val errors = listOf(
            autoLabel to drmAuto,
            widevineLabel to widevineSegment,
            clearKeyLabel to clearKeySegment,
            playReadyLabel to playReadySegment,
        ).mapNotNull { (expectedLabel, node) ->
            collectSingleLineOverflowError(
                node = node,
                expectedLabel = expectedLabel,
            )
        }
        assertFalse(
            errors.joinToString(separator = "\n"),
            errors.isNotEmpty(),
        )

        val autoBounds = drmAuto.fetchSemanticsNode().boundsInRoot
        val widevineBounds = widevineSegment.fetchSemanticsNode().boundsInRoot
        val clearKeyBounds = clearKeySegment.fetchSemanticsNode().boundsInRoot
        val playReadyBounds = playReadySegment.fetchSemanticsNode().boundsInRoot

        assertEquals(
            autoBounds.height,
            playReadyBounds.height,
            0.5f,
        )
        assertTrue(widevineBounds.width > autoBounds.width)
        assertTrue(clearKeyBounds.width > autoBounds.width)
        assertTrue(playReadyBounds.width > widevineBounds.width)
        assertTrue(widevineBounds.left >= autoBounds.left)
        assertTrue(clearKeyBounds.left >= widevineBounds.left)
        assertTrue(playReadyBounds.left >= clearKeyBounds.left)
    }

    private fun collectSingleLineOverflowError(
        node: SemanticsNodeInteraction,
        expectedLabel: String,
    ): String? {
        node.assertIsDisplayed()
        val nodeSize = node.fetchSemanticsNode().size
        val results = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        val layout = results.single()
        assertEquals(
            expectedLabel,
            layout.layoutInput.text.text,
        )
        assertEquals(
            1,
            layout.lineCount,
        )
        return if (layout.hasVisualOverflow) {
            "$expectedLabel overflowed: nodeSize=$nodeSize, layoutSize=${layout.size}, " +
                "mp=${layout.multiParagraph.width}x${layout.multiParagraph.height}, " +
                "overflowW=${layout.didOverflowWidth}, overflowH=${layout.didOverflowHeight}, " +
                "exceedMaxLines=${layout.multiParagraph.didExceedMaxLines}, " +
                "constraints=${layout.layoutInput.constraints}"
        } else {
            null
        }
    }
}
