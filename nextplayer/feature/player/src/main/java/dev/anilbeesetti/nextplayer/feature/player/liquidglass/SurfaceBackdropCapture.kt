package dev.anilbeesetti.nextplayer.feature.player.liquidglass

import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.backdrops.LayerBackdrop
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private const val BACKDROP_MAX_BITMAP_DIM = 448
private const val BACKDROP_MIN_BITMAP_DIM = 2
private const val BACKDROP_CAPTURE_INTERVAL_MS = 48L
private const val PAUSED_SEEK_SETTLE_DELAY_MS = 80L
private const val SURFACE_ATTACH_RETRY_MS = 16L
private const val MAX_CONSECUTIVE_HARD_FAILURES = 3
private const val CONTROLS_SCRIM_ALPHA = 0.3f

private object PixelCopyWorker {
    val handler: Handler by lazy {
        val thread = HandlerThread(
            "NextGlassPixelCopy",
            Process.THREAD_PRIORITY_BACKGROUND,
        ).apply {
            isDaemon = true
            start()
        }
        Handler(thread.looper)
    }

    val mainHandler: Handler by lazy { Handler(Looper.getMainLooper()) }
}

internal fun computeBackdropBitmapSize(
    surfaceWidth: Int,
    surfaceHeight: Int,
    scale: Float = GlassResolutionScale,
    maxDimension: Int = BACKDROP_MAX_BITMAP_DIM,
): IntSize {
    if (surfaceWidth <= 0 || surfaceHeight <= 0) return IntSize.Zero
    val clampedScale = scale.coerceIn(
        0.05f,
        1f,
    )
    val scaledW = (surfaceWidth * clampedScale).roundToInt().coerceAtLeast(BACKDROP_MIN_BITMAP_DIM)
    val scaledH = (surfaceHeight * clampedScale).roundToInt().coerceAtLeast(BACKDROP_MIN_BITMAP_DIM)
    val largest = maxOf(
        scaledW,
        scaledH,
    )
    return if (largest > maxDimension) {
        val ratio = maxDimension.toFloat() / largest.toFloat()
        IntSize(
            width = (scaledW * ratio).roundToInt().coerceAtLeast(BACKDROP_MIN_BITMAP_DIM),
            height = (scaledH * ratio).roundToInt().coerceAtLeast(BACKDROP_MIN_BITMAP_DIM),
        )
    } else {
        IntSize(
            width = scaledW,
            height = scaledH,
        )
    }
}

private fun findSurfaceView(root: View): SurfaceView? {
    if (root is SurfaceView) return root
    if (root !is ViewGroup) return null
    for (i in 0 until root.childCount) {
        val found = findSurfaceView(root.getChildAt(i))
        if (found != null) return found
    }
    return null
}

internal class SurfaceBackdropSampler(private val backdrop: LayerBackdrop) {
    private val bitmaps = arrayOfNulls<Bitmap>(2)
    private val images = arrayOfNulls<ImageBitmap>(2)
    private var activeSlot = 0

    @Volatile
    private var currentImage: ImageBitmap? = null

    @Volatile
    private var disposed = false

    private val copyInFlight = AtomicBoolean(false)
    private var consecutiveHardFailures = 0

    var cachedSurfaceView: SurfaceView? = null
    var surfaceCoordinates: LayoutCoordinates? = null
    var controlsScrimAlpha: Float = 0f
    var shutterVisible: Boolean = false

    val externalDraw: DrawScope.() -> Unit = {
        drawRect(color = Color.Black)
        val frame = if (shutterVisible) null else currentImage
        if (frame != null) {
            val sCoords = surfaceCoordinates?.takeIf { it.isAttached }
            val bCoords = backdrop.layerCoordinates?.takeIf { it.isAttached }
            val videoRect = if (sCoords != null && bCoords != null) {
                runCatching {
                    bCoords.localBoundingBoxOf(
                        sCoords,
                        clipBounds = false,
                    )
                }.getOrNull()
            } else {
                null
            }
            val dstLeft = videoRect?.left?.roundToInt() ?: 0
            val dstTop = videoRect?.top?.roundToInt() ?: 0
            val dstWidth = (videoRect?.width?.roundToInt() ?: size.width.roundToInt())
                .coerceAtLeast(1)
            val dstHeight = (videoRect?.height?.roundToInt() ?: size.height.roundToInt())
                .coerceAtLeast(1)
            drawImage(
                image = frame,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(
                    frame.width,
                    frame.height,
                ),
                dstOffset = IntOffset(
                    dstLeft,
                    dstTop,
                ),
                dstSize = IntSize(
                    dstWidth,
                    dstHeight,
                ),
            )
        }
        val scrim = controlsScrimAlpha
        if (scrim > 0f) {
            drawRect(color = Color.Black.copy(alpha = scrim))
        }
    }

    fun resolveSurfaceView(rootView: View): SurfaceView? {
        val cached = cachedSurfaceView
        if (cached != null && cached.isAttachedToWindow) return cached
        val found = findSurfaceView(rootView)
        cachedSurfaceView = found
        return found
    }

    fun resetErrorBackoff() {
        consecutiveHardFailures = 0
    }

    fun canAttemptCopy(): Boolean = consecutiveHardFailures < MAX_CONSECUTIVE_HARD_FAILURES

    fun requestCopy(surfaceView: SurfaceView): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        if (disposed || !canAttemptCopy()) return false
        if (!surfaceView.isAttachedToWindow ||
            surfaceView.width <= 0 ||
            surfaceView.height <= 0
        ) {
            return false
        }
        val surface = surfaceView.holder.surface
        if (surface == null || !surface.isValid) return false

