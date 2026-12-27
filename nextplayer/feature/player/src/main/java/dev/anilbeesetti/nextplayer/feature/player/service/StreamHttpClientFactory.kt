package dev.anilbeesetti.nextplayer.feature.player.service

import android.net.Uri
import androidx.media3.common.MediaLibraryInfo
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.okhttp.OkHttpDataSource
import dev.anilbeesetti.nextplayer.core.model.HttpHeaderSanitizer
import java.util.Locale
import java.util.concurrent.TimeUnit
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response

internal class SessionCookieJar : CookieJar {
    private data class CookieKey(val domain: String, val path: String, val name: String)

    private val lock = Any()
    private val cookies = linkedMapOf<CookieKey, Cookie>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        val now = System.currentTimeMillis()
        synchronized(lock) {
            cookies.forEach { cookie ->
                val key = CookieKey(
                    domain = cookie.domain,
                    path = cookie.path,
                    name = cookie.name,
                )
                if (cookie.expiresAt <= now) {
                    this.cookies.remove(key)
                } else {
                    this.cookies[key] = cookie
                }
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> = emptyList()

    fun matchingCookies(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        return synchronized(lock) {
            val iterator = cookies.entries.iterator()
            val matched = mutableListOf<Cookie>()
            while (iterator.hasNext()) {
                val cookie = iterator.next().value
                if (cookie.expiresAt <= now) {
                    iterator.remove()
                } else if (cookie.matches(url)) {
                    matched += cookie
                }
            }
            matched
        }
    }
}

internal class SessionCookieNetworkInterceptor(private val cookieJar: SessionCookieJar) :
    Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val jarCookies = cookieJar.matchingCookies(request.url)
        if (jarCookies.isEmpty()) {
            return chain.proceed(request)
        }
        val jarCookieHeader = jarCookies.joinToString(separator = "; ") { cookie ->
            "${cookie.name}=${cookie.value}"
        }
        val mergedCookieHeader = HttpHeaderSanitizer.mergeCookieHeaders(
            request.header("Cookie"),
            jarCookieHeader,
        )
        if (mergedCookieHeader.isNullOrEmpty()) {
            return chain.proceed(request)
        }
        val updatedRequest = request.newBuilder()
            .header(
                "Cookie",
                mergedCookieHeader,
            )
            .build()
        return chain.proceed(updatedRequest)
    }
}

@UnstableApi
internal object StreamHttpClientFactory {
    private const val CONNECT_TIMEOUT_SECONDS = 15L
    private const val READ_TIMEOUT_SECONDS = 30L

    private val baseClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .protocols(listOf(Protocol.HTTP_1_1))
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
    }

    internal fun configuredProtocols(): List<Protocol> = baseClient.protocols

    fun createHttpClient(cookieJar: SessionCookieJar = SessionCookieJar()): OkHttpClient =
        baseClient.newBuilder()
            .cookieJar(cookieJar)
            .addNetworkInterceptor(SessionCookieNetworkInterceptor(cookieJar))
            .build()

    fun createHttpDataSourceFactory(headers: Map<String, String>): DataSource.Factory {
        val sanitized = HttpHeaderSanitizer.sanitizeHeaders(headers)
        val hasUserAgent = sanitized.keys.any {
            it.equals(
                "User-Agent",
                ignoreCase = true,
            )
        }
        val client = createHttpClient()
        return OkHttpDataSource.Factory(client).apply {
            setUserAgent(if (hasUserAgent) null else MediaLibraryInfo.VERSION_SLASHY)
            if (sanitized.isNotEmpty()) {
                setDefaultRequestProperties(sanitized)
            }
        }
    }
}

@UnstableApi
internal class SchemeDispatchingHttpDataSourceFactory(
    private val httpFactory: DataSource.Factory,
    private val fallbackFactory: DataSource.Factory,
) : DataSource.Factory {
    override fun createDataSource(): DataSource = SchemeDispatchingHttpDataSource(
        httpFactory = httpFactory,
        fallbackFactory = fallbackFactory,
    )
}

@UnstableApi
private class SchemeDispatchingHttpDataSource(
    private val httpFactory: DataSource.Factory,
    private val fallbackFactory: DataSource.Factory,
) : DataSource {
    private val transferListeners = mutableListOf<TransferListener>()
    private var activeSource: DataSource? = null

    override fun open(dataSpec: DataSpec): Long {
        val isHttp = dataSpec.uri.scheme?.lowercase(Locale.ROOT) in HTTP_SCHEMES
        val target = if (isHttp) {
            httpFactory.createDataSource()
        } else {
            fallbackFactory.createDataSource()
        }
        transferListeners.forEach { target.addTransferListener(it) }
        activeSource = target
        return target.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        checkNotNull(activeSource) { "read() before open()" }.read(
            buffer,
            offset,
            length,
        )

    override fun getUri(): Uri? = activeSource?.uri

    override fun close() {
        activeSource?.close()
        activeSource = null
    }

    override fun addTransferListener(transferListener: TransferListener) {
        transferListeners += transferListener
        activeSource?.addTransferListener(transferListener)
    }

    override fun getResponseHeaders(): Map<String, List<String>> =
        activeSource?.responseHeaders ?: emptyMap()

    private companion object {
        val HTTP_SCHEMES = setOf(
            "http",
            "https",
        )
    }
}
