
#include <android/log.h>
#include <jni.h>
#include <cstdlib>
#include <android/native_window_jni.h>
#include <algorithm>
#include "ffcommon.h"

extern "C" {
#ifdef __cplusplus
#define __STDC_CONSTANT_MACROS
#ifdef _STDINT_H
#undef _STDINT_H
#endif
#include <cstdint>
#endif
#include <libavcodec/avcodec.h>
#include <libavutil/channel_layout.h>
#include <libavutil/error.h>
#include <libavutil/opt.h>
#include <libswresample/swresample.h>
}

# define LOGD(...)  __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)

// Output format corresponding to AudioFormat.ENCODING_PCM_16BIT.
static const AVSampleFormat OUTPUT_FORMAT_PCM_16BIT = AV_SAMPLE_FMT_S16;
// Output format corresponding to AudioFormat.ENCODING_PCM_FLOAT.
static const AVSampleFormat OUTPUT_FORMAT_PCM_FLOAT = AV_SAMPLE_FMT_FLT;

static const int AUDIO_DECODER_ERROR_INVALID_DATA = -1;
static const int AUDIO_DECODER_ERROR_OTHER = -2;

static jmethodID growOutputBufferMethod;


/**
 * Allocates and opens a new AVCodecContext for the specified codec, passing the
 * provided extraData as initialization data for the decoder if it is non-NULL.
 * Returns the created context.
 */
AVCodecContext *createContext(JNIEnv *env, AVCodec *codec, jbyteArray extraData,
                              jboolean outputFloat, jint rawSampleRate,
                              jint rawChannelCount, jint bitRate, jint blockAlign,
                              jint codecTag = 0, jint bitsPerCodedSample = 0);

/**
 * Transforms ffmpeg AVERROR into a negative AUDIO_DECODER_ERROR constant value.
 */
int transformError(int errorNumber);

static int normalizedOutChannels(int channels) {
    if (channels <= 0) return 2;
    return channels > 8 ? 2 : channels;
}

static int normalizedOutSampleRate(int sampleRate) {
    if (sampleRate <= 0) return 48000;
    if (sampleRate > 192000) return 48000;
    if (sampleRate < 4000) return 8000;
    return sampleRate;
}

static bool swrMatches(SwrContext *swr,
                       const AVChannelLayout &inLayout,
                       int inSampleRate,
                       AVSampleFormat inFmt,
                       const AVChannelLayout &outLayout,
                       int outSampleRate,
                       AVSampleFormat outFmt) {
    if (!swr) return false;
    int64_t curInRate = 0, curOutRate = 0;
    AVSampleFormat curInFmt = AV_SAMPLE_FMT_NONE, curOutFmt = AV_SAMPLE_FMT_NONE;
    AVChannelLayout curInLayout{}, curOutLayout{};
    bool ok = av_opt_get_int(swr, "in_sample_rate", 0, &curInRate) >= 0 &&
              av_opt_get_int(swr, "out_sample_rate", 0, &curOutRate) >= 0 &&
              av_opt_get_sample_fmt(swr, "in_sample_fmt", 0, &curInFmt) >= 0 &&
              av_opt_get_sample_fmt(swr, "out_sample_fmt", 0, &curOutFmt) >= 0 &&
              av_opt_get_chlayout(swr, "in_chlayout", 0, &curInLayout) >= 0 &&
              av_opt_get_chlayout(swr, "out_chlayout", 0, &curOutLayout) >= 0 &&
              curInRate == inSampleRate &&
              curOutRate == outSampleRate &&
              curInFmt == inFmt &&
              curOutFmt == outFmt &&
              av_channel_layout_compare(&curInLayout, &inLayout) == 0 &&
              av_channel_layout_compare(&curOutLayout, &outLayout) == 0;
    av_channel_layout_uninit(&curInLayout);
    av_channel_layout_uninit(&curOutLayout);
    return ok;
}

struct GrowOutputBufferCallback {
    uint8_t *operator()(int requiredSize) const;

    JNIEnv *env;
    jobject thiz;
    jobject decoderOutputBuffer;
};

uint8_t *GrowOutputBufferCallback::operator()(int requiredSize) const {
    jobject newOutputData = env->CallObjectMethod(thiz, growOutputBufferMethod, decoderOutputBuffer, requiredSize);
    if (env->ExceptionCheck()) {
        LOGE("growOutputBuffer() failed");
        env->ExceptionDescribe();
        return nullptr;
    }
    return static_cast<uint8_t *>(env->GetDirectBufferAddress(newOutputData));
}