        val targetSize = computeBackdropBitmapSize(
            surfaceWidth = surfaceView.width,
            surfaceHeight = surfaceView.height,
        )
        if (targetSize.width <= 0 || targetSize.height <= 0) return false
        if (!copyInFlight.compareAndSet(
                false,
                true,
            )
        ) {
            return false
        }

        val writeSlot = 1 - activeSlot
        val existing = bitmaps[writeSlot]
        val destBitmap = if (
            existing != null &&
            !existing.isRecycled &&
            existing.width == targetSize.width &&
            existing.height == targetSize.height
        ) {
            existing
        } else {
            val created = Bitmap.createBitmap(
                targetSize.width,
                targetSize.height,
                Bitmap.Config.ARGB_8888,
            )
            bitmaps[writeSlot] = created
            images[writeSlot] = created.asImageBitmap()
            created
        }

        val scheduled = runCatching {
            PixelCopy.request(
                surfaceView,
                destBitmap,
                { result ->
                    if (disposed) {
                        copyInFlight.set(false)
                        return@request
                    }
                    if (result == PixelCopy.SUCCESS) {
                        consecutiveHardFailures = 0
                        destBitmap.prepareToDraw()
                        PixelCopyWorker.mainHandler.post {
                            if (!disposed) {
                                activeSlot = writeSlot
                                currentImage = images[writeSlot]
                                backdrop.invalidateExternalContent()
                            }
                            copyInFlight.set(false)
                        }
                    } else {
                        if (result != PixelCopy.ERROR_SOURCE_NO_DATA) {
                            consecutiveHardFailures++
                        }
                        copyInFlight.set(false)
                    }
                },
                PixelCopyWorker.handler,
            )
        }
        if (scheduled.isFailure) {
            copyInFlight.set(false)
            return false
        }
        return true
    }

    fun dispose() {
        disposed = true
        cachedSurfaceView = null
        surfaceCoordinates = null
        currentImage = null
        bitmaps[0] = null
        bitmaps[1] = null
        images[0] = null
        images[1] = null
    }
}

@Composable
internal fun SurfaceBackdropCaptureEffect(
    backdrop: LayerBackdrop,
    player: Player,
    videoVisible: Boolean,
    controlsVisible: Boolean,
    coverSurface: Boolean,
    frozen: () -> Boolean,
    surfaceCoordinates: LayoutCoordinates?,
) {
    val rootView = LocalView.current
    val sampler = remember(backdrop) { SurfaceBackdropSampler(backdrop) }
    val isFrozen = frozen()

    var isPlaying by remember(player) { mutableStateOf(player.isPlaying) }
    var mediaGeneration by remember(player) { mutableIntStateOf(0) }
    var seekPulse by remember(player) { mutableIntStateOf(0) }

    SideEffect {
        var shouldInvalidate = false
        if (sampler.surfaceCoordinates !== surfaceCoordinates) {
            sampler.surfaceCoordinates = surfaceCoordinates
            if (!isFrozen && !coverSurface) {
                shouldInvalidate = true
            }
        }
        if (sampler.shutterVisible != coverSurface) {
            sampler.shutterVisible = coverSurface
            shouldInvalidate = true
        }
        val targetScrim = if (controlsVisible) CONTROLS_SCRIM_ALPHA else 0f
        if (sampler.controlsScrimAlpha != targetScrim) {
            sampler.controlsScrimAlpha = targetScrim
            shouldInvalidate = true
        }
        if (shouldInvalidate) {
            backdrop.invalidateExternalContent()
        }
    }

    DisposableEffect(
        backdrop,
        sampler,
    ) {
        backdrop.externalDraw = sampler.externalDraw
        backdrop.invalidateExternalContent()
        onDispose {
            sampler.dispose()
            if (backdrop.externalDraw === sampler.externalDraw) {
                backdrop.externalDraw = null
                backdrop.invalidateExternalContent()
            }
        }
    }

    DisposableEffect(player) {
        isPlaying = player.isPlaying
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK ||
                    reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
                ) {
                    seekPulse++
                }
            }

            override fun onRenderedFirstFrame() {
                seekPulse++
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                mediaGeneration++
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    LaunchedEffect(
        sampler,
        mediaGeneration,
    ) {
        sampler.resetErrorBackoff()
    }

    LaunchedEffect(
        sampler,
        videoVisible,
        isFrozen,
        isPlaying,
        coverSurface,
        seekPulse,
        mediaGeneration,
    ) {
        if (!videoVisible || isFrozen || coverSurface) return@LaunchedEffect

        var surfaceView = sampler.resolveSurfaceView(rootView)
        var attachAttempts = 0
        while (isActive && attachAttempts < 20) {
            val ready = surfaceView != null &&
                surfaceView.isAttachedToWindow &&
                surfaceView.width > 0 &&
                surfaceView.height > 0
            if (ready) break
            delay(SURFACE_ATTACH_RETRY_MS)
            surfaceView = sampler.resolveSurfaceView(rootView)
            attachAttempts++
        }
        val activeSurfaceView = surfaceView ?: return@LaunchedEffect

        sampler.requestCopy(activeSurfaceView)
        if (!isPlaying) {
            if (seekPulse > 0) {
                delay(PAUSED_SEEK_SETTLE_DELAY_MS)
                sampler.requestCopy(activeSurfaceView)
            }
            return@LaunchedEffect
        }

        while (isActive && sampler.canAttemptCopy()) {
            delay(BACKDROP_CAPTURE_INTERVAL_MS)
            val currentSurface = sampler.resolveSurfaceView(rootView) ?: break
            sampler.requestCopy(currentSurface)
        }
    }
}
