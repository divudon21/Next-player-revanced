package dev.anilbeesetti.nextplayer.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class PlayerControlButton {
    DECODER,
    VIDEO_QUALITY,
    PLAYLIST,
    AUDIO,
    SUBTITLE,
    PREVIOUS,
    PLAY_PAUSE,
    NEXT,
    LOCK,
    VIDEO_CONTENT_SCALE,
    PIP,
    BACKGROUND_PLAY,
    LOOP,
    SHUFFLE,
    PLAYBACK_SPEED,
    ROTATE,
    INFO,
}

@Serializable
enum class PlayerLayoutRegion {
    TOP,
    MIDDLE,
    SEEKBAR_TOP_END,
    BOTTOM,
}

data class PlayerControlLayout(
    val topButtons: List<PlayerControlButton> = DEFAULT_TOP_BUTTONS,
    val middleButtons: List<PlayerControlButton> = DEFAULT_MIDDLE_BUTTONS,
    val seekbarTopEndButtons: List<PlayerControlButton> = DEFAULT_SEEKBAR_TOP_END_BUTTONS,
    val bottomButtons: List<PlayerControlButton> = DEFAULT_BOTTOM_BUTTONS,
) {
    val allPlacedButtons: Set<PlayerControlButton>
        get() = buildSet {
            addAll(topButtons)
            addAll(middleButtons)
            addAll(seekbarTopEndButtons)
            addAll(bottomButtons)
        }

    val removedButtons: List<PlayerControlButton>
        get() {
            val placed = allPlacedButtons
            return PlayerControlButton.entries.filter { it !in placed }
        }

    val isDefault: Boolean
        get() = topButtons == DEFAULT_TOP_BUTTONS &&
            middleButtons == DEFAULT_MIDDLE_BUTTONS &&
            seekbarTopEndButtons == DEFAULT_SEEKBAR_TOP_END_BUTTONS &&
            bottomButtons == DEFAULT_BOTTOM_BUTTONS

    fun regionOf(button: PlayerControlButton): PlayerLayoutRegion? = when (button) {
        in topButtons -> PlayerLayoutRegion.TOP
        in middleButtons -> PlayerLayoutRegion.MIDDLE
        in seekbarTopEndButtons -> PlayerLayoutRegion.SEEKBAR_TOP_END
        in bottomButtons -> PlayerLayoutRegion.BOTTOM
        else -> null
    }

    fun buttonsFor(region: PlayerLayoutRegion): List<PlayerControlButton> = when (region) {
        PlayerLayoutRegion.TOP -> topButtons
        PlayerLayoutRegion.MIDDLE -> middleButtons
        PlayerLayoutRegion.SEEKBAR_TOP_END -> seekbarTopEndButtons
        PlayerLayoutRegion.BOTTOM -> bottomButtons
    }

    fun sanitized(): PlayerControlLayout {
        val seen = LinkedHashSet<PlayerControlButton>()
        return PlayerControlLayout(
            topButtons = topButtons.filter { seen.add(it) },
            middleButtons = middleButtons.filter { seen.add(it) },
            seekbarTopEndButtons = seekbarTopEndButtons.filter { seen.add(it) },
            bottomButtons = bottomButtons.filter { seen.add(it) },
        )
    }

    fun swapButtons(first: PlayerControlButton, second: PlayerControlButton): PlayerControlLayout {
        if (first == second) return this
        val clean = sanitized()
        val firstRegion = clean.regionOf(button = first) ?: return clean
        val secondRegion = clean.regionOf(button = second) ?: return clean
        val firstList = clean.buttonsFor(region = firstRegion).toMutableList()
        val secondList = clean.buttonsFor(region = secondRegion).toMutableList()
        val firstIndex = firstList.indexOf(first)
        val secondIndex = secondList.indexOf(second)
        if (firstIndex < 0 || secondIndex < 0) return clean

        return if (firstRegion == secondRegion) {
            firstList[firstIndex] = second
            firstList[secondIndex] = first
            clean.withRegionButtons(
                region = firstRegion,
                buttons = firstList,
            )
        } else {
            firstList[firstIndex] = second
            secondList[secondIndex] = first
            clean
                .withRegionButtons(
                    region = firstRegion,
                    buttons = firstList,
                )
                .withRegionButtons(
                    region = secondRegion,
                    buttons = secondList,
                )
        }
    }

    fun moveButton(button: PlayerControlButton, offset: Int): PlayerControlLayout {
        if (offset == 0) return this
        val clean = sanitized()
        val region = clean.regionOf(button = button) ?: return clean
        val list = clean.buttonsFor(region = region).toMutableList()
        val fromIndex = list.indexOf(button)
        if (fromIndex < 0) return clean
        val toIndex = (fromIndex + offset).coerceIn(
            minimumValue = 0,
            maximumValue = list.lastIndex,
        )
        if (fromIndex == toIndex) return clean
        list.removeAt(fromIndex)
        list.add(
            index = toIndex,
            element = button,
        )
        return clean.withRegionButtons(
            region = region,
            buttons = list,
        )
    }

    fun moveButtonToRegion(
        button: PlayerControlButton,
        targetRegion: PlayerLayoutRegion,
    ): PlayerControlLayout {
        val clean = sanitized()
        val currentRegion = clean.regionOf(button = button) ?: return clean
        if (currentRegion == targetRegion) return clean
        val withoutButton = clean.removeButton(button = button)
        return withoutButton.withRegionButtons(
            region = targetRegion,
            buttons = withoutButton.buttonsFor(region = targetRegion) + button,
        )
    }

    fun removeButton(button: PlayerControlButton): PlayerControlLayout {
        val clean = sanitized()
        return PlayerControlLayout(
            topButtons = clean.topButtons.filterNot { it == button },
            middleButtons = clean.middleButtons.filterNot { it == button },
            seekbarTopEndButtons = clean.seekbarTopEndButtons.filterNot { it == button },
            bottomButtons = clean.bottomButtons.filterNot { it == button },
        )
    }

    fun addButton(
        button: PlayerControlButton,
        targetRegion: PlayerLayoutRegion? = null,
    ): PlayerControlLayout {
        val clean = removeButton(button = button)
        val region = targetRegion ?: button.defaultRegion
        return clean.withRegionButtons(
            region = region,
            buttons = clean.buttonsFor(region = region) + button,
        )
    }

    fun placeButtonAt(
        button: PlayerControlButton,
        targetRegion: PlayerLayoutRegion,
        targetIndex: Int,
    ): PlayerControlLayout {
        val clean = removeButton(button = button)
        val destination = clean.buttonsFor(region = targetRegion).toMutableList()
        val clampedIndex = targetIndex.coerceIn(
            minimumValue = 0,
            maximumValue = destination.size,
        )
        destination.add(
            index = clampedIndex,
            element = button,
        )
        return clean.withRegionButtons(
            region = targetRegion,
            buttons = destination,
        )
    }

    private fun withRegionButtons(
        region: PlayerLayoutRegion,
        buttons: List<PlayerControlButton>,
    ): PlayerControlLayout = when (region) {
        PlayerLayoutRegion.TOP -> copy(topButtons = buttons)
        PlayerLayoutRegion.MIDDLE -> copy(middleButtons = buttons)
        PlayerLayoutRegion.SEEKBAR_TOP_END -> copy(seekbarTopEndButtons = buttons)
        PlayerLayoutRegion.BOTTOM -> copy(bottomButtons = buttons)
    }

    companion object {
        val DEFAULT_TOP_BUTTONS: List<PlayerControlButton> = listOf(
            PlayerControlButton.DECODER,
            PlayerControlButton.VIDEO_QUALITY,
            PlayerControlButton.PLAYLIST,
            PlayerControlButton.AUDIO,
            PlayerControlButton.SUBTITLE,
        )

        val DEFAULT_MIDDLE_BUTTONS: List<PlayerControlButton> = listOf(
            PlayerControlButton.PREVIOUS,
            PlayerControlButton.PLAY_PAUSE,
            PlayerControlButton.NEXT,
        )

        val DEFAULT_SEEKBAR_TOP_END_BUTTONS: List<PlayerControlButton> = listOf(
            PlayerControlButton.PLAYBACK_SPEED,
            PlayerControlButton.ROTATE,
        )

        val DEFAULT_BOTTOM_BUTTONS: List<PlayerControlButton> = listOf(
            PlayerControlButton.LOCK,
            PlayerControlButton.VIDEO_CONTENT_SCALE,
            PlayerControlButton.PIP,
            PlayerControlButton.BACKGROUND_PLAY,
            PlayerControlButton.LOOP,
            PlayerControlButton.SHUFFLE,
            PlayerControlButton.INFO,
        )

        val LEGACY_DEFAULT_BOTTOM_BUTTONS: List<PlayerControlButton> = listOf(
            PlayerControlButton.LOCK,
            PlayerControlButton.VIDEO_CONTENT_SCALE,
            PlayerControlButton.PIP,
            PlayerControlButton.BACKGROUND_PLAY,
            PlayerControlButton.LOOP,
            PlayerControlButton.SHUFFLE,
            PlayerControlButton.PLAYBACK_SPEED,
            PlayerControlButton.ROTATE,
        )

        val DEFAULT = PlayerControlLayout()

        fun from(preferences: PlayerPreferences): PlayerControlLayout = PlayerControlLayout(
            topButtons = preferences.topControlButtons,
            middleButtons = preferences.middleControlButtons,
            seekbarTopEndButtons = preferences.seekbarTopEndControlButtons,
            bottomButtons = preferences.bottomControlButtons,
        ).sanitized()

        fun migrateLegacyPreferences(
            preferences: PlayerPreferences,
            hasSeekbarTopEndField: Boolean,
            hasBottomField: Boolean,
        ): PlayerPreferences {
            if (hasSeekbarTopEndField) {
                val clean = from(preferences = preferences)
                return preferences.copy(
                    topControlButtons = clean.topButtons,
                    middleControlButtons = clean.middleButtons,
                    seekbarTopEndControlButtons = clean.seekbarTopEndButtons,
                    bottomControlButtons = clean.bottomButtons,
                )
            }
            if (!hasBottomField ||
                preferences.bottomControlButtons == LEGACY_DEFAULT_BOTTOM_BUTTONS
            ) {
                val upgraded = PlayerControlLayout(
                    topButtons = preferences.topControlButtons,
                    middleButtons = preferences.middleControlButtons,
                    seekbarTopEndButtons = DEFAULT_SEEKBAR_TOP_END_BUTTONS,
                    bottomButtons = DEFAULT_BOTTOM_BUTTONS,
                ).sanitized()
                return preferences.copy(
                    topControlButtons = upgraded.topButtons,
                    middleControlButtons = upgraded.middleButtons,
                    seekbarTopEndControlButtons = upgraded.seekbarTopEndButtons,
                    bottomControlButtons = upgraded.bottomButtons,
                )
            }
            val existingPlaced = buildSet {
                addAll(preferences.topControlButtons)
                addAll(preferences.middleControlButtons)
                addAll(preferences.bottomControlButtons)
            }
            val updatedBottom = if (PlayerControlButton.INFO in existingPlaced) {
                preferences.bottomControlButtons
            } else {
                preferences.bottomControlButtons + PlayerControlButton.INFO
            }
            val clean = PlayerControlLayout(
                topButtons = preferences.topControlButtons,
                middleButtons = preferences.middleControlButtons,
                seekbarTopEndButtons = emptyList(),
                bottomButtons = updatedBottom,
            ).sanitized()
            return preferences.copy(
                topControlButtons = clean.topButtons,
                middleControlButtons = clean.middleButtons,
                seekbarTopEndControlButtons = clean.seekbarTopEndButtons,
                bottomControlButtons = clean.bottomButtons,
            )
        }
    }
}

val PlayerControlButton.defaultRegion: PlayerLayoutRegion
    get() = when (this) {
        PlayerControlButton.DECODER,
        PlayerControlButton.VIDEO_QUALITY,
        PlayerControlButton.PLAYLIST,
        PlayerControlButton.AUDIO,
        PlayerControlButton.SUBTITLE,
        -> PlayerLayoutRegion.TOP

        PlayerControlButton.PREVIOUS,
        PlayerControlButton.PLAY_PAUSE,
        PlayerControlButton.NEXT,
        -> PlayerLayoutRegion.MIDDLE

        PlayerControlButton.PLAYBACK_SPEED,
        PlayerControlButton.ROTATE,
        -> PlayerLayoutRegion.SEEKBAR_TOP_END

        PlayerControlButton.LOCK,
        PlayerControlButton.VIDEO_CONTENT_SCALE,
        PlayerControlButton.PIP,
        PlayerControlButton.BACKGROUND_PLAY,
        PlayerControlButton.LOOP,
        PlayerControlButton.SHUFFLE,
        PlayerControlButton.INFO,
        -> PlayerLayoutRegion.BOTTOM
    }
