package dev.anilbeesetti.nextplayer.feature.player.youtube

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import org.schabi.newpipe.extractor.services.youtube.YoutubeJavaScriptPlayerManager

internal object YoutubeInnerTubeParser {

    private val json = Json { ignoreUnknownKeys = true }
    private val codecsRegex = Regex(
        pattern = "codecs\\s*=\\s*\"?([^\";]+)\"?",
        option = RegexOption.IGNORE_CASE,
    )

    fun extractVisitorData(responses: List<CapturedInnerTubeResponse>): String? {
        for (captured in responses.sortedBy { clientPriority(it.clientName) }) {
            val root = runCatching {
                json.parseToJsonElement(captured.responseBody) as? JsonObject
            }.getOrNull() ?: continue
            val player = (root["playerResponse"] as? JsonObject) ?: root
            val responseContext = player["responseContext"] as? JsonObject ?: continue
            val visitorData = responseContext.string("visitorData")
            if (visitorData != null) return visitorData
        }
        return null
    }

    fun hasHighResolutionHdrTrack(tracks: List<YoutubeVideoTrack>): Boolean =
        tracks.any { it.isHdr && it.height > 1080 }

    fun needsHighResHdrSupplement(tracks: List<YoutubeVideoTrack>): Boolean {
        val hasHdrOrUltraHd = tracks.any { it.isHdr } || tracks.any { it.height >= 1440 }
        return !hasHighResolutionHdrTrack(tracks) && hasHdrOrUltraHd
    }

    fun hasValidVisionOsStreamingData(
        expectedVideoId: String,
        responses: List<CapturedInnerTubeResponse>,
    ): Boolean = responses.any { captured ->
        if (!captured.clientName.equals(
                "VISIONOS",
                ignoreCase = true,
            )
        ) {
            return@any false
        }
        val player = unwrapPlayerResponse(
            responseBody = captured.responseBody,
            expectedVideoId = expectedVideoId,
        ) ?: return@any false
        val streamingData = player["streamingData"] as? JsonObject ?: return@any false
        val adaptiveFormats = streamingData["adaptiveFormats"] as? JsonArray ?: return@any false
        adaptiveFormats.isNotEmpty()
    }

    fun parseVideoTracks(
        expectedVideoId: String,
        responses: List<CapturedInnerTubeResponse>,
        urlFinalizer: (String, String, String?) -> String? = ::finalizeStreamingUrl,
        signatureDeobfuscator: (String, String) -> String? = ::deobfuscateSignature,
    ): List<YoutubeVideoTrack> {
        val tracks = mutableListOf<YoutubeVideoTrack>()
        for (captured in responses.sortedBy { clientPriority(it.clientName) }) {
            val player = unwrapPlayerResponse(
                responseBody = captured.responseBody,
                expectedVideoId = expectedVideoId,
            ) ?: continue
            val streamingData = player["streamingData"] as? JsonObject ?: continue
            val adaptiveFormats = streamingData["adaptiveFormats"] as? JsonArray ?: continue

            for (element in adaptiveFormats) {
                val formatObj = element as? JsonObject ?: continue
                parseAdaptiveVideoTrack(
                    expectedVideoId = expectedVideoId,
                    formatObj = formatObj,
                    cpn = captured.cpn,
                    urlFinalizer = urlFinalizer,
                    signatureDeobfuscator = signatureDeobfuscator,
                )?.let(tracks::add)
            }
        }
        return tracks
    }

    fun mergeVideoTracks(
        extractorTracks: List<YoutubeVideoTrack>,
        rawTracks: List<YoutubeVideoTrack>,
    ): List<YoutubeVideoTrack> {
        if (rawTracks.isEmpty()) return extractorTracks

        val rawByItag = rawTracks.groupBy { it.itag }
        val merged = mutableListOf<YoutubeVideoTrack>()
        val seenKeys = hashSetOf<TrackIdentityKey>()

        for (track in extractorTracks) {
            val matchingRaw = rawByItag[track.itag]?.firstOrNull { raw ->
                raw.width == track.width && raw.height == track.height
            } ?: rawByItag[track.itag]?.firstOrNull()

            val effectiveColorInfo = track.colorInfo ?: matchingRaw?.colorInfo
            val resolvedDynamicRange = matchingRaw?.dynamicRange
                ?: YoutubeHdrCodecUtils.resolveDynamicRange(
                    itag = track.itag,
                    codec = track.codec,
                    mimeType = track.mimeType,
                    colorInfo = effectiveColorInfo,
                )
            val normalizedCodec = YoutubeHdrCodecUtils.normalizeCodecForDash(
                codec = track.codec.ifBlank { matchingRaw?.codec.orEmpty() },
                dynamicRange = resolvedDynamicRange,
                colorInfo = effectiveColorInfo,
                width = track.width,
                height = track.height,
                fps = track.fps,
            )
            val enriched = track.copy(
                codec = normalizedCodec,
                dynamicRange = resolvedDynamicRange,
                colorInfo = effectiveColorInfo,
            )
            if (seenKeys.add(enriched.identityKey())) {
                merged += enriched
            }
        }

        for (raw in rawTracks) {
            if (seenKeys.add(raw.identityKey())) {
                merged += raw
            }
        }

        return merged
    }

