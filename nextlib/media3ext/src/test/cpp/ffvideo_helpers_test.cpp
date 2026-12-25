// Host unit test for ffvideo helpers: thread clamping, codec metadata, and YUV-only sws_setColorspaceDetails guard.
#include "../../main/cpp/ffvideo.cpp"
#include "host_mocks/mock_hooks.h"
#include <cassert>
#include <cstdio>

int main() {
    JNIEnv env{};
    AVCodec h263Codec{"h263", AV_CODEC_ID_H263};

    // 1. Thread count clamps to [1, 6] and width/height/codec_tag/bits_per_coded_sample propagate.
    JniContext *lowThreads = createVideoContext(&env, &h263Codec, nullptr, 0, 704, 576, 0x1234, 8);
    assert(lowThreads != nullptr);
    assert(lowThreads->codecContext->thread_count == 1);
    assert(lowThreads->codecContext->width == 704);
    assert(lowThreads->codecContext->height == 576);
    assert(lowThreads->codecContext->codec_tag == 0x1234u);
    assert(lowThreads->codecContext->bits_per_coded_sample == 8);
    delete lowThreads;

    JniContext *highThreads = createVideoContext(&env, &h263Codec, nullptr, 99, 1280, 720, 0x4321, 10);
    assert(highThreads != nullptr);
    assert(highThreads->codecContext->thread_count == 6);
    assert(highThreads->codecContext->width == 1280);
    assert(highThreads->codecContext->height == 720);
    delete highThreads;

    // 2. ScaleContext::Get invokes sws_setColorspaceDetails only for YUV sources, skipping RGB/palette inputs.
    {
        ScaleContext scale;
        mockFfmpegCounters().sws_set_colorspace_calls = 0;

        AVFrame yuvFrame{};
        yuvFrame.width = 64;
        yuvFrame.height = 64;
        yuvFrame.format = AV_PIX_FMT_YUV420P;
        yuvFrame.colorspace = AVCOL_SPC_BT709;
        assert(scale.Get(&yuvFrame, AV_PIX_FMT_RGBA) != nullptr);
        assert(mockFfmpegCounters().sws_set_colorspace_calls == 1);

        AVFrame rgbFrame{};
        rgbFrame.width = 64;
        rgbFrame.height = 64;
        rgbFrame.format = AV_PIX_FMT_RGB24;
        assert(scale.Get(&rgbFrame, AV_PIX_FMT_RGBA) != nullptr);
        assert(mockFfmpegCounters().sws_set_colorspace_calls == 1);

        AVFrame palFrame{};
        palFrame.width = 64;
        palFrame.height = 64;
        palFrame.format = AV_PIX_FMT_PAL8;
        assert(scale.Get(&palFrame, AV_PIX_FMT_RGBA) != nullptr);
        assert(mockFfmpegCounters().sws_set_colorspace_calls == 1);
    }

    puts("PASS: ffvideo helper checks succeeded");
    return 0;
}
