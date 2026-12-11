package dev.anilbeesetti.nextplayer.core.common.shizuku

import android.content.pm.PackageManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.koin.core.annotation.Single
import rikka.shizuku.Shizuku

internal class ShizukuPermissionRequestState {
    private var attempted = false
    var inFlight = false
        private set

    fun beginRequest(alreadyGranted: Boolean): Boolean {
        if (alreadyGranted || attempted) return false
        attempted = true
        inFlight = true
        return true
    }

    fun finishRequest() {
        inFlight = false
    }

    fun resetForNewBinder() {
        attempted = false
        inFlight = false
    }
}

object ShizukuAuthorization {
    private const val TAG = "ShizukuAuthorization"
    private const val REQUEST_CODE = 4812
    private val main = Handler(Looper.getMainLooper())
    private val requestState = ShizukuPermissionRequestState()
    private val statusInternal = MutableStateFlow(value = ShizukuStatus())
    val status: StateFlow<ShizukuStatus> = statusInternal.asStateFlow()

    private data class Observer(
        val requestAtStartup: Boolean,
        val onUnavailable: () -> Unit,
        val onGranted: () -> Unit,
    )

    private val observers = mutableMapOf<Any, Observer>()
    private var attached = false
    private var requestForPlayback = false
    private var lastBinder: IBinder? = null

    private val permissionListener =
        Shizuku.OnRequestPermissionResultListener(::onRequestPermissionResult)

