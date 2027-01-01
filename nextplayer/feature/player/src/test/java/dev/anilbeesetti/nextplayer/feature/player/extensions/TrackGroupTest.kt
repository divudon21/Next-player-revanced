package dev.anilbeesetti.nextplayer.feature.player.extensions

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TrackGroupTest {

    @Test
    fun formatsAllCommonAndTranscodedSubtitleCodecs() {
        val cases = listOf(
            Format.Builder().setSampleMimeType(MimeTypes.APPLICATION_PGS).build() to "PGS",
            Format.Builder().setSampleMimeType(MimeTypes.APPLICATION_VOBSUB).build() to "VobSub",
            Format.Builder().setSampleMimeType(MimeTypes.APPLICATION_DVBSUBS).build() to "DVB",
            Format.Builder()
                .setSampleMimeType(MimeTypes.TEXT_SSA)
                .setInitializationData(
                    listOf(
                        "[Script Info]\nScriptType: v4.00+".toByteArray(),
                    ),
                )
                .build() to "ASS",
            Format.Builder()
                .setSampleMimeType(MimeTypes.TEXT_SSA)
                .setInitializationData(
                    listOf(
                        "[Script Info]\nScriptType: v4.00".toByteArray(),
                    ),
                )
                .build() to "SSA",
            Format.Builder().setSampleMimeType(MimeTypes.APPLICATION_SUBRIP).build() to "SRT",
            Format.Builder().setSampleMimeType(MimeTypes.TEXT_VTT).build() to "VTT",
            Format.Builder().setSampleMimeType(MimeTypes.APPLICATION_MP4VTT).build() to "VTT",
            Format.Builder().setSampleMimeType(MimeTypes.APPLICATION_TTML).build() to "TTML",
            Format.Builder().setSampleMimeType(MimeTypes.APPLICATION_TX3G).build() to "TX3G",
            Format.Builder().setSampleMimeType(MimeTypes.APPLICATION_CEA608).build() to "CEA-608",
            Format.Builder().setSampleMimeType(MimeTypes.APPLICATION_CEA708).build() to "CEA-708",
            Format.Builder().setSampleMimeType(MimeTypes.APPLICATION_RAWCC).build() to "RAWCC",
            Format.Builder()
                .setSampleMimeType(MimeTypes.APPLICATION_MEDIA3_CUES)
                .setCodecs(MimeTypes.APPLICATION_SUBRIP)
                .build() to "SRT",
            Format.Builder()
                .setSampleMimeType(MimeTypes.APPLICATION_MEDIA3_CUES)
                .setCodecs(MimeTypes.TEXT_VTT)
                .build() to "VTT",
            Format.Builder()
                .setSampleMimeType(MimeTypes.APPLICATION_MEDIA3_CUES)
                .setCodecs(MimeTypes.APPLICATION_PGS)
                .build() to "PGS",
            Format.Builder()
                .setSampleMimeType(MimeTypes.APPLICATION_MEDIA3_CUES)
                .setCodecs(MimeTypes.APPLICATION_TX3G)
                .build() to "TX3G",
        )

        cases.forEach { (format, expectedBadge) ->
            val info = format.toSubtitleDisplayInfo(index = 0)
            assertEquals(
                "Missing expected codec badge $expectedBadge",
                listOf(expectedBadge),
                info.badges.filter { it.kind == SubtitleBadgeKind.FORMAT }.map { it.label },
            )
        }
    }

    @Test
    fun resolvesAccessibilityRoleAndStatusBadgesAndAvoidsDuplicateTitles() {
        val sdhPgs = Format.Builder()
            .setSampleMimeType(MimeTypes.APPLICATION_PGS)
            .setLanguage("en")
            .setLabel("English (SDH)")
            .setRoleFlags(C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND)
            .build()
        val sdhInfo = sdhPgs.toSubtitleDisplayInfo(index = 0)
        assertEquals(
            "English",
            sdhInfo.title,
        )
        assertEquals(
            listOf(
                "SDH",
                "PGS",
            ),
            sdhInfo.badges.map { it.label },
        )

        val forcedSigns = Format.Builder()
            .setSampleMimeType(MimeTypes.TEXT_SSA)
            .setLanguage("en")
            .setLabel("Signs & Songs")
            .setSelectionFlags(C.SELECTION_FLAG_FORCED or C.SELECTION_FLAG_DEFAULT)
            .build()
        val forcedInfo = forcedSigns.toSubtitleDisplayInfo(index = 1)
        assertEquals(
            "Signs & Songs - English",
            forcedInfo.title,
        )
        assertEquals(
            listOf(
                "Forced",
                "ASS",
                "Default",
            ),
            forcedInfo.badges.map { it.label },
        )

        val commentary = Format.Builder()
            .setSampleMimeType(MimeTypes.APPLICATION_SUBRIP)
            .setLanguage("en")
            .setLabel("Director's Commentary")
            .setRoleFlags(C.ROLE_FLAG_COMMENTARY)
            .build()
        val commentaryInfo = commentary.toSubtitleDisplayInfo(index = 2)
        assertEquals(
            "Director's Commentary - English",
            commentaryInfo.title,
        )
        assertEquals(
            listOf(
                "Commentary",
                "SRT",
            ),
            commentaryInfo.badges.map { it.label },
        )

        val multiAccess = Format.Builder()
            .setSampleMimeType(MimeTypes.APPLICATION_CEA708)
            .setRoleFlags(
                C.ROLE_FLAG_CAPTION or
                    C.ROLE_FLAG_DESCRIBES_VIDEO or
                    C.ROLE_FLAG_TRANSCRIBES_DIALOG or
                    C.ROLE_FLAG_EASY_TO_READ,
            )
            .build()
        val multiInfo = multiAccess.toSubtitleDisplayInfo(index = 0)
        assertEquals(
            "Subtitle Track #1",
            multiInfo.title,
        )
        assertEquals(
            listOf(
                "CC",
                "AD",
                "Descriptions",
                "Easy Read",
                "CEA-708",
            ),
            multiInfo.badges.map { it.label },
        )
    }

    @Test
    fun preservesExternalFilenameAndDoesNotConfuseHindiWithHiBadge() {
        val hindi = Format.Builder()
            .setSampleMimeType(MimeTypes.APPLICATION_MEDIA3_CUES)
            .setCodecs(MimeTypes.APPLICATION_SUBRIP)
            .setLanguage("hi")
            .setLabel("Movie.2025.hi.srt")
            .setId("1:content://subs/Movie.2025.hi.srt")
            .build()
        val subtitleUri = Uri.parse("content://subs/Movie.2025.hi.srt")
        val externalConfig = MediaItem.SubtitleConfiguration.Builder(subtitleUri)
            .setId("content://subs/Movie.2025.hi.srt")
            .setMimeType(MimeTypes.APPLICATION_SUBRIP)
            .setLanguage("hi")
            .setLabel("Movie.2025.hi.srt")
            .build()

        val hindiInfo = hindi.toSubtitleDisplayInfo(
            index = 0,
            externalSubtitleConfigurations = listOf(externalConfig),
        )
        assertEquals(
            "Movie.2025.hi.srt - Hindi",
            hindiInfo.title,
        )
        assertFalse(hindiInfo.badges.any { it.label == "SDH" })
        assertTrue(hindiInfo.badges.any { it.label == "SRT" })
        assertTrue(hindiInfo.badges.any { it.label == "External" })

        val externalSdhSsa = Format.Builder()
            .setSampleMimeType(MimeTypes.APPLICATION_MEDIA3_CUES)
            .setCodecs(MimeTypes.TEXT_SSA)
            .setLanguage("en")
            .setLabel("Movie.2025.en.sdh.forced.ssa")
            .setId("2:content://subs/Movie.2025.en.sdh.forced.ssa")
            .build()
        val ssaInfo = externalSdhSsa.toSubtitleDisplayInfo(index = 1)
        assertEquals(
            "Movie.2025.en.sdh.forced.ssa - English",
            ssaInfo.title,
        )
        assertEquals(
            listOf(
                "SDH",
                "Forced",
                "SSA",
                "External",
            ),
            ssaInfo.badges.map { it.label },
        )
    }

    @Test
    fun trackGroupGetNameResolvesLanguageNamesAndIncludesSubtitleBadges() {
        val audioGroup = TrackGroup(
            Format.Builder()
                .setSampleMimeType(MimeTypes.AUDIO_AAC)
                .setLanguage("en")
                .build(),
        )
        assertEquals(
            "English",
            audioGroup.getName(
                trackType = C.TRACK_TYPE_AUDIO,
                index = 0,
            ),
        )

        val subtitleGroup = TrackGroup(
            Format.Builder()
                .setSampleMimeType(MimeTypes.APPLICATION_PGS)
                .setLanguage("ja")
                .setRoleFlags(C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND)
                .build(),
        )
        assertEquals(
            "Japanese · SDH · PGS",
            subtitleGroup.getName(
                trackType = C.TRACK_TYPE_TEXT,
                index = 0,
            ),
        )
    }
}
