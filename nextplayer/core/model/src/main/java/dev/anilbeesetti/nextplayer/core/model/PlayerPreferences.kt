package dev.anilbeesetti.nextplayer.core.model

import kotlinx.serialization.Serializable

@Serializable
data class PlayerPreferences(
    val resume: Resume = Resume.YES,
    val rememberPlayerBrightness: Boolean = false,
    val playerBrightness: Float = 0.5f,
    val minDurationForFastSeek: Long = 120000L,
    val rememberSelections: Boolean = true,
    val playerScreenOrientation: ScreenOrientation = ScreenOrientation.VIDEO_ORIENTATION,
    val playerVideoZoom: VideoContentScale = VideoContentScale.BEST_FIT,
    val defaultPlaybackSpeed: Float = 1.0f,
    val backBufferDuration: Int = DEFAULT_BACK_BUFFER_DURATION,
    val autoplay: Boolean = true,
    val enableTunneledPlayback: Boolean = false,
    val autoPip: Boolean = true,
    val autoBackgroundPlay: Boolean = false,
    val loopMode: LoopMode = LoopMode.OFF,

    // Controls (Gestures)
    @Deprecated(
        message =
            "Use individual enableVolumeSwipeGesture and enableBrightnessSwipeGesture instead",
    )
    val useSwipeControls: Boolean = true,
    val enableVolumeSwipeGesture: Boolean = true,
    val enableBrightnessSwipeGesture: Boolean = true,
    val useSeekControls: Boolean = true,
    val useZoomControls: Boolean = true,
    val enablePanGesture: Boolean = false,
    val doubleTapGesture: DoubleTapGesture = DoubleTapGesture.BOTH,
    val useLongPressControls: Boolean = false,
    val longPressControlsSpeed: Float = 2.0f,
    val seekIncrement: Int = DEFAULT_SEEK_INCREMENT,
    val seekSensitivity: Float = DEFAULT_SEEK_SENSITIVITY,
    val volumeGestureSensitivity: Float = DEFAULT_VOLUME_GESTURE_SENSITIVITY,
    val brightnessGestureSensitivity: Float = DEFAULT_BRIGHTNESS_GESTURE_SENSITIVITY,

    // Player Interface
    val controllerAutoHideTimeout: Int = DEFAULT_CONTROLLER_AUTO_HIDE_TIMEOUT,
    val controlButtonsPosition: ControlButtonsPosition = ControlButtonsPosition.LEFT,
    val hidePlayerButtonsBackground: Boolean = false,
    val useMaterialYouControls: Boolean = false,
    val useMaterial3ExpressiveControls: Boolean = false,
    val useCinemaControls: Boolean = false,
    val liquidGlass: Boolean = false,
    val showRemainingTime: Boolean = false,
    val topControlButtons: List<PlayerControlButton> = PlayerControlLayout.DEFAULT_TOP_BUTTONS,
    val middleControlButtons: List<PlayerControlButton> =
        PlayerControlLayout.DEFAULT_MIDDLE_BUTTONS,
    val seekbarTopEndControlButtons: List<PlayerControlButton> =
        PlayerControlLayout.DEFAULT_SEEKBAR_TOP_END_BUTTONS,
    val bottomControlButtons: List<PlayerControlButton> =
        PlayerControlLayout.DEFAULT_BOTTOM_BUTTONS,

    // Audio Preferences
    val preferredAudioLanguage: String = "",
    val pauseOnHeadsetDisconnect: Boolean = true,
    val requireAudioFocus: Boolean = true,
    val showSystemVolumePanel: Boolean = true,
    val enableVolumeBoost: Boolean = false,

    // Subtitle Preferences
    val useSystemCaptionStyle: Boolean = false,
    val preferredSubtitleLanguage: String = "",
    val subtitleTextEncoding: String = "",
    val subtitleTextSize: Int = DEFAULT_SUBTITLE_TEXT_SIZE,
    val subtitleBackground: Boolean = false,
    val subtitleFont: Font = Font.DEFAULT,
    val subtitleTextBold: Boolean = true,
    val applyEmbeddedStyles: Boolean = true,
    // Vertical distance from the default subtitle spot, as a fraction of the player height.
    val subtitleOffsetY: Float = 0f,
) {
    val controlsStyle: PlayerControlsStyle
        get() = resolveControlsStyle(
            useMaterialYouControls = useMaterialYouControls,
            useMaterial3ExpressiveControls = useMaterial3ExpressiveControls,
            useCinemaControls = useCinemaControls,
        )

    companion object {
        const val DEFAULT_BACK_BUFFER_DURATION = 30
        const val MIN_BACK_BUFFER_DURATION = 0
        const val MAX_BACK_BUFFER_DURATION = 300
        const val DEFAULT_SEEK_INCREMENT = 10
        const val DEFAULT_SEEK_SENSITIVITY = 0.50f
        const val DEFAULT_VOLUME_GESTURE_SENSITIVITY = 0.50f
        const val DEFAULT_BRIGHTNESS_GESTURE_SENSITIVITY = 0.50f
        const val DEFAULT_SUBTITLE_TEXT_SIZE = 20
        const val DEFAULT_CONTROLLER_AUTO_HIDE_TIMEOUT = 4

        fun resolveControlsStyle(
            useMaterialYouControls: Boolean,
            useMaterial3ExpressiveControls: Boolean,
            useCinemaControls: Boolean = false,
        ): PlayerControlsStyle = when {
            useMaterialYouControls -> PlayerControlsStyle.MATERIAL_YOU
            useMaterial3ExpressiveControls -> PlayerControlsStyle.MATERIAL_3_EXPRESSIVE
            useCinemaControls -> PlayerControlsStyle.CINEMA
            else -> PlayerControlsStyle.NORMAL
        }
    }
}
