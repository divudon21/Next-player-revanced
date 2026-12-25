package io.github.anilbeesetti.nextlib.media3ext.ffdecoder;

import androidx.annotation.Nullable;
import androidx.media3.common.Format;
import androidx.media3.common.Metadata;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.extractor.metadata.id3.BinaryFrame;
import java.nio.ByteBuffer;

@UnstableApi
final class FfmpegCodecMetadata {
  static final String FRAME_ID = "NEXTLIB_FFMETA";
  static final FfmpegCodecMetadata EMPTY = new FfmpegCodecMetadata(0, 0, 0);

  final int codecTag;
  final int bitsPerCodedSample;
  final int blockAlign;

  private FfmpegCodecMetadata(int codecTag, int bitsPerCodedSample, int blockAlign) {
    this.codecTag = codecTag;
    this.bitsPerCodedSample = bitsPerCodedSample;
    this.blockAlign = blockAlign;
  }

  static BinaryFrame encode(int codecTag, int bitsPerCodedSample, int blockAlign) {
    byte[] data = ByteBuffer.allocate(12)
        .putInt(codecTag)
        .putInt(bitsPerCodedSample)
        .putInt(blockAlign)
        .array();
    return new BinaryFrame(FRAME_ID, data);
  }

  static FfmpegCodecMetadata read(@Nullable Format format) {
    return fromFormat(format);
  }

  static FfmpegCodecMetadata fromFormat(@Nullable Format format) {
    if (format == null || format.metadata == null) {
      return EMPTY;
    }
    Metadata metadata = format.metadata;
    for (int i = 0; i < metadata.length(); i++) {
      Metadata.Entry entry = metadata.get(i);
      if (entry instanceof BinaryFrame frame
          && FRAME_ID.equals(frame.id)
          && frame.data.length >= 12) {
        ByteBuffer buf = ByteBuffer.wrap(frame.data);
        return new FfmpegCodecMetadata(buf.getInt(), buf.getInt(), buf.getInt());
      }
    }
    return EMPTY;
  }
}
