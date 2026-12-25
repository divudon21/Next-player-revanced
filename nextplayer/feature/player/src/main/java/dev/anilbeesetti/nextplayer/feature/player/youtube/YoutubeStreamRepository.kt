package dev.anilbeesetti.nextplayer.feature.player.youtube

import android.os.SystemClock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.annotation.Single

@Single
class YoutubeStreamRepository(
    private val resolver: YoutubeMediaResolver,
) {
    private var ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    private var elapsedClockMs: () -> Long = SystemClock::elapsedRealtime
    private var epochClockMs: () -> Long = System::currentTimeMillis

    private data class CacheEntry(
        val playback: ResolvedYoutubePlayback,
        val expiresAtElapsedMs: Long,
    )

    private val lock = Any()
    private val cache = object : LinkedHashMap<String, CacheEntry>(
        CACHE_CAPACITY,
        CACHE_LOAD_FACTOR,
        true,
    ) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, CacheEntry>?,
        ): Boolean = size > MAX_CACHE_ENTRIES
    }
    private val inFlight = hashMapOf<String, CompletableDeferred<Result<ResolvedYoutubePlayback>>>()
    private val prefetchScope: CoroutineScope by lazy {
        CoroutineScope(SupervisorJob() + ioDispatcher)
    }

    fun getCached(rawUrl: String): ResolvedYoutubePlayback? {
        val target = resolveVideoTarget(rawUrl) ?: return null
        return synchronized(lock) {
            getFreshLocked(target.canonicalUrl)
        }
    }

    fun invalidate(rawUrl: String) {
        val key = resolveVideoTarget(rawUrl)?.canonicalUrl ?: rawUrl
        synchronized(lock) {
            cache.remove(key)
        }
    }

    fun clearCache() {
        synchronized(lock) {
            cache.clear()
        }
    }

    suspend fun resolve(
        rawUrl: String,
        forceRefresh: Boolean = false,
    ): ResolvedYoutubePlayback {
        val target = resolveVideoTarget(rawUrl)
            ?: throw YoutubeErrorMapper.map(
                IllegalArgumentException("Invalid YouTube URL: $rawUrl"),
            )
        val cacheKey = target.canonicalUrl

        var deferred: CompletableDeferred<Result<ResolvedYoutubePlayback>>? = null
        var isOwner = false

        synchronized(lock) {
            if (forceRefresh) {
                cache.remove(cacheKey)
            } else {
                getFreshLocked(cacheKey)?.let { cached ->
                    return@resolve applyTargetTimestamp(
                        playback = cached,
                        target = target,
                    )
                }
            }

            val existing = inFlight[cacheKey]
            if (existing != null) {
                deferred = existing
            } else {
                val created = CompletableDeferred<Result<ResolvedYoutubePlayback>>()
                inFlight[cacheKey] = created
                deferred = created
                isOwner = true
            }
        }

        if (isOwner) {
            val result = withContext(ioDispatcher) {
                runCatching { resolver.resolveStream(target) }
            }
            synchronized(lock) {
                inFlight.remove(cacheKey)
                result.getOrNull()?.let { resolved ->
                    putCacheLocked(
                        key = cacheKey,
                        playback = resolved,
                    )
                }
            }
            deferred?.complete(result)
            val resolved = result.getOrElse { throw it }
            return applyTargetTimestamp(
                playback = resolved,
                target = target,
            )
        }

        val resolved = checkNotNull(deferred).await().getOrElse { throw it }
        return applyTargetTimestamp(
            playback = resolved,
            target = target,
        )
    }

    suspend fun resolvePlaylist(target: YoutubeTarget.Playlist): ResolvedYoutubePlaylist =
        withContext(ioDispatcher) {
            resolver.resolvePlaylist(target)
        }

    fun prefetch(rawUrl: String) {
        val target = resolveVideoTarget(rawUrl) ?: return
        val hasFreshOrActive = synchronized(lock) {
            getFreshLocked(target.canonicalUrl) != null || target.canonicalUrl in inFlight
        }
        if (hasFreshOrActive) return

        prefetchScope.launch {
            runCatching {
                resolve(
                    rawUrl = target.canonicalUrl,
                    forceRefresh = false,
                )
            }
        }
    }

    private fun resolveVideoTarget(rawUrl: String): YoutubeTarget.Video? =
        when (val parsed = YoutubeUrlParser.parse(rawUrl)) {
            is YoutubeTarget.Video -> parsed
            is YoutubeTarget.Playlist -> parsed.seedVideoId?.let { videoId ->
                YoutubeTarget.Video(
                    videoId = videoId,
                    canonicalUrl = YoutubeUrlParser.canonicalVideoUrl(videoId),
                    originalUrl = rawUrl,
                    startPositionMs = parsed.startPositionMs,
                )
            }

            null -> null
        }

    private fun applyTargetTimestamp(
        playback: ResolvedYoutubePlayback,
        target: YoutubeTarget.Video,
    ): ResolvedYoutubePlayback {
        val desiredStartMs = target.startPositionMs ?: playback.startTimestampMs
        return if (desiredStartMs == playback.startTimestampMs) {
            playback
        } else {
            playback.copy(startTimestampMs = desiredStartMs)
        }
    }

    private fun getFreshLocked(key: String): ResolvedYoutubePlayback? {
        val entry = cache[key] ?: return null
        return if (elapsedClockMs() < entry.expiresAtElapsedMs) {
            entry.playback
        } else {
            cache.remove(key)
            null
        }
    }

    private fun putCacheLocked(
        key: String,
        playback: ResolvedYoutubePlayback,
    ) {
        val nowEpochMs = epochClockMs()
        val nowElapsedMs = elapsedClockMs()
        val urlRemainingMs = playback.expiresAtEpochMs?.let { expiresEpochMs ->
            expiresEpochMs - nowEpochMs - EXPIRY_SAFETY_MARGIN_MS
        }
        val ttlMs = if (urlRemainingMs != null) {
            minOf(
                MAX_CACHE_TTL_MS,
                urlRemainingMs,
            )
        } else {
            DEFAULT_CACHE_TTL_MS
        }
        if (ttlMs <= 0L) return

        cache[key] = CacheEntry(
            playback = playback,
            expiresAtElapsedMs = nowElapsedMs + ttlMs,
        )
    }

    companion object {
        private const val CACHE_CAPACITY = 16
        private const val CACHE_LOAD_FACTOR = 0.75f
        private const val MAX_CACHE_ENTRIES = 24
        private const val DEFAULT_CACHE_TTL_MS = 30L * 60L * 1_000L
        private const val MAX_CACHE_TTL_MS = 3L * 60L * 60L * 1_000L
        private const val EXPIRY_SAFETY_MARGIN_MS = 10L * 60L * 1_000L

        fun createDefault(): YoutubeStreamRepository = YoutubeStreamRepository(
            resolver = NewPipeYoutubeMediaResolver(),
        )

        internal fun createForTest(
            resolver: YoutubeMediaResolver,
            ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
            elapsedClockMs: () -> Long = SystemClock::elapsedRealtime,
            epochClockMs: () -> Long = System::currentTimeMillis,
        ): YoutubeStreamRepository = YoutubeStreamRepository(resolver = resolver).apply {
            this.ioDispatcher = ioDispatcher
            this.elapsedClockMs = elapsedClockMs
            this.epochClockMs = epochClockMs
        }
    }
}
