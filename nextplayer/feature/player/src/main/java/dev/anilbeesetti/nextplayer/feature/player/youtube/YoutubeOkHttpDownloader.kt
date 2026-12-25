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

    internal fun fetchVisionOsFallbackResponse(
        videoId: String,
        localization: Localization = Localization.DEFAULT,
        contentCountry: ContentCountry = ContentCountry.DEFAULT,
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
        val userAgent = "com.google.visionos.youtube/$VISIONOS_CLIENT_VERSION" +
            "($VISIONOS_DEVICE_MODEL; U; CPU visionOS $VISIONOS_USER_AGENT_VERSION " +
            "like Mac OS X; $region)"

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

        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/116.0.0.0 Safari/537.36"

        private val json = Json { ignoreUnknownKeys = true }
        private val innerTubeCapture = ThreadLocal<MutableList<CapturedInnerTubeResponse>?>()

        @Volatile
        private var instance: YoutubeOkHttpDownloader? = null

        fun init(builder: OkHttpClient.Builder? = null): YoutubeOkHttpDownloader =
            YoutubeOkHttpDownloader(builder ?: OkHttpClient.Builder()).also {
                instance = it
            }

        fun getInstance(): YoutubeOkHttpDownloader = instance ?: synchronized(this) {
            instance ?: init()
        }

        internal inline fun <T> withInnerTubeCapture(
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
