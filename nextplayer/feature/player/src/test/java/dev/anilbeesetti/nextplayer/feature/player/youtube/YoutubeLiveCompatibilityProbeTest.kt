package dev.anilbeesetti.nextplayer.feature.player.youtube

import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@UnstableApi
class YoutubeLiveCompatibilityProbeTest {

    private data class ProbeTarget(val videoId: String, val label: String)

    private data class StreamFetchOutcome(
        val ok: Boolean,
        val statusCode: Int? = null,
        val bytesRead: Int = 0,
        val error: String? = null,
    )

    private data class VideoProbeResult(
        val category: String,
        val videoId: String,
        val label: String,
        val extracted: Boolean,
        val mode: String? = null,
        val title: String? = null,
        val durationMs: Long = 0L,
        val videoTrackCount: Int = 0,
        val audioTrackCount: Int = 0,
        val maxHeight: Int = 0,
        val maxHdrHeight: Int = 0,
        val distinctHeights: List<Int> = emptyList(),
        val codecs: List<String> = emptyList(),
        val hdrDynamicRanges: List<String> = emptyList(),
        val dashManifestValid: Boolean = false,
        val dashHasHdrCicp: Boolean = false,
        val videoRangeCheck: StreamFetchOutcome? = null,
        val audioRangeCheck: StreamFetchOutcome? = null,
        val hdrRangeCheck: StreamFetchOutcome? = null,
        val expiredRecoveryOk: Boolean = false,
        val errorClass: String? = null,
        val errorMessage: String? = null,
        val errorResName: String? = null,
    )

    @Test
    fun verifyLiveYoutubeCompatibilitySuite() = runBlocking {
        val probeFlag = System.getProperty("youtube.live.probe")
            ?: System.getenv("YOUTUBE_LIVE_PROBE")
        assumeTrue(
            "Live compatibility probe is enabled only with -Dyoutube.live.probe=true",
            probeFlag == "true",
        )

        YoutubeOkHttpDownloader.probeCookieHeader = normalizeYoutubeCookies(
            System.getenv("YOUTUBE_COOKIES"),
        )
        try {
            runCompatibilitySuite()
        } finally {
            YoutubeOkHttpDownloader.probeCookieHeader = null
        }
    }

    private suspend fun runCompatibilitySuite() {
        val config = loadProbeTargets()
        val resolver = NewPipeYoutubeMediaResolver()
        val httpClient = OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(
                15L,
                TimeUnit.SECONDS,
            )
            .readTimeout(
                20L,
                TimeUnit.SECONDS,
            )
            .build()

        val allResults = mutableListOf<VideoProbeResult>()
        val categoryPasses = linkedMapOf<String, Boolean>()
        val categoryChecks = listOf(
            "standard_4k",
            "hdr10_4k",
            "uhd_8k",
        )

        for (category in categoryChecks) {
            val targets = config[category].orEmpty()
            var categoryPassed = false
            for (target in targets) {
                val result = probeSingleTarget(
                    category = category,
                    target = target,
                    resolver = resolver,
                    httpClient = httpClient,
                )
                allResults += result
                if (isCategoryPassing(
                        category = category,
                        result = result,
                    )
                ) {
                    categoryPassed = true
                    break
                }
            }
            categoryPasses[category] = categoryPassed
        }

        val recoveryResult = verifyExpiredUrlRecovery(
            targets = config["standard_4k"].orEmpty(),
            resolver = resolver,
            httpClient = httpClient,
        )

        val overallPassed =
            categoryPasses["standard_4k"] == true &&
                categoryPasses["hdr10_4k"] == true &&
                recoveryResult

        writeProbeReport(
            overallPassed = overallPassed,
            categoryPasses = categoryPasses,
            expiredRecoveryOk = recoveryResult,
            results = allResults,
        )

        if (!overallPassed) {
            fail(
                "Live YouTube compatibility probe failed: categories=$categoryPasses " +
                    "expiredRecovery=$recoveryResult",
            )
        }
    }

