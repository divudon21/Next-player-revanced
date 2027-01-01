#ifndef MOCK_LIBAVFORMAT_AVFORMAT_H
#define MOCK_LIBAVFORMAT_AVFORMAT_H

#include "../libavcodec/avcodec.h"

#define AVIO_SEEKABLE_NORMAL 0x0001
#define AVSEEK_SIZE 0x10000
#define AVSEEK_FORCE 0x20000
#define AVSEEK_FLAG_BYTE 2
#define AVSEEK_FLAG_BACKWARD 1

struct AVInputFormat {
    const char *name = nullptr;
};

struct AVIOContext {
    unsigned char *buffer = nullptr;
    int seekable = 0;
};

struct AVStream {
    int index = 0;
    AVCodecParameters *codecpar = nullptr;
    AVRational time_base{};
    AVDictionary *metadata = nullptr;
    int disposition = 0;
    int64_t duration = AV_NOPTS_VALUE;
};

struct AVChapter {
    int64_t id = 0;
    AVRational time_base{};
    int64_t start = AV_NOPTS_VALUE;
    int64_t end = AV_NOPTS_VALUE;
    AVDictionary *metadata = nullptr;
};

struct AVFormatContext {
    const AVInputFormat *iformat = nullptr;
    AVIOContext *pb = nullptr;
    unsigned int nb_streams = 0;
    AVStream **streams = nullptr;
    unsigned int nb_chapters = 0;
    AVChapter **chapters = nullptr;
    int64_t start_time = AV_NOPTS_VALUE;
    int64_t duration = AV_NOPTS_VALUE;
    int flags = 0;
    int64_t probesize = 0;
    int64_t max_analyze_duration = 0;
    unsigned int max_streams = 0;
    char *protocol_whitelist = nullptr;
    char *format_whitelist = nullptr;
};

#define AVFMT_FLAG_CUSTOM_IO 0x0080

inline AVIOContext *avio_alloc_context(unsigned char *, int, int, void *,
                                       int (*)(void *, uint8_t *, int),
                                       int (*)(void *, const uint8_t *, int),
                                       int64_t (*)(void *, int64_t, int)) { return nullptr; }
inline void avio_context_free(AVIOContext **s) { if (s) *s = nullptr; }
inline int64_t avio_size(AVIOContext *) { return -1; }
inline AVFormatContext *avformat_alloc_context() { return nullptr; }
inline int avformat_open_input(AVFormatContext **, const char *, const AVInputFormat *, AVDictionary **) { return -1; }
inline int avformat_find_stream_info(AVFormatContext *, AVDictionary **) { return -1; }
inline void avformat_close_input(AVFormatContext **) {}
inline AVRational av_guess_frame_rate(AVFormatContext *, AVStream *, AVFrame *) { return AVRational{0, 1}; }
inline int av_read_frame(AVFormatContext *, AVPacket *) { return AVERROR_EOF; }
inline int av_seek_frame(AVFormatContext *, int, int64_t, int) { return -1; }
inline int avformat_seek_file(AVFormatContext *, int, int64_t, int64_t, int64_t, int) { return -1; }

#endif