AVCodecContext *createContext(JNIEnv *env, AVCodec *codec, jbyteArray extraData,
                              jboolean outputFloat, jint rawSampleRate,
                              jint rawChannelCount, jint bitRate, jint blockAlign,
                              jint codecTag, jint bitsPerCodedSample) {
    AVCodecContext *context = avcodec_alloc_context3(codec);
    if (!context) {
        LOGE("Failed to allocate context.");
        return nullptr;
    }
    context->request_sample_fmt =
            outputFloat ? OUTPUT_FORMAT_PCM_FLOAT : OUTPUT_FORMAT_PCM_16BIT;
    if (extraData) {
        jsize size = env->GetArrayLength(extraData);
        context->extradata_size = size;
        context->extradata =
                (uint8_t *) av_mallocz(size + AV_INPUT_BUFFER_PADDING_SIZE);
        if (!context->extradata) {
            LOGE("Failed to allocate extra data.");
            releaseContext(context);
            return nullptr;
        }
        env->GetByteArrayRegion(extraData, 0, size, (jbyte *) context->extradata);
    }
    if (rawSampleRate > 0) context->sample_rate = rawSampleRate;
    if (rawChannelCount > 0) {
        av_channel_layout_default(&context->ch_layout, rawChannelCount);
    }
    if (bitRate > 0) context->bit_rate = bitRate;
    if (blockAlign > 0) context->block_align = blockAlign;
    if (codecTag != 0) context->codec_tag = static_cast<unsigned int>(codecTag);
    if (bitsPerCodedSample > 0) context->bits_per_coded_sample = bitsPerCodedSample;
    context->err_recognition = AV_EF_IGNORE_ERR;
    int result = avcodec_open2(context, codec, nullptr);
    if (result < 0) {
        logError("avcodec_open2", result);
        releaseContext(context);
        return nullptr;
    }
    return context;
}

int decodePacket(AVCodecContext *context, AVPacket *packet,
                 uint8_t *outputBuffer, int outputSize, GrowOutputBufferCallback growBuffer) {
    int result = 0;
    // Queue input data.
    result = avcodec_send_packet(context, packet);
    if (result) {
        logError("avcodec_send_packet", result);
        return transformError(result);
    }

    // Dequeue output data until it runs out.
    int outSize = 0;
    uint8_t *baseOutputBuffer = outputBuffer;
    while (true) {
        AVFrame *frame = av_frame_alloc();
        if (!frame) {
            LOGE("Failed to allocate output frame.");
            return AUDIO_DECODER_ERROR_INVALID_DATA;
        }
        result = avcodec_receive_frame(context, frame);
        if (result) {
            av_frame_free(&frame);
            if (result == AVERROR(EAGAIN)) {
                break;
            }
            logError("avcodec_receive_frame", result);
            return transformError(result);
        }

        // Resample output, preserving compatibility with context->opaque == SwrContext*.
        AVSampleFormat sampleFormat = frame->format != AV_SAMPLE_FMT_NONE
                ? static_cast<AVSampleFormat>(frame->format)
                : context->sample_fmt;
        int rawChannels = frame->ch_layout.nb_channels > 0
                ? frame->ch_layout.nb_channels
                : context->ch_layout.nb_channels;
        if (rawChannels <= 0) rawChannels = 2;

        AVChannelLayout inLayout{};
        const AVChannelLayout &srcLayout = frame->ch_layout.nb_channels > 0
                ? frame->ch_layout
                : context->ch_layout;
        if (srcLayout.nb_channels > 0 && srcLayout.order != AV_CHANNEL_ORDER_UNSPEC) {
            av_channel_layout_copy(&inLayout, &srcLayout);
        } else {
            av_channel_layout_default(&inLayout, rawChannels);
        }

        int inSampleRate = frame->sample_rate > 0 ? frame->sample_rate : context->sample_rate;
        if (inSampleRate <= 0) inSampleRate = 48000;
        int outChannelCount = normalizedOutChannels(inLayout.nb_channels);
        int outSampleRate = normalizedOutSampleRate(inSampleRate);
        AVChannelLayout outLayout{};
        if (outChannelCount == inLayout.nb_channels) {
            av_channel_layout_copy(&outLayout, &inLayout);
        } else {
            av_channel_layout_default(&outLayout, outChannelCount);
        }

        auto *resampleContext = static_cast<SwrContext *>(context->opaque);
        if (!swrMatches(resampleContext, inLayout, inSampleRate, sampleFormat,
                        outLayout, outSampleRate, context->request_sample_fmt)) {
            if (resampleContext) {
                swr_free(&resampleContext);
                context->opaque = nullptr;
            }
            result = swr_alloc_set_opts2(
                    &resampleContext,
                    &outLayout, context->request_sample_fmt, outSampleRate,
                    &inLayout, sampleFormat, inSampleRate,
                    0, nullptr);
            if (result < 0 || !resampleContext) {
                if (resampleContext) swr_free(&resampleContext);
                av_channel_layout_uninit(&inLayout);
                av_channel_layout_uninit(&outLayout);
                av_frame_free(&frame);
                return AUDIO_DECODER_ERROR_OTHER;
            }
            result = swr_init(resampleContext);
            if (result < 0) {
                logError("swr_init", result);
                swr_free(&resampleContext);
                av_channel_layout_uninit(&inLayout);
                av_channel_layout_uninit(&outLayout);
                av_frame_free(&frame);
                return transformError(result);
            }
            context->opaque = resampleContext;
        }
        av_channel_layout_uninit(&inLayout);
        av_channel_layout_uninit(&outLayout);

        int outSampleSize = av_get_bytes_per_sample(context->request_sample_fmt);
        int outSamples = std::max(1, swr_get_out_samples(resampleContext, frame->nb_samples));
        int bufferOutSize = outSampleSize * outChannelCount * outSamples;
        if (outSize + bufferOutSize > outputSize) {
            LOGD(
                    "Output buffer size (%d) too small for output data (%d), "
                    "reallocating buffer.",
                    outputSize, outSize + bufferOutSize);
            outputSize = std::max(outputSize * 2, outSize + bufferOutSize);
            baseOutputBuffer = growBuffer(outputSize);
            if (!baseOutputBuffer) {
                LOGE("Failed to reallocate output buffer.");
                av_frame_free(&frame);
                return AUDIO_DECODER_ERROR_OTHER;
            }
            outputBuffer = baseOutputBuffer + outSize;
        }
        uint8_t *outPtr = outputBuffer;
        result = swr_convert(resampleContext, &outPtr, outSamples,
                             const_cast<const uint8_t **>(frame->extended_data), frame->nb_samples);
        av_frame_free(&frame);
        if (result < 0) {
            logError("swr_convert", result);
            return AUDIO_DECODER_ERROR_INVALID_DATA;
        }
        if (inSampleRate == outSampleRate) {
            int available = swr_get_out_samples(resampleContext, 0);
            if (available != 0) {
                LOGE("Expected no samples remaining after resampling, but found %d.",
                     available);
                return AUDIO_DECODER_ERROR_INVALID_DATA;
            }
        }
        int writtenBytes = result * outChannelCount * outSampleSize;
        outputBuffer += writtenBytes;
        outSize += writtenBytes;
    }
    return outSize;
}