    private fun parseAdaptiveVideoTrack(
        expectedVideoId: String,
        formatObj: JsonObject,
        cpn: String?,
        urlFinalizer: (String, String, String?) -> String?,
        signatureDeobfuscator: (String, String) -> String?,
    ): YoutubeVideoTrack? {
        val rawMimeType = formatObj.string("mimeType")?.trim().orEmpty()
        if (!rawMimeType.lowercase(Locale.ROOT).startsWith("video/")) return null

        val streamType = formatObj.string("type")
        if (streamType.equals(
                "FORMAT_STREAM_TYPE_OTF",
                ignoreCase = true,
            )
        ) {
            return null
        }

        val drmFamilies = formatObj["drmFamilies"] as? JsonArray
        if (drmFamilies != null && drmFamilies.isNotEmpty()) return null

        val rawUrl = resolveRawStreamingUrl(
            expectedVideoId = expectedVideoId,
            formatObj = formatObj,
            signatureDeobfuscator = signatureDeobfuscator,
        ) ?: return null
        val itag = formatObj.int("itag") ?: return null
        if (itag <= 0) return null

        val containerMime = rawMimeType.substringBefore(';').trim()
        val rawCodec = extractCodec(rawMimeType).orEmpty()
        val qualityLabel = formatObj.string("qualityLabel") ?: formatObj.string("quality")
        val colorInfo = parseColorInfo(formatObj["colorInfo"] as? JsonObject)
        val dynamicRange = YoutubeHdrCodecUtils.resolveDynamicRange(
            itag = itag,
            codec = rawCodec,
            mimeType = containerMime,
            qualityLabel = qualityLabel,
            colorInfo = colorInfo,
        )

        val width = formatObj.int("width") ?: 0
        val height = formatObj.int("height") ?: 0
        val fps = formatObj.int("fps") ?: 0
        val bitrate = formatObj.int("bitrate")?.takeIf { it > 0 }
            ?: formatObj.int("averageBitrate")?.takeIf { it > 0 }
            ?: 0

        val normalizedCodec = YoutubeHdrCodecUtils.normalizeCodecForDash(
            codec = rawCodec,
            dynamicRange = dynamicRange,
            colorInfo = colorInfo,
            width = width,
            height = height,
            fps = fps,
        )

        val finalizedUrl = urlFinalizer(
            expectedVideoId,
            rawUrl,
            cpn,
        )?.takeIf { it.isNotBlank() } ?: return null

        val initRange = formatObj["initRange"] as? JsonObject
        val indexRange = formatObj["indexRange"] as? JsonObject
        val initStart = initRange?.int("start") ?: -1
        val initEnd = initRange?.int("end") ?: -1
        val indexStart = indexRange?.int("start") ?: -1
        val indexEnd = indexRange?.int("end") ?: -1
        val approxDurationMs = formatObj.long("approxDurationMs") ?: -1L

        return YoutubeVideoTrack(
            id = itag.toString(),
            itag = itag,
            url = finalizedUrl,
            mimeType = containerMime,
            codec = normalizedCodec,
            width = width,
            height = height,
            fps = fps,
            bitrate = bitrate,
            initStart = initStart,
            initEnd = initEnd,
            indexStart = indexStart,
            indexEnd = indexEnd,
            approxDurationMs = approxDurationMs,
            isUrl = true,
            dynamicRange = dynamicRange,
            colorInfo = colorInfo,
        )
    }

    private fun resolveRawStreamingUrl(
        expectedVideoId: String,
        formatObj: JsonObject,
        signatureDeobfuscator: (String, String) -> String?,
    ): String? {
        val directUrl = formatObj.string("url")
        if (directUrl != null) return directUrl

        val cipherString = formatObj.string("signatureCipher")
            ?: formatObj.string("cipher")
            ?: return null

        val params = linkedMapOf<String, String>()
        for (pair in cipherString.split('&')) {
            val idx = pair.indexOf('=')
            if (idx <= 0) continue
            val key = pair.substring(
                0,
                idx,
            )
            val rawValue = pair.substring(idx + 1)
            val decodedValue = runCatching {
                URLDecoder.decode(
                    rawValue,
                    Charsets.UTF_8.name(),
                )
            }.getOrNull() ?: continue
            params[key] = decodedValue
        }

        val baseUrl = params["url"]?.takeIf { it.isNotBlank() } ?: return null
        val encryptedSig = params["s"]?.takeIf { it.isNotBlank() } ?: return null
        val sigParamName = params["sp"]?.takeIf { it.isNotBlank() } ?: "signature"

        val deobfuscatedSig = signatureDeobfuscator(
            expectedVideoId,
            encryptedSig,
        )?.takeIf { it.isNotBlank() } ?: return null

        val encodedSig = URLEncoder.encode(
            deobfuscatedSig,
            Charsets.UTF_8.name(),
        ).replace(
            "+",
            "%20",
        )
        val encodedParam = URLEncoder.encode(
            sigParamName,
            Charsets.UTF_8.name(),
        )
        val separator = if (baseUrl.contains('?')) '&' else '?'
        return "$baseUrl$separator$encodedParam=$encodedSig"
    }

