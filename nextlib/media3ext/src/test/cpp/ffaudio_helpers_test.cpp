// Host unit test for ffaudio helpers: channel/sample-rate normalization, metadata propagation, and SwrContext reset cleanup.
#include "../../main/cpp/ffaudio.cpp"
#include "host_mocks/mock_hooks.h"
#include <cassert>
#include <cstdio>

int main() {
    // 1. Out-of-range channel counts and sample rates normalize safely for Android AudioTrack.
    assert(normalizedOutChannels(0) == 2);
    assert(normalizedOutChannels(2) == 2);
    assert(normalizedOutChannels(8) == 8);
    assert(normalizedOutChannels(10) == 2);

    assert(normalizedOutSampleRate(0) == 48000);
    assert(normalizedOutSampleRate(2000) == 8000);
    assert(normalizedOutSampleRate(4000) == 4000);
    assert(normalizedOutSampleRate(48000) == 48000);
    assert(normalizedOutSampleRate(192000) == 192000);
    assert(normalizedOutSampleRate(384000) == 48000);

    // 2. Context stores codec_tag, bits_per_coded_sample, raw rate/channels, and reports normalized accessors.
    JNIEnv env{};
    AVCodec aacCodec{"aac", AV_CODEC_ID_AAC};
    AVCodecContext *ctx = createContext(&env, &aacCodec, nullptr, JNI_FALSE, 384000, 12, 256000, 4, 0x5678, 16);
    assert(ctx != nullptr);
    assert(ctx->codec_tag == 0x5678u);
    assert(ctx->bits_per_coded_sample == 16);
    assert(ctx->sample_rate == 384000);
    assert(ctx->ch_layout.nb_channels == 12);
    assert(Java_io_github_anilbeesetti_nextlib_media3ext_ffdecoder_FfmpegAudioDecoder_ffmpegGetChannelCount(
               &env, nullptr, reinterpret_cast<jlong>(ctx)) == 2);
    assert(Java_io_github_anilbeesetti_nextlib_media3ext_ffdecoder_FfmpegAudioDecoder_ffmpegGetSampleRate(
               &env, nullptr, reinterpret_cast<jlong>(ctx)) == 48000);

    // 3. ffmpegReset frees SwrContext in opaque without leaking on standard codecs.
    mockFfmpegCounters().swr_free_calls = 0;
    ctx->opaque = new SwrContext();
    jlong resetPtr = Java_io_github_anilbeesetti_nextlib_media3ext_ffdecoder_FfmpegAudioDecoder_ffmpegReset(
            &env, nullptr, reinterpret_cast<jlong>(ctx), nullptr);
    assert(resetPtr == reinterpret_cast<jlong>(ctx));
    assert(ctx->opaque == nullptr);
    assert(mockFfmpegCounters().swr_free_calls == 1);
    Java_io_github_anilbeesetti_nextlib_media3ext_ffdecoder_FfmpegAudioDecoder_ffmpegRelease(
            &env, nullptr, reinterpret_cast<jlong>(ctx));

    // 4. TrueHD ffmpegReset frees SwrContext and preserves codec_tag & bits_per_coded_sample across recreate.
    AVCodec truehdCodec{"truehd", AV_CODEC_ID_TRUEHD};
    AVCodecContext *thd = createContext(&env, &truehdCodec, nullptr, JNI_TRUE, 48000, 6, 0, 8, 0x1357, 24);
    assert(thd != nullptr);
    thd->opaque = new SwrContext();
    mockFfmpegCounters().swr_free_calls = 0;
    auto *thdReset = reinterpret_cast<AVCodecContext *>(
            Java_io_github_anilbeesetti_nextlib_media3ext_ffdecoder_FfmpegAudioDecoder_ffmpegReset(
                    &env, nullptr, reinterpret_cast<jlong>(thd), nullptr));
    assert(thdReset != nullptr);
    assert(mockFfmpegCounters().swr_free_calls == 1);
    assert(thdReset->codec_tag == 0x1357u);
    assert(thdReset->bits_per_coded_sample == 24);
    assert(thdReset->request_sample_fmt == AV_SAMPLE_FMT_FLT);
    Java_io_github_anilbeesetti_nextlib_media3ext_ffdecoder_FfmpegAudioDecoder_ffmpegRelease(
            &env, nullptr, reinterpret_cast<jlong>(thdReset));

    puts("PASS: ffaudio helper checks succeeded");
    return 0;
}
