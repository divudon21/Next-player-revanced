package dev.anilbeesetti.nextplayer.feature.player.service

import android.media.MediaDrm
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.DrmInitData
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.drm.DrmSession
import androidx.media3.exoplayer.drm.DrmSessionEventListener
import androidx.media3.exoplayer.drm.DrmSessionManager
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.drm.ErrorStateDrmSession
import androidx.media3.exoplayer.drm.FrameworkMediaDrm
import androidx.media3.exoplayer.drm.HttpMediaDrmCallback
import androidx.media3.exoplayer.drm.LocalMediaDrmCallback
import androidx.media3.exoplayer.drm.UnsupportedDrmException
import dev.anilbeesetti.nextplayer.core.model.HttpHeaderSanitizer
import dev.anilbeesetti.nextplayer.core.model.StreamPlaybackSpec
import dev.anilbeesetti.nextplayer.feature.player.utils.clearKeyPayloadJson
import dev.anilbeesetti.nextplayer.feature.player.utils.streamPlaybackSpec
import java.util.Locale
import java.util.UUID

@UnstableApi
internal class StreamDrmSessionManagerProvider(
    private val httpDataSourceFactory: DataSource.Factory,
    private val baseHeaders: Map<String, String> = emptyMap(),
) : DrmSessionManagerProvider {
    override fun get(mediaItem: MediaItem): DrmSessionManager {
        val spec = mediaItem.streamPlaybackSpec
        val clearKeyJson = mediaItem.clearKeyPayloadJson ?: spec?.clearKeyJson
        val drmConfig = mediaItem.localConfiguration?.drmConfiguration

        if (!clearKeyJson.isNullOrBlank()) {
            val callback = LocalMediaDrmCallback(clearKeyJson.toByteArray(Charsets.UTF_8))
            return DefaultDrmSessionManager.Builder()
                .setUuidAndExoMediaDrmProvider(
                    C.CLEARKEY_UUID,
                    FrameworkMediaDrm.DEFAULT_PROVIDER,
                )
                .setMultiSession(drmConfig?.multiSession ?: true)
                .setPlayClearSamplesWithoutKeys(true)
                .build(callback)
        }

        if (drmConfig != null) {
            val resolvedUuid = if (drmConfig.scheme == C.COMMON_PSSH_UUID) {
                C.CLEARKEY_UUID
            } else {
                drmConfig.scheme
            }
            val licenseDataSourceFactory = createLicenseDataSourceFactory(
                drmConfig = drmConfig,
                spec = spec,
            )
            val callback = HttpMediaDrmCallback(
                drmConfig.licenseUri?.toString(),
                drmConfig.forceDefaultLicenseUri,
                licenseDataSourceFactory,
            )
            drmConfig.licenseRequestHeaders.forEach { (key, value) ->
                callback.setKeyRequestProperty(
                    key,
                    value,
                )
            }
            return DefaultDrmSessionManager.Builder()
                .setUuidAndExoMediaDrmProvider(
                    resolvedUuid,
                    FrameworkMediaDrm.DEFAULT_PROVIDER,
                )
                .setMultiSession(drmConfig.multiSession)
                .setPlayClearSamplesWithoutKeys(drmConfig.playClearContentWithoutKey)
                .build(callback)
        }

        val scheme = mediaItem.localConfiguration?.uri?.scheme?.lowercase(Locale.ROOT)
        if (scheme == "http" || scheme == "https") {
            return AutoManifestDrmSessionManager(licenseDataSourceFactory = httpDataSourceFactory)
        }
        return DrmSessionManager.DRM_UNSUPPORTED
    }

    private fun createLicenseDataSourceFactory(
        drmConfig: MediaItem.DrmConfiguration,
        spec: StreamPlaybackSpec?,
    ): DataSource.Factory {
        val licenseHeaders = HttpHeaderSanitizer.mergeHeaders(
            baseHeaders,
            drmConfig.licenseRequestHeaders,
            spec?.drmLicenseHeaders.orEmpty(),
        )
        return if (licenseHeaders.isEmpty() || licenseHeaders == baseHeaders) {
            httpDataSourceFactory
        } else {
            RequestHeadersDataSourceFactory(
                httpDataSourceFactory,
                licenseHeaders,
            )
        }
    }
}

