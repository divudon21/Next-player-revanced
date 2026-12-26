package dev.anilbeesetti.nextplayer.feature.player.youtube

import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.services.youtube.InnertubeClientRequestInfo
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper

data class CapturedInnerTubeResponse(
    val requestUrl: String,
    val cpn: String? = null,
    val clientName: String? = null,
    val responseBody: String,
)

class YoutubeOkHttpDownloader private constructor(builder: OkHttpClient.Builder) : Downloader() {

    private val client: OkHttpClient = builder
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(
            CONNECT_TIMEOUT_SECONDS,
            TimeUnit.SECONDS,
        )
        .readTimeout(
            READ_TIMEOUT_SECONDS,
            TimeUnit.SECONDS,
        )
        .build()

    override fun execute(request: Request): Response {
        val httpMethod = request.httpMethod()
        val url = request.url()
        val headers = request.headers()
        val dataToSend = request.dataToSend()
        val requestBody: RequestBody? = when {
            dataToSend != null -> dataToSend.toRequestBody(
                contentType = null,
                offset = 0,
                byteCount = dataToSend.size,
            )

            httpMethod.equals(
                "POST",
                ignoreCase = true,
            ) -> ByteArray(0).toRequestBody(contentType = null)

            else -> null
        }

        val requestBuilder = okhttp3.Request.Builder()
            .method(
                httpMethod,
                requestBody,
            )
            .url(url)

        val hasExplicitUserAgent = headers.keys.any {
            it.equals(
                "User-Agent",
                ignoreCase = true,
            )
        }
        if (!hasExplicitUserAgent) {
            requestBuilder.header(
                "User-Agent",
                DEFAULT_USER_AGENT,
            )
        }

        for ((headerName, headerValueList) in headers) {
            if (headerValueList.size > 1) {
                requestBuilder.removeHeader(headerName)
                for (headerValue in headerValueList) {
                    requestBuilder.addHeader(
                        headerName,
                        headerValue,
                    )
                }
            } else if (headerValueList.size == 1) {
                requestBuilder.header(
                    headerName,
                    headerValueList[0],
                )
            }
        }

        val hasExplicitCookie = headers.keys.any {
            it.equals(
                "Cookie",
                ignoreCase = true,
            )
        }
        val testCookie = probeCookieHeader
        if (!hasExplicitCookie &&
            !testCookie.isNullOrBlank() &&
            isYoutubeHostUrl(url)
        ) {
            requestBuilder.header(
                "Cookie",
                testCookie,
            )
        }

        client.newCall(requestBuilder.build()).execute().use { response ->
            if (response.code == HTTP_TOO_MANY_REQUESTS) {
                throw ReCaptchaException(
                    "reCaptcha Challenge requested",
                    url,
                )
            }
            val responseBodyToReturn = response.body?.string().orEmpty()
            val latestUrl = response.request.url.toString()
            maybeCaptureInnerTubeResponse(
                httpMethod = httpMethod,
                requestUrl = url,
                requestBytes = dataToSend,
                statusCode = response.code,
                responseBody = responseBodyToReturn,
            )
            return Response(
                response.code,
                response.message,
                response.headers.toMultimap(),
                responseBodyToReturn,
                latestUrl,
            )
        }
    }

    private fun maybeCaptureInnerTubeResponse(
        httpMethod: String,
        requestUrl: String,
        requestBytes: ByteArray?,
        statusCode: Int,
        responseBody: String,
    ) {
        val captureList = innerTubeCapture.get() ?: return
        if (!httpMethod.equals(
                "POST",
                ignoreCase = true,
            ) ||
            statusCode !in 200..299 ||
            responseBody.isBlank() ||
            !isPlayerEndpointUrl(requestUrl)
        ) {
            return
        }
        val (cpn, clientName) = parseRequestContext(requestBytes)
        captureList += CapturedInnerTubeResponse(
            requestUrl = requestUrl,
            cpn = cpn,
            clientName = clientName,
            responseBody = responseBody,
        )
    }

