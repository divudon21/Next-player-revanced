package dev.anilbeesetti.nextplayer.feature.player.extensions

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.util.UnstableApi
import java.util.Locale

enum class SubtitleBadgeKind {
    ACCESSIBILITY,
    FORCED,
    ROLE,
    FORMAT,
    STATUS,
}

data class SubtitleTrackBadge(val label: String, val kind: SubtitleBadgeKind)

data class SubtitleTrackDisplayInfo(
    val title: String,
    val badges: List<SubtitleTrackBadge> = emptyList(),
)

@UnstableApi
fun TrackGroup.getName(trackType: @C.TrackType Int, index: Int): String {
    if (trackType == C.TRACK_TYPE_TEXT) {
        val displayInfo = getSubtitleDisplayInfo(index = index)
        return if (displayInfo.badges.isEmpty()) {
            displayInfo.title
        } else {
            val badgeText = displayInfo.badges.joinToString(separator = " · ") { it.label }
            "${displayInfo.title} · $badgeText"
        }
    }

    val format = getFormat(0)
    val displayLanguage = formatDisplayLanguage(language = format.language)
    val label = format.resolvedLabel()
    return buildTrackTitle(
        label = label,
        displayLanguage = displayLanguage,
        fallbackPrefix = "Audio Track",
        index = index,
    )
}

@UnstableApi
fun TrackGroup.getSubtitleDisplayInfo(
    index: Int,
    externalSubtitleConfigurations: List<MediaItem.SubtitleConfiguration> = emptyList(),
): SubtitleTrackDisplayInfo = getFormat(0).toSubtitleDisplayInfo(
    index = index,
    externalSubtitleConfigurations = externalSubtitleConfigurations,
)

