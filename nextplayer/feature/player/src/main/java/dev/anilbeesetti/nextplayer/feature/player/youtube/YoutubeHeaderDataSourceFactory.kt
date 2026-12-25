package dev.anilbeesetti.nextplayer.feature.player.youtube

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import dev.anilbeesetti.nextplayer.core.model.HttpHeaderSanitizer
import java.util.Locale
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper

object YoutubeStreamHeaders {

    fun headersForUrl(
        url: String,
        baseHeaders: Map<String, String> = emptyMap(),
    ): Map<String, String> {
        val clientHeaders = linkedMapOf<String, String>()
        when {
            YoutubeParsingHelper.isAndroidStreamingUrl(url) -> {
                YoutubeParsingHelper.getAndroidUserAgent(null)
                    ?.takeIf { it.isNotBlank() }
                    ?.let { ua -> clientHeaders["User-Agent"] = ua }
            }

            YoutubeParsingHelper.isIosStreamingUrl(url) -> {
                YoutubeParsingHelper.getIosUserAgent(null)
                    ?.takeIf { it.isNotBlank() }
                    ?.let { ua -> clientHeaders["User-Agent"] = ua }
            }

            YoutubeParsingHelper.isVisionOsStreamingUrl(url) -> {
                YoutubeParsingHelper.getVisionOsUserAgent(null)
                    ?.takeIf { it.isNotBlank() }
                    ?.let { ua -> clientHeaders["User-Agent"] = ua }
            }

            YoutubeParsingHelper.isWebStreamingUrl(url) ||
                YoutubeParsingHelper.isWebEmbeddedPlayerStreamingUrl(url) -> {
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

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        delegate.read(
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