    internal fun resolveVisitorData(
        localization: Localization = Localization.DEFAULT,
        contentCountry: ContentCountry = ContentCountry.DEFAULT,
    ): String? {
        val headers = mapOf(
            "User-Agent" to listOf(
                YoutubeParsingHelper.getVisionOsUserAgent(localization)
                    ?.takeIf { it.isNotBlank() }
                    ?: visionOsUserAgent(contentCountry),
            ),
            "X-Goog-Api-Format-Version" to listOf("2"),
        )
        return runCatching {
            YoutubeParsingHelper.getVisitorDataFromInnertube(
                InnertubeClientRequestInfo.ofVisionOsClient(),
                localization,
                contentCountry,
                headers,
                YoutubeParsingHelper.YOUTUBEI_V1_URL,
                null,
                false,
            )?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    internal fun fetchVisionOsFallbackResponse(
        videoId: String,
        localization: Localization = Localization.DEFAULT,
        contentCountry: ContentCountry = ContentCountry.DEFAULT,
        visitorData: String? = null,
        playerEndpointUrl: String? = null,
    ): CapturedInnerTubeResponse? {
        val cpn = YoutubeParsingHelper.generateContentPlaybackNonce()
        val lang = localization.languageCode.ifBlank { "en" }
        val region = contentCountry.countryCode.ifBlank { "US" }
        val effectiveVisitorData = visitorData?.takeIf { it.isNotBlank() }
            ?: resolveVisitorData(
                localization = localization,
                contentCountry = contentCountry,
            )
        val payload = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put(
                        "clientName",
                        VISIONOS_CLIENT_NAME,
                    )
                    put(
                        "clientVersion",
                        VISIONOS_CLIENT_VERSION,
                    )
                    put(
                        "deviceModel",
                        VISIONOS_DEVICE_MODEL,
                    )
                    put(
                        "osName",
                        "visionOS",
                    )
                    put(
                        "osVersion",
                        VISIONOS_OS_VERSION,
                    )
                    put(
                        "hl",
                        lang,
                    )
                    put(
                        "gl",
                        region,
                    )
                    put(
                        "utcOffsetMinutes",
                        0,
                    )
                    if (effectiveVisitorData != null) {
                        put(
                            "visitorData",
                            effectiveVisitorData,
                        )
                    }
                }
            }
            put(
                "videoId",
                videoId,
            )
            put(
                "cpn",
                cpn,
            )
            put(
                "contentCheckOk",
                true,
            )
            put(
                "racyCheckOk",
                true,
            )
        }.toString().toByteArray(Charsets.UTF_8)

        val tParam = YoutubeParsingHelper.generateTParameter()
        val defaultPlayerUrl = "https://youtubei.googleapis.com/youtubei/v1/player?" +
            "prettyPrint=false&t=$tParam&id=$videoId"
        val targetUrl = playerEndpointUrl ?: defaultPlayerUrl
        val userAgent = visionOsUserAgent(contentCountry)

        val request = Request.Builder()
            .post(
                targetUrl,
                payload,
            )
            .headers(
                mapOf(
                    "User-Agent" to listOf(userAgent),
                    "Content-Type" to listOf("application/json"),
                    "X-YouTube-Client-Name" to listOf(VISIONOS_CLIENT_ID),
                    "X-YouTube-Client-Version" to listOf(VISIONOS_CLIENT_VERSION),
                    "X-Goog-Api-Format-Version" to listOf("2"),
                ),
            )
            .build()

