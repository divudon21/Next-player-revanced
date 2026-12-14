package dev.anilbeesetti.nextplayer.core.ui.display

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Display
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.anilbeesetti.nextplayer.core.model.DisplayRefreshRate
import kotlin.math.abs
import kotlin.math.roundToInt

data class DisplayModeDescriptor(
    val modeId: Int,
    val physicalWidth: Int,
    val physicalHeight: Int,
    val refreshRate: Float,
    val alternativeRefreshRates: List<Float> = emptyList(),
)

data class DisplaySnapshot(
    val activeMode: DisplayModeDescriptor?,
    val supportedModes: List<DisplayModeDescriptor>,
    val reportedRefreshRates: List<Float> = emptyList(),
    val fallbackRefreshRate: Float = 60f,
)

data class DisplayRefreshRateCapabilities(
    val maxSupportedHz: Int = 60,
    val currentRefreshRateHz: Int = 60,
    val supportedRates: Set<DisplayRefreshRate> = setOf(
        DisplayRefreshRate.AUTO,
        DisplayRefreshRate.HZ_60,
    ),
)

internal data class WindowRefreshRateRequest(
    val preferredDisplayModeId: Int,
    val preferredRefreshRate: Float,
    val powerSavingsBalanced: Boolean,
)

object DisplayRefreshRateManager {

    private const val RATE_TOLERANCE_HZ = 2.0f
    private const val DEFAULT_REFRESH_RATE_HZ = 60f

    fun detectCapabilities(context: Context): DisplayRefreshRateCapabilities =
        detectCapabilities(snapshot = readDisplaySnapshot(context = context))

    fun detectCapabilities(snapshot: DisplaySnapshot): DisplayRefreshRateCapabilities {
        val resolutionModes = modesForCurrentResolution(snapshot = snapshot)
        val candidateRates = buildList {
            resolutionModes.forEach { mode ->
                if (mode.refreshRate > 0f) add(mode.refreshRate)
                mode.alternativeRefreshRates.forEach { alt ->
                    if (alt > 0f) add(alt)
                }
            }
            snapshot.activeMode?.let { active ->
                if (active.refreshRate > 0f) add(active.refreshRate)
                active.alternativeRefreshRates.forEach { alt ->
                    if (alt > 0f) add(alt)
                }
            }
            snapshot.reportedRefreshRates.forEach { rate ->
                if (rate > 0f) add(rate)
            }
            if (isEmpty()) {
                add(snapshot.fallbackRefreshRate.takeIf { it > 0f } ?: DEFAULT_REFRESH_RATE_HZ)
            }
        }

        val maxSupportedHz = candidateRates.max().roundToInt()
        val currentRefreshRateHz = (
            snapshot.activeMode?.refreshRate?.takeIf { it > 0f }
                ?: snapshot.fallbackRefreshRate.takeIf { it > 0f }
                ?: DEFAULT_REFRESH_RATE_HZ
            ).roundToInt()
        val supportedRates = buildSet {
            add(DisplayRefreshRate.AUTO)
            DisplayRefreshRate.entries.forEach { option ->
                val hz = option.hz
                if (hz != null && candidateRates.any { abs(it - hz) <= RATE_TOLERANCE_HZ }) {
                    add(option)
                }
            }
        }

        return DisplayRefreshRateCapabilities(
            maxSupportedHz = maxSupportedHz,
            currentRefreshRateHz = currentRefreshRateHz,
            supportedRates = supportedRates,
        )
    }

    internal fun resolveWindowRequest(
        snapshot: DisplaySnapshot,
        target: DisplayRefreshRate,
    ): WindowRefreshRateRequest {
        if (target == DisplayRefreshRate.AUTO) {
            return WindowRefreshRateRequest(
                preferredDisplayModeId = 0,
                preferredRefreshRate = 0f,
                powerSavingsBalanced = true,
            )
        }
        val targetHz = target.hz ?: return WindowRefreshRateRequest(
            preferredDisplayModeId = 0,
            preferredRefreshRate = 0f,
            powerSavingsBalanced = true,
        )
        val capabilities = detectCapabilities(snapshot = snapshot)
        if (target !in capabilities.supportedRates) {
            return WindowRefreshRateRequest(
                preferredDisplayModeId = 0,
                preferredRefreshRate = 0f,
                powerSavingsBalanced = true,
            )
        }

        val resolutionModes = modesForCurrentResolution(snapshot = snapshot)
        val bestMode = resolutionModes
            .filter { mode -> abs(mode.refreshRate - targetHz) <= RATE_TOLERANCE_HZ }
            .minWithOrNull(
                compareBy<DisplayModeDescriptor> { abs(it.refreshRate - targetHz) }
                    .thenBy { if (it.modeId == snapshot.activeMode?.modeId) 0 else 1 },
            )
        val powerSavingsBalanced = targetHz <= DEFAULT_REFRESH_RATE_HZ.toInt()
        return if (bestMode != null) {
            WindowRefreshRateRequest(
                preferredDisplayModeId = bestMode.modeId,
                preferredRefreshRate = bestMode.refreshRate,
                powerSavingsBalanced = powerSavingsBalanced,
            )
        } else {
            WindowRefreshRateRequest(
                preferredDisplayModeId = 0,
                preferredRefreshRate = targetHz.toFloat(),
                powerSavingsBalanced = powerSavingsBalanced,
            )
        }
    }

