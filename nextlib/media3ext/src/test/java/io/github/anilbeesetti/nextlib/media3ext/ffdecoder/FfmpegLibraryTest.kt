package io.github.anilbeesetti.nextlib.media3ext.ffdecoder

import androidx.media3.common.Format
import androidx.media3.common.Metadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Test

@UnstableApi
class FfmpegLibraryTest {
    @Test
    fun legacyCodecsSelectTheirExactDecoders() {
        assertEquals("mpeg1video", FfmpegLibrary.getCodecName(MimeTypes.VIDEO_MPEG))
        assertEquals("mpeg4", FfmpegLibrary.getCodecName(MimeTypes.VIDEO_MP4V))
        assertEquals("wmv2", FfmpegLibrary.getCodecName("video/x-ms-wmv2"))
        assertEquals("wmav2", FfmpegLibrary.getCodecName("audio/x-ms-wmav2"))
        assertEquals("pcm_dvd", FfmpegLibrary.getCodecName("audio/x-pcm-dvd"))
    }

    @Test
    fun av1SelectsDav1d() {
        assertEquals("libdav1d", FfmpegLibrary.getCodecName(MimeTypes.VIDEO_AV1))
    }

    @Test
    fun mpegAudioLayersSelectExactDecodersAndDynamicFallbackExtractsName() {
        assertEquals("mp1", FfmpegLibrary.getCodecName(MimeTypes.AUDIO_MPEG_L1))
        assertEquals("mp2", FfmpegLibrary.getCodecName(MimeTypes.AUDIO_MPEG_L2))
        assertEquals("mp3", FfmpegLibrary.getCodecName(MimeTypes.AUDIO_MPEG))
        assertEquals("vc1", FfmpegLibrary.getCodecName("video/x-ffmpeg-vc1"))
        assertEquals("rv40", FfmpegLibrary.getCodecName("video/x-ffmpeg-rv40"))
        assertEquals("wmapro", FfmpegLibrary.getCodecName("audio/x-ffmpeg-wmapro"))
        assertEquals("ape", FfmpegLibrary.getCodecName("audio/x-ffmpeg-ape"))
        assertEquals(null, FfmpegLibrary.getCodecName("video/x-ffmpeg-"))
        assertEquals(null, FfmpegLibrary.getCodecName("audio/x-ffmpeg-"))
    }

    @Test
    fun codecMetadataRoundTripsTagBitsAndBlockAlign() {
        val frame = FfmpegCodecMetadata.encode(0x31435657, 16, 4096)
        val format = Format.Builder()
            .setSampleMimeType("video/x-ffmpeg-vc1")
            .setMetadata(Metadata(frame))
            .build()
        val decoded = FfmpegCodecMetadata.read(format)
        assertEquals(0x31435657, decoded.codecTag)
        assertEquals(16, decoded.bitsPerCodedSample)
        assertEquals(4096, decoded.blockAlign)
        assertEquals(FfmpegCodecMetadata.EMPTY, FfmpegCodecMetadata.read(Format.Builder().build()))
    }
}