        return runCatching {
            val response = execute(request)
            if (response.responseCode() in 200..299 && response.responseBody().isNotBlank()) {
                CapturedInnerTubeResponse(
                    requestUrl = targetUrl,
                    cpn = cpn,
                    clientName = VISIONOS_CLIENT_NAME,
                    responseBody = response.responseBody(),
                )
            } else {
                null
            }
        }.getOrNull()
    }

    internal fun fetchTvSamsungPlayerResponse(
        videoId: String,
        localization: Localization = Localization.DEFAULT,
        contentCountry: ContentCountry = ContentCountry.DEFAULT,
        signatureTimestamp: Int? = null,
        visitorData: String? = null,
        playerEndpointUrl: String? = null,
    ): CapturedInnerTubeResponse? {
        val cpn = YoutubeParsingHelper.generateContentPlaybackNonce()
        val lang = localization.languageCode.ifBlank { "en" }
        val region = contentCountry.countryCode.ifBlank { "US" }
        val payload = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put(
                        "clientName",
                        TV_SAMSUNG_CLIENT_NAME,
                    )
                    put(
                        "clientVersion",
                        TV_SAMSUNG_CLIENT_VERSION,
                    )
                    put(
                        "deviceMake",
                        "Samsung",
                    )
                    put(
                        "deviceModel",
                        "UKS9800",
                    )
                    put(
                        "platform",
                        "TV",
                    )
                    put(
                        "osName",
                        "Tizen",
                    )
                    put(
                        "osVersion",
                        "2.4.0",
                    )
                    put(
                        "userAgent",
                        TV_SAMSUNG_USER_AGENT,
                    )
                    put(
                        "hl",
                        lang,
                    )
                    put(
                        "gl",
                        region,
                    )
                    put(
                        "utcOffsetMinutes",
                        0,
                    )
                    if (!visitorData.isNullOrBlank()) {
                        put(
                            "visitorData",
                            visitorData,
                        )
                    }
                }
            }
            put(
                "videoId",
                videoId,
            )
            put(
                "cpn",
                cpn,
            )
            put(
                "contentCheckOk",
                true,
            )
            put(
                "racyCheckOk",
                true,
            )
            putJsonObject("playbackContext") {
                putJsonObject("contentPlaybackContext") {
                    put(
                        "html5Preference",
                        "HTML5_PREF_WANTS",
                    )
                    if (signatureTimestamp != null && signatureTimestamp > 0) {
                        put(
                            "signatureTimestamp",
                            signatureTimestamp,
                        )
                    }
                }
            }
        }.toString().toByteArray(Charsets.UTF_8)

        val targetUrl = playerEndpointUrl
            ?: "https://www.youtube.com/youtubei/v1/player?prettyPrint=false"
        val headers = buildMap {
            put(
                "User-Agent",
                listOf(TV_SAMSUNG_USER_AGENT),
            )
            put(
                "Content-Type",
                listOf("application/json"),
            )
            put(
                "Origin",
                listOf("https://www.youtube.com"),
            )
            put(
                "Referer",
                listOf("https://www.youtube.com/tv"),
            )
            put(
                "X-YouTube-Client-Name",
                listOf(TV_SAMSUNG_CLIENT_ID),
            )
            put(
                "X-YouTube-Client-Version",
                listOf(TV_SAMSUNG_CLIENT_VERSION),
            )
            if (!visitorData.isNullOrBlank()) {
                put(
                    "X-Goog-Visitor-Id",
                    listOf(visitorData),
                )
            }
        }

        val request = Request.Builder()
            .post(
                targetUrl,
                payload,
            )
            .headers(headers)
            .build()

        return runCatching {
            val response = execute(request)
            if (response.responseCode() in 200..299 && response.responseBody().isNotBlank()) {
                CapturedInnerTubeResponse(
                    requestUrl = targetUrl,
                    cpn = cpn,
                    clientName = TV_SAMSUNG_CLIENT_NAME,
                    responseBody = response.responseBody(),
                )
            } else {
                null
            }
        }.getOrNull()
    }

    internal fun fetchIosPlayerResponse(
        videoId: String,
        localization: Localization = Localization.DEFAULT,
        contentCountry: ContentCountry = ContentCountry.DEFAULT,
        visitorData: String? = null,
        playerEndpointUrl: String? = null,
    ): CapturedInnerTubeResponse? {
        val cpn = YoutubeParsingHelper.generateContentPlaybackNonce()
        val lang = localization.languageCode.ifBlank { "en" }
        val region = contentCountry.countryCode.ifBlank { "US" }
        val payload = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put(
                        "clientName",
                        IOS_CLIENT_NAME,
                    )
                    put(
                        "clientVersion",
                        IOS_CLIENT_VERSION,
                    )
                    put(
                        "deviceMake",
                        "Apple",
                    )
                    put(
                        "deviceModel",
                        IOS_DEVICE_MODEL,
                    )
                    put(
                        "platform",
                        "MOBILE",
                    )
                    put(
                        "osName",
                        "iPhone",
                    )
                    put(
                        "osVersion",
                        IOS_OS_VERSION,
                    )
                    put(
                        "hl",
                        lang,
                    )
                    put(
                        "gl",
                        region,
                    )
                    put(
                        "utcOffsetMinutes",
                        0,
                    )
                    if (!visitorData.isNullOrBlank()) {
                        put(
                            "visitorData",
                            visitorData,
                        )
                    }
                }
            }
            put(
                "videoId",
                videoId,
            )
            put(
                "cpn",
                cpn,
            )
            put(
                "contentCheckOk",
                true,
            )
            put(
                "racyCheckOk",
                true,
            )
        }.toString().toByteArray(Charsets.UTF_8)

        val tParam = YoutubeParsingHelper.generateTParameter()
        val defaultUrl = "https://youtubei.googleapis.com/youtubei/v1/player?" +
            "prettyPrint=false&t=$tParam&id=$videoId"
        val targetUrl = playerEndpointUrl ?: defaultUrl
        val userAgent = "com.google.ios.youtube/$IOS_CLIENT_VERSION " +
            "($IOS_DEVICE_MODEL; U; CPU iOS $IOS_USER_AGENT_VERSION like Mac OS X; $region)"
        val headers = buildMap {
            put(
                "User-Agent",
                listOf(userAgent),
            )
            put(
                "Content-Type",
                listOf("application/json"),
            )
            put(
                "X-YouTube-Client-Name",
                listOf(IOS_CLIENT_ID),
            )
            put(
                "X-YouTube-Client-Version",
                listOf(IOS_CLIENT_VERSION),
            )
            put(
                "X-Goog-Api-Format-Version",
                listOf("2"),
            )
            if (!visitorData.isNullOrBlank()) {
                put(
                    "X-Goog-Visitor-Id",
                    listOf(visitorData),
                )
            }
        }

        val request = Request.Builder()
            .post(
                targetUrl,
                payload,
            )
            .headers(headers)
            .build()

        return runCatching {
            val response = execute(request)
            if (response.responseCode() in 200..299 && response.responseBody().isNotBlank()) {
                CapturedInnerTubeResponse(
                    requestUrl = targetUrl,
                    cpn = cpn,
                    clientName = IOS_CLIENT_NAME,
                    responseBody = response.responseBody(),
                )
            } else {
                null
            }
        }.getOrNull()
    }

    private fun visionOsUserAgent(contentCountry: ContentCountry): String {
        val region = contentCountry.countryCode.ifBlank { "US" }
        return "com.google.visionos.youtube/$VISIONOS_CLIENT_VERSION" +
            "($VISIONOS_DEVICE_MODEL; U; CPU visionOS $VISIONOS_USER_AGENT_VERSION " +
            "like Mac OS X; $region)"
    }

    companion object {
        private const val CONNECT_TIMEOUT_SECONDS = 15L
        private const val READ_TIMEOUT_SECONDS = 30L
        private const val HTTP_TOO_MANY_REQUESTS = 429

        private const val VISIONOS_CLIENT_ID = "101"
        private const val VISIONOS_CLIENT_NAME = "VISIONOS"
        private const val VISIONOS_CLIENT_VERSION = "1.04"
        private const val VISIONOS_DEVICE_MODEL = "RealityDevice17,1"
        private const val VISIONOS_OS_VERSION = "26.6.0.23O770"
        private const val VISIONOS_USER_AGENT_VERSION = "26_6_0"

        private const val TV_SAMSUNG_CLIENT_ID = "7"
        private const val TV_SAMSUNG_CLIENT_NAME = "TVHTML5"
        private const val TV_SAMSUNG_CLIENT_VERSION = "5.20260707"
        private const val TV_SAMSUNG_USER_AGENT =
            "Mozilla/5.0 (SMART-TV; Linux; Tizen 2.4.0) " +
                "AppleWebKit/538.1 (KHTML, like Gecko) Version/2.4.0 TV Safari/538.1"

        private const val IOS_CLIENT_ID = "5"
        private const val IOS_CLIENT_NAME = "IOS"
        private const val IOS_CLIENT_VERSION = "21.03.2"
        private const val IOS_DEVICE_MODEL = "iPhone16,2"
        private const val IOS_OS_VERSION = "18.3.2.22D82"
        private const val IOS_USER_AGENT_VERSION = "18_3_2"

        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/116.0.0.0 Safari/537.36"

        private val json = Json { ignoreUnknownKeys = true }
        private val innerTubeCapture = ThreadLocal<MutableList<CapturedInnerTubeResponse>?>()

        @Volatile
        internal var probeCookieHeader: String? = null

        @Volatile
        private var instance: YoutubeOkHttpDownloader? = null

        fun init(builder: OkHttpClient.Builder? = null): YoutubeOkHttpDownloader =
            YoutubeOkHttpDownloader(builder ?: OkHttpClient.Builder()).also {
                instance = it
            }

        fun getInstance(): YoutubeOkHttpDownloader = instance ?: synchronized(this) {
            instance ?: init()
        }

        internal fun <T> withInnerTubeCapture(
            block: () -> T,
        ): Pair<T, List<CapturedInnerTubeResponse>> {
            val previous = innerTubeCapture.get()
            val list = mutableListOf<CapturedInnerTubeResponse>()
            innerTubeCapture.set(list)
            return try {
                block() to list.toList()
            } finally {
                if (previous != null) {
                    innerTubeCapture.set(previous)
                } else {
                    innerTubeCapture.remove()
                }
            }
        }

        private fun isYoutubeHostUrl(url: String): Boolean {
            val lower = url.lowercase(Locale.ROOT)
            return lower.contains(".youtube.com/") ||
                lower.contains("//youtube.com/") ||
                lower.contains("youtubei.googleapis.com/")
        }

        private fun isPlayerEndpointUrl(url: String): Boolean =
            url.contains("/youtubei/v1/player") || url.contains("/youtubei/v1/reel/reel_item_watch")

        private fun parseRequestContext(requestBytes: ByteArray?): Pair<String?, String?> {
            if (requestBytes == null || requestBytes.isEmpty()) return null to null
            return runCatching {
                val root = json.parseToJsonElement(requestBytes.toString(Charsets.UTF_8)).jsonObject
                val directCpn = root["cpn"]?.jsonPrimitive?.content
                val reelCpn = (root["playerRequest"] as? JsonObject)
                    ?.get("cpn")
                    ?.jsonPrimitive
                    ?.content
                val clientName = (root["context"] as? JsonObject)
                    ?.get("client")
                    ?.let { it as? JsonObject }
                    ?.get("clientName")
                    ?.jsonPrimitive
                    ?.content
                (directCpn ?: reelCpn) to clientName
            }.getOrDefault(null to null)
        }
    }
}

object YoutubeExtractorInitializer {
    private val lock = Any()

    @Volatile
    private var initialized = false

    fun ensureInitialized(clientBuilder: OkHttpClient.Builder? = null) {
        if (initialized) return
        synchronized(lock) {
            if (initialized) return
            val downloader = if (clientBuilder != null) {
                YoutubeOkHttpDownloader.init(clientBuilder)
            } else {
                YoutubeOkHttpDownloader.getInstance()
            }
            val locale = Locale.getDefault()
            val countryCode = locale.country.takeIf { it.isNotBlank() } ?: "US"
            NewPipe.init(
                downloader,
                Localization.fromLocale(locale),
                ContentCountry(countryCode),
            )
            YoutubeParsingHelper.setConsentAccepted(true)
            initialized = true
        }
    }
}
