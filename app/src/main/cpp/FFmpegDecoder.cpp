#include "FFmpegDecoder.h"

#include <android/log.h>
#include <algorithm>
#include <cstring>
#include <vector>

#define LOG_TAG "AntuFFmpeg"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

#if defined(ANTU_HAS_FFMPEG) && ANTU_HAS_FFMPEG
extern "C" {
#include <libavcodec/avcodec.h>
#include <libavformat/avformat.h>
#include <libavutil/avutil.h>
#include <libavutil/channel_layout.h>
#include <libavutil/opt.h>
#include <libavutil/samplefmt.h>
#include <libswresample/swresample.h>
}
#endif

namespace antu {

FFmpegDecoder::FFmpegDecoder() = default;

FFmpegDecoder::~FFmpegDecoder() {
    close();
}

bool FFmpegDecoder::isLinked() {
#if defined(ANTU_HAS_FFMPEG) && ANTU_HAS_FFMPEG
    return true;
#else
    return false;
#endif
}

std::string FFmpegDecoder::probeInfo() {
#if defined(ANTU_HAS_FFMPEG) && ANTU_HAS_FFMPEG
    return std::string("OK|FFmpeg LGPL linked · avcodec ") +
           av_version_info() +
           " · libavformat=" + std::to_string(avformat_version()) +
           " · libswresample=" + std::to_string(swresample_version());
#else
    return "NOT_INSTALLED|Drop LGPL libavcodec.so, libavformat.so, libavutil.so, libswresample.so into app/src/main/jniLibs/<abi>/ and headers into app/src/main/cpp/include/";
#endif
}

FfmpegStreamInfo FFmpegDecoder::open(const std::string& pathOrUrl,
                                     int32_t targetSampleRateHz,
                                     FfmpegOutputFormat outputFormat) {
    close();
    FfmpegStreamInfo info;
    mOutputFormat = outputFormat;

#if defined(ANTU_HAS_FFMPEG) && ANTU_HAS_FFMPEG
    AVFormatContext* fmtCtx = nullptr;
    int ret = avformat_open_input(&fmtCtx, pathOrUrl.c_str(), nullptr, nullptr);
    if (ret < 0 || !fmtCtx) {
        char errBuf[256]{};
        av_strerror(ret, errBuf, sizeof(errBuf));
        info.errorMessage = std::string("avformat_open_input failed: ") + errBuf;
        return info;
    }

    if (avformat_find_stream_info(fmtCtx, nullptr) < 0) {
        avformat_close_input(&fmtCtx);
        info.errorMessage = "avformat_find_stream_info failed";
        return info;
    }

    const AVCodec* decoder = nullptr;
    int streamIdx = av_find_best_stream(fmtCtx, AVMEDIA_TYPE_AUDIO, -1, -1, &decoder, 0);
    if (streamIdx < 0 || !decoder) {
        avformat_close_input(&fmtCtx);
        info.errorMessage = "No decodable audio stream found";
        return info;
    }

    AVCodecContext* codecCtx = avcodec_alloc_context3(decoder);
    if (!codecCtx) {
        avformat_close_input(&fmtCtx);
        info.errorMessage = "avcodec_alloc_context3 failed";
        return info;
    }

    if (avcodec_parameters_to_context(codecCtx, fmtCtx->streams[streamIdx]->codecpar) < 0 ||
        avcodec_open2(codecCtx, decoder, nullptr) < 0) {
        avcodec_free_context(&codecCtx);
        avformat_close_input(&fmtCtx);
        info.errorMessage = "Failed to open FFmpeg audio decoder";
        return info;
    }

    const int32_t inRate = (codecCtx->sample_rate > 0) ? codecCtx->sample_rate : 48000;
    const int32_t outRate = (targetSampleRateHz > 0) ? targetSampleRateHz : inRate;
    mTargetSampleRate = std::max(8000, std::min(384000, outRate));

    SwrContext* swrCtx = nullptr;
#if LIBAVUTIL_VERSION_MAJOR >= 58
    AVChannelLayout outLayout = AV_CHANNEL_LAYOUT_STEREO;
    AVChannelLayout inLayout{};
    if (codecCtx->ch_layout.nb_channels > 0) {
        av_channel_layout_copy(&inLayout, &codecCtx->ch_layout);
    } else {
        av_channel_layout_default(&inLayout, 2);
    }
    ret = swr_alloc_set_opts2(
        &swrCtx,
        &outLayout,
        AV_SAMPLE_FMT_FLT,
        mTargetSampleRate,
        &inLayout,
        codecCtx->sample_fmt,
        inRate,
        0,
        nullptr
    );
    av_channel_layout_uninit(&inLayout);
#else
    const int64_t inChLayout = codecCtx->channel_layout
        ? static_cast<int64_t>(codecCtx->channel_layout)
        : av_get_default_channel_layout(std::max(1, codecCtx->channels));
    swrCtx = swr_alloc_set_opts(
        nullptr,
        AV_CH_LAYOUT_STEREO,
        AV_SAMPLE_FMT_FLT,
        mTargetSampleRate,
        inChLayout,
        codecCtx->sample_fmt,
        inRate,
        0,
        nullptr
    );
    ret = swrCtx ? 0 : -1;
#endif

    if (ret < 0 || !swrCtx || swr_init(swrCtx) < 0) {
        if (swrCtx) swr_free(&swrCtx);
        avcodec_free_context(&codecCtx);
        avformat_close_input(&fmtCtx);
        info.errorMessage = "Failed to initialize libswresample";
        return info;
    }

    mFormatCtx = fmtCtx;
    mCodecCtx = codecCtx;
    mSwrCtx = swrCtx;
    mFrame = av_frame_alloc();
    mPacket = av_packet_alloc();
    mAudioStreamIndex = streamIdx;
    mSentEofFlush = false;
    mDrainedSwr = false;

    info.ok = true;
    info.sampleRateHz = mTargetSampleRate;
#if LIBAVUTIL_VERSION_MAJOR >= 58
    info.channels = codecCtx->ch_layout.nb_channels > 0 ? codecCtx->ch_layout.nb_channels : 2;
#else
    info.channels = std::max(1, codecCtx->channels);
#endif
    int32_t bitDepth = codecCtx->bits_per_raw_sample;
    if (bitDepth <= 0) bitDepth = codecCtx->bits_per_coded_sample;
    if (bitDepth <= 0) bitDepth = av_get_bytes_per_sample(codecCtx->sample_fmt) * 8;
    info.sourceBitDepth = (bitDepth > 0) ? bitDepth : 16;
    info.durationMs = (fmtCtx->duration > 0) ? (fmtCtx->duration / (AV_TIME_BASE / 1000)) : 0;
    info.codecName = decoder->name ? decoder->name : "ffmpeg";
    LOGI("Opened FFmpeg audio stream: codec=%s sr=%d depth=%d dur=%lldms",
         info.codecName.c_str(), info.sampleRateHz, info.sourceBitDepth,
         static_cast<long long>(info.durationMs));
    return info;
#else
    (void)pathOrUrl;
    (void)targetSampleRateHz;
    info.ok = false;
    info.errorMessage = "FFmpeg native libraries are not linked in this build (ANTU_HAS_FFMPEG=0)";
    return info;
#endif
}

int32_t FFmpegDecoder::decodeToStereoFloat(float* outStereoFloat, int32_t maxFrames) {
#if defined(ANTU_HAS_FFMPEG) && ANTU_HAS_FFMPEG
    if (!outStereoFloat || maxFrames <= 0 || !mFormatCtx || !mCodecCtx || !mSwrCtx || !mFrame || !mPacket) {
        return -1;
    }
    auto* fmtCtx = static_cast<AVFormatContext*>(mFormatCtx);
    auto* codecCtx = static_cast<AVCodecContext*>(mCodecCtx);
    auto* swrCtx = static_cast<SwrContext*>(mSwrCtx);
    auto* frame = static_cast<AVFrame*>(mFrame);
    auto* pkt = static_cast<AVPacket*>(mPacket);

    int32_t produced = 0;
    while (produced < maxFrames) {
        int ret = avcodec_receive_frame(codecCtx, frame);
        if (ret == 0) {
            uint8_t* outPlanes[1] = { reinterpret_cast<uint8_t*>(outStereoFloat + produced * 2) };
            int outSamples = swr_convert(
                swrCtx,
                outPlanes,
                maxFrames - produced,
                const_cast<const uint8_t**>(frame->extended_data),
                frame->nb_samples
            );
            if (outSamples > 0) {
                produced += outSamples;
            }
            continue;
        }
        if (ret == AVERROR_EOF) {
            if (!mDrainedSwr && produced < maxFrames) {
                uint8_t* outPlanes[1] = { reinterpret_cast<uint8_t*>(outStereoFloat + produced * 2) };
                int flushed = swr_convert(swrCtx, outPlanes, maxFrames - produced, nullptr, 0);
                if (flushed > 0) {
                    produced += flushed;
                    continue;
                }
                mDrainedSwr = true;
            }
            return produced > 0 ? produced : -1;
        }
        if (ret != AVERROR(EAGAIN)) {
            return produced > 0 ? produced : -1;
        }

        // Read next audio packet
        int readRet = av_read_frame(fmtCtx, pkt);
        if (readRet < 0) {
            if (!mSentEofFlush) {
                mSentEofFlush = true;
                int flushRet = avcodec_send_packet(codecCtx, nullptr);
                if (flushRet >= 0 || flushRet == AVERROR(EAGAIN)) {
                    continue;
                }
            }
            if (!mDrainedSwr && produced < maxFrames) {
                uint8_t* outPlanes[1] = { reinterpret_cast<uint8_t*>(outStereoFloat + produced * 2) };
                int flushed = swr_convert(swrCtx, outPlanes, maxFrames - produced, nullptr, 0);
                if (flushed > 0) {
                    produced += flushed;
                    continue;
                }
                mDrainedSwr = true;
            }
            return produced > 0 ? produced : -1;
        }
        if (pkt->stream_index == mAudioStreamIndex) {
            int sendRet = avcodec_send_packet(codecCtx, pkt);
            if (sendRet < 0 && sendRet != AVERROR(EAGAIN) && sendRet != AVERROR_EOF) {
                LOGW("FFmpeg avcodec_send_packet skipped corrupt packet (err=%d)", sendRet);
            }
        }
        av_packet_unref(pkt);
    }
    return produced;
#else
    (void)outStereoFloat;
    (void)maxFrames;
    return -1;
#endif
}

int32_t FFmpegDecoder::decodeToPcmBytes(uint8_t* outBytes, int32_t maxFrames) {
    if (!outBytes || maxFrames <= 0) return -1;
    std::vector<float> tmp(static_cast<size_t>(maxFrames) * 2);
    const int32_t frames = decodeToStereoFloat(tmp.data(), maxFrames);
    if (frames <= 0) return frames;

    const int32_t sampleCount = frames * 2;
    switch (mOutputFormat) {
        case FfmpegOutputFormat::PCM_S16: {
            auto* dst = reinterpret_cast<int16_t*>(outBytes);
            for (int32_t i = 0; i < sampleCount; ++i) {
                const float c = std::max(-1.0f, std::min(1.0f, tmp[i]));
                dst[i] = static_cast<int16_t>(c * 32767.0f);
            }
            break;
        }
        case FfmpegOutputFormat::PCM_S24_PACKED: {
            uint8_t* p = outBytes;
            for (int32_t i = 0; i < sampleCount; ++i) {
                const float c = std::max(-1.0f, std::min(1.0f, tmp[i]));
                const int32_t v = static_cast<int32_t>(c * 8388607.0f);
                *p++ = static_cast<uint8_t>(v & 0xFF);
                *p++ = static_cast<uint8_t>((v >> 8) & 0xFF);
                *p++ = static_cast<uint8_t>((v >> 16) & 0xFF);
            }
            break;
        }
        case FfmpegOutputFormat::PCM_S32: {
            auto* dst = reinterpret_cast<int32_t*>(outBytes);
            for (int32_t i = 0; i < sampleCount; ++i) {
                const double c = std::max(-1.0, std::min(1.0, static_cast<double>(tmp[i])));
                dst[i] = static_cast<int32_t>(c * 2147483647.0);
            }
            break;
        }
        case FfmpegOutputFormat::PCM_FLOAT32:
        default: {
            std::memcpy(outBytes, tmp.data(), static_cast<size_t>(sampleCount) * sizeof(float));
            break;
        }
    }
    return frames;
}

bool FFmpegDecoder::seekToMs(int64_t targetMs) {
#if defined(ANTU_HAS_FFMPEG) && ANTU_HAS_FFMPEG
    if (!mFormatCtx || !mCodecCtx || mAudioStreamIndex < 0) return false;
    auto* fmtCtx = static_cast<AVFormatContext*>(mFormatCtx);
    auto* codecCtx = static_cast<AVCodecContext*>(mCodecCtx);
    AVStream* st = fmtCtx->streams[mAudioStreamIndex];
    const int64_t ts = av_rescale_q(std::max<int64_t>(0, targetMs), AVRational{1, 1000}, st->time_base);
    if (av_seek_frame(fmtCtx, mAudioStreamIndex, ts, AVSEEK_FLAG_BACKWARD) >= 0) {
        avcodec_flush_buffers(codecCtx);
        if (mSwrCtx) {
            swr_init(static_cast<SwrContext*>(mSwrCtx));
        }
        mSentEofFlush = false;
        mDrainedSwr = false;
        return true;
    }
    return false;
#else
    (void)targetMs;
    return false;
#endif
}

void FFmpegDecoder::close() {
#if defined(ANTU_HAS_FFMPEG) && ANTU_HAS_FFMPEG
    if (mPacket) {
        auto* pkt = static_cast<AVPacket*>(mPacket);
        av_packet_free(&pkt);
        mPacket = nullptr;
    }
    if (mFrame) {
        auto* fr = static_cast<AVFrame*>(mFrame);
        av_frame_free(&fr);
        mFrame = nullptr;
    }
    if (mSwrCtx) {
        auto* swr = static_cast<SwrContext*>(mSwrCtx);
        swr_free(&swr);
        mSwrCtx = nullptr;
    }
    if (mCodecCtx) {
        auto* cc = static_cast<AVCodecContext*>(mCodecCtx);
        avcodec_free_context(&cc);
        mCodecCtx = nullptr;
    }
    if (mFormatCtx) {
        auto* fc = static_cast<AVFormatContext*>(mFormatCtx);
        avformat_close_input(&fc);
        mFormatCtx = nullptr;
    }
    mSentEofFlush = false;
    mDrainedSwr = false;
#endif
    mAudioStreamIndex = -1;
}

} // namespace antu
