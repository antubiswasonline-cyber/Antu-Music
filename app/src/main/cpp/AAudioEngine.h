#pragma once

#include <atomic>
#include <cstdint>
#include <mutex>
#include <string>
#include <aaudio/AAudio.h>
#include "SpscRingBuffer.h"

namespace antu {

struct AAudioStreamInfo {
    bool ok = false;
    int32_t sampleRate = 0;
    int32_t bufferSizeFrames = 0;
    int32_t framesPerBurst = 0;
    int32_t channelCount = 2;
    std::string sharingMode;  // "Exclusive" or "Shared"
    std::string formatLabel;  // "PCM 32-bit Float" or "PCM 16-bit Int"
    std::string errorMessage;
};

/**
 * Standalone Android AAudio NDK engine using dynamic dlopen("libaaudio.so") + dlsym.
 * Keeping no DT_NEEDED dependency on libaaudio.so guarantees safe loading on minSdk 24–25
 * while delivering genuine direct AAudio Exclusive/Low-Latency streams on Android 8.0 (API 26+).
 */
class AAudioEngine {
public:
    AAudioEngine();
    ~AAudioEngine();

    static std::string probeCapabilities();

    AAudioStreamInfo openStream(int32_t sampleRateHz,
                                int32_t deviceId,
                                bool lowLatency,
                                bool requestFloat);

    void play();
    void pause();
    void stop();
    void flush();
    void release();

    void setVolume(float volume);
    void setPreferredDevice(int32_t deviceId);

    int32_t writeStereoFloat(const float* samples, int32_t frameCount);
    int32_t getUnderrunCount() const;
    int64_t getPlaybackHeadFrames() const;
    int32_t getQueuedFrames() const noexcept;
    AAudioStreamInfo getStreamInfo() const;

    aaudio_data_callback_result_t onData(AAudioStream* stream, void* audioData, int32_t numFrames);
    void onError(AAudioStream* stream, aaudio_result_t error);

private:
    AAudioStreamInfo openLocked(int32_t sampleRateHz,
                                int32_t deviceId,
                                bool lowLatency,
                                bool requestFloat);
    void closeLocked();

    mutable std::mutex mLock;
    AAudioStream* mStream = nullptr;
    SpscRingBuffer mRingBuffer{16384};

    std::atomic<float> mVolume{1.0f};
    std::atomic<bool> mIsPlaying{false};
    std::atomic<bool> mAbortWrite{false};
    std::atomic<bool> mClearPending{false};
    std::atomic<bool> mDisconnected{false};
    std::atomic<int32_t> mSoftUnderruns{0};
    std::atomic<int64_t> mFramesServed{0};
    std::atomic<bool> mStreamIsFloat{true};

    int32_t mLastSampleRate = 48000;
    int32_t mLastDeviceId = AAUDIO_UNSPECIFIED;
    bool mLastLowLatency = true;
    bool mLastRequestFloat = true;

    AAudioStreamInfo mLastInfo;
    static constexpr size_t kTempFrames = 4096;
    float mCallbackScratch[kTempFrames * 2]{};
};

} // namespace antu