@UnstableApi
internal fun Format.toSubtitleDisplayInfo(
    index: Int,
    externalSubtitleConfigurations: List<MediaItem.SubtitleConfiguration> = emptyList(),
): SubtitleTrackDisplayInfo {
    val matchedExternal = findMatchingExternalSubtitle(
        externalSubtitleConfigurations = externalSubtitleConfigurations,
    )
    val isExternal = matchedExternal != null ||
        id?.startsWith(prefix = "external:") == true ||
        id?.contains(other = "://") == true
    val rawLabel = resolvedLabel()
    val externalNameHint = matchedExternal?.uri?.lastPathSegment ?: id
    val displayLanguage = formatDisplayLanguage(language = language)
    val formatBadge = resolveSubtitleFormatBadge(matchedExternal = matchedExternal)

    val combinedSignalText = listOfNotNull(
        rawLabel,
        externalNameHint,
    ).joinToString(separator = " ")

    val isHindiLanguage = language.equals(
        other = "hi",
        ignoreCase = true,
    )
    val isSdh = (roleFlags and C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND) != 0 ||
        hasSdhMarker(text = rawLabel) ||
        hasSdhMarker(text = externalNameHint) ||
        (!isHindiLanguage && (hasHiMarker(text = rawLabel) || hasHiMarker(text = externalNameHint)))

    val isCaptionCodec = formatBadge == "CEA-608" ||
        formatBadge == "CEA-708" ||
        formatBadge == "RAWCC"
    val isCc = ((roleFlags and C.ROLE_FLAG_CAPTION) != 0 && !isSdh) ||
        isCaptionCodec ||
        hasCcMarker(text = rawLabel) ||
        hasCcMarker(text = externalNameHint)

    val isForced = (selectionFlags and C.SELECTION_FLAG_FORCED) != 0 ||
        hasForcedMarker(text = rawLabel) ||
        hasForcedMarker(text = externalNameHint)

    val isAd = (roleFlags and C.ROLE_FLAG_DESCRIBES_VIDEO) != 0 ||
        hasAdMarker(text = combinedSignalText)
    val isDescriptions = (roleFlags and C.ROLE_FLAG_TRANSCRIBES_DIALOG) != 0 ||
        hasDescriptionsMarker(text = combinedSignalText)
    val isCommentary = (roleFlags and C.ROLE_FLAG_COMMENTARY) != 0 ||
        hasCommentaryMarker(text = rawLabel) ||
        hasCommentaryMarker(text = externalNameHint)
    val isEasyRead = (roleFlags and C.ROLE_FLAG_EASY_TO_READ) != 0
    val isSign = (roleFlags and C.ROLE_FLAG_SIGN) != 0
    val isDub = (roleFlags and C.ROLE_FLAG_DUB) != 0
    val isDefault = (selectionFlags and C.SELECTION_FLAG_DEFAULT) != 0

    val badges = buildList {
        if (isSdh) {
            add(
                SubtitleTrackBadge(
                    label = "SDH",
                    kind = SubtitleBadgeKind.ACCESSIBILITY,
                ),
            )
        }
        if (isCc) {
            add(
                SubtitleTrackBadge(
                    label = "CC",
                    kind = SubtitleBadgeKind.ACCESSIBILITY,
                ),
            )
        }
        if (isForced) {
            add(
                SubtitleTrackBadge(
                    label = "Forced",
                    kind = SubtitleBadgeKind.FORCED,
                ),
            )
        }
        if (isAd) {
            add(
                SubtitleTrackBadge(
                    label = "AD",
                    kind = SubtitleBadgeKind.ACCESSIBILITY,
                ),
            )
        }
        if (isDescriptions) {
            add(
                SubtitleTrackBadge(
                    label = "Descriptions",
                    kind = SubtitleBadgeKind.ACCESSIBILITY,
                ),
            )
        }
        if (isCommentary) {
            add(
                SubtitleTrackBadge(
                    label = "Commentary",
                    kind = SubtitleBadgeKind.ROLE,
                ),
            )
        }
        if (isEasyRead) {
            add(
                SubtitleTrackBadge(
                    label = "Easy Read",
                    kind = SubtitleBadgeKind.ACCESSIBILITY,
                ),
            )
        }
        if (isSign) {
            add(
                SubtitleTrackBadge(
                    label = "Sign",
                    kind = SubtitleBadgeKind.ACCESSIBILITY,
                ),
            )
        }
        if (isDub) {
            add(
                SubtitleTrackBadge(
                    label = "Dub",
                    kind = SubtitleBadgeKind.ROLE,
                ),
            )
        }
        if (formatBadge != null) {
            add(
                SubtitleTrackBadge(
                    label = formatBadge,
                    kind = SubtitleBadgeKind.FORMAT,
                ),
            )
        }
        if (isDefault) {
            add(
                SubtitleTrackBadge(
                    label = "Default",
                    kind = SubtitleBadgeKind.STATUS,
                ),
            )
        }
        if (isExternal) {
            add(
                SubtitleTrackBadge(
                    label = "External",
                    kind = SubtitleBadgeKind.STATUS,
                ),
            )
        }
    }

    val effectiveLabel = if (isExternal) {
        rawLabel ?: matchedExternal?.label?.trim()?.takeIf { it.isNotEmpty() }
    } else {
        cleanEmbeddedSubtitleLabel(rawLabel = rawLabel)
    }

    val title = buildTrackTitle(
        label = effectiveLabel,
        displayLanguage = displayLanguage,
        fallbackPrefix = "Subtitle Track",
        index = index,
    )

    return SubtitleTrackDisplayInfo(
        title = title,
        badges = badges,
    )
}

@UnstableApi
internal fun formatDisplayLanguage(language: String?): String? {
    val trimmed = language?.trim()?.takeIf {
        it.isNotEmpty() &&
            !it.equals(
                other = "und",
                ignoreCase = true,
            ) &&
            !it.equals(
                other = "zxx",
                ignoreCase = true,
            ) &&
            !it.equals(
                other = "mis",
                ignoreCase = true,
            )
    } ?: return null

    val normalizedTag = trimmed.replace(
        oldChar = '_',
        newChar = '-',
    )
    val locale = Locale.forLanguageTag(normalizedTag)
    val hasSubtag = locale.script.isNotEmpty() || locale.country.isNotEmpty()
    val candidate = if (hasSubtag) {
        locale.displayName
    } else {
        locale.displayLanguage
    }
    val resolved = candidate.takeIf {
        it.isNotBlank() &&
            !it.equals(
                other = trimmed,
                ignoreCase = true,
            )
    }
    return resolved ?: trimmed
}

@UnstableApi
private fun Format.resolvedLabel(): String? = label?.trim()?.takeIf { it.isNotEmpty() }
    ?: labels.firstNotNullOfOrNull { item -> item.value.trim().takeIf { it.isNotEmpty() } }

