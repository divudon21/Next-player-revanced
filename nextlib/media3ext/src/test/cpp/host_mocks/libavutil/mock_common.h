#ifndef MOCK_LIBAVUTIL_COMMON_H
#define MOCK_LIBAVUTIL_COMMON_H

#include <cerrno>
#include <cstdint>
#include <cstdlib>

#define AVERROR(e) (-(e))
#define AVERROR_EOF (-0x20464F45)
#define AVERROR_INVALIDDATA (-0x494E5644)
#define AVERROR_EXTERNAL (-0x45585420)
#define AV_ERROR_MAX_STRING_SIZE 64
#define AV_NOPTS_VALUE ((int64_t)UINT64_C(0x8000000000000000))
#define AV_TIME_BASE 1000000
#define AV_TIME_BASE_Q AVRational{1, AV_TIME_BASE}
#define AV_INPUT_BUFFER_PADDING_SIZE 64
#define AV_EF_IGNORE_ERR (1 << 15)
#define AV_PKT_FLAG_KEY 0x0001
#define AV_PKT_FLAG_CORRUPT 0x0002
#define AV_DISPOSITION_DEFAULT 0x0001
#define AV_DISPOSITION_DUB (1 << 1)
#define AV_DISPOSITION_ORIGINAL (1 << 2)
#define AV_DISPOSITION_COMMENT (1 << 3)
#define AV_DISPOSITION_FORCED 0x0040
#define AV_DISPOSITION_HEARING_IMPAIRED (1 << 7)
#define AV_DISPOSITION_VISUAL_IMPAIRED (1 << 8)
#define AV_DISPOSITION_ATTACHED_PIC 0x0400
#define AV_DISPOSITION_CAPTIONS (1 << 16)
#define AV_DISPOSITION_DESCRIPTIONS (1 << 17)
#define AV_FRAME_FLAG_INTERLACED (1 << 3)
#define AV_FRAME_FLAG_TOP_FIELD_FIRST (1 << 4)
#define AV_ROUND_NEAR_INF 5
#define AV_PROFILE_HEVC_MAIN_10 2
#define AV_PROFILE_VP9_2 2
#define AV_PROFILE_AV1_MAIN 0
#define AV_WL16(p, v) do {                                   \
    uint16_t _v = static_cast<uint16_t>(v);                  \
    reinterpret_cast<uint8_t *>(p)[0] = _v & 0xFF;           \
    reinterpret_cast<uint8_t *>(p)[1] = (_v >> 8) & 0xFF;    \
} while (0)

struct AVRational {
    int num = 0;
    int den = 1;
};

enum AVMediaType {
    AVMEDIA_TYPE_UNKNOWN = -1,
    AVMEDIA_TYPE_VIDEO = 0,
    AVMEDIA_TYPE_AUDIO = 1,
    AVMEDIA_TYPE_DATA = 2,
    AVMEDIA_TYPE_SUBTITLE = 3,
    AVMEDIA_TYPE_ATTACHMENT = 4,
};

enum AVSampleFormat {
    AV_SAMPLE_FMT_NONE = -1,
    AV_SAMPLE_FMT_U8 = 0,
    AV_SAMPLE_FMT_S16 = 1,
    AV_SAMPLE_FMT_S32 = 2,
    AV_SAMPLE_FMT_FLT = 3,
};

enum AVPixelFormat {
    AV_PIX_FMT_NONE = -1,
    AV_PIX_FMT_YUV420P = 0,
    AV_PIX_FMT_RGB24 = 2,
    AV_PIX_FMT_YUVJ420P = 12,
    AV_PIX_FMT_YUVJ422P = 13,
    AV_PIX_FMT_YUVJ444P = 14,
    AV_PIX_FMT_RGBA = 26,
    AV_PIX_FMT_YUVJ440P = 33,
    AV_PIX_FMT_YUV420P10LE = 64,
    AV_PIX_FMT_YUV444P10LE = 68,
    AV_PIX_FMT_YUVJ411P = 75,
    AV_PIX_FMT_PAL8 = 11,
};