    fun applyToActivity(activity: Activity, target: DisplayRefreshRate) {
        val window = activity.window ?: return
        val snapshot = readDisplaySnapshot(context = activity)
        val request = resolveWindowRequest(
            snapshot = snapshot,
            target = target,
        )
        val attrs = window.attributes ?: return
        var changed = false

        if (attrs.preferredDisplayModeId != request.preferredDisplayModeId) {
            attrs.preferredDisplayModeId = request.preferredDisplayModeId
            changed = true
        }
        val refreshRateChanged = Float.compare(
            attrs.preferredRefreshRate,
            request.preferredRefreshRate,
        ) != 0
        if (refreshRateChanged) {
            attrs.preferredRefreshRate = request.preferredRefreshRate
            changed = true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            val shouldUpdatePowerSavings =
                target != DisplayRefreshRate.AUTO || !attrs.isFrameRatePowerSavingsBalanced
            if (shouldUpdatePowerSavings &&
                attrs.isFrameRatePowerSavingsBalanced != request.powerSavingsBalanced
            ) {
                attrs.setFrameRatePowerSavingsBalanced(request.powerSavingsBalanced)
                changed = true
            }
        }
        if (changed) {
            window.attributes = attrs
        }
    }

    internal fun readDisplaySnapshot(context: Context): DisplaySnapshot {
        val display = resolveDisplay(context = context)
            ?: return DisplaySnapshot(
                activeMode = null,
                supportedModes = emptyList(),
            )
        val activeMode = runCatching { display.mode }.getOrNull()?.toDescriptor()
        val supportedModes = runCatching {
            display.supportedModes.map { it.toDescriptor() }
        }.getOrDefault(emptyList())
        val reportedRefreshRates = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            runCatching { display.supportedRefreshRates.toList() }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        val fallbackRefreshRate = runCatching { display.refreshRate }
            .getOrDefault(DEFAULT_REFRESH_RATE_HZ)
        return DisplaySnapshot(
            activeMode = activeMode,
            supportedModes = supportedModes,
            reportedRefreshRates = reportedRefreshRates,
            fallbackRefreshRate = fallbackRefreshRate,
        )
    }

    internal fun resolveDisplay(context: Context): Display? {
        val activity = context.findActivity()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && activity != null) {
            runCatching { activity.display }.getOrNull()?.let { return it }
        }
        val displayManager =
            context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        return runCatching {
            displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
        }.getOrNull()
    }

    private fun modesForCurrentResolution(snapshot: DisplaySnapshot): List<DisplayModeDescriptor> {
        val active = snapshot.activeMode ?: return snapshot.supportedModes
        if (snapshot.supportedModes.isEmpty()) return emptyList()
        val exactResolution = snapshot.supportedModes.filter {
            it.physicalWidth == active.physicalWidth &&
                it.physicalHeight == active.physicalHeight
        }
        if (exactResolution.isNotEmpty()) return exactResolution
        val swappedResolution = snapshot.supportedModes.filter {
            it.physicalWidth == active.physicalHeight &&
                it.physicalHeight == active.physicalWidth
        }
        return swappedResolution.ifEmpty { snapshot.supportedModes }
    }

    private fun Display.Mode.toDescriptor(): DisplayModeDescriptor {
        val alternatives = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { alternativeRefreshRates.toList() }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        return DisplayModeDescriptor(
            modeId = modeId,
            physicalWidth = physicalWidth,
            physicalHeight = physicalHeight,
            refreshRate = refreshRate,
            alternativeRefreshRates = alternatives,
        )
    }
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun ObserveAndApplyDisplayRefreshRate(refreshRate: DisplayRefreshRate) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() } ?: return
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(
        activity,
        refreshRate,
    ) {
        DisplayRefreshRateManager.applyToActivity(
            activity = activity,
            target = refreshRate,
        )
    }

    DisposableEffect(
        activity,
        lifecycleOwner,
        refreshRate,
    ) {
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                DisplayRefreshRateManager.applyToActivity(
                    activity = activity,
                    target = refreshRate,
                )
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        val displayManager =
            activity.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val displayListener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit

            override fun onDisplayRemoved(displayId: Int) = Unit

            override fun onDisplayChanged(displayId: Int) {
                val activeDisplayId = DisplayRefreshRateManager.resolveDisplay(activity)?.displayId
                if (activeDisplayId == null || displayId == activeDisplayId) {
                    DisplayRefreshRateManager.applyToActivity(
                        activity = activity,
                        target = refreshRate,
                    )
                }
            }
        }
        displayManager?.registerDisplayListener(
            displayListener,
            Handler(Looper.getMainLooper()),
        )

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            displayManager?.unregisterDisplayListener(displayListener)
        }
    }
}

@Composable
fun rememberDisplayRefreshRateCapabilities(): DisplayRefreshRateCapabilities {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var capabilities by remember(context) {
        mutableStateOf(DisplayRefreshRateManager.detectCapabilities(context = context))
    }

    DisposableEffect(
        context,
        lifecycleOwner,
    ) {
        fun refresh() {
            capabilities = DisplayRefreshRateManager.detectCapabilities(context = context)
        }

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        val displayManager =
            context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val displayListener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = refresh()

            override fun onDisplayRemoved(displayId: Int) = refresh()

            override fun onDisplayChanged(displayId: Int) = refresh()
        }
        displayManager?.registerDisplayListener(
            displayListener,
            Handler(Looper.getMainLooper()),
        )

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            displayManager?.unregisterDisplayListener(displayListener)
        }
    }

    return capabilities
}