@UnstableApi
private fun Format.findMatchingExternalSubtitle(
    externalSubtitleConfigurations: List<MediaItem.SubtitleConfiguration>,
): MediaItem.SubtitleConfiguration? {
    val formatId = id
    if (formatId != null) {
        externalSubtitleConfigurations.firstOrNull { config ->
            val configId = config.id
            configId != null && (
                formatId == configId ||
                    formatId.endsWith(suffix = ":$configId")
                )
        }?.let { return it }

        externalSubtitleConfigurations.firstOrNull { config ->
            val uriText = config.uri.toString()
            formatId == uriText || formatId.endsWith(suffix = ":$uriText")
        }?.let { return it }
    }
    return null
}

@UnstableApi
private fun Format.resolveSubtitleFormatBadge(
    matchedExternal: MediaItem.SubtitleConfiguration?,
): String? {
    val effectiveMime = if (sampleMimeType == MimeTypes.APPLICATION_MEDIA3_CUES) {
        codecs?.takeIf { it.isNotBlank() } ?: matchedExternal?.mimeType
    } else {
        sampleMimeType
    }?.lowercase(Locale.ROOT)

    val byMime = when (effectiveMime) {
        MimeTypes.APPLICATION_PGS -> "PGS"
        MimeTypes.APPLICATION_VOBSUB -> "VobSub"
        MimeTypes.APPLICATION_DVBSUBS -> "DVB"
        MimeTypes.TEXT_SSA -> resolveSsaOrAssBadge(matchedExternal = matchedExternal)
        MimeTypes.APPLICATION_SUBRIP -> "SRT"
        MimeTypes.TEXT_VTT, MimeTypes.APPLICATION_MP4VTT -> "VTT"
        MimeTypes.APPLICATION_TTML -> "TTML"
        MimeTypes.APPLICATION_TX3G -> "TX3G"
        MimeTypes.APPLICATION_CEA608 -> "CEA-608"
        MimeTypes.APPLICATION_CEA708 -> "CEA-708"
        MimeTypes.APPLICATION_RAWCC -> "RAWCC"
        MimeTypes.APPLICATION_AIT -> "AIT"
        "text/x-sami", "application/x-sami" -> "SMI"
        "text/x-subviewer" -> "SUB"
        "application/x-lrc", "text/x-lrc" -> "LRC"
        else -> null
    }
    if (byMime != null) return byMime

    val byExtension = resolveFormatBadgeFromUriOrName(
        matchedExternal?.uri,
        id,
        label,
    )
    if (byExtension != null) return byExtension

    val byCodecs = resolveFormatBadgeFromCodecs(codecs = codecs)
    if (byCodecs != null) return byCodecs

    val fallbackSubtype = effectiveMime
        ?.substringAfter(
            delimiter = '/',
            missingDelimiterValue = "",
        )
        ?.takeIf {
            it.isNotBlank() &&
                it != "x-media3-cues" &&
                it != "x-unknown" &&
                it != "unknown" &&
                it != "plain"
        }
        ?.removePrefix(prefix = "x-")
        ?.uppercase(Locale.ROOT)
    return fallbackSubtype
}

@UnstableApi
private fun Format.resolveSsaOrAssBadge(external: MediaItem.SubtitleConfiguration?): String {
    return if (isSsaSubtitle(matchedExternal = external)) "SSA" else "ASS"
}

@UnstableApi
private fun Format.isSsaSubtitle(matchedExternal: MediaItem.SubtitleConfiguration?): Boolean {
    val candidates = listOfNotNull(
        matchedExternal?.uri?.toString(),
        id,
        label,
    )
    val hasSsaExtension = candidates.any { candidate ->
        hasFileExtension(
            candidate = candidate,
            extension = "ssa",
        )
    }
    if (hasSsaExtension) return true

    val hasAssExtension = candidates.any { candidate ->
        hasFileExtension(
            candidate = candidate,
            extension = "ass",
        )
    }
    if (hasAssExtension) return false
    for (chunk in initializationData) {
        val header = chunk.toString(Charsets.UTF_8).lowercase(Locale.ROOT)
        if (header.contains(other = "scripttype: v4.00+") ||
            header.contains(other = "[v4+ styles]")
        ) {
            return false
        }
        if (header.contains(other = "scripttype: v4.00") ||
            header.contains(other = "[v4 styles]")
        ) {
            return true
        }
    }
    return false
}

