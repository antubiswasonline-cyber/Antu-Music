#pragma once

#include <cstdint>
#include <string>

namespace antu {

enum class FfmpegOutputFormat : int32_t {
    PCM_S16 = 0,
    PCM_S24_PACKED = 1,
    PCM_S32 = 2,
    PCM_FLOAT32 = 3
};

struct FfmpegStreamInfo {
    bool ok = false;
    int32_t sampleRateHz = 0;
    int32_t channels = 2;
    int32_t sourceBitDepth = 16;
    int64_t durationMs = 0;
    std::string codecName;
    std::string errorMessage;
};

/**
 * Phase 4: Native C++ FFmpeg audio decoding & libswresample resampling pipeline.
 * Supports PCM 16-bit, 24-bit packed, 32-bit integer, and 32-bit IEEE Float stereo output.
 *
 * Compiles with full FFmpeg linkage when prebuilt LGPL `.so` libraries and headers are placed in:
 *   app/src/main/jniLibs/<abi>/{libavcodec,libavformat,libavutil,libswresample}.so
 *   app/src/main/cpp/include/{libavcodec,libavformat,libavutil,libswresample}/
 * Otherwise compiles safely with ANTU_HAS_FFMPEG=0 and reports NOT_INSTALLED honestly.
 */
class FFmpegDecoder {
public:
    FFmpegDecoder();
    ~FFmpegDecoder();

    static bool isLinked();
    static std::string probeInfo();

    FfmpegStreamInfo open(const std::string& pathOrUrl,
                          int32_t targetSampleRateHz,
                          FfmpegOutputFormat outputFormat);

    /**
     * Decodes & resamples up to [maxFrames] stereo frames into interleaved Float32 [-1, 1].
     * Returns number of frames decoded, 0 for retry, or -1 for EOF / error.
     */
    int32_t decodeToStereoFloat(float* outStereoFloat, int32_t maxFrames);

    /**
     * Decodes & resamples up to [maxFrames] stereo frames into raw PCM bytes
     * formatted according to [outputFormat] (S16, S24 packed LE, S32 LE, or Float32 LE).
     */
    int32_t decodeToPcmBytes(uint8_t* outBytes, int32_t maxFrames);

    bool seekToMs(int64_t targetMs);
    void close();

private:
    FfmpegOutputFormat mOutputFormat = FfmpegOutputFormat::PCM_FLOAT32;
    int32_t mTargetSampleRate = 48000;
    int32_t mAudioStreamIndex = -1;

#if defined(ANTU_HAS_FFMPEG) && ANTU_HAS_FFMPEG
    void* mFormatCtx = nullptr;   // AVFormatContext*
    void* mCodecCtx = nullptr;    // AVCodecContext*
    void* mSwrCtx = nullptr;      // SwrContext*
    void* mFrame = nullptr;       // AVFrame*
    void* mPacket = nullptr;      // AVPacket*
    bool mSentEofFlush = false;
    bool mDrainedSwr = false;
#endif
};

} // namespace antu