int transformError(int errorNumber) {
    return errorNumber == AVERROR_INVALIDDATA ? AUDIO_DECODER_ERROR_INVALID_DATA
                                              : AUDIO_DECODER_ERROR_OTHER;
}

extern "C"
JNIEXPORT jlong JNICALL
Java_io_github_anilbeesetti_nextlib_media3ext_ffdecoder_FfmpegAudioDecoder_ffmpegInitialize(JNIEnv *env,
                                                                        jobject thiz,
                                                                        jstring codec_name,
                                                                        jbyteArray extra_data,
                                                                        jboolean output_float,
                                                                        jint raw_sample_rate,
                                                                        jint raw_channel_count,
                                                                        jint bit_rate,
                                                                        jint block_align,
                                                                        jint codec_tag,
                                                                        jint bits_per_coded_sample) {
    AVCodec *codec = getCodecByName(env, codec_name);
    if (!codec) {
        LOGE("Codec not found.");
        return 0L;
    }
    jclass clazz = env->FindClass("io/github/anilbeesetti/nextlib/media3ext/ffdecoder/FfmpegAudioDecoder");
    growOutputBufferMethod = env->GetMethodID(clazz, "growOutputBuffer","(Landroidx/media3/decoder/SimpleDecoderOutputBuffer;I)Ljava/nio/ByteBuffer;");
    return (jlong) createContext(env, codec, extra_data, output_float, raw_sample_rate,
                                 raw_channel_count, bit_rate, block_align,
                                 codec_tag, bits_per_coded_sample);
}

