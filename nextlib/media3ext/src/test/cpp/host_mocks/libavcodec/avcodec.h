#ifndef MOCK_LIBAVCODEC_AVCODEC_H
#define MOCK_LIBAVCODEC_AVCODEC_H

#include "../libavutil/mock_common.h"

enum AVCodecID {
    AV_CODEC_ID_NONE = 0,
    AV_CODEC_ID_MPEG1VIDEO,
    AV_CODEC_ID_MPEG2VIDEO,
    AV_CODEC_ID_H263,
    AV_CODEC_ID_MPEG4,
    AV_CODEC_ID_H264,
    AV_CODEC_ID_VC1,
    AV_CODEC_ID_WMV2,
    AV_CODEC_ID_WMV3,
    AV_CODEC_ID_VP8,
    AV_CODEC_ID_VP9,
    AV_CODEC_ID_HEVC,
    AV_CODEC_ID_AV1,
    AV_CODEC_ID_MP1,
    AV_CODEC_ID_MP2,
    AV_CODEC_ID_MP3,
    AV_CODEC_ID_AAC,
    AV_CODEC_ID_AC3,
    AV_CODEC_ID_DTS,
    AV_CODEC_ID_VORBIS,
    AV_CODEC_ID_WMAV2,
    AV_CODEC_ID_FLAC,
    AV_CODEC_ID_ALAC,
    AV_CODEC_ID_MLP,
    AV_CODEC_ID_TRUEHD,
    AV_CODEC_ID_EAC3,
    AV_CODEC_ID_OPUS,
    AV_CODEC_ID_COOK,
    AV_CODEC_ID_AMR_NB,
    AV_CODEC_ID_AMR_WB,
    AV_CODEC_ID_PCM_MULAW,
    AV_CODEC_ID_PCM_ALAW,
    AV_CODEC_ID_PCM_S16LE,
    AV_CODEC_ID_PCM_S16BE,
    AV_CODEC_ID_PCM_U8,
    AV_CODEC_ID_PCM_S8,
    AV_CODEC_ID_PCM_S24LE,
    AV_CODEC_ID_PCM_S24BE,
    AV_CODEC_ID_PCM_S32LE,
    AV_CODEC_ID_PCM_S32BE,
    AV_CODEC_ID_PCM_F32LE,
    AV_CODEC_ID_PCM_F32BE,
    AV_CODEC_ID_PCM_DVD,
    AV_CODEC_ID_SUBRIP,
    AV_CODEC_ID_TEXT,
    AV_CODEC_ID_ASS,
    AV_CODEC_ID_SSA,
    AV_CODEC_ID_WEBVTT,
    AV_CODEC_ID_DVD_SUBTITLE,
    AV_CODEC_ID_HDMV_PGS_SUBTITLE,
    AV_CODEC_ID_DVB_SUBTITLE,
};

struct AVCodec {
    const char *name = nullptr;
    AVCodecID id = AV_CODEC_ID_NONE;
};

struct AVCodecParameters {
    AVMediaType codec_type = AVMEDIA_TYPE_UNKNOWN;
    AVCodecID codec_id = AV_CODEC_ID_NONE;
    uint32_t codec_tag = 0;
    uint8_t *extradata = nullptr;
    int extradata_size = 0;
    int bits_per_coded_sample = 0;
    int64_t bit_rate = 0;
    int sample_rate = 0;
    int frame_size = 0;
    int block_align = 0;
    AVChannelLayout ch_layout{};
    AVColorRange color_range = AVCOL_RANGE_UNSPECIFIED;
    AVColorPrimaries color_primaries = AVCOL_PRI_UNSPECIFIED;
    AVColorTransferCharacteristic color_trc = AVCOL_TRC_UNSPECIFIED;
    AVColorSpace color_space = AVCOL_SPC_UNSPECIFIED;
    AVRational sample_aspect_ratio{};
    AVPacketSideData *coded_side_data = nullptr;
    int nb_coded_side_data = 0;
    int width = 0;
    int height = 0;
    int profile = 0;
    int format = AV_PIX_FMT_NONE;
};

struct AVCodecContext {
    const AVCodec *codec = nullptr;
    AVCodecID codec_id = AV_CODEC_ID_NONE;
    uint8_t *extradata = nullptr;
    int extradata_size = 0;
    int sample_rate = 0;
    AVSampleFormat sample_fmt = AV_SAMPLE_FMT_NONE;
    AVSampleFormat request_sample_fmt = AV_SAMPLE_FMT_NONE;
    AVChannelLayout ch_layout{};
    int64_t bit_rate = 0;
    int block_align = 0;
    unsigned int codec_tag = 0;
    int bits_per_coded_sample = 0;
    int err_recognition = 0;
    int thread_count = 0;
    int width = 0;
    int height = 0;
    void *opaque = nullptr;
};

struct AVPacket {
    AVBufferRef *buf = nullptr;
    uint8_t *data = nullptr;
    int size = 0;
    int stream_index = 0;
    int flags = 0;
    int64_t pts = AV_NOPTS_VALUE;
    int64_t dts = AV_NOPTS_VALUE;
    int64_t duration = 0;
    int64_t pos = -1;
};

const AVCodec *avcodec_find_decoder(AVCodecID id);
const AVCodec *avcodec_find_decoder_by_name(const char *name);
AVCodecContext *avcodec_alloc_context3(const AVCodec *codec);
void avcodec_free_context(AVCodecContext **avctx);
int avcodec_open2(AVCodecContext *avctx, const AVCodec *codec, AVDictionary **options);
void avcodec_flush_buffers(AVCodecContext *avctx);
int avcodec_send_packet(AVCodecContext *avctx, const AVPacket *pkt);
int avcodec_receive_frame(AVCodecContext *avctx, AVFrame *frame);

AVPacket *av_packet_alloc();
void av_packet_free(AVPacket **pkt);
void av_packet_unref(AVPacket *pkt);
int av_packet_make_writable(AVPacket *pkt);
const AVPacketSideData *av_packet_side_data_get(const AVPacketSideData *sd, int nb_sd, AVPacketSideDataType type);
uint8_t *av_packet_get_side_data(const AVPacket *pkt, AVPacketSideDataType type, size_t *size);

#endif