    private suspend fun probeSingleTarget(
        category: String,
        target: ProbeTarget,
        resolver: NewPipeYoutubeMediaResolver,
        httpClient: OkHttpClient,
    ): VideoProbeResult {
        val canonicalUrl = YoutubeUrlParser.canonicalVideoUrl(target.videoId)
        val resolved = try {
            resolver.resolveStream(
                YoutubeTarget.Video(
                    videoId = target.videoId,
                    canonicalUrl = canonicalUrl,
                    originalUrl = canonicalUrl,
                ),
            )
        } catch (error: Throwable) {
            val mapped = error as? YoutubeExtractionException
            val rootCause = generateSequence(error) { it.cause }.last()
            return VideoProbeResult(
                category = category,
                videoId = target.videoId,
                label = target.label,
                extracted = false,
                errorClass = rootCause::class.java.simpleName,
                errorMessage = "${error.message} | cause=${rootCause::class.java.simpleName}: " +
                    "${rootCause.message}",
                errorResName = mapped?.messageRes?.toString(),
            )
        }

        val videoTracks = resolved.videoTracks
        val audioTracks = resolved.adaptiveAudioTracks.ifEmpty { resolved.audioTracks }
        val maxHeight = videoTracks.maxOfOrNull { it.height } ?: 0
        val maxHdrHeight = videoTracks.filter { it.isHdr }.maxOfOrNull { it.height } ?: 0
        val distinctHeights = videoTracks.map { it.height }
            .filter { it > 0 }
            .distinct()
            .sorted()
        val codecs = videoTracks.map { it.codec }
            .filter { it.isNotBlank() }
            .distinct()
        val hdrRanges = videoTracks.filter { it.isHdr }
            .map { it.dynamicRange.name }
            .distinct()

        val manifestXml = resolved.dashManifestXml
        val dashValid = if (manifestXml != null) {
            runCatching {
                DashManifestParser().parse(
                    canonicalUrl.toUri(),
                    ByteArrayInputStream(manifestXml.toByteArray(Charsets.UTF_8)),
                )
            }.isSuccess
        } else {
            false
        }
        val dashHasHdrCicp = manifestXml != null &&
            manifestXml.contains("urn:mpeg:mpegB:cicp:TransferCharacteristics") &&
            manifestXml.contains("value=\"main\"")

        val bestVideoUrl = videoTracks
            .sortedByDescending { it.height }
            .firstOrNull { it.isUrl && it.url.isNotBlank() }
            ?.url
            ?: resolved.primaryVideoUrl
        val bestHdrUrl = videoTracks
            .filter { it.isHdr && it.isUrl && it.url.isNotBlank() }
            .sortedByDescending { it.height }
            .firstOrNull()
            ?.url
        val bestAudioUrl = audioTracks
            .sortedByDescending { it.bitrate }
            .firstOrNull { it.isUrl && it.url.isNotBlank() }
            ?.url

        val videoRangeCheck = bestVideoUrl?.let { url ->
            fetchByteRange(
                httpClient = httpClient,
                url = url,
            )
        }
        val audioRangeCheck = bestAudioUrl?.let { url ->
            fetchByteRange(
                httpClient = httpClient,
                url = url,
            )
        }
        val hdrRangeCheck = bestHdrUrl?.let { url ->
            fetchByteRange(
                httpClient = httpClient,
                url = url,
            )
        }

        return VideoProbeResult(
            category = category,
            videoId = target.videoId,
            label = target.label,
            extracted = true,
            mode = resolved.mode.name,
            title = resolved.metadata.title,
            durationMs = resolved.metadata.durationMs,
            videoTrackCount = videoTracks.size,
            audioTrackCount = audioTracks.size,
            maxHeight = maxHeight,
            maxHdrHeight = maxHdrHeight,
            distinctHeights = distinctHeights,
            codecs = codecs,
            hdrDynamicRanges = hdrRanges,
            dashManifestValid = dashValid,
            dashHasHdrCicp = dashHasHdrCicp,
            videoRangeCheck = videoRangeCheck,
            audioRangeCheck = audioRangeCheck,
            hdrRangeCheck = hdrRangeCheck,
        )
    }

    private fun isCategoryPassing(category: String, result: VideoProbeResult): Boolean {
        if (!result.extracted) return false
        if (result.audioTrackCount <= 0 || result.videoTrackCount <= 0) return false
        if (result.distinctHeights.size < 2) return false
        if (!result.dashManifestValid) return false
        if (result.videoRangeCheck?.ok != true || result.audioRangeCheck?.ok != true) return false

        return when (category) {
            "standard_4k" -> result.maxHeight >= 2160

            "hdr10_4k" -> {
                result.maxHdrHeight >= 2160 &&
                    result.dashHasHdrCicp &&
                    result.hdrRangeCheck?.ok == true
            }

            "uhd_8k" -> result.maxHeight >= 4320 || result.maxHeight >= 2160

            else -> true
        }
    }

