package dev.anilbeesetti.nextplayer.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerControlLayoutTest {

    @Test
    fun defaultLayoutContainsAllButtonsWithNoRemovedButtons() {
        val layout = PlayerControlLayout.DEFAULT

        assertTrue(layout.isDefault)
        assertTrue(layout.removedButtons.isEmpty())
        assertEquals(
            PlayerControlButton.entries.toSet(),
            layout.allPlacedButtons,
        )
    }

    @Test
    fun swapButtonsWithinSameRegionTradesExactPositions() {
        val updated = PlayerControlLayout.DEFAULT.swapButtons(
            first = PlayerControlButton.AUDIO,
            second = PlayerControlButton.DECODER,
        )

        assertFalse(updated.isDefault)
        assertEquals(
            listOf(
                PlayerControlButton.AUDIO,
                PlayerControlButton.VIDEO_QUALITY,
                PlayerControlButton.PLAYLIST,
                PlayerControlButton.DECODER,
                PlayerControlButton.SUBTITLE,
            ),
            updated.topButtons,
        )
        assertEquals(
            PlayerControlLayout.DEFAULT_BOTTOM_BUTTONS,
            updated.bottomButtons,
        )
    }

    @Test
    fun swapButtonsAcrossDifferentRegionsTradesExactSlots() {
        val updated = PlayerControlLayout.DEFAULT.swapButtons(
            first = PlayerControlButton.SUBTITLE,
            second = PlayerControlButton.LOCK,
        )

        assertEquals(
            PlayerLayoutRegion.BOTTOM,
            updated.regionOf(PlayerControlButton.SUBTITLE),
        )
        assertEquals(
            PlayerLayoutRegion.TOP,
            updated.regionOf(PlayerControlButton.LOCK),
        )
        assertEquals(
            PlayerControlButton.LOCK,
            updated.topButtons.last(),
        )
        assertEquals(
            PlayerControlButton.SUBTITLE,
            updated.bottomButtons.first(),
        )
    }

    @Test
    fun removeAndAddButtonPreservesUniquenessAndSupportsTargetRegion() {
        val removed = PlayerControlLayout.DEFAULT
            .removeButton(PlayerControlButton.AUDIO)
            .removeButton(PlayerControlButton.LOOP)

        assertNull(removed.regionOf(PlayerControlButton.AUDIO))
        assertNull(removed.regionOf(PlayerControlButton.LOOP))
        assertEquals(
            listOf(
                PlayerControlButton.AUDIO,
                PlayerControlButton.LOOP,
            ),
            removed.removedButtons,
        )

        val restoredAudioToDefault = removed.addButton(button = PlayerControlButton.AUDIO)
        assertEquals(
            PlayerLayoutRegion.TOP,
            restoredAudioToDefault.regionOf(PlayerControlButton.AUDIO),
        )

        val addedLoopToMiddle = restoredAudioToDefault.addButton(
            button = PlayerControlButton.LOOP,
            targetRegion = PlayerLayoutRegion.MIDDLE,
        )
        assertEquals(
            PlayerLayoutRegion.MIDDLE,
            addedLoopToMiddle.regionOf(PlayerControlButton.LOOP),
        )
        assertTrue(addedLoopToMiddle.removedButtons.isEmpty())
    }

    @Test
    fun moveButtonShiftsWithinRegionAndMoveToRegionTransfersBetweenBars() {
        val shifted = PlayerControlLayout.DEFAULT.moveButton(
            button = PlayerControlButton.AUDIO,
            offset = -1,
        )
        assertEquals(
            listOf(
                PlayerControlButton.DECODER,
                PlayerControlButton.VIDEO_QUALITY,
                PlayerControlButton.AUDIO,
                PlayerControlButton.PLAYLIST,
                PlayerControlButton.SUBTITLE,
            ),
            shifted.topButtons,
        )

        val movedToBottom = shifted.moveButtonToRegion(
            button = PlayerControlButton.AUDIO,
            targetRegion = PlayerLayoutRegion.BOTTOM,
        )
        assertEquals(
            PlayerLayoutRegion.BOTTOM,
            movedToBottom.regionOf(PlayerControlButton.AUDIO),
        )
        assertFalse(PlayerControlButton.AUDIO in movedToBottom.topButtons)
        assertEquals(
            PlayerControlButton.AUDIO,
            movedToBottom.bottomButtons.last(),
        )
    }

    @Test
    fun sanitizedDeduplicatesCrossRegionDuplicatesPreservingFirstOccurrence() {
        val corrupted = PlayerControlLayout(
            topButtons = listOf(
                PlayerControlButton.AUDIO,
                PlayerControlButton.AUDIO,
                PlayerControlButton.SUBTITLE,
            ),
            middleButtons = listOf(
                PlayerControlButton.PLAY_PAUSE,
                PlayerControlButton.AUDIO,
            ),
            bottomButtons = listOf(
                PlayerControlButton.LOCK,
                PlayerControlButton.SUBTITLE,
            ),
        ).sanitized()

        assertEquals(
            listOf(
                PlayerControlButton.AUDIO,
                PlayerControlButton.SUBTITLE,
            ),
            corrupted.topButtons,
        )
        assertEquals(
            listOf(PlayerControlButton.PLAY_PAUSE),
            corrupted.middleButtons,
        )
        assertEquals(
            listOf(PlayerControlButton.LOCK),
            corrupted.bottomButtons,
        )
    }

    @Test
    fun placeButtonAtInsertsAtClampedIndexWithinAndAcrossRegions() {
        val reordered = PlayerControlLayout.DEFAULT.placeButtonAt(
            button = PlayerControlButton.SUBTITLE,
            targetRegion = PlayerLayoutRegion.TOP,
            targetIndex = 1,
        )

        assertEquals(
            listOf(
                PlayerControlButton.DECODER,
                PlayerControlButton.SUBTITLE,
                PlayerControlButton.VIDEO_QUALITY,
                PlayerControlButton.PLAYLIST,
                PlayerControlButton.AUDIO,
            ),
            reordered.topButtons,
        )

        val movedToMiddleStart = reordered.placeButtonAt(
            button = PlayerControlButton.LOCK,
            targetRegion = PlayerLayoutRegion.MIDDLE,
            targetIndex = 0,
        )
        assertFalse(PlayerControlButton.LOCK in movedToMiddleStart.bottomButtons)
        assertEquals(
            PlayerControlButton.LOCK,
            movedToMiddleStart.middleButtons.first(),
        )

        val movedAboveSeekbar = movedToMiddleStart.placeButtonAt(
            button = PlayerControlButton.INFO,
            targetRegion = PlayerLayoutRegion.SEEKBAR_TOP_END,
            targetIndex = 1,
        )
        assertEquals(
            PlayerLayoutRegion.SEEKBAR_TOP_END,
            movedAboveSeekbar.regionOf(PlayerControlButton.INFO),
        )
        assertEquals(
            PlayerControlButton.INFO,
            movedAboveSeekbar.seekbarTopEndButtons[1],
        )

        val removedAndRestoredEnd = movedAboveSeekbar
            .removeButton(button = PlayerControlButton.PIP)
            .placeButtonAt(
                button = PlayerControlButton.PIP,
                targetRegion = PlayerLayoutRegion.TOP,
                targetIndex = 999,
            )
        assertEquals(
            PlayerControlButton.PIP,
            removedAndRestoredEnd.topButtons.last(),
        )
        assertTrue(removedAndRestoredEnd.removedButtons.isEmpty())
    }

    @Test
    fun migrateLegacyPreferencesUpgradesDefaultsAndPreservesCustomLayouts() {
        val uncustomizedLegacy = PlayerPreferences(
            bottomControlButtons = PlayerControlLayout.LEGACY_DEFAULT_BOTTOM_BUTTONS,
        )
        val upgraded = PlayerControlLayout.migrateLegacyPreferences(
            preferences = uncustomizedLegacy,
            hasSeekbarTopEndField = false,
            hasBottomField = true,
        )
        assertEquals(
            PlayerControlLayout.DEFAULT_SEEKBAR_TOP_END_BUTTONS,
            upgraded.seekbarTopEndControlButtons,
        )
        assertEquals(
            PlayerControlLayout.DEFAULT_BOTTOM_BUTTONS,
            upgraded.bottomControlButtons,
        )

        val customizedLegacy = PlayerPreferences(
            bottomControlButtons = listOf(
                PlayerControlButton.VIDEO_CONTENT_SCALE,
                PlayerControlButton.ROTATE,
                PlayerControlButton.PLAYBACK_SPEED,
                PlayerControlButton.LOCK,
            ),
        )
        val preserved = PlayerControlLayout.migrateLegacyPreferences(
            preferences = customizedLegacy,
            hasSeekbarTopEndField = false,
            hasBottomField = true,
        )
        assertTrue(preserved.seekbarTopEndControlButtons.isEmpty())
        assertEquals(
            listOf(
                PlayerControlButton.VIDEO_CONTENT_SCALE,
                PlayerControlButton.ROTATE,
                PlayerControlButton.PLAYBACK_SPEED,
                PlayerControlButton.LOCK,
                PlayerControlButton.INFO,
            ),
            preserved.bottomControlButtons,
        )

        val v2RemovedInfo = PlayerPreferences(
            seekbarTopEndControlButtons = listOf(PlayerControlButton.PLAYBACK_SPEED),
            bottomControlButtons = listOf(PlayerControlButton.LOCK),
        )
        val keepsRemoval = PlayerControlLayout.migrateLegacyPreferences(
            preferences = v2RemovedInfo,
            hasSeekbarTopEndField = true,
            hasBottomField = true,
        )
        assertFalse(PlayerControlButton.INFO in keepsRemoval.bottomControlButtons)
        assertEquals(
            listOf(PlayerControlButton.PLAYBACK_SPEED),
            keepsRemoval.seekbarTopEndControlButtons,
        )
    }
}
