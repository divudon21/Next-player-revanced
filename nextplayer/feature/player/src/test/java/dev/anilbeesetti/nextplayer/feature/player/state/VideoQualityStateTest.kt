package dev.anilbeesetti.nextplayer.feature.player.state

import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import dev.anilbeesetti.nextplayer.feature.player.extensions.disableVideoTrack
import dev.anilbeesetti.nextplayer.feature.player.extensions.resetVideoQualityToAutoIfNeeded
import dev.anilbeesetti.nextplayer.feature.player.extensions.selectAutoVideoQuality
import dev.anilbeesetti.nextplayer.feature.player.extensions.selectVideoQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class VideoQualityStateTest {
    @Test
    fun resolvesAdaptiveTracksSortedHighestFirstWithRealLabelsAndAutoDefault() {
        val f480 = videoFormat(
            id = "480",
            width = 854,
            height = 480,
            bitrate = 1_000_000,
        )
        val f1080 = videoFormat(
            id = "1080",
            width = 1920,
            height = 1080,
            bitrate = 5_000_000,
        )
        val f720 = videoFormat(
            id = "720",
            width = 1280,
            height = 720,
            bitrate = 2_500_000,
        )
        val videoGroup = TrackGroup(
            "video-0",
            f480,
            f1080,
            f720,
        )
        val tracks = Tracks(
            listOf(
                Tracks.Group(
                    videoGroup,
                    true,
                    intArrayOf(
                        C.FORMAT_HANDLED,
                        C.FORMAT_HANDLED,
                        C.FORMAT_HANDLED,
                    ),
                    booleanArrayOf(
                        false,
                        true,
                        false,
                    ),
                ),
            ),
        )

        val snapshot = resolveVideoQualitySnapshot(
            tracks = tracks,
            trackSelectionParameters = TrackSelectionParameters.DEFAULT,
        )

        assertTrue(snapshot.isAutoSelected)
        assertFalse(snapshot.isNoneSelected)
        assertEquals(
            listOf(
                "1920 x 1080, 5.00 Mbps",
                "1280 x 720, 2.50 Mbps",
                "854 x 480, 1.00 Mbps",
            ),
            snapshot.qualities.map { it.label },
        )
        assertTrue(snapshot.qualities.none { it.isSelected })
        assertEquals(
            listOf(
                1,
                2,
                0,
            ),
            snapshot.qualities.map { it.trackIndex },
        )
    }

    @Test
    fun marksSpecificOverrideSelectedAndClearsAuto() {
        val videoGroup = TrackGroup(
            "video-0",
            videoFormat(
                id = "1080",
                width = 1920,
                height = 1080,
                bitrate = 5_000_000,
            ),
            videoFormat(
                id = "720",
                width = 1280,
                height = 720,
                bitrate = 2_500_000,
            ),
        )
        val tracks = Tracks(
            listOf(
                Tracks.Group(
                    videoGroup,
                    true,
                    intArrayOf(
                        C.FORMAT_HANDLED,
                        C.FORMAT_HANDLED,
                    ),
                    booleanArrayOf(
                        false,
                        true,
                    ),
                ),
            ),
        )
        val params = TrackSelectionParameters.Builder()
            .setOverrideForType(
                TrackSelectionOverride(
                    videoGroup,
                    1,
                ),
            )
            .build()

        val snapshot = resolveVideoQualitySnapshot(
            tracks = tracks,
            trackSelectionParameters = params,
        )

        assertFalse(snapshot.isAutoSelected)
        assertFalse(snapshot.isNoneSelected)
        assertEquals(
            listOf(
                false,
                true,
            ),
            snapshot.qualities.map { it.isSelected },
        )
    }

    @Test
    fun marksNoneSelectedWhenVideoTrackTypeIsDisabledWhileKeepingTrackList() {
        val videoGroup = TrackGroup(
            "video-0",
            videoFormat(
                id = "1080",
                width = 1920,
                height = 1080,
                bitrate = 5_000_000,
            ),
        )
        val tracks = Tracks(
            listOf(
                Tracks.Group(
                    videoGroup,
                    false,
                    intArrayOf(C.FORMAT_HANDLED),
                    booleanArrayOf(false),
                ),
            ),
        )
        val params = TrackSelectionParameters.Builder()
            .setTrackTypeDisabled(
                C.TRACK_TYPE_VIDEO,
                true,
            )
            .build()

        val snapshot = resolveVideoQualitySnapshot(
            tracks = tracks,
            trackSelectionParameters = params,
        )

        assertFalse(snapshot.isAutoSelected)
        assertTrue(snapshot.isNoneSelected)
        assertEquals(
            listOf(element = "1920 x 1080, 5.00 Mbps"),
            snapshot.qualities.map { it.label },
        )
        assertTrue(snapshot.qualities.none { it.isSelected })
    }

    @Test
    fun omitsMissingMetadataWithoutFabricatingValuesAndFiltersTrickPlay() {
        val resolutionOnly = videoFormat(
            id = "res-only",
            width = 1920,
            height = 1080,
            bitrate = Format.NO_VALUE,
        )
        val bitrateOnly = videoFormat(
            id = "bitrate-only",
            width = Format.NO_VALUE,
            height = Format.NO_VALUE,
            bitrate = 3_200_000,
        )
        val lowBitrate = videoFormat(
            id = "low",
            width = 320,
            height = 180,
            bitrate = 8_500,
        )
        val trickPlay = Format.Builder()
            .setId("trick")
            .setSampleMimeType(MimeTypes.VIDEO_H264)
            .setWidth(320)
            .setHeight(180)
            .setRoleFlags(C.ROLE_FLAG_TRICK_PLAY)
            .build()
        val videoGroup = TrackGroup(
            "video-0",
            resolutionOnly,
            bitrateOnly,
            lowBitrate,
            trickPlay,
        )
        val tracks = Tracks(
            listOf(
                Tracks.Group(
                    videoGroup,
                    true,
                    intArrayOf(
                        C.FORMAT_HANDLED,
                        C.FORMAT_HANDLED,
                        C.FORMAT_HANDLED,
                        C.FORMAT_HANDLED,
                    ),
                    booleanArrayOf(
                        true,
                        false,
                        false,
                        false,
                    ),
                ),
            ),
        )

        val snapshot = resolveVideoQualitySnapshot(
            tracks = tracks,
            trackSelectionParameters = TrackSelectionParameters.DEFAULT,
        )

        assertEquals(
            listOf(
                "1920 x 1080",
                "320 x 180, 9 kbps",
                "3.20 Mbps",
            ),
            snapshot.qualities.map { it.label },
        )
    }

    @Test
    fun disambiguatesDuplicateResolutionAndBitrateTracksByCodec() {
        val hevc = Format.Builder()
            .setId("hevc")
            .setSampleMimeType(MimeTypes.VIDEO_H265)
            .setWidth(1920)
            .setHeight(1080)
            .setPeakBitrate(5_000_000)
            .build()
        val avc = Format.Builder()
            .setId("avc")
            .setSampleMimeType(MimeTypes.VIDEO_H264)
            .setWidth(1920)
            .setHeight(1080)
            .setPeakBitrate(5_000_000)
            .build()
        val tracks = Tracks(
            listOf(
                Tracks.Group(
                    TrackGroup(
                        "hevc",
                        hevc,
                    ),
                    false,
                    intArrayOf(C.FORMAT_HANDLED),
                    booleanArrayOf(true),
                ),
                Tracks.Group(
                    TrackGroup(
                        "avc",
                        avc,
                    ),
                    false,
                    intArrayOf(C.FORMAT_HANDLED),
                    booleanArrayOf(false),
                ),
            ),
        )

        val snapshot = resolveVideoQualitySnapshot(
            tracks = tracks,
            trackSelectionParameters = TrackSelectionParameters.DEFAULT,
        )

        assertEquals(
            listOf(
                "1920 x 1080, 5.00 Mbps (HEVC)",
                "1920 x 1080, 5.00 Mbps (H.264)",
            ),
            snapshot.qualities.map { it.label },
        )
    }

    @Test
    fun fallsBackToExceedsCapabilitiesTracksWhenNoHandledVideoTrackExists() {
        val fourK = videoFormat(
            id = "4k",
            width = 3840,
            height = 2160,
            bitrate = 15_000_000,
        )
        val tracks = Tracks(
            listOf(
                Tracks.Group(
                    TrackGroup(
                        "4k",
                        fourK,
                    ),
                    false,
                    intArrayOf(C.FORMAT_EXCEEDS_CAPABILITIES),
                    booleanArrayOf(true),
                ),
            ),
        )

        val snapshot = resolveVideoQualitySnapshot(
            tracks = tracks,
            trackSelectionParameters = TrackSelectionParameters.DEFAULT,
        )

        assertEquals(
            listOf(element = "3840 x 2160, 15.00 Mbps"),
            snapshot.qualities.map { it.label },
        )
    }

    @Test
    fun keepsHigherResolutionExceedingTracksAlongsideHandledTracksInSameAdaptiveGroup() {
        val hdr1080 = Format.Builder()
            .setId("335")
            .setSampleMimeType(MimeTypes.VIDEO_VP9)
            .setCodecs("vp09.02.41.10.01.09.16.09.00")
            .setWidth(1920)
            .setHeight(1080)
            .setPeakBitrate(8_000_000)
            .setColorInfo(
                ColorInfo.Builder()
                    .setColorSpace(C.COLOR_SPACE_BT2020)
                    .setColorTransfer(C.COLOR_TRANSFER_ST2084)
                    .build(),
            )
            .build()
        val hdr1440 = Format.Builder()
            .setId("336")
            .setSampleMimeType(MimeTypes.VIDEO_VP9)
            .setCodecs("vp09.02.50.10.01.09.16.09.00")
            .setWidth(2560)
            .setHeight(1440)
            .setPeakBitrate(15_000_000)
            .setColorInfo(
                ColorInfo.Builder()
                    .setColorSpace(C.COLOR_SPACE_BT2020)
                    .setColorTransfer(C.COLOR_TRANSFER_ST2084)
                    .build(),
            )
            .build()
        val hdr2160 = Format.Builder()
            .setId("337")
            .setSampleMimeType(MimeTypes.VIDEO_VP9)
            .setCodecs("vp09.02.51.10.01.09.16.09.00")
            .setWidth(3840)
            .setHeight(2160)
            .setPeakBitrate(24_000_000)
            .setColorInfo(
                ColorInfo.Builder()
                    .setColorSpace(C.COLOR_SPACE_BT2020)
                    .setColorTransfer(C.COLOR_TRANSFER_ST2084)
                    .build(),
            )
            .build()
        val unsupportedCodecTrack = Format.Builder()
            .setId("999")
            .setSampleMimeType(MimeTypes.VIDEO_DOLBY_VISION)
            .setWidth(3840)
            .setHeight(2160)
            .setPeakBitrate(20_000_000)
            .build()

        val hdrGroup = TrackGroup(
            "vp9-hdr",
            hdr2160,
            hdr1440,
            hdr1080,
        )
        val dvGroup = TrackGroup(
            "dv",
            unsupportedCodecTrack,
        )
        val tracks = Tracks(
            listOf(
                Tracks.Group(
                    hdrGroup,
                    true,
                    intArrayOf(
                        C.FORMAT_EXCEEDS_CAPABILITIES,
                        C.FORMAT_EXCEEDS_CAPABILITIES,
                        C.FORMAT_HANDLED,
                    ),
                    booleanArrayOf(
                        false,
                        false,
                        true,
                    ),
                ),
                Tracks.Group(
                    dvGroup,
                    false,
                    intArrayOf(C.FORMAT_UNSUPPORTED_SUBTYPE),
                    booleanArrayOf(false),
                ),
            ),
        )

        val snapshot = resolveVideoQualitySnapshot(
            tracks = tracks,
            trackSelectionParameters = TrackSelectionParameters.DEFAULT,
        )

        assertEquals(
            listOf(
                "3840 x 2160, 24.00 Mbps, HDR10",
                "2560 x 1440, 15.00 Mbps, HDR10",
                "1920 x 1080, 8.00 Mbps, HDR10",
            ),
            snapshot.qualities.map { it.label },
        )
    }

    @Test
    fun orders8kBefore4kAndTagsHdr10Properly() {
        val hdr8k = Format.Builder()
            .setId("571")
            .setSampleMimeType(MimeTypes.VIDEO_VP9)
            .setCodecs("vp09.02.61.10.01.09.16.09.00")
            .setWidth(7680)
            .setHeight(4320)
            .setPeakBitrate(48_000_000)
            .setColorInfo(
                ColorInfo.Builder()
                    .setColorSpace(C.COLOR_SPACE_BT2020)
                    .setColorTransfer(C.COLOR_TRANSFER_ST2084)
                    .build(),
            )
            .build()
        val sdr4k = videoFormat(
            id = "315",
            width = 3840,
            height = 2160,
            bitrate = 20_000_000,
        )
        val group8k = TrackGroup(
            "hdr-8k",
            hdr8k,
        )
        val group4k = TrackGroup(
            "sdr-4k",
            sdr4k,
        )
        val tracks = Tracks(
            listOf(
                Tracks.Group(
                    group8k,
                    false,
                    intArrayOf(C.FORMAT_EXCEEDS_CAPABILITIES),
                    booleanArrayOf(false),
                ),
                Tracks.Group(
                    group4k,
                    false,
                    intArrayOf(C.FORMAT_HANDLED),
                    booleanArrayOf(true),
                ),
            ),
        )

        val snapshot = resolveVideoQualitySnapshot(
            tracks = tracks,
            trackSelectionParameters = TrackSelectionParameters.DEFAULT,
        )

        assertEquals(
            listOf(
                "7680 x 4320, 48.00 Mbps, HDR10",
                "3840 x 2160, 20.00 Mbps",
            ),
            snapshot.qualities.map { it.label },
        )
    }

    @Test
    fun playerExtensionsSwitchBetweenQualityNoneAndAutoWhilePreservingAudioPreferences() {
        val context = RuntimeEnvironment.getApplication()
        val player = ExoPlayer.Builder(context).build()
        try {
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .setPreferredAudioLanguage("ja")
                .build()
            val videoGroup = TrackGroup(
                "video-0",
                videoFormat(
                    id = "1080",
                    width = 1920,
                    height = 1080,
                    bitrate = 5_000_000,
                ),
                videoFormat(
                    id = "720",
                    width = 1280,
                    height = 720,
                    bitrate = 2_500_000,
                ),
            )

            player.selectVideoQuality(
                mediaTrackGroup = videoGroup,
                trackIndex = 1,
            )
            assertFalse(
                player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO),
            )
            assertEquals(
                TrackSelectionOverride(
                    videoGroup,
                    1,
                ),
                player.trackSelectionParameters.overrides[videoGroup],
            )
            assertEquals(
                listOf(element = "ja"),
                player.trackSelectionParameters.preferredAudioLanguages,
            )

            player.disableVideoTrack()
            assertTrue(
                player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO),
            )
            assertTrue(
                player.trackSelectionParameters.overrides.values.none {
                    it.type == C.TRACK_TYPE_VIDEO
                },
            )

            player.selectAutoVideoQuality()
            assertFalse(
                player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO),
            )
            assertTrue(
                player.trackSelectionParameters.overrides.values.none {
                    it.type == C.TRACK_TYPE_VIDEO
                },
            )

            player.disableVideoTrack()
            player.resetVideoQualityToAutoIfNeeded()
            assertFalse(
                player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO),
            )
            assertEquals(
                listOf(element = "ja"),
                player.trackSelectionParameters.preferredAudioLanguages,
            )
        } finally {
            player.release()
        }
    }

    @Test
    fun tagsHdrTracksAndSortsHdrBeforeSdrAtEqualResolution() {
        val hdr10Format = Format.Builder()
            .setId("337")
            .setSampleMimeType(MimeTypes.VIDEO_VP9)
            .setCodecs("vp09.02.51.10.01.09.16.09.00")
            .setWidth(3840)
            .setHeight(2160)
            .setPeakBitrate(18_000_000)
            .setColorInfo(
                ColorInfo.Builder()
                    .setColorSpace(C.COLOR_SPACE_BT2020)
                    .setColorTransfer(C.COLOR_TRANSFER_ST2084)
                    .build(),
            )
            .build()
        val sdrHighBitrateFormat = Format.Builder()
            .setId("315")
            .setSampleMimeType(MimeTypes.VIDEO_VP9)
            .setCodecs("vp9")
            .setWidth(3840)
            .setHeight(2160)
            .setPeakBitrate(22_000_000)
            .build()
        val hlgFormat = Format.Builder()
            .setId("700")
            .setSampleMimeType(MimeTypes.VIDEO_AV1)
            .setCodecs("av01.0.12M.10")
            .setWidth(1920)
            .setHeight(1080)
            .setPeakBitrate(6_500_000)
            .setColorInfo(
                ColorInfo.Builder()
                    .setColorSpace(C.COLOR_SPACE_BT2020)
                    .setColorTransfer(C.COLOR_TRANSFER_HLG)
                    .build(),
            )
            .build()

        val tracks = Tracks(
            listOf(
                Tracks.Group(
                    TrackGroup(
                        "sdr",
                        sdrHighBitrateFormat,
                    ),
                    true,
                    intArrayOf(C.FORMAT_HANDLED),
                    booleanArrayOf(false),
                ),
                Tracks.Group(
                    TrackGroup(
                        "hdr",
                        hdr10Format,
                    ),
                    true,
                    intArrayOf(C.FORMAT_HANDLED),
                    booleanArrayOf(true),
                ),
                Tracks.Group(
                    TrackGroup(
                        "hlg",
                        hlgFormat,
                    ),
                    true,
                    intArrayOf(C.FORMAT_HANDLED),
                    booleanArrayOf(false),
                ),
            ),
        )

        val snapshot = resolveVideoQualitySnapshot(
            tracks = tracks,
            trackSelectionParameters = TrackSelectionParameters.DEFAULT,
        )

        assertEquals(
            listOf(
                "3840 x 2160, 18.00 Mbps, HDR10",
                "3840 x 2160, 22.00 Mbps",
                "1920 x 1080, 6.50 Mbps, HLG",
            ),
            snapshot.qualities.map { it.label },
        )
    }

    private fun videoFormat(id: String, width: Int, height: Int, bitrate: Int): Format =
        Format.Builder()
            .setId(id)
            .setSampleMimeType(MimeTypes.VIDEO_H264)
            .setWidth(width)
            .setHeight(height)
            .setPeakBitrate(bitrate)
            .build()
}
