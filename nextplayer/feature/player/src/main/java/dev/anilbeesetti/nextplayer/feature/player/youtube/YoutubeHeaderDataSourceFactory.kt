package dev.anilbeesetti.nextplayer.feature.player.youtube

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import dev.anilbeesetti.nextplayer.core.model.HttpHeaderSanitizer
import java.net.URI
import java.util.Locale
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper

object YoutubeStreamHeaders {

    private const val ANDROID_USER_AGENT =
        "com.google.android.youtube/21.03.36 " +
            "(Linux; U; Android 16; en_US; Pixel 9 Pro; Build/BP1A.250305.019; Cronet/133.0.6876.3)"
    private const val IOS_USER_AGENT =
        "com.google.ios.youtube/21.03.2 " +
            "(iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X; en_US)"
    private const val TV_SAMSUNG_USER_AGENT =
        "Mozilla/5.0 (SMART-TV; Linux; Tizen 2.4.0) " +
            "AppleWebKit/538.1 (KHTML, like Gecko) Version/2.4.0 TV Safari/538.1"

    fun headersForUrl(
        url: String,
        baseHeaders: Map<String, String> = emptyMap(),
    ): Map<String, String> {
        val clientHeaders = linkedMapOf<String, String>()
        val clientParam = extractClientParam(url)?.uppercase(Locale.ROOT)
        when {
            clientParam == "ANDROID" -> {
                clientHeaders["User-Agent"] = ANDROID_USER_AGENT
            }

            clientParam == "IOS" -> {
                clientHeaders["User-Agent"] = IOS_USER_AGENT
            }

            YoutubeParsingHelper.isVisionOsStreamingUrl(url) || clientParam == "VISIONOS" -> {
                YoutubeParsingHelper.getVisionOsUserAgent(null)
                    ?.takeIf { it.isNotBlank() }
                    ?.let { ua -> clientHeaders["User-Agent"] = ua }
            }

            clientParam != null && clientParam.startsWith("TVHTML5") -> {
                clientHeaders["User-Agent"] = TV_SAMSUNG_USER_AGENT
                clientHeaders["Origin"] = "https://www.youtube.com"
                clientHeaders["Referer"] = "https://www.youtube.com/tv"
            }

            YoutubeParsingHelper.isWebStreamingUrl(url) ||
                clientParam == "WEB" ||
                clientParam == "MWEB" ||
                clientParam == "WEB_EMBEDDED_PLAYER" -> {
                clientHeaders["User-Agent"] = YoutubeOkHttpDownloader.DEFAULT_USER_AGENT
                YoutubeParsingHelper.getOriginReferrerHeaders("https://www.youtube.com")
                    .forEach { (key, values) ->
                        values.firstOrNull()?.let { value -> clientHeaders[key] = value }
                    }
            }

            else -> {
                clientHeaders["User-Agent"] = YoutubeOkHttpDownloader.DEFAULT_USER_AGENT
            }
        }

        return HttpHeaderSanitizer.mergeHeaders(
            baseHeaders,
            clientHeaders,
        )
    }

    private fun extractClientParam(url: String): String? {
        val rawQuery = runCatching { URI(url).rawQuery }.getOrNull() ?: return null
        return rawQuery.split('&')
            .firstOrNull { pair ->
                pair.startsWith(
                    prefix = "c=",
                    ignoreCase = true,
                )
            }
            ?.substringAfter('=')
            ?.takeIf { it.isNotBlank() }
    }
}

@UnstableApi
internal class YoutubeHeaderDataSourceFactory(
    private val delegate: DataSource.Factory,
    private val baseHeaders: Map<String, String> = emptyMap(),
) : DataSource.Factory {
    override fun createDataSource(): DataSource = YoutubeHeaderDataSource(
        delegate = delegate.createDataSource(),
        baseHeaders = baseHeaders,
    )
}

@UnstableApi
private class YoutubeHeaderDataSource(
    private val delegate: DataSource,
    private val baseHeaders: Map<String, String>,
) : DataSource {
    private val transferListeners = mutableListOf<TransferListener>()
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        val scheme = dataSpec.uri.scheme?.lowercase(Locale.ROOT)
        val effectiveSpec = if (scheme == "http" || scheme == "https") {
            val clientHeaders = YoutubeStreamHeaders.headersForUrl(
                url = dataSpec.uri.toString(),
                baseHeaders = baseHeaders,
            )
            val merged = HttpHeaderSanitizer.mergeHeaders(
                dataSpec.httpRequestHeaders,
                clientHeaders,
            )
            dataSpec.buildUpon()
                .setHttpRequestHeaders(merged)
                .build()
        } else {
            dataSpec
        }
        transferListeners.forEach { delegate.addTransferListener(it) }
        opened = true
        return delegate.open(effectiveSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = delegate.read(
        buffer,
        offset,
        length,
    )

    override fun getUri(): Uri? = delegate.uri

    override fun close() {
        if (opened) {
            opened = false
        }
        delegate.close()
    }

    override fun addTransferListener(transferListener: TransferListener) {
        transferListeners += transferListener
        if (opened) {
            delegate.addTransferListener(transferListener)
        }
    }

    override fun getResponseHeaders(): Map<String, List<String>> = delegate.responseHeaders
}
