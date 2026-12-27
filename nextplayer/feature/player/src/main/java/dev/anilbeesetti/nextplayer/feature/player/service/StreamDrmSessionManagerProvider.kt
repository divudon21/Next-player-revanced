package dev.anilbeesetti.nextplayer.feature.player.service

import android.media.MediaDrm
import android.net.Uri
import android.os.Looper
import android.os.SystemClock
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.DrmInitData
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceInputStream
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.StatsDataSource
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.drm.DrmSession
import androidx.media3.exoplayer.drm.DrmSessionEventListener
import androidx.media3.exoplayer.drm.DrmSessionManager
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.drm.DrmUtil
import androidx.media3.exoplayer.drm.ErrorStateDrmSession
import androidx.media3.exoplayer.drm.ExoMediaDrm
import androidx.media3.exoplayer.drm.FrameworkMediaDrm
import androidx.media3.exoplayer.drm.HttpMediaDrmCallback
import androidx.media3.exoplayer.drm.LocalMediaDrmCallback
import androidx.media3.exoplayer.drm.MediaDrmCallback
import androidx.media3.exoplayer.drm.MediaDrmCallbackException
import androidx.media3.exoplayer.drm.UnsupportedDrmException
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.extractor.mp4.PsshAtomUtil
import dev.anilbeesetti.nextplayer.core.model.ClearKeyParser
import dev.anilbeesetti.nextplayer.core.model.HttpHeaderSanitizer
import dev.anilbeesetti.nextplayer.core.model.StreamPlaybackSpec
import dev.anilbeesetti.nextplayer.feature.player.utils.clearKeyPayloadJson
import dev.anilbeesetti.nextplayer.feature.player.utils.streamPlaybackSpec
import java.nio.ByteBuffer
import java.util.Base64
import java.util.Locale
import java.util.UUID
import org.json.JSONObject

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
            val manager = DefaultDrmSessionManager.Builder()
                .setUuidAndExoMediaDrmProvider(
                    C.CLEARKEY_UUID,
                    FrameworkMediaDrm.DEFAULT_PROVIDER,
                )
                .setMultiSession(drmConfig?.multiSession ?: false)
                .setPlayClearSamplesWithoutKeys(true)
                .build(callback)
            return ClearKeyCompatDrmSessionManager(
                delegate = manager,
                clearKeyJson = clearKeyJson,
                hasRemoteLicense = false,
            )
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
            if (resolvedUuid == C.CLEARKEY_UUID) {
                val callback = ResilientClearKeyMediaDrmCallback(
                    defaultLicenseUrl = drmConfig.licenseUri?.toString(),
                    forceDefaultLicenseUrl = drmConfig.forceDefaultLicenseUri,
                    dataSourceFactory = licenseDataSourceFactory,
                    initialProperties = drmConfig.licenseRequestHeaders,
                )
                val manager = DefaultDrmSessionManager.Builder()
                    .setUuidAndExoMediaDrmProvider(
                        C.CLEARKEY_UUID,
                        FrameworkMediaDrm.DEFAULT_PROVIDER,
                    )
                    .setMultiSession(drmConfig.multiSession)
                    .setPlayClearSamplesWithoutKeys(drmConfig.playClearContentWithoutKey)
                    .build(callback)
                return ClearKeyCompatDrmSessionManager(
                    delegate = manager,
                    clearKeyJson = null,
                    hasRemoteLicense = drmConfig.licenseUri != null,
                )
            }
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
internal class ResilientClearKeyMediaDrmCallback(
    private val defaultLicenseUrl: String?,
    private val forceDefaultLicenseUrl: Boolean,
    private val dataSourceFactory: DataSource.Factory,
    initialProperties: Map<String, String> = emptyMap(),
) : MediaDrmCallback {
    private val keyRequestProperties = LinkedHashMap<String, String>().apply {
        putAll(initialProperties)
    }

    init {
        require(!(forceDefaultLicenseUrl && defaultLicenseUrl.isNullOrBlank()))
    }

    override fun executeProvisionRequest(
        uuid: UUID,
        request: ExoMediaDrm.ProvisionRequest,
    ): MediaDrmCallback.Response {
        val signedRequest = String(
            request.data,
            Charsets.UTF_8,
        )
        val body = "{\"signedRequest\":\"$signedRequest\"}".toByteArray(Charsets.UTF_8)
        return DrmUtil.executePost(
            dataSourceFactory.createDataSource(),
            request.defaultUrl,
            body,
            mapOf(
                "Content-Type" to "application/json; charset=utf-8",
                "Content-Length" to body.size.toString(),
            ),
        )
    }

    override fun executeKeyRequest(
        uuid: UUID,
        request: ExoMediaDrm.KeyRequest,
    ): MediaDrmCallback.Response {
        val url = resolveLicenseUrl(request.licenseServerUrl)
        val postHeaders = LinkedHashMap<String, String>().apply {
            put(
                "Content-Type",
                "application/json",
            )
            synchronized(keyRequestProperties) {
                putAll(keyRequestProperties)
            }
        }
        val postAttempt = runCatching {
            DrmUtil.executePost(
                dataSourceFactory.createDataSource(),
                url,
                request.data,
                postHeaders,
            )
        }
        postAttempt.getOrNull()?.let { response ->
            normalizeClearKeyResponse(response)?.let { return it }
        }

        val getHeaders = postHeaders.filterKeys {
            !it.equals(
                "Content-Type",
                ignoreCase = true,
            )
        }
        val getAttempt = runCatching {
            executeGet(
                url = url,
                requestProperties = getHeaders,
            )
        }
        getAttempt.getOrNull()?.let { response ->
            normalizeClearKeyResponse(response)?.let { return it }
            return response
        }

        postAttempt.getOrNull()?.let { return it }
        val error = postAttempt.exceptionOrNull() ?: getAttempt.exceptionOrNull()
        throw (error as? MediaDrmCallbackException) ?: MediaDrmCallbackException(
            DataSpec.Builder().setUri(url).build(),
            url.toUri(),
            emptyMap(),
            0L,
            error ?: IllegalStateException("ClearKey license request failed"),
        )
    }

    private fun resolveLicenseUrl(requestLicenseUrl: String?): String {
        val resolved = if (forceDefaultLicenseUrl || requestLicenseUrl.isNullOrBlank()) {
            defaultLicenseUrl
        } else {
            requestLicenseUrl
        }
        if (resolved.isNullOrBlank()) {
            throw MediaDrmCallbackException(
                DataSpec.Builder().setUri(Uri.EMPTY).build(),
                Uri.EMPTY,
                emptyMap(),
                0L,
                IllegalStateException("No license URL"),
            )
        }
        return resolved
    }

    private fun normalizeClearKeyResponse(
        response: MediaDrmCallback.Response,
    ): MediaDrmCallback.Response? {
        val rawBody = String(
            response.data,
            Charsets.UTF_8,
        )
        val parsed = ClearKeyParser.parse(rawBody) ?: return null
        val normalizedBytes = parsed.jwkJson.toByteArray(Charsets.UTF_8)
        return MediaDrmCallback.Response.Builder(normalizedBytes)
            .apply {
                response.loadEventInfo?.let(::setLoadEventInfo)
            }
            .build()
    }

    private fun executeGet(
        url: String,
        requestProperties: Map<String, String>,
    ): MediaDrmCallback.Response {
        val statsDataSource = StatsDataSource(dataSourceFactory.createDataSource())
        var dataSpec = DataSpec.Builder()
            .setUri(url)
            .setHttpRequestHeaders(requestProperties)
            .setHttpMethod(DataSpec.HTTP_METHOD_GET)
            .setFlags(DataSpec.FLAG_ALLOW_GZIP)
            .build()
        val originalDataSpec = dataSpec
        var manualRedirectCount = 0
        try {
            while (true) {
                val inputStream = DataSourceInputStream(
                    statsDataSource,
                    dataSpec,
                )
                try {
                    val response = inputStream.readBytes()
                    val loadEventInfo = LoadEventInfo.Builder(
                        -1,
                        originalDataSpec,
                        SystemClock.elapsedRealtime(),
                    )
                        .setUri(statsDataSource.lastOpenedUri)
                        .setResponseHeaders(statsDataSource.lastResponseHeaders)
                        .setBytesLoaded(response.size.toLong())
                        .build()
                    return MediaDrmCallback.Response.Builder(response)
                        .setLoadEventInfo(loadEventInfo)
                        .build()
                } catch (e: HttpDataSource.InvalidResponseCodeException) {
                    val location = if ((e.responseCode == 307 || e.responseCode == 308) &&
                        manualRedirectCount < MAX_MANUAL_REDIRECTS
                    ) {
                        e.headerFields?.entries?.firstOrNull {
                            it.key.equals(
                                "Location",
                                ignoreCase = true,
                            )
                        }?.value?.firstOrNull()
                    } else {
                        null
                    } ?: throw e
                    manualRedirectCount++
                    dataSpec = dataSpec.buildUpon().setUri(location).build()
                } finally {
                    inputStream.close()
                }
            }
        } catch (e: Exception) {
            throw MediaDrmCallbackException(
                originalDataSpec,
                statsDataSource.lastOpenedUri,
                statsDataSource.responseHeaders,
                statsDataSource.bytesRead,
                e,
            )
        }
    }

    private companion object {
        const val MAX_MANUAL_REDIRECTS = 5
    }
}

