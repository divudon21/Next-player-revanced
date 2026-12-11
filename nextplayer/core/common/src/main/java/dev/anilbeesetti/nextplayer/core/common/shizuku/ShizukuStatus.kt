package dev.anilbeesetti.nextplayer.core.common.shizuku

import kotlinx.coroutines.flow.StateFlow

const val SHIZUKU_MANAGER_PACKAGE_NAME = "moe.shizuku.privileged.api"

data class ShizukuStatus(
    val isBinderAlive: Boolean = false,
    val isPermissionGranted: Boolean = false,
    val isPreV11: Boolean = false,
    val shouldShowRationale: Boolean = false,
)

enum class ShizukuRequestOutcome {
    ALREADY_GRANTED,
    REQUEST_SENT,
    RATIONALE_REQUIRED,
    BINDER_UNAVAILABLE,
    UNSUPPORTED_VERSION,
}

interface ShizukuPermissionController {
    val status: StateFlow<ShizukuStatus>

    fun refresh()

    fun requestPermission(): ShizukuRequestOutcome
}
