// Exercise FFmpeg extractor helper behavior (whitelist, MIME mapping, PCM normalization, TrueHD clock).
#include "../../main/cpp/ffextractor.cpp"
#include <cassert>
#include <cstdio>
#include <cstring>
#include <string>
#include <vector>

static bool whitelistContains(const char *token) {
    std::string list = std::string(",") + kFormatWhitelist + ",";
    std::string needle = std::string(",") + token + ",";
    return list.find(needle) != std::string::npos;
}

int main() {
    // 1. Format whitelist allows containers and blocks playlists, network, and raw/synthetic demuxers.
    for (const char *allowed : {"matroska", "webm", "mov", "mp4", "avi", "mpeg", "mpegps", "mpegts", "rm", "flv", "asf", "ogg", "flac", "wav", "ape", "caf", "mxf", "webvtt"}) {
        assert(whitelistContains(allowed));
    }
    for (const char *blocked : {"hls", "dash", "rtsp", "rtp", "sdp", "concat", "concatf", "lavfi", "rawvideo", "s16le", "f32le", "image2"}) {
        assert(!whitelistContains(blocked));
    }

    // 2. WEBVTT resolves to text/vtt.
    {
        AVCodecParameters params{};
        params.codec_type = AVMEDIA_TYPE_SUBTITLE;
        params.codec_id = AV_CODEC_ID_WEBVTT;
        char buf[128]{};
        const char *resolved = resolveTrackMime(&params, buf, sizeof(buf));
        assert(resolved != nullptr && std::strcmp(resolved, "text/vtt") == 0);
    }

    // 3. Normal PCM keeps audio/raw; extreme PCM (>8ch, >192kHz, <4kHz) triggers normalization.
    {
        AVCodecParameters normalPcm{};
        normalPcm.codec_type = AVMEDIA_TYPE_AUDIO;
        normalPcm.codec_id = AV_CODEC_ID_PCM_S16LE;
        normalPcm.ch_layout.nb_channels = 2;
        normalPcm.sample_rate = 48000;
        assert(!needsFfmpegAudioNormalization(&normalPcm));
        char buf[128]{};
        assert(std::strcmp(resolveTrackMime(&normalPcm, buf, sizeof(buf)), "audio/raw") == 0);

        AVCodecParameters highChanPcm = normalPcm;
        highChanPcm.ch_layout.nb_channels = 10;
        assert(needsFfmpegAudioNormalization(&highChanPcm));

        AVCodecParameters highRatePcm = normalPcm;
        highRatePcm.sample_rate = 384000;
        assert(needsFfmpegAudioNormalization(&highRatePcm));

        AVCodecParameters lowRatePcm = normalPcm;
        lowRatePcm.sample_rate = 2000;
        assert(needsFfmpegAudioNormalization(&lowRatePcm));
    }

    // 4. Big-endian and signed 8-bit PCM normalization converts in place.
    {
        uint8_t s16be[] = {0x12, 0x34, 0xAB, 0xCD};
        AVPacket pkt{};
        pkt.data = s16be;
        pkt.size = sizeof(s16be);
        AVCodecParameters params{};
        params.codec_id = AV_CODEC_ID_PCM_S16BE;
        params.ch_layout.nb_channels = 2;
        assert(normalizePcmPacket(&pkt, &params) == 0);
        assert(s16be[0] == 0x34 && s16be[1] == 0x12 && s16be[2] == 0xCD && s16be[3] == 0xAB);

        uint8_t s8[] = {0x00, 0x80};
        pkt.data = s8;
        pkt.size = sizeof(s8);
        params.codec_id = AV_CODEC_ID_PCM_S8;
        assert(normalizePcmPacket(&pkt, &params) == 0);
        assert(s8[0] == 0x80 && s8[1] == 0x00);

        pkt.size = 3; // 3 bytes % 2 channels != 0 -> AVERROR_INVALIDDATA
        assert(normalizePcmPacket(&pkt, &params) == AVERROR_INVALIDDATA);
    }

    // 5. Fallback decoder-name MIME routing maps arbitrary decoders, extreme PCM, and drops unknown codecs.
    {
        AVCodecParameters mp2{};
        mp2.codec_type = AVMEDIA_TYPE_AUDIO;
        mp2.codec_id = AV_CODEC_ID_MP2;
        char buf[128]{};
        assert(std::strcmp(resolveTrackMime(&mp2, buf, sizeof(buf)), "audio/mpeg-L2") == 0);

        AVCodecParameters cook{};
        cook.codec_type = AVMEDIA_TYPE_AUDIO;
        cook.codec_id = AV_CODEC_ID_COOK;
        assert(std::strcmp(resolveTrackMime(&cook, buf, sizeof(buf)), "audio/x-ffmpeg-cook") == 0);

        AVCodecParameters extremePcm{};
        extremePcm.codec_type = AVMEDIA_TYPE_AUDIO;
        extremePcm.codec_id = AV_CODEC_ID_PCM_S16LE;
        extremePcm.ch_layout.nb_channels = 10;
        extremePcm.sample_rate = 48000;
        assert(std::strcmp(resolveTrackMime(&extremePcm, buf, sizeof(buf)), "audio/x-ffmpeg-pcm_s16le") == 0);

        AVCodecParameters vc1{};
        vc1.codec_type = AVMEDIA_TYPE_VIDEO;
        vc1.codec_id = AV_CODEC_ID_VC1;
        assert(std::strcmp(resolveTrackMime(&vc1, buf, sizeof(buf)), "video/x-ffmpeg-vc1") == 0);

        AVCodecParameters unknown{};
        unknown.codec_type = AVMEDIA_TYPE_VIDEO;
        unknown.codec_id = AV_CODEC_ID_NONE;
        assert(resolveTrackMime(&unknown, buf, sizeof(buf)) == nullptr);
    }

    // 5. TrueHdClock interpolates timestamps monotonically across access units.
    {
        TrueHdClock clock;
        int64_t t0 = clock.timestamp(1000, AVRational{1, 1000}, 48000);
        int64_t t1 = clock.timestamp(AV_NOPTS_VALUE, AVRational{1, 1000}, 48000);
        int64_t t2 = clock.timestamp(AV_NOPTS_VALUE, AVRational{1, 1000}, 48000);
        assert(t0 == 1000000);
        assert(t1 > t0 && t2 > t1);
    }

    // 6. Stream dispositions map cleanly to Media3 C.ROLE_FLAG_* bits.
    {
        assert(mapDispositionToRoleFlags(0) == 0);
        assert(mapDispositionToRoleFlags(AV_DISPOSITION_DEFAULT | AV_DISPOSITION_FORCED) == 0);
        assert(mapDispositionToRoleFlags(AV_DISPOSITION_COMMENT) == (1 << 3));
        assert(mapDispositionToRoleFlags(AV_DISPOSITION_DUB) == (1 << 4));
        assert(mapDispositionToRoleFlags(AV_DISPOSITION_CAPTIONS) == (1 << 6));
        assert(mapDispositionToRoleFlags(AV_DISPOSITION_VISUAL_IMPAIRED) == (1 << 9));
        assert(mapDispositionToRoleFlags(AV_DISPOSITION_HEARING_IMPAIRED) == (1 << 10));
        assert(mapDispositionToRoleFlags(AV_DISPOSITION_DESCRIPTIONS) == (1 << 12));
        const int combined = AV_DISPOSITION_HEARING_IMPAIRED | AV_DISPOSITION_COMMENT | AV_DISPOSITION_CAPTIONS;
        assert(mapDispositionToRoleFlags(combined) == ((1 << 10) | (1 << 3) | (1 << 6)));
    }

    puts("PASS: ffextractor helper checks succeeded");
    return 0;
}