extern "C"
JNIEXPORT jint JNICALL
Java_io_github_anilbeesetti_nextlib_media3ext_ffdecoder_FfmpegAudioDecoder_ffmpegDecode(JNIEnv *env,
                                                                    jobject thiz,
                                                                    jlong context,
                                                                    jobject input_data,
                                                                    jint input_size,
                                                                    jobject decoderOutputBuffer,
                                                                    jobject output_data,
                                                                    jint output_size) {
    if (!context) {
        LOGE("Context must be non-NULL.");
        return -1;
    }
    if (!input_data || !decoderOutputBuffer || !output_data) {
        LOGE("Input and output buffers must be non-NULL.");
        return -1;
    }
    if (input_size < 0) {
        LOGE("Invalid input buffer size: %d.", input_size);
        return -1;
    }
    if (output_size < 0) {
        LOGE("Invalid output buffer length: %d", output_size);
        return -1;
    }
    auto *inputBuffer = (uint8_t *) env->GetDirectBufferAddress(input_data);
    auto *outputBuffer = (uint8_t *) env->GetDirectBufferAddress(output_data);
    AVPacket *packet;
    packet = av_packet_alloc();

    if (packet == nullptr) {
        LOGE("audio_decoder_decode_frame: av_packet_alloc failed");
        return -1;
    }

    packet->data = inputBuffer;
    packet->size = input_size;
    int decodedPacket = decodePacket((AVCodecContext *) context, packet, outputBuffer,
                                     output_size, GrowOutputBufferCallback{env, thiz, decoderOutputBuffer});
    av_packet_free(&packet);
    return decodedPacket;
}

extern "C"
JNIEXPORT jint JNICALL
Java_io_github_anilbeesetti_nextlib_media3ext_ffdecoder_FfmpegAudioDecoder_ffmpegGetChannelCount(
        JNIEnv *env, jobject thiz, jlong context) {
    if (!context) {
        LOGE("Context must be non-NULL.");
        return -1;
    }
    return normalizedOutChannels(((AVCodecContext *) context)->ch_layout.nb_channels);
}

extern "C"
JNIEXPORT jint JNICALL
Java_io_github_anilbeesetti_nextlib_media3ext_ffdecoder_FfmpegAudioDecoder_ffmpegGetSampleRate(JNIEnv *env,
                                                                           jobject thiz,
                                                                           jlong context) {
    if (!context) {
        LOGE("Context must be non-NULL.");
        return -1;
    }
    return normalizedOutSampleRate(((AVCodecContext *) context)->sample_rate);
}

extern "C"
JNIEXPORT jlong JNICALL
Java_io_github_anilbeesetti_nextlib_media3ext_ffdecoder_FfmpegAudioDecoder_ffmpegReset(JNIEnv *env,
                                                                   jobject thiz,
                                                                   jlong jContext,
                                                                   jbyteArray extra_data) {
    auto *context = (AVCodecContext *) jContext;
    if (!context) {
        LOGE("Tried to reset without a context.");
        return 0L;
    }

    if (context->opaque) {
        auto *swr = static_cast<SwrContext *>(context->opaque);
        swr_free(&swr);
        context->opaque = nullptr;
    }

    AVCodecID codecId = context->codec_id;
    if (codecId == AV_CODEC_ID_TRUEHD) {
        // Release and recreate the context if the codec is TrueHD.
        // TODO: Figure out why flushing doesn't work for this codec.
        auto outputFloat =
                (jboolean) (context->request_sample_fmt == OUTPUT_FORMAT_PCM_FLOAT);
        const jint savedSampleRate = context->sample_rate > 0 ? context->sample_rate : -1;
        const jint savedChannels = context->ch_layout.nb_channels > 0 ? context->ch_layout.nb_channels : -1;
        const jint savedBitRate = context->bit_rate > 0 && context->bit_rate <= INT32_MAX ? static_cast<jint>(context->bit_rate) : -1;
        const jint savedBlockAlign = context->block_align;
        const jint savedCodecTag = static_cast<jint>(context->codec_tag);
        const jint savedBitsPerSample = context->bits_per_coded_sample;
        releaseContext(context);
        auto *codec = const_cast<AVCodec *>(avcodec_find_decoder(codecId));
        if (!codec) {
            LOGE("Unexpected error finding codec %d.", codecId);
            return 0L;
        }
        return (jlong) createContext(env, codec, extra_data, outputFloat,
                savedSampleRate, savedChannels, savedBitRate, savedBlockAlign,
                savedCodecTag, savedBitsPerSample);
    }

    avcodec_flush_buffers(context);
    return (jlong) context;
}

extern "C"
JNIEXPORT void JNICALL
Java_io_github_anilbeesetti_nextlib_media3ext_ffdecoder_FfmpegAudioDecoder_ffmpegRelease(JNIEnv *env,
                                                                     jobject thiz,
                                                                     jlong context) {
    if (context) {
        releaseContext((AVCodecContext *) context);
    }
}