    private fun onRequestPermissionResult(
        code: Int,
        grantResult: Int,
    ) {
        main.post {
            if (code == REQUEST_CODE && attached) {
                requestState.finishRequest()
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    statusInternal.value = ShizukuStatus(
                        isBinderAlive = true,
                        isPermissionGranted = true,
                        isPreV11 = false,
                        shouldShowRationale = false,
                    )
                    notifyGranted()
                } else {
                    evaluatePermission(allowAutomaticRequest = false)
                    Log.i(
                        TAG,
                        "Permission denied; authorize Next Player in Shizuku",
                    )
                }
            }
        }
    }

    private val receivedListener = Shizuku.OnBinderReceivedListener {
        main.post {
            if (attached) {
                updateBinderSession()
                evaluatePermission(allowAutomaticRequest = true)
            }
        }
    }

    private val deadListener = Shizuku.OnBinderDeadListener {
        main.post {
            if (attached) {
                lastBinder = null
                requestState.resetForNewBinder()
                statusInternal.value = ShizukuStatus()
                observers.values.toList().forEach { it.onUnavailable() }
            }
        }
    }

    fun acquire(
        requestAtStartup: Boolean = false,
        onUnavailable: () -> Unit = {},
        onGranted: () -> Unit,
    ): AutoCloseable {
        checkMainThread()
        val token = Any()
        observers[token] = Observer(
            requestAtStartup = requestAtStartup,
            onUnavailable = onUnavailable,
            onGranted = onGranted,
        )
        attach()
        main.post {
            if (token in observers) {
                evaluatePermission(allowAutomaticRequest = true)
            }
        }
        return AutoCloseable {
            checkMainThread()
            observers.remove(token)
            if (observers.isEmpty()) detach()
        }
    }

    fun requestPermission() {
        checkMainThread()
        requestForPlayback = true
        evaluatePermission(allowAutomaticRequest = true)
    }

    fun refresh() {
        checkMainThread()
        if (!attached) attach()
        evaluatePermission(allowAutomaticRequest = false)
    }

    fun requestPermissionExplicit(): ShizukuRequestOutcome {
        checkMainThread()
        if (!attached) attach()
        return runCatching {
            if (!Shizuku.pingBinder()) {
                statusInternal.value = ShizukuStatus()
                return@runCatching ShizukuRequestOutcome.BINDER_UNAVAILABLE
            }
            updateBinderSession()
            if (Shizuku.isPreV11()) {
                statusInternal.value = ShizukuStatus(
                    isBinderAlive = true,
                    isPermissionGranted = false,
                    isPreV11 = true,
                    shouldShowRationale = false,
                )
                return@runCatching ShizukuRequestOutcome.UNSUPPORTED_VERSION
            }
            val grant = Shizuku.checkSelfPermission()
            if (grant == PackageManager.PERMISSION_GRANTED) {
                requestState.finishRequest()
                statusInternal.value = ShizukuStatus(
                    isBinderAlive = true,
                    isPermissionGranted = true,
                    isPreV11 = false,
                    shouldShowRationale = false,
                )
                notifyGranted()
                return@runCatching ShizukuRequestOutcome.ALREADY_GRANTED
            }
            val rationale = runCatching { Shizuku.shouldShowRequestPermissionRationale() }
                .getOrDefault(defaultValue = false)
            statusInternal.value = ShizukuStatus(
                isBinderAlive = true,
                isPermissionGranted = false,
                isPreV11 = false,
                shouldShowRationale = rationale,
            )
            if (rationale) {
                return@runCatching ShizukuRequestOutcome.RATIONALE_REQUIRED
            }
            Shizuku.requestPermission(REQUEST_CODE)
            ShizukuRequestOutcome.REQUEST_SENT
        }.getOrElse { error ->
            Log.w(
                TAG,
                "Cannot request explicit Shizuku authorization",
                error,
            )
            statusInternal.value = ShizukuStatus()
            ShizukuRequestOutcome.BINDER_UNAVAILABLE
        }
    }

    private fun attach() {
        if (attached) return
        runCatching {
            attached = true
            Shizuku.addRequestPermissionResultListener(permissionListener)
            Shizuku.addBinderDeadListener(deadListener)
            Shizuku.addBinderReceivedListenerSticky(receivedListener)
        }.onFailure {
            detach()
            Log.i(
                TAG,
                "Shizuku not available; native playback remains available",
                it,
            )
        }
    }

    private fun updateBinderSession() {
        val binder = Shizuku.getBinder()
        if (binder != lastBinder) {
            lastBinder = binder
            requestState.resetForNewBinder()
        }
    }

    private fun evaluatePermission(allowAutomaticRequest: Boolean) {
        if (!attached) return
        runCatching {
            if (!Shizuku.pingBinder()) {
                statusInternal.value = ShizukuStatus()
                return
            }
            updateBinderSession()
            if (Shizuku.isPreV11()) {
                statusInternal.value = ShizukuStatus(
                    isBinderAlive = true,
                    isPermissionGranted = false,
                    isPreV11 = true,
                    shouldShowRationale = false,
                )
                return
            }
            val grant = Shizuku.checkSelfPermission()
            if (grant == PackageManager.PERMISSION_GRANTED) {
                requestState.finishRequest()
                statusInternal.value = ShizukuStatus(
                    isBinderAlive = true,
                    isPermissionGranted = true,
                    isPreV11 = false,
                    shouldShowRationale = false,
                )
                notifyGranted()
            } else {
                val rationale = runCatching { Shizuku.shouldShowRequestPermissionRationale() }
                    .getOrDefault(defaultValue = false)
                statusInternal.value = ShizukuStatus(
                    isBinderAlive = true,
                    isPermissionGranted = false,
                    isPreV11 = false,
                    shouldShowRationale = rationale,
                )
                if (allowAutomaticRequest &&
                    grant == PackageManager.PERMISSION_DENIED &&
                    (requestForPlayback || observers.values.any { it.requestAtStartup }) &&
                    requestState.beginRequest(alreadyGranted = false)
                ) {
                    Shizuku.requestPermission(REQUEST_CODE)
                }
            }
        }.onFailure {
            requestState.finishRequest()
            statusInternal.value = ShizukuStatus()
            Log.w(
                TAG,
                "Cannot check/request Shizuku authorization",
                it,
            )
        }
    }

    private fun notifyGranted() {
        observers.values.toList().forEach { observer ->
            runCatching { observer.onGranted() }
                .onFailure {
                    Log.w(
                        TAG,
                        "Cannot initialize authorized HDR controller",
                        it,
                    )
                }
        }
    }

    private fun detach() {
        attached = false
        requestForPlayback = false
        runCatching { Shizuku.removeRequestPermissionResultListener(permissionListener) }
        runCatching { Shizuku.removeBinderReceivedListener(receivedListener) }
        runCatching { Shizuku.removeBinderDeadListener(deadListener) }
    }

    private fun checkMainThread() {
        check(Looper.myLooper() == Looper.getMainLooper()) {
            "Shizuku authorization must run on the main thread"
        }
    }
}

@Single(binds = [ShizukuPermissionController::class])
class AndroidShizukuPermissionController : ShizukuPermissionController {
    private val main = Handler(Looper.getMainLooper())
    private var authorizationHandle: AutoCloseable? = null

    override val status: StateFlow<ShizukuStatus>
        get() = ShizukuAuthorization.status

    init {
        runCatching {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                authorizationHandle = ShizukuAuthorization.acquire(requestAtStartup = false) {}
            } else {
                main.post {
                    runCatching {
                        authorizationHandle =
                            ShizukuAuthorization.acquire(requestAtStartup = false) {}
                    }
                }
            }
        }
    }

    override fun refresh() {
        ShizukuAuthorization.refresh()
    }

    override fun requestPermission(): ShizukuRequestOutcome =
        ShizukuAuthorization.requestPermissionExplicit()
}