    private fun clientPriority(clientName: String?): Int =
        when (clientName?.uppercase(Locale.ROOT)) {
            "VISIONOS" -> 0
            "TVHTML5" -> 1
            "IOS" -> 2
            "ANDROID" -> 3
            else -> 4
        }

    private fun unwrapPlayerResponse(responseBody: String, expectedVideoId: String): JsonObject? {
        val root = runCatching {
            json.parseToJsonElement(responseBody) as? JsonObject
        }.getOrNull() ?: return null

        val player = (root["playerResponse"] as? JsonObject) ?: root
        val playabilityStatus = (player["playabilityStatus"] as? JsonObject)?.string("status")
        if (playabilityStatus != null &&
            !playabilityStatus.equals(
                "OK",
                ignoreCase = true,
            )
        ) {
            return null
        }

        val responseVideoId = (player["videoDetails"] as? JsonObject)?.string("videoId")
        if (responseVideoId != null && responseVideoId != expectedVideoId) {
            return null
        }

        return player
    }

    private fun parseColorInfo(colorObj: JsonObject?): YoutubeColorInfo? {
        if (colorObj == null) return null
        val primaries = colorObj.string("primaries")
        val transfer = colorObj.string("transferCharacteristics")
        val matrix = colorObj.string("matrixCoefficients")
        if (primaries == null && transfer == null && matrix == null) return null
        return YoutubeColorInfo(
            primaries = primaries,
            transferCharacteristics = transfer,
            matrixCoefficients = matrix,
        )
    }

    private fun extractCodec(mimeType: String): String? {
        val match = codecsRegex.find(mimeType) ?: return null
        return match.groupValues[1]
            .substringBefore(',')
            .trim()
            .takeIf { it.isNotEmpty() }
    }

    internal fun deobfuscateSignature(videoId: String, obfuscatedSig: String): String? =
        runCatching {
            YoutubeJavaScriptPlayerManager.deobfuscateSignature(
                videoId,
                obfuscatedSig,
            )
        }.getOrNull()

    internal fun finalizeStreamingUrl(videoId: String, rawUrl: String, cpn: String?): String? {
        val deobfuscated = runCatching {
            YoutubeJavaScriptPlayerManager.getUrlWithThrottlingParameterDeobfuscated(
                videoId,
                rawUrl,
            )
        }.getOrNull() ?: return null

        val cleanCpn = cpn?.trim()?.takeIf { it.isNotEmpty() } ?: return deobfuscated
        if (hasQueryParam(
                deobfuscated,
                "cpn",
            )
        ) {
            return deobfuscated
        }
        val separator = if (deobfuscated.contains('?')) '&' else '?'
        return "$deobfuscated${separator}cpn=$cleanCpn"
    }

    private fun hasQueryParam(url: String, key: String): Boolean {
        val rawQuery = runCatching { URI(url).rawQuery }.getOrNull() ?: return false
        return rawQuery.split('&').any { pair ->
            pair.substringBefore('=').equals(
                key,
                ignoreCase = true,
            )
        }
    }

    private data class TrackIdentityKey(
        val itag: Int,
        val dynamicRange: YoutubeDynamicRange,
        val width: Int,
        val height: Int,
        val fps: Int,
        val codecFamily: String,
    )

    private fun YoutubeVideoTrack.identityKey(): TrackIdentityKey {
        val lowerCodec = codec.lowercase(Locale.ROOT)
        val family = when {
            lowerCodec.startsWith("vp9") || lowerCodec.startsWith("vp09") -> "VP9"
            lowerCodec.startsWith("av01") -> "AV1"
            lowerCodec.startsWith("avc") -> "H264"
            lowerCodec.startsWith("hev") || lowerCodec.startsWith("hvc") -> "HEVC"
            else -> lowerCodec.substringBefore('.')
        }
        return TrackIdentityKey(
            itag = itag,
            dynamicRange = dynamicRange,
            width = width,
            height = height,
            fps = fps,
            codecFamily = family,
        )
    }

    private fun JsonObject.string(key: String): String? =
        (get(key) as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }

    private fun JsonObject.int(key: String): Int? {
        val primitive = get(key) as? JsonPrimitive ?: return null
        return primitive.intOrNull ?: primitive.content.toIntOrNull()
    }

    private fun JsonObject.long(key: String): Long? {
        val primitive = get(key) as? JsonPrimitive ?: return null
        return primitive.longOrNull ?: primitive.content.toLongOrNull()
    }
}
