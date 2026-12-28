#pragma once

#include <atomic>
#include <memory>
#include <mutex>
#include <string>
#include <oboe/Oboe.h>
#include "SpscRingBuffer.h"

namespace antu {

struct OboeStreamInfo {
    bool ok = false;
    int32_t sampleRate = 0;
    int32_t bufferCapacityFrames = 0;
    int32_t framesPerBurst = 0;
    int32_t channelCount = 2;
    std::string audioApi;      // "AAudio" or "OpenSLES"
    std::string sharingMode;   // "Exclusive" or "Shared"
    std::string formatLabel;   // "PCM 32-bit Float" or "PCM 16-bit Int"
    std::string errorMessage;
};

class OboeEngine : public oboe::AudioStreamDataCallback,
                   public oboe::AudioStreamErrorCallback {
public:
    OboeEngine();
    ~OboeEngine() override;

    OboeStreamInfo openStream(int32_t sampleRateHz,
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
    OboeStreamInfo getStreamInfo() const;

    // oboe::AudioStreamDataCallback
    oboe::DataCallbackResult onAudioReady(oboe::AudioStream* audioStream,
                                          void* audioData,
                                          int32_t numFrames) override;

    // oboe::AudioStreamErrorCallback
    void onErrorAfterClose(oboe::AudioStream* audioStream, oboe::Result error) override;

    static std::string probeCapabilities();

private:
    OboeStreamInfo openLocked(int32_t sampleRateHz,
                              int32_t deviceId,
                              bool lowLatency,
                              bool requestFloat);
    void closeLocked();

    mutable std::mutex mLock;
    std::shared_ptr<oboe::AudioStream> mStream;
    SpscRingBuffer mRingBuffer{16384};

    std::atomic<float> mVolume{1.0f};
    std::atomic<bool> mIsPlaying{false};
    std::atomic<bool> mAbortWrite{false};
    std::atomic<bool> mClearPending{false};
    std::atomic<bool> mReleased{false};
    std::atomic<int32_t> mSoftUnderruns{0};
    std::atomic<int64_t> mFramesServed{0};
    std::atomic<bool> mStreamIsFloat{true};

    // Saved config for disconnect recovery
    int32_t mLastSampleRate = 48000;
    int32_t mLastDeviceId = oboe::kUnspecified;
    bool mLastLowLatency = false;
    bool mLastRequestFloat = true;

    OboeStreamInfo mLastInfo;
    static constexpr size_t kTempFrames = 4096;
    float mCallbackScratch[kTempFrames * 2]{};
};

} // namespace antu
