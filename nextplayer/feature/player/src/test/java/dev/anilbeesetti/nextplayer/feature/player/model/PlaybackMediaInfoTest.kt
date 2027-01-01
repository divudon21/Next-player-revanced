package dev.anilbeesetti.nextplayer.feature.player.model

import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import dev.anilbeesetti.nextplayer.core.model.AudioStreamInfo
import dev.anilbeesetti.nextplayer.core.model.MediaInfo
import dev.anilbeesetti.nextplayer.core.model.SubtitleStreamInfo
import dev.anilbeesetti.nextplayer.core.model.Video
import dev.anilbeesetti.nextplayer.core.model.VideoStreamInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlaybackMediaInfoTest {

    @Test
    fun `build merges probed media info with live player tracks and active decoder`() {
        val player = TestTrackPlayer()
        try {
            val loadedMediaInfo = MediaInfo(
                video = Video(
                    id = 42L,
                    path = "/Movies/demo.mkv",
                    parentPath = "/Movies",
                    duration = 5_400_000L,
                    uriString = "content://media/42",
                    nameWithExtension = "demo.mkv",
                    width = 3840,
                    height = 2160,
                    size = 1_073_741_824L,
                    format = "Matroska",
                ),
                videoStream = VideoStreamInfo(
                    index = 0,
                    title = "Main Video",
                    codecName = "hevc",
                    language = "en",
                    disposition = 0,
                    bitRate = 18_500_000L,
                    frameRate = 23.976,
                    frameWidth = 3840,
                    frameHeight = 2160,
                ),
                audioStreams = listOf(
                    AudioStreamInfo(
                        index = 1,
                        title = "English Atmos",
                        codecName = "eac3",
                        language = "en",
                        disposition = 0,
                        bitRate = 768_000L,
                        sampleFormat = "fltp",
                        sampleRate = 48_000,
                        channels = 6,
                        channelLayout = "5.1(side)",
                    ),
                ),
                subtitleStreams = listOf(
                    SubtitleStreamInfo(
                        index = 2,
                        title = "English SDH",
                        codecName = "subrip",
                        language = "en",
                        disposition = 0,
                    ),
                ),
            )

            val result = PlaybackMediaInfoBuilder.build(
                player = player,
                activeStreamInfo = ActiveStreamInfo(
                    hdrFormat = ActiveHdrFormat.HDR10,
                    codecName = "HEVC",
                    bitrateBps = 18_500_000L,
                ),
                videoDecoderMode = DecoderMode.HW_PLUS,
                loadedMediaInfo = loadedMediaInfo,
            )

            assertEquals(
                "demo.mkv",
                result.fileName,
            )
            assertEquals(
                "/Movies",
                result.location,
            )
            assertEquals(
                "Matroska",
                result.containerFormat,
            )
            val video = result.videoTrack
            assertNotNull(video)
            assertEquals(
                "HEVC",
                video?.codec,
            )
            assertEquals(
                ActiveHdrFormat.HDR10,
                video?.hdrFormat,
            )
            assertEquals(
                "3840 x 2160",
                video?.resolution,
            )
            assertEquals(
                "23.98 fps",
                video?.frameRate,
            )
            assertEquals(
                DecoderMode.HW_PLUS,
                video?.decoderMode,
            )
            assertEquals(
                1,
                result.audioTracks.size,
            )
            assertTrue(result.audioTracks.first().isSelected)
            assertEquals(
                "5.1(side)",
                result.audioTracks.first().channels,
            )
            assertEquals(
                "48000 Hz",
                result.audioTracks.first().sampleRate,
            )
            assertEquals(
                1,
                result.subtitleTracks.size,
            )
            assertTrue(result.subtitleTracks.first().isSelected)
            assertEquals(
                "English SDH",
                result.subtitleTracks.first().title,
            )
        } finally {
            player.release()
        }
    }

    @Test
    fun `build falls back to player formats when MediaInfo is null`() {
        val player = TestTrackPlayer(mediaUri = "https://cdn.example.com/stream/movie.mp4")
        try {
            val result = PlaybackMediaInfoBuilder.build(
                player = player,
                activeStreamInfo = ActiveStreamInfo(
                    hdrFormat = ActiveHdrFormat.SDR,
                    codecName = "H.264",
                    bitrateBps = 2_500_000L,
                ),
                videoDecoderMode = DecoderMode.HARDWARE,
                loadedMediaInfo = null,
            )

            assertEquals(
                "Stream Title",
                result.fileName,
            )
            assertEquals(
                "cdn.example.com",
                result.location,
            )
            assertEquals(
                "1920 x 1080",
                result.videoTrack?.resolution,
            )
            assertEquals(
                "24 fps",
                result.videoTrack?.frameRate,
            )
            assertEquals(
                "H.264",
                result.videoTrack?.codec,
            )
            assertEquals(
                "5.1 (6 ch)",
                result.audioTracks.first().channels,
            )
            assertEquals(
                "SRT",
                result.subtitleTracks.first().codec,
            )
        } finally {
            player.release()
        }
    }

    private class TestTrackPlayer(mediaUri: String = "content://media/42") :
        SimpleBasePlayer(Looper.getMainLooper()) {
        private val tracks = Tracks(
            listOf(
                Tracks.Group(
                    TrackGroup(
                        Format.Builder()
                            .setSampleMimeType(MimeTypes.VIDEO_H264)
                            .setContainerMimeType(MimeTypes.VIDEO_MP4)
                            .setWidth(1920)
                            .setHeight(1080)
                            .setFrameRate(24f)
                            .setAverageBitrate(2_500_000)
                            .build(),
                    ),
                    false,
                    intArrayOf(C.FORMAT_HANDLED),
                    booleanArrayOf(true),
                ),
                Tracks.Group(
                    TrackGroup(
                        Format.Builder()
                            .setSampleMimeType(MimeTypes.AUDIO_AAC)
                            .setLanguage("en")
                            .setChannelCount(6)
                            .setSampleRate(48_000)
                            .setAverageBitrate(384_000)
                            .build(),
                    ),
                    false,
                    intArrayOf(C.FORMAT_HANDLED),
                    booleanArrayOf(true),
                ),
                Tracks.Group(
                    TrackGroup(
                        Format.Builder()
                            .setSampleMimeType(MimeTypes.APPLICATION_MEDIA3_CUES)
                            .setCodecs(MimeTypes.APPLICATION_SUBRIP)
                            .setLanguage("en")
                            .setLabel("English")
                            .build(),
                    ),
                    false,
                    intArrayOf(C.FORMAT_HANDLED),
                    booleanArrayOf(true),
                ),
            ),
        )

        private val playerState = State.Builder()
            .setAvailableCommands(
                Player.Commands.Builder()
                    .addAll(
                        Player.COMMAND_GET_TIMELINE,
                        Player.COMMAND_GET_TRACKS,
                        Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                    )
                    .build(),
            )
            .setPlaylist(
                listOf(
                    MediaItemData.Builder("item")
                        .setMediaItem(
                            MediaItem.Builder()
                                .setMediaId(mediaUri)
                                .setUri(mediaUri)
                                .setMediaMetadata(
                                    MediaMetadata.Builder()
                                        .setTitle("Stream Title")
                                        .build(),
                                )
                                .build(),
                        )
                        .setDurationUs(120_000_000L)
                        .setTracks(tracks)
                        .build(),
                ),
            )
            .setPlaybackState(Player.STATE_READY)
            .build()

        override fun getState(): State = playerState
    }
}
