#include "mock_hooks.h"

extern "C" {
#include "libavcodec/avcodec.h"
#include "libavutil/opt.h"
#include "libswresample/swresample.h"
#include "libswscale/swscale.h"
}

#include <cstdlib>

MockFfmpegCounters &mockFfmpegCounters() {
    static MockFfmpegCounters counters;
    return counters;
}

extern "C" {

int64_t av_rescale_q(int64_t a, AVRational bq, AVRational cq) {
    return (a * bq.num * cq.den) / (bq.den * cq.num);
}

int64_t av_rescale_rnd(int64_t a, int64_t b, int64_t c, int) {
    return (a * b + c / 2) / c;
}

int64_t av_rescale(int64_t a, int64_t b, int64_t c) {
    return (a * b + c / 2) / c;
}

const AVPixFmtDescriptor *av_pix_fmt_desc_get(AVPixelFormat pix_fmt) {
    static const AVPixFmtDescriptor yuv{"yuv420p", 3, 0};
    static const AVPixFmtDescriptor rgb{"rgb24", 3, AV_PIX_FMT_FLAG_RGB};
    static const AVPixFmtDescriptor rgba{"rgba", 4, AV_PIX_FMT_FLAG_RGB};
    static const AVPixFmtDescriptor pal{"pal8", 1, AV_PIX_FMT_FLAG_PAL};
    switch (pix_fmt) {
        case AV_PIX_FMT_RGB24:
            return &rgb;
        case AV_PIX_FMT_RGBA:
            return &rgba;
        case AV_PIX_FMT_PAL8:
            return &pal;
        default:
            return &yuv;
    }
}

const AVCodec *avcodec_find_decoder(AVCodecID id) {
    static const AVCodec truehd{"truehd", AV_CODEC_ID_TRUEHD};
    static const AVCodec aac{"aac", AV_CODEC_ID_AAC};
    static const AVCodec mp2{"mp2", AV_CODEC_ID_MP2};
    static const AVCodec cook{"cook", AV_CODEC_ID_COOK};
    static const AVCodec pcm_s16le{"pcm_s16le", AV_CODEC_ID_PCM_S16LE};
    static const AVCodec h263{"h263", AV_CODEC_ID_H263};
    static const AVCodec vc1{"vc1", AV_CODEC_ID_VC1};
    switch (id) {
        case AV_CODEC_ID_TRUEHD:
            return &truehd;
        case AV_CODEC_ID_AAC:
            return &aac;
        case AV_CODEC_ID_MP2:
            return &mp2;
        case AV_CODEC_ID_COOK:
            return &cook;
        case AV_CODEC_ID_PCM_S16LE:
            return &pcm_s16le;
        case AV_CODEC_ID_H263:
            return &h263;
        case AV_CODEC_ID_VC1:
            return &vc1;
        default:
            return nullptr;
    }
}

const AVCodec *avcodec_find_decoder_by_name(const char *) { return nullptr; }

AVCodecContext *avcodec_alloc_context3(const AVCodec *codec) {
    auto *ctx = static_cast<AVCodecContext *>(calloc(1, sizeof(AVCodecContext)));
    if (ctx && codec) {
        ctx->codec = codec;
        ctx->codec_id = codec->id;
    }
    return ctx;
}

void avcodec_free_context(AVCodecContext **avctx) {
    if (avctx && *avctx) {
        free(*avctx);
        *avctx = nullptr;
    }
}

int avcodec_open2(AVCodecContext *, const AVCodec *, AVDictionary **) { return 0; }
void avcodec_flush_buffers(AVCodecContext *) {}
int avcodec_send_packet(AVCodecContext *, const AVPacket *) { return 0; }
int avcodec_receive_frame(AVCodecContext *, AVFrame *) { return AVERROR(EAGAIN); }

AVPacket *av_packet_alloc() { return static_cast<AVPacket *>(calloc(1, sizeof(AVPacket))); }
void av_packet_free(AVPacket **pkt) {
    if (pkt && *pkt) {
        free(*pkt);
        *pkt = nullptr;
    }
}
void av_packet_unref(AVPacket *) {}
int av_packet_make_writable(AVPacket *) { return 0; }
const AVPacketSideData *av_packet_side_data_get(const AVPacketSideData *, int, AVPacketSideDataType) {
    return nullptr;
}
uint8_t *av_packet_get_side_data(const AVPacket *, AVPacketSideDataType, size_t *) { return nullptr; }

int av_opt_set(void *, const char *, const char *, int) { return 0; }
int av_opt_set_int(void *, const char *, int64_t, int) { return 0; }
int av_opt_get_int(void *, const char *, int, int64_t *) { return -1; }
int av_opt_get_sample_fmt(void *, const char *, int, AVSampleFormat *) { return -1; }
int av_opt_get_chlayout(void *, const char *, int, AVChannelLayout *) { return -1; }

void swr_free(SwrContext **s) {
    if (s && *s) {
        mockFfmpegCounters().swr_free_calls++;
        delete *s;
        *s = nullptr;
    }
}
int swr_alloc_set_opts2(SwrContext **, const AVChannelLayout *, AVSampleFormat, int,
                        const AVChannelLayout *, AVSampleFormat, int, int, void *) { return -1; }
int swr_init(SwrContext *) { return 0; }
int swr_get_out_samples(SwrContext *, int n) { return n; }
int swr_convert(SwrContext *, uint8_t **, int, const uint8_t **, int) { return 0; }

SwsContext *sws_alloc_context() { return new SwsContext(); }
int sws_init_context(SwsContext *, SwsFilter *, SwsFilter *) { return 0; }
void sws_freeContext(SwsContext *c) { delete c; }
const int *sws_getCoefficients(int) {
    static const int coeff[4] = {0, 0, 0, 0};
    return coeff;
}
int sws_setColorspaceDetails(SwsContext *, const int[4], int, const int[4], int, int, int, int) {
    mockFfmpegCounters().sws_set_colorspace_calls++;
    return 0;
}
SwsContext *sws_getCachedContext(SwsContext *context, int, int, AVPixelFormat,
                                 int, int, AVPixelFormat, int, SwsFilter *, SwsFilter *, const double *) {
    return context ? context : new SwsContext();
}
int sws_scale(SwsContext *, const uint8_t *const[], const int[], int, int h, uint8_t *const[], const int[]) {
    return h;
}
int sws_scale_frame(SwsContext *, AVFrame *, const AVFrame *) { return 0; }

} // extern "C"