private fun resolveFormatBadgeFromUriOrName(uri: Uri?, id: String?, label: String?): String? {
    val candidates = listOfNotNull(
        uri?.lastPathSegment,
        uri?.toString(),
        id,
        label,
    )
    for (candidate in candidates) {
        val ext = extractExtension(candidate = candidate) ?: continue
        when (ext) {
            "pgs", "sup" -> return "PGS"
            "idx" -> return "VobSub"
            "dvb" -> return "DVB"
            "ass" -> return "ASS"
            "ssa" -> return "SSA"
            "srt" -> return "SRT"
            "vtt", "webvtt" -> return "VTT"
            "ttml", "dfxp" -> return "TTML"
            "tx3g" -> return "TX3G"
            "smi", "sami" -> return "SMI"
            "lrc" -> return "LRC"
            "sub" -> return "SUB"
        }
    }
    return null
}

private fun resolveFormatBadgeFromCodecs(codecs: String?): String? {
    val lower = codecs?.lowercase(Locale.ROOT)?.trim() ?: return null
    return when {
        lower.contains(other = "pgs") -> "PGS"
        lower.contains(other = "vobsub") -> "VobSub"
        lower.contains(other = "dvbsub") -> "DVB"
        lower.contains(other = "wvtt") || lower.contains(other = "webvtt") -> "VTT"
        lower.contains(other = "stpp") || lower.contains(other = "ttml") -> "TTML"
        lower.contains(other = "tx3g") -> "TX3G"
        lower.contains(other = "c608") || lower.contains(other = "cea-608") -> "CEA-608"
        lower.contains(other = "c708") || lower.contains(other = "cea-708") -> "CEA-708"
        lower.contains(other = "subrip") -> "SRT"
        else -> null
    }
}

private fun extractExtension(candidate: String): String? {
    val clean = candidate
        .substringBefore(delimiter = '?')
        .substringBefore(delimiter = '#')
        .substringAfterLast(delimiter = '/')
        .substringAfterLast(delimiter = ':')
    val dot = clean.lastIndexOf(char = '.')
    if (dot <= 0 || dot == clean.lastIndex) return null
    return clean.substring(startIndex = dot + 1).lowercase(Locale.ROOT)
}

private fun hasFileExtension(candidate: String, extension: String): Boolean =
    extractExtension(candidate = candidate) == extension

private fun buildTrackTitle(
    label: String?,
    displayLanguage: String?,
    fallbackPrefix: String,
    index: Int,
): String {
    val cleanedLabel = label?.trim()?.takeIf { it.isNotEmpty() }
    return when {
        cleanedLabel == null && displayLanguage != null -> displayLanguage

        cleanedLabel == null -> "$fallbackPrefix #${index + 1}"

        displayLanguage == null -> cleanedLabel

        cleanedLabel.equals(
            other = displayLanguage,
            ignoreCase = true,
        ) -> displayLanguage

        containsWholeWord(
            text = cleanedLabel,
            word = displayLanguage,
        ) -> cleanedLabel

        else -> "$cleanedLabel - $displayLanguage"
    }
}

private fun containsWholeWord(text: String, word: String): Boolean {
    if (word.isBlank()) return false
    val pattern = Regex(
        pattern = "(?i)(?:^|\\b)${Regex.escape(literal = word)}(?:\\b|$)",
    )
    return pattern.containsMatchIn(input = text)
}

private fun cleanEmbeddedSubtitleLabel(rawLabel: String?): String? {
    val initial = rawLabel?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    var result = EmbeddedBracketMarkerRegex.replace(
        input = initial,
        replacement = " ",
    )
    result = EmbeddedSeparatorMarkerRegex.replace(
        input = result,
        replacement = " ",
    )
    result = result.trim(
        ' ',
        '-',
        '·',
        '/',
        '|',
        ',',
        ':',
    ).replace(
        regex = MultiSpaceRegex,
        replacement = " ",
    )
    if (StandaloneMarkerOnlyRegex.matches(input = result)) {
        return null
    }
    return result.takeIf { it.isNotEmpty() }
}

