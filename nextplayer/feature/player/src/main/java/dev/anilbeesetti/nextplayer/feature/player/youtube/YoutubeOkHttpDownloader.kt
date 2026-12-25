package dev.anilbeesetti.nextplayer.feature.player.youtube

import java.util.Locale
import java.util.concurrent.TimeUnit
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

class YoutubeOkHttpDownloader private constructor(
    builder: OkHttpClient.Builder,
) : Downloader() {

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
            return Response(
                response.code,
                response.message,
                response.headers.toMultimap(),
                responseBodyToReturn,
                latestUrl,
            )
        }
    }

    companion object {
        private const val CONNECT_TIMEOUT_SECONDS = 15L
        private const val READ_TIMEOUT_SECONDS = 30L
        private const val HTTP_TOO_MANY_REQUESTS = 429

        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/116.0.0.0 Safari/537.36"

        @Volatile
        private var instance: YoutubeOkHttpDownloader? = null

        fun init(builder: OkHttpClient.Builder? = null): YoutubeOkHttpDownloader =
            YoutubeOkHttpDownloader(builder ?: OkHttpClient.Builder()).also {
                instance = it
            }

        fun getInstance(): YoutubeOkHttpDownloader =
            instance ?: synchronized(this) {
                instance ?: init()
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
