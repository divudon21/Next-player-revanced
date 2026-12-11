package dev.anilbeesetti.nextplayer.feature.player.model

/** Player-service recovery state exposed to the controller while handling a decoder failure. */
enum class DecoderRecoveryStatus {
    NONE,
    RECOVERING,
    AWAITING_CONFIRMATION,
    FAILED,
}

enum class DecoderTrackType {
    VIDEO,
    AUDIO,
}

enum class ActiveHdrFormat {
    DOLBY_VISION,
    HDR10_PLUS,
    HDR10,
    HLG,
    HDR,
    SDR,
}

data class ActiveStreamInfo(
    val hdrFormat: ActiveHdrFormat? = null,
    val codecName: String? = null,
    val bitrateBps: Long? = null,
) {
    val isEmpty: Boolean
        get() = hdrFormat == null && codecName == null && (bitrateBps == null || bitrateBps <= 0L)
}

data class DecoderRecoveryState(
    val status: DecoderRecoveryStatus = DecoderRecoveryStatus.NONE,
    val trackType: DecoderTrackType? = null,
    val unsupportedMode: DecoderMode? = null,
)

data class DecoderServiceState(
    val videoMode: DecoderMode? = null,
    val audioMode: DecoderMode? = null,
    val recoveryState: DecoderRecoveryState = DecoderRecoveryState(),
    val activeStreamInfo: ActiveStreamInfo = ActiveStreamInfo(),
)