enum AVColorRange {
    AVCOL_RANGE_UNSPECIFIED = 0,
    AVCOL_RANGE_MPEG = 1,
    AVCOL_RANGE_JPEG = 2,
};

enum AVColorPrimaries {
    AVCOL_PRI_BT709 = 1,
    AVCOL_PRI_UNSPECIFIED = 2,
    AVCOL_PRI_BT2020 = 9,
};

enum AVColorTransferCharacteristic {
    AVCOL_TRC_BT709 = 1,
    AVCOL_TRC_UNSPECIFIED = 2,
    AVCOL_TRC_IEC61966_2_1 = 13,
    AVCOL_TRC_SMPTE2084 = 16,
    AVCOL_TRC_ARIB_STD_B67 = 18,
};

enum AVColorSpace {
    AVCOL_SPC_RGB = 0,
    AVCOL_SPC_BT709 = 1,
    AVCOL_SPC_UNSPECIFIED = 2,
    AVCOL_SPC_BT470BG = 5,
    AVCOL_SPC_SMPTE170M = 6,
    AVCOL_SPC_BT2020_NCL = 9,
};

enum AVChromaLocation { AVCHROMA_LOC_UNSPECIFIED = 0 };

enum AVChannelOrder {
    AV_CHANNEL_ORDER_UNSPEC = 0,
    AV_CHANNEL_ORDER_NATIVE = 1,
};

struct AVChannelLayout {
    AVChannelOrder order = AV_CHANNEL_ORDER_NATIVE;
    int nb_channels = 0;
};

struct AVDictionaryEntry {
    char *key = nullptr;
    char *value = nullptr;
};

struct AVDictionary {};

struct AVBufferRef {
    uint8_t *data = nullptr;
    size_t size = 0;
};

enum AVPacketSideDataType {
    AV_PKT_DATA_DISPLAYMATRIX = 5,
    AV_PKT_DATA_MASTERING_DISPLAY_METADATA = 15,
    AV_PKT_DATA_CONTENT_LIGHT_LEVEL = 22,
    AV_PKT_DATA_ENCRYPTION_INFO = 24,
    AV_PKT_DATA_DOVI_CONF = 31,
    AV_PKT_DATA_DYNAMIC_HDR10_PLUS = 33,
};

struct AVPacketSideData {
    uint8_t *data = nullptr;
    size_t size = 0;
    AVPacketSideDataType type = AV_PKT_DATA_DISPLAYMATRIX;
};

struct AVFrameSideData {
    int type = 0;
    uint8_t *data = nullptr;
    size_t size = 0;
};

struct AVFrame {
    uint8_t *data[8]{};
    int linesize[8]{};
    uint8_t **extended_data = data;
    int nb_samples = 0;
    int format = -1;
    int width = 0;
    int height = 0;
    int64_t pts = AV_NOPTS_VALUE;
    int sample_rate = 0;
    int flags = 0;
    AVColorRange color_range = AVCOL_RANGE_UNSPECIFIED;
    AVColorPrimaries color_primaries = AVCOL_PRI_UNSPECIFIED;
    AVColorTransferCharacteristic color_trc = AVCOL_TRC_UNSPECIFIED;
    AVColorSpace colorspace = AVCOL_SPC_UNSPECIFIED;
    AVChromaLocation chroma_location = AVCHROMA_LOC_UNSPECIFIED;
    AVChannelLayout ch_layout{};
    AVFrameSideData **side_data = nullptr;
    int nb_side_data = 0;
};

#define AV_PIX_FMT_FLAG_PAL (1 << 1)
#define AV_PIX_FMT_FLAG_RGB (1 << 5)

struct AVPixFmtDescriptor {
    const char *name = nullptr;
    uint8_t nb_components = 0;
    uint64_t flags = 0;
};