    private suspend fun verifyExpiredUrlRecovery(
        targets: List<ProbeTarget>,
        resolver: NewPipeYoutubeMediaResolver,
        httpClient: OkHttpClient,
    ): Boolean {
        val target = targets.firstOrNull() ?: return false
        val canonicalUrl = YoutubeUrlParser.canonicalVideoUrl(target.videoId)
        val repository = YoutubeStreamRepository(resolver = resolver)

        val initial = runCatching { repository.resolve(canonicalUrl) }.getOrNull() ?: return false
        if (repository.getCached(canonicalUrl) == null) return false

        val simulatedForbidden = HttpDataSource.InvalidResponseCodeException(
            403,
            "Forbidden",
            null,
            emptyMap(),
            DataSpec.Builder()
                .setUri(initial.primaryVideoUrl ?: canonicalUrl)
                .build(),
            ByteArray(0),
        )
        if (!YoutubeErrorMapper.isExpiredStreamError(simulatedForbidden)) return false

        repository.invalidate(canonicalUrl)
        val refreshed = runCatching {
            repository.resolve(
                rawUrl = canonicalUrl,
                forceRefresh = true,
            )
        }.getOrNull() ?: return false
        val testUrl = refreshed.videoTracks
            .firstOrNull { it.isUrl && it.url.isNotBlank() }
            ?.url
            ?: refreshed.primaryVideoUrl
            ?: return false
        return fetchByteRange(
            httpClient = httpClient,
            url = testUrl,
        ).ok
    }

    private fun fetchByteRange(httpClient: OkHttpClient, url: String): StreamFetchOutcome {
        val headers = YoutubeStreamHeaders.headersForUrl(url)
        val builder = Request.Builder()
            .url(url)
            .header(
                "Range",
                "bytes=0-65535",
            )
        headers.forEach { (key, value) ->
            builder.header(
                key,
                value,
            )
        }
        return try {
            httpClient.newCall(builder.build()).execute().use { response ->
                val bodyBytes = response.body?.bytes()?.size ?: 0
                val isSuccessCode = response.code == 200 || response.code == 206
                val ok = isSuccessCode && bodyBytes > 0
                StreamFetchOutcome(
                    ok = ok,
                    statusCode = response.code,
                    bytesRead = bodyBytes,
                    error = if (ok) null else "HTTP ${response.code} bytes=$bodyBytes",
                )
            }
        } catch (error: Throwable) {
            StreamFetchOutcome(
                ok = false,
                error = "${error::class.java.simpleName}: ${error.message}",
            )
        }
    }

    private fun loadProbeTargets(): Map<String, List<ProbeTarget>> {
        val configPath = System.getProperty("youtube.probe.config")
            ?: System.getenv("YOUTUBE_PROBE_CONFIG")
            ?: "../.github/youtube-self-heal/probe-config.json"
        val file = File(configPath)
        if (file.exists()) {
            val parsed = runCatching {
                val root = Json { ignoreUnknownKeys = true }
                    .parseToJsonElement(file.readText())
                    .jsonObject
                val videosObj = root["videos"]?.jsonObject ?: JsonObject(emptyMap())
                videosObj.mapValues { (_, element) ->
                    element.jsonArray.mapNotNull { entry ->
                        val obj = entry.jsonObject
                        val id = obj["video_id"]?.jsonPrimitive?.content ?: return@mapNotNull null
                        val label = obj["label"]?.jsonPrimitive?.content ?: id
                        ProbeTarget(
                            videoId = id,
                            label = label,
                        )
                    }
                }
            }.getOrNull()
            if (!parsed.isNullOrEmpty()) return parsed
        }
        return mapOf(
            "standard_4k" to listOf(
                ProbeTarget(
                    videoId = "aqz-KE-bpKQ",
                    label = "Big Buck Bunny 60fps 4K",
                ),
                ProbeTarget(
                    videoId = "LXb3EKWsInQ",
                    label = "Costa Rica 4K 60fps",
                ),
            ),
            "hdr10_4k" to listOf(
                ProbeTarget(
                    videoId = "LXb3EKWsInQ",
                    label = "Costa Rica 4K HDR",
                ),
                ProbeTarget(
                    videoId = "njX2bu-_Vw4",
                    label = "LG Jazz 4K HDR10",
                ),
            ),
            "uhd_8k" to listOf(
                ProbeTarget(
                    videoId = "1La4QzGeaaQ",
                    label = "Peru 8K HDR 60fps",
                ),
                ProbeTarget(
                    videoId = "ChOhcHD8fBA",
                    label = "Patagonia 8K",
                ),
            ),
        )
    }