@UnstableApi
internal class ClearKeyCompatDrmSessionManager(
    private val delegate: DrmSessionManager,
    private val clearKeyJson: String? = null,
    private val hasRemoteLicense: Boolean = false,
) : DrmSessionManager {
    private val fallbackKids: Array<UUID> by lazy {
        extractKidsFromClearKeyJson(clearKeyJson)
    }

    override fun prepare() = delegate.prepare()

    override fun release() = delegate.release()

    override fun setPlayer(playbackLooper: Looper, playerId: PlayerId) = delegate.setPlayer(
        playbackLooper,
        playerId,
    )

    override fun preacquireSession(
        eventDispatcher: DrmSessionEventListener.EventDispatcher?,
        format: Format,
    ): DrmSessionManager.DrmSessionReference = delegate.preacquireSession(
        eventDispatcher,
        withClearKeySchemeDataIfNeeded(format),
    )

    override fun acquireSession(
        eventDispatcher: DrmSessionEventListener.EventDispatcher?,
        format: Format,
    ): DrmSession? = delegate.acquireSession(
        eventDispatcher,
        withClearKeySchemeDataIfNeeded(format),
    )

    override fun getCryptoType(format: Format): Int =
        delegate.getCryptoType(withClearKeySchemeDataIfNeeded(format))

    internal fun withClearKeySchemeDataIfNeeded(format: Format): Format {
        val drmInitData = format.drmInitData
        if (drmInitData == null) {
            if (hasRemoteLicense || fallbackKids.isEmpty()) return format
            val isVideoOrAudio = MimeTypes.isVideo(format.sampleMimeType) ||
                MimeTypes.isAudio(format.sampleMimeType)
            if (!isVideoOrAudio) return format
            return format.buildUpon()
                .setDrmInitData(
                    DrmInitData(
                        C.CENC_TYPE_cenc,
                        buildCommonPsshSchemeData(
                            keyIds = fallbackKids,
                            mimeType = MimeTypes.VIDEO_MP4,
                            licenseServerUrl = null,
                        ),
                    ),
                )
                .build()
        }

        val existingSchemes = (0 until drmInitData.schemeDataCount).map { drmInitData.get(it) }
        val extractedKids = existingSchemes.flatMap { schemeData ->
            val bytes = schemeData.data ?: return@flatMap emptyList()
            PsshAtomUtil.parsePsshAtom(bytes)?.keyIds?.toList().orEmpty()
        }.distinct()
        val mimeType = existingSchemes.firstNotNullOfOrNull {
            it.mimeType.takeIf(String::isNotBlank)
        } ?: MimeTypes.VIDEO_MP4
        val inheritedLicenseUrl = existingSchemes.firstNotNullOfOrNull {
            it.licenseServerUrl?.takeIf(String::isNotBlank)
        }

        if (!hasRemoteLicense && fallbackKids.isNotEmpty()) {
            val useFallbackKids = extractedKids.isEmpty() ||
                fallbackKids.size > 1 ||
                extractedKids.any { it in fallbackKids }
            val canonicalKids = if (useFallbackKids) {
                (fallbackKids.toList() + extractedKids).distinct().toTypedArray()
            } else {
                extractedKids.toTypedArray()
            }
            val canonicalSchemeData = buildCommonPsshSchemeData(
                keyIds = canonicalKids,
                mimeType = mimeType,
                licenseServerUrl = inheritedLicenseUrl,
            )
            val updatedInitData = DrmInitData(
                drmInitData.schemeType ?: C.CENC_TYPE_cenc,
                canonicalSchemeData,
            )
            return if (updatedInitData == drmInitData) {
                format
            } else {
                format.buildUpon().setDrmInitData(updatedInitData).build()
            }
        }

        val usableClearKeySchemes = existingSchemes.filter(::hasUsableClearKeySchemeData)
        if (usableClearKeySchemes.isNotEmpty()) {
            val cleanedSchemes = existingSchemes.filter { schemeData ->
                val isClearKeyOrCommon =
                    schemeData.matches(C.CLEARKEY_UUID) || schemeData.matches(C.COMMON_PSSH_UUID)
                !isClearKeyOrCommon || hasUsableClearKeySchemeData(schemeData)
            }.map { schemeData ->
                if (hasUsableClearKeySchemeData(schemeData) &&
                    schemeData.licenseServerUrl.isNullOrBlank() &&
                    inheritedLicenseUrl != null
                ) {
                    DrmInitData.SchemeData(
                        schemeData.uuid,
                        inheritedLicenseUrl,
                        schemeData.mimeType,
                        schemeData.data,
                    )
                } else {
                    schemeData
                }
            }
            val updatedInitData = DrmInitData(
                drmInitData.schemeType,
                cleanedSchemes,
            )
            return if (updatedInitData == drmInitData) {
                format
            } else {
                format.buildUpon().setDrmInitData(updatedInitData).build()
            }
        }

        val keyIds = when {
            extractedKids.isNotEmpty() -> extractedKids.toTypedArray()

            fallbackKids.isNotEmpty() -> fallbackKids

            hasRemoteLicense -> arrayOf(
                UUID(
                    0L,
                    0L,
                ),
            )

            else -> return format
        }
        val synthesizedCommon = buildCommonPsshSchemeData(
            keyIds = keyIds,
            mimeType = mimeType,
            licenseServerUrl = inheritedLicenseUrl,
        )
        val nonBrokenSchemes = existingSchemes.filterNot {
            it.matches(C.CLEARKEY_UUID) || it.matches(C.COMMON_PSSH_UUID)
        }
        return format.buildUpon()
            .setDrmInitData(
                DrmInitData(
                    drmInitData.schemeType,
                    nonBrokenSchemes + synthesizedCommon,
                ),
            )
            .build()
    }

    private fun buildCommonPsshSchemeData(
        keyIds: Array<UUID>,
        mimeType: String,
        licenseServerUrl: String?,
    ): DrmInitData.SchemeData {
        val commonPssh = PsshAtomUtil.buildPsshAtom(
            C.COMMON_PSSH_UUID,
            keyIds,
            null,
        )
        return DrmInitData.SchemeData(
            C.COMMON_PSSH_UUID,
            licenseServerUrl,
            mimeType,
            commonPssh,
        )
    }

    private fun hasUsableClearKeySchemeData(schemeData: DrmInitData.SchemeData): Boolean {
        val data = schemeData.data ?: return false
        if (data.isEmpty()) return false
        if (schemeData.matches(C.COMMON_PSSH_UUID)) {
            val pssh = PsshAtomUtil.parsePsshAtom(data) ?: return false
            return !pssh.keyIds.isNullOrEmpty() || pssh.schemeData.isNotEmpty()
        }
        if (schemeData.matches(C.CLEARKEY_UUID)) {
            val pssh = PsshAtomUtil.parsePsshAtom(data)
            if (pssh != null) {
                return !pssh.keyIds.isNullOrEmpty() || pssh.schemeData.isNotEmpty()
            }
            return true
        }
        return false
    }

    private fun extractKidsFromClearKeyJson(rawJson: String?): Array<UUID> {
        if (rawJson.isNullOrBlank()) return emptyArray()
        return runCatching {
            val keysArray = JSONObject(rawJson).optJSONArray("keys")
                ?: return@runCatching emptyArray()
            val decoder = Base64.getUrlDecoder()
            val result = mutableListOf<UUID>()
            for (index in 0 until keysArray.length()) {
                val kidRaw = keysArray.optJSONObject(index)?.optString("kid")
                    ?.takeIf { it.isNotBlank() }
                    ?: continue
                val kidNormalized = kidRaw.trim()
                    .replace(
                        '+',
                        '-',
                    )
                    .replace(
                        '/',
                        '_',
                    )
                    .trimEnd('=')
                val bytes = runCatching { decoder.decode(kidNormalized) }.getOrNull() ?: continue
                if (bytes.size == 16) {
                    val buffer = ByteBuffer.wrap(bytes)
                    result += UUID(
                        buffer.long,
                        buffer.long,
                    )
                }
            }
            result.toTypedArray()
        }.getOrDefault(emptyArray())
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
        val callback: MediaDrmCallback = if (uuid == C.CLEARKEY_UUID) {
            ResilientClearKeyMediaDrmCallback(
                defaultLicenseUrl = null,
                forceDefaultLicenseUrl = false,
                dataSourceFactory = licenseDataSourceFactory,
            )
        } else {
            HttpMediaDrmCallback(
                null,
                false,
                licenseDataSourceFactory,
            )
        }
        val baseManager = DefaultDrmSessionManager.Builder()
            .setUuidAndExoMediaDrmProvider(
                uuid,
                FrameworkMediaDrm.DEFAULT_PROVIDER,
            )
            .setMultiSession(true)
            .setPlayClearSamplesWithoutKeys(true)
            .build(callback)
        val manager = if (uuid == C.CLEARKEY_UUID) {
            ClearKeyCompatDrmSessionManager(
                delegate = baseManager,
                clearKeyJson = null,
                hasRemoteLicense = true,
            )
        } else {
            baseManager
        }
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

    internal fun selectSupportedUuid(drmInitData: DrmInitData): UUID? {
        val schemes = (0 until drmInitData.schemeDataCount).map { drmInitData.get(it) }
        val schemesWithLicenseUrl = schemes.filter { !it.licenseServerUrl.isNullOrBlank() }
        if (schemesWithLicenseUrl.isNotEmpty()) {
            for (preferredUuid in LICENSE_URL_PRIORITY_ORDER) {
                val matched = schemesWithLicenseUrl.any { schemeData ->
                    schemeData.matches(preferredUuid) ||
                        (
                            preferredUuid == C.CLEARKEY_UUID &&
                                schemeData.matches(C.COMMON_PSSH_UUID)
                            )
                }
                if (matched && supportedSchemeChecker(preferredUuid)) {
                    return preferredUuid
                }
            }
        }
        for (preferredUuid in PREFERRED_SCHEME_ORDER) {
            val hasMatchingScheme = schemes.any { schemeData ->
                schemeData.matches(preferredUuid) || schemeData.matches(C.COMMON_PSSH_UUID)
            }
            if (hasMatchingScheme && supportedSchemeChecker(preferredUuid)) {
                return preferredUuid
            }
        }
        return null
    }

    private companion object {
        val LICENSE_URL_PRIORITY_ORDER = listOf(
            C.CLEARKEY_UUID,
            C.WIDEVINE_UUID,
            C.PLAYREADY_UUID,
        )
        val PREFERRED_SCHEME_ORDER = listOf(
            C.WIDEVINE_UUID,
            C.CLEARKEY_UUID,
            C.PLAYREADY_UUID,
        )
    }
}