struct AVMasteringDisplayMetadata {
    AVRational display_primaries[3][2]{};
    AVRational white_point[2]{};
    AVRational max_luminance{};
    AVRational min_luminance{};
    int has_primaries = 0;
    int has_luminance = 0;
};

struct AVContentLightMetadata {
    unsigned MaxCLL = 0;
    unsigned MaxFALL = 0;
};

struct AVDOVIDecoderConfigurationRecord {
    uint8_t dv_version_major = 0;
    uint8_t dv_version_minor = 0;
    uint8_t dv_profile = 0;
    uint8_t dv_level = 0;
    uint8_t rpu_present_flag = 0;
    uint8_t el_present_flag = 0;
    uint8_t bl_present_flag = 0;
    uint8_t dv_bl_signal_compatibility_id = 0;
};

struct AVDynamicHDRPlus {};
#define AV_HDR_PLUS_MAX_PAYLOAD_SIZE 1024

inline void *av_malloc(size_t s) { return malloc(s); }
inline void *av_mallocz(size_t s) { return calloc(1, s ? s : 1); }
inline void av_free(void *p) { free(p); }
inline void av_freep(void *ptr) {
    void **p = static_cast<void **>(ptr);
    if (p) {
        free(*p);
        *p = nullptr;
    }
}
inline int av_strerror(int, char *buf, size_t len) {
    if (buf && len) buf[0] = '\0';
    return 0;
}
inline AVRational av_inv_q(AVRational q) { return AVRational{q.den, q.num}; }
inline double av_q2d(AVRational q) { return q.den ? static_cast<double>(q.num) / q.den : 0.0; }
int64_t av_rescale_q(int64_t a, AVRational bq, AVRational cq);
int64_t av_rescale_rnd(int64_t a, int64_t b, int64_t c, int rnd);
int64_t av_rescale(int64_t a, int64_t b, int64_t c);

inline int av_channel_layout_default(AVChannelLayout *ch, int nb) {
    ch->order = AV_CHANNEL_ORDER_NATIVE;
    ch->nb_channels = nb;
    return 0;
}
inline int av_channel_layout_copy(AVChannelLayout *dst, const AVChannelLayout *src) {
    *dst = *src;
    return 0;
}
inline int av_channel_layout_compare(const AVChannelLayout *a, const AVChannelLayout *b) {
    return (a->nb_channels == b->nb_channels && a->order == b->order) ? 0 : 1;
}
inline void av_channel_layout_uninit(AVChannelLayout *) {}

inline int av_get_bytes_per_sample(AVSampleFormat fmt) {
    switch (fmt) {
        case AV_SAMPLE_FMT_U8: return 1;
        case AV_SAMPLE_FMT_S16: return 2;
        case AV_SAMPLE_FMT_S32:
        case AV_SAMPLE_FMT_FLT: return 4;
        default: return 0;
    }
}

inline AVFrame *av_frame_alloc() { return static_cast<AVFrame *>(calloc(1, sizeof(AVFrame))); }
inline void av_frame_free(AVFrame **f) {
    if (f && *f) {
        free(*f);
        *f = nullptr;
    }
}
inline int av_frame_get_buffer(AVFrame *, int) { return 0; }

const AVPixFmtDescriptor *av_pix_fmt_desc_get(AVPixelFormat pix_fmt);
inline AVDictionaryEntry *av_dict_get(const AVDictionary *, const char *, const AVDictionaryEntry *, int) {
    return nullptr;
}
inline int av_dict_set(AVDictionary **, const char *, const char *, int) { return 0; }
inline void av_dict_free(AVDictionary **) {}
inline double av_display_rotation_get(const int32_t *) { return 0.0; }
inline int av_dynamic_hdr_plus_to_t35(const AVDynamicHDRPlus *, uint8_t **, size_t *) { return -1; }
inline int64_t av_sat_add64(int64_t a, int64_t b) { return a + b; }
inline int64_t av_sat_sub64(int64_t a, int64_t b) { return a - b; }

#endif