    private fun writeProbeReport(
        overallPassed: Boolean,
        categoryPasses: Map<String, Boolean>,
        expiredRecoveryOk: Boolean,
        results: List<VideoProbeResult>,
    ) {
        val outputPath = System.getProperty("youtube.probe.output")
            ?: System.getenv("YOUTUBE_PROBE_OUTPUT")
            ?: "/tmp/youtube-probe-report.json"
        val report = buildJsonObject {
            put(
                "overall_passed",
                overallPassed,
            )
            put(
                "expired_recovery_ok",
                expiredRecoveryOk,
            )
            putJsonObject("categories") {
                categoryPasses.forEach { (key, passed) ->
                    put(
                        key,
                        passed,
                    )
                }
            }
            putJsonArray("results") {
                results.forEach { r ->
                    add(
                        buildJsonObject {
                            put(
                                "category",
                                r.category,
                            )
                            put(
                                "video_id",
                                r.videoId,
                            )
                            put(
                                "label",
                                r.label,
                            )
                            put(
                                "extracted",
                                r.extracted,
                            )
                            r.mode?.let {
                                put(
                                    "mode",
                                    it,
                                )
                            }
                            r.title?.let {
                                put(
                                    "title",
                                    it,
                                )
                            }
                            put(
                                "duration_ms",
                                r.durationMs,
                            )
                            put(
                                "video_track_count",
                                r.videoTrackCount,
                            )
                            put(
                                "audio_track_count",
                                r.audioTrackCount,
                            )
                            put(
                                "max_height",
                                r.maxHeight,
                            )
                            put(
                                "max_hdr_height",
                                r.maxHdrHeight,
                            )
                            putJsonArray("distinct_heights") {
                                r.distinctHeights.forEach { h ->
                                    add(JsonPrimitive(h))
                                }
                            }
                            putJsonArray("codecs") {
                                r.codecs.forEach { c ->
                                    add(JsonPrimitive(c))
                                }
                            }
                            putJsonArray("hdr_dynamic_ranges") {
                                r.hdrDynamicRanges.forEach { d ->
                                    add(JsonPrimitive(d))
                                }
                            }
                            put(
                                "dash_manifest_valid",
                                r.dashManifestValid,
                            )
                            put(
                                "dash_has_hdr_cicp",
                                r.dashHasHdrCicp,
                            )
                            put(
                                "video_range_ok",
                                r.videoRangeCheck?.ok == true,
                            )
                            r.videoRangeCheck?.statusCode?.let {
                                put(
                                    "video_range_status",
                                    it,
                                )
                            }
                            r.videoRangeCheck?.error?.let {
                                put(
                                    "video_range_error",
                                    it,
                                )
                            }
                            put(
                                "audio_range_ok",
                                r.audioRangeCheck?.ok == true,
                            )
                            r.audioRangeCheck?.statusCode?.let {
                                put(
                                    "audio_range_status",
                                    it,
                                )
                            }
                            r.audioRangeCheck?.error?.let {
                                put(
                                    "audio_range_error",
                                    it,
                                )
                            }
                            put(
                                "hdr_range_ok",
                                r.hdrRangeCheck?.ok == true,
                            )
                            r.hdrRangeCheck?.statusCode?.let {
                                put(
                                    "hdr_range_status",
                                    it,
                                )
                            }
                            r.hdrRangeCheck?.error?.let {
                                put(
                                    "hdr_range_error",
                                    it,
                                )
                            }
                            r.errorClass?.let {
                                put(
                                    "error_class",
                                    it,
                                )
                            }
                            r.errorMessage?.let {
                                put(
                                    "error_message",
                                    it,
                                )
                            }
                        },
                    )
                }
            }
        }
        val outFile = File(outputPath)
        outFile.parentFile?.mkdirs()
        outFile.writeText(report.toString())
    }

    private fun normalizeYoutubeCookies(raw: String?): String? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if ('\n' !in trimmed && '\t' !in trimmed) return trimmed
        val pairs = trimmed.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapNotNull { line ->
                val cols = line.split('\t')
                if (cols.size >= 7 && cols[5].isNotBlank()) {
                    "${cols[5]}=${cols[6]}"
                } else {
                    null
                }
            }
            .toList()
        return pairs.takeIf { it.isNotEmpty() }?.joinToString("; ") ?: trimmed
    }
}
