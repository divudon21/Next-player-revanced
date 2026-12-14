package dev.anilbeesetti.nextplayer.core.model

enum class DisplayRefreshRate(val hz: Int?) {
    AUTO(hz = null),
    HZ_60(hz = 60),
    HZ_90(hz = 90),
    HZ_120(hz = 120),
    HZ_144(hz = 144),
}