private fun hasSdhMarker(text: String?): Boolean = text != null && (
    SdhWordRegex.containsMatchIn(input = text) ||
        HearingImpairedRegex.containsMatchIn(input = text)
    )

private fun hasHiMarker(text: String?): Boolean = text != null &&
    HiMarkerRegex.containsMatchIn(input = text)

private fun hasCcMarker(text: String?): Boolean = text != null && (
    CcWordRegex.containsMatchIn(input = text) ||
        ClosedCaptionRegex.containsMatchIn(input = text)
    )

private fun hasForcedMarker(text: String?): Boolean = text != null &&
    ForcedWordRegex.containsMatchIn(input = text)

private fun hasAdMarker(text: String?): Boolean = text != null &&
    AudioDescriptionRegex.containsMatchIn(input = text)

private fun hasDescriptionsMarker(text: String?): Boolean = text != null &&
    TextDescriptionRegex.containsMatchIn(input = text)

private fun hasCommentaryMarker(text: String?): Boolean = text != null &&
    CommentaryWordRegex.containsMatchIn(input = text)

private val SdhWordRegex = Regex(
    pattern = "(?i)(?:^|[\\s._\\-\\[\\(/])sdh(?:$|[\\s._\\-\\]\\)/])",
)

private val HearingImpairedRegex = Regex(
    pattern = "(?i)(?:^|\\b)hearing[\\s._-]*impaired(?:\\b|$)",
)

private val HiMarkerRegex = Regex(
    pattern = "(?i)(?:[\\(\\[]\\s*hi\\s*[\\)\\]]|\\.hi(?:\\.[a-z0-9]{2,6})?$)",
)

private val CcWordRegex = Regex(
    pattern = "(?i)(?:^|[\\s._\\-\\[\\(/])cc(?:$|[\\s._\\-\\]\\)/])",
)

private val ClosedCaptionRegex = Regex(
    pattern = "(?i)(?:^|\\b)closed[\\s._-]*captions?(?:\\b|$)",
)

private val ForcedWordRegex = Regex(
    pattern = "(?i)(?:^|[\\s._\\-\\[\\(/])forced(?:$|[\\s._\\-\\]\\)/])",
)

private val AudioDescriptionRegex = Regex(
    pattern = "(?i)(?:^|\\b)(?:audio[\\s._-]*descriptions?|visual[\\s._-]*impaired)(?:\\b|$)",
)

private val TextDescriptionRegex = Regex(
    pattern = "(?i)(?:^|\\b)text[\\s._-]*descriptions?(?:\\b|$)",
)

private val CommentaryWordRegex = Regex(
    pattern = "(?i)(?:^|[\\s._\\-\\[\\(/])commentary(?:$|[\\s._\\-\\]\\)/])",
)

private val EmbeddedBracketMarkerRegex = Regex(
    pattern = "(?i)[\\(\\[]\\s*(?:sdh|cc|hi|forced|pgs|srt|ass|ssa|vtt|vobsub|dvb|ttml|tx3g|" +
        "cea-?608|cea-?708|hearing[\\s._-]*impaired|closed[\\s._-]*captions?|default)\\s*[\\)\\]]",
)

private val EmbeddedSeparatorMarkerRegex = Regex(
    pattern = "(?i)(?:^|[\\s\\-·/|]+)(?:sdh|cc|forced|pgs|srt|ass|ssa|vtt|vobsub|default|" +
        "hearing[\\s._-]*impaired|closed[\\s._-]*captions?)$",
)

private val StandaloneMarkerOnlyRegex = Regex(
    pattern = "(?i)^(?:sdh|cc|hi|forced|commentary|pgs|srt|ass|ssa|vtt|vobsub|dvb|ttml|tx3g|" +
        "cea-?608|cea-?708|default|hearing[\\s._-]*impaired|closed[\\s._-]*captions?)$",
)

private val MultiSpaceRegex = Regex(pattern = "\\s{2,}")

// Format IDs retain the merged source index when MediaSession rewrites TrackGroup IDs.
@get:UnstableApi
val TrackGroup.externalAudioIndex: Int?
    get() = getFormat(
        0,
    ).id?.substringBefore(delimiter = ":")?.toIntOrNull()?.minus(other = 1)?.takeIf { it >= 0 }