@UnstableApi
internal class AutoManifestDrmSessionManager(
    private val licenseDataSourceFactory: DataSource.Factory,
    private val supportedSchemeChecker: (UUID) -> Boolean = MediaDrm::isCryptoSchemeSupported,
) : DrmSessionManager {
    private var delegate: DrmSessionManager? = null
    private var preparedCount = 0
    private var playbackLooper: Looper? = null
    private var playerId: PlayerId? = null

    override fun prepare() {
        preparedCount++
        delegate?.prepare()
    }

    override fun release() {
        if (preparedCount > 0) preparedCount--
        delegate?.release()
        if (preparedCount == 0) {
            delegate = null
        }
    }

    override fun setPlayer(playbackLooper: Looper, playerId: PlayerId) {
        this.playbackLooper = playbackLooper
        this.playerId = playerId
        delegate?.setPlayer(
            playbackLooper,
            playerId,
        )
    }

    override fun preacquireSession(
        eventDispatcher: DrmSessionEventListener.EventDispatcher?,
        format: Format,
    ): DrmSessionManager.DrmSessionReference {
        val drmInitData = format.drmInitData ?: return DrmSessionManager.DrmSessionReference.EMPTY
        val manager = ensureDelegate(drmInitData)
            ?: return DrmSessionManager.DrmSessionReference.EMPTY
        return manager.preacquireSession(
            eventDispatcher,
            format,
        )
    }

    override fun acquireSession(
        eventDispatcher: DrmSessionEventListener.EventDispatcher?,
        format: Format,
    ): DrmSession? {
        val drmInitData = format.drmInitData ?: return null
        val manager = ensureDelegate(drmInitData)
            ?: return ErrorStateDrmSession(
                DrmSession.DrmSessionException(
                    UnsupportedDrmException(UnsupportedDrmException.REASON_UNSUPPORTED_SCHEME),
                    PlaybackException.ERROR_CODE_DRM_SCHEME_UNSUPPORTED,
                ),
            )
        return manager.acquireSession(
            eventDispatcher,
            format,
        )
    }

    override fun getCryptoType(format: Format): Int {
        val existing = delegate
        if (existing != null) return existing.getCryptoType(format)
        val drmInitData = format.drmInitData ?: return C.CRYPTO_TYPE_NONE
        val detectedUuid = selectSupportedUuid(drmInitData)
            ?: return C.CRYPTO_TYPE_UNSUPPORTED
        return if (detectedUuid == C.CLEARKEY_UUID || detectedUuid == C.WIDEVINE_UUID ||
            detectedUuid == C.PLAYREADY_UUID
        ) {
            C.CRYPTO_TYPE_FRAMEWORK
        } else {
            C.CRYPTO_TYPE_UNSUPPORTED
        }
    }

    private fun ensureDelegate(drmInitData: DrmInitData): DrmSessionManager? {
        delegate?.let { return it }
        val uuid = selectSupportedUuid(drmInitData) ?: return null
        val callback = HttpMediaDrmCallback(
            null,
            false,
            licenseDataSourceFactory,
        )
        val manager = DefaultDrmSessionManager.Builder()
            .setUuidAndExoMediaDrmProvider(
                uuid,
                FrameworkMediaDrm.DEFAULT_PROVIDER,
            )
            .setMultiSession(true)
            .setPlayClearSamplesWithoutKeys(true)
            .build(callback)
        val looper = playbackLooper
        val id = playerId
        if (looper != null && id != null) {
            manager.setPlayer(
                looper,
                id,
            )
        }
        repeat(preparedCount) {
            manager.prepare()
        }
        delegate = manager
        return manager
    }

    private fun selectSupportedUuid(drmInitData: DrmInitData): UUID? {
        for (preferredUuid in PREFERRED_SCHEME_ORDER) {
            val hasMatchingScheme = (0 until drmInitData.schemeDataCount).any { index ->
                val schemeData = drmInitData.get(index)
                schemeData.matches(preferredUuid) || schemeData.matches(C.COMMON_PSSH_UUID)
            }
            if (hasMatchingScheme && supportedSchemeChecker(preferredUuid)) {
                return preferredUuid
            }
        }
        return null
    }

    private companion object {
        val PREFERRED_SCHEME_ORDER = listOf(
            C.WIDEVINE_UUID,
            C.CLEARKEY_UUID,
            C.PLAYREADY_UUID,
        )
    }
}
