#include "OboeEngine.h"

#include <android/log.h>
#include <algorithm>
#include <chrono>
#include <cmath>
#include <thread>

#define LOG_TAG "AntuOboe"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace antu {

namespace {
inline int16_t floatToPcm16(float sample) noexcept {
    if (!std::isfinite(sample)) return 0;
    const float clamped = std::max(-1.0f, std::min(1.0f, sample));
    return static_cast<int16_t>(clamped * 32767.0f);
}
} // namespace

OboeEngine::OboeEngine() = default;

OboeEngine::~OboeEngine() {
    release();
}

std::string OboeEngine::probeCapabilities() {
    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
           ->setChannelCount(oboe::ChannelCount::Stereo)
           ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
           ->setSharingMode(oboe::SharingMode::Exclusive)
           ->setFormat(oboe::AudioFormat::Float);

    std::shared_ptr<oboe::AudioStream> testStream;
    oboe::Result result = builder.openStream(testStream);
    if (result != oboe::Result::OK || !testStream) {
        oboe::AudioStreamBuilder fallbackBuilder;
        fallbackBuilder.setDirection(oboe::Direction::Output)
                       ->setChannelCount(oboe::ChannelCount::Stereo)
                       ->setPerformanceMode(oboe::PerformanceMode::None)
                       ->setSharingMode(oboe::SharingMode::Shared)
                       ->setFormat(oboe::AudioFormat::Unspecified);
        result = fallbackBuilder.openStream(testStream);
    }
    if (result != oboe::Result::OK || !testStream) {
        return std::string("ERROR: ") + oboe::convertToText(result);
    }

    const std::string api = (testStream->getAudioApi() == oboe::AudioApi::AAudio) ? "AAudio" : "OpenSLES";
    const std::string sharing = (testStream->getSharingMode() == oboe::SharingMode::Exclusive) ? "Exclusive" : "Shared";
    const std::string fmt = (testStream->getFormat() == oboe::AudioFormat::Float) ? "Float32" : "PCM16";
    const int32_t sr = testStream->getSampleRate();
    const int32_t burst = testStream->getFramesPerBurst();

    testStream->close();
    testStream.reset();

    return "OK|Oboe " + std::string(OBOE_VERSION_TEXT) +
           " · Backend=" + api +
           " · Mode=" + sharing +
           " · " + fmt +
           " · " + std::to_string(sr) + "Hz" +
           " · burst=" + std::to_string(burst) + "f";
}

OboeStreamInfo OboeEngine::openStream(int32_t sampleRateHz,
                                      int32_t deviceId,
                                      bool lowLatency,
                                      bool requestFloat) {
    std::lock_guard<std::mutex> lock(mLock);
    return openLocked(sampleRateHz, deviceId, lowLatency, requestFloat);
}

OboeStreamInfo OboeEngine::openLocked(int32_t sampleRateHz,
                                      int32_t deviceId,
                                      bool lowLatency,
                                      bool requestFloat) {
    closeLocked();

    const int32_t clampedRate = std::max(8000, std::min(384000, sampleRateHz));
    mLastSampleRate = clampedRate;
    mLastDeviceId = (deviceId > 0) ? deviceId : oboe::kUnspecified;
    mLastLowLatency = lowLatency;
    mLastRequestFloat = requestFloat;

    mRingBuffer.resetAll();
    mSoftUnderruns.store(0, std::memory_order_relaxed);
    mFramesServed.store(0, std::memory_order_relaxed);
    mAbortWrite.store(false, std::memory_order_release);
    mClearPending.store(false, std::memory_order_release);
    mReleased.store(false, std::memory_order_release);

    const oboe::AudioFormat targetFmt = requestFloat ? oboe::AudioFormat::Float : oboe::AudioFormat::I16;
    const oboe::PerformanceMode perfMode = lowLatency ? oboe::PerformanceMode::LowLatency : oboe::PerformanceMode::None;

    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
           ->setChannelCount(oboe::ChannelCount::Stereo)
           ->setSampleRate(clampedRate)
           ->setFormat(targetFmt)
           ->setPerformanceMode(perfMode)
           ->setSharingMode(oboe::SharingMode::Exclusive)
           ->setUsage(oboe::Usage::Media)
           ->setContentType(oboe::ContentType::Music)
           ->setDataCallback(this)
           ->setErrorCallback(this);

    if (mLastDeviceId != oboe::kUnspecified) {
        builder.setDeviceId(mLastDeviceId);
    }

    std::shared_ptr<oboe::AudioStream> stream;
    oboe::Result result = builder.openStream(stream);

    // Fallback once to Shared + Unspecified format if Exclusive Float was rejected by OEM HAL
    if (result != oboe::Result::OK || !stream) {
        LOGW("Primary Oboe openStream failed (%s); retrying Shared/Unspecified format", oboe::convertToText(result));
        oboe::AudioStreamBuilder fallbackBuilder;
        fallbackBuilder.setDirection(oboe::Direction::Output)
                       ->setChannelCount(oboe::ChannelCount::Stereo)
                       ->setSampleRate(clampedRate)
                       ->setFormat(oboe::AudioFormat::Unspecified)
                       ->setPerformanceMode(oboe::PerformanceMode::None)
                       ->setSharingMode(oboe::SharingMode::Shared)
                       ->setUsage(oboe::Usage::Media)
                       ->setContentType(oboe::ContentType::Music)
                       ->setDataCallback(this)
                       ->setErrorCallback(this);
        if (mLastDeviceId != oboe::kUnspecified) {
            fallbackBuilder.setDeviceId(mLastDeviceId);
        }
        result = fallbackBuilder.openStream(stream);
    }

    OboeStreamInfo info;
    if (result != oboe::Result::OK || !stream) {
        info.ok = false;
        info.errorMessage = std::string("Oboe openStream failed: ") + oboe::convertToText(result);
        mLastInfo = info;
        LOGE("%s", info.errorMessage.c_str());
        return info;
    }

    // Tune buffer size to 2 bursts for low-latency or 4 bursts for glitch-free hi-res
    const int32_t bursts = lowLatency ? 2 : 4;
    const int32_t burstFrames = std::max(1, stream->getFramesPerBurst());
    stream->setBufferSizeInFrames(burstFrames * bursts);

    mStream = stream;
    const oboe::AudioFormat actualFmt = stream->getFormat();
    mStreamIsFloat.store(actualFmt == oboe::AudioFormat::Float, std::memory_order_release);

    info.ok = true;
    info.sampleRate = stream->getSampleRate();
    info.bufferCapacityFrames = stream->getBufferSizeInFrames();
    info.framesPerBurst = burstFrames;
    info.channelCount = stream->getChannelCount();
    info.audioApi = (stream->getAudioApi() == oboe::AudioApi::AAudio) ? "AAudio" : "OpenSLES";
    info.sharingMode = (stream->getSharingMode() == oboe::SharingMode::Exclusive) ? "Exclusive" : "Shared";
    info.formatLabel = (actualFmt == oboe::AudioFormat::Float)
        ? "PCM 32-bit Float"
        : (actualFmt == oboe::AudioFormat::I16 ? "PCM 16-bit Int" : "PCM Other");
    mLastInfo = info;

    LOGI("Opened Oboe stream: api=%s sharing=%s fmt=%s sr=%d burst=%d buf=%d",
         info.audioApi.c_str(), info.sharingMode.c_str(), info.formatLabel.c_str(),
         info.sampleRate, info.framesPerBurst, info.bufferCapacityFrames);
    return info;
}

void OboeEngine::closeLocked() {
    mIsPlaying.store(false, std::memory_order_release);
    mAbortWrite.store(true, std::memory_order_release);
    if (mStream) {
        mStream->stop();
        mStream->close();
        mStream.reset();
    }
    mRingBuffer.clear();
}

void OboeEngine::play() {
    std::lock_guard<std::mutex> lock(mLock);
    if (!mStream) return;
    mAbortWrite.store(false, std::memory_order_release);
    mIsPlaying.store(true, std::memory_order_release);
    oboe::Result res = mStream->requestStart();
    if (res != oboe::Result::OK) {
        LOGW("Oboe requestStart returned %s", oboe::convertToText(res));
    }
}

void OboeEngine::pause() {
    std::lock_guard<std::mutex> lock(mLock);
    mIsPlaying.store(false, std::memory_order_release);
    if (mStream) {
        mStream->requestPause();
    }
}

void OboeEngine::stop() {
    std::lock_guard<std::mutex> lock(mLock);
    mIsPlaying.store(false, std::memory_order_release);
    mAbortWrite.store(true, std::memory_order_release);
    if (mStream) {
        mStream->requestStop();
        oboe::StreamState state = mStream->getState();
        if (state == oboe::StreamState::Stopping) {
            oboe::StreamState nextState = state;
            constexpr int64_t kWaitTimeoutNs = 100LL * oboe::kNanosPerMillisecond;
            mStream->waitForStateChange(oboe::StreamState::Stopping, &nextState, kWaitTimeoutNs);
            state = nextState;
        }
        if (state == oboe::StreamState::Open ||
            state == oboe::StreamState::Paused ||
            state == oboe::StreamState::Stopped) {
            mStream->requestFlush();
        }
    }
    mClearPending.store(true, std::memory_order_release);
}

void OboeEngine::flush() {
    mClearPending.store(true, std::memory_order_release);
    std::lock_guard<std::mutex> lock(mLock);
    if (mStream && !mIsPlaying.load(std::memory_order_acquire)) {
        mRingBuffer.clear();
        mClearPending.store(false, std::memory_order_release);
        const oboe::StreamState state = mStream->getState();
        if (state == oboe::StreamState::Open ||
            state == oboe::StreamState::Paused ||
            state == oboe::StreamState::Stopped) {
            mStream->requestFlush();
        }
    }
}

void OboeEngine::release() {
    mReleased.store(true, std::memory_order_release);
    std::lock_guard<std::mutex> lock(mLock);
    closeLocked();
}

void OboeEngine::setVolume(float volume) {
    mVolume.store(std::max(0.0f, std::min(1.0f, volume)), std::memory_order_release);
}

void OboeEngine::setPreferredDevice(int32_t deviceId) {
    std::lock_guard<std::mutex> lock(mLock);
    const int32_t target = (deviceId > 0) ? deviceId : oboe::kUnspecified;
    if (target == mLastDeviceId || !mStream) {
        mLastDeviceId = target;
        return;
    }
    const bool wasPlaying = mIsPlaying.load(std::memory_order_acquire);
    OboeStreamInfo info = openLocked(mLastSampleRate, target, mLastLowLatency, mLastRequestFloat);
    if (info.ok && wasPlaying && mStream) {
        mIsPlaying.store(true, std::memory_order_release);
        mAbortWrite.store(false, std::memory_order_release);
        mStream->requestStart();
    }
}

int32_t OboeEngine::writeStereoFloat(const float* samples, int32_t frameCount) {
    if (!samples || frameCount <= 0) return 0;

    int32_t clearWaits = 0;
    while (mClearPending.load(std::memory_order_acquire) &&
           mIsPlaying.load(std::memory_order_acquire) &&
           !mAbortWrite.load(std::memory_order_acquire) &&
           clearWaits < 20) {
        std::this_thread::sleep_for(std::chrono::milliseconds(1));
        clearWaits++;
    }

    int32_t totalWritten = 0;
    int32_t stallLoops = 0;
    while (totalWritten < frameCount && !mAbortWrite.load(std::memory_order_acquire)) {
        const size_t remaining = static_cast<size_t>(frameCount - totalWritten);
        const size_t written = mRingBuffer.write(samples + totalWritten * 2, remaining);
        totalWritten += static_cast<int32_t>(written);
        if (totalWritten < frameCount) {
            if (!mIsPlaying.load(std::memory_order_acquire)) {
                // Avoid hanging caller while paused
                std::this_thread::sleep_for(std::chrono::milliseconds(4));
                if (++stallLoops > 25) break;
            } else {
                std::this_thread::sleep_for(std::chrono::milliseconds(2));
                if (++stallLoops > 150) break;
            }
        }
    }
    return totalWritten;
}

int32_t OboeEngine::getUnderrunCount() const {
    std::lock_guard<std::mutex> lock(mLock);
    int32_t osXruns = 0;
    if (mStream) {
        const auto res = mStream->getXRunCount();
        if (res.error() == oboe::Result::OK) {
            osXruns = std::max(0, res.value());
        }
    }
    return osXruns + mSoftUnderruns.load(std::memory_order_relaxed);
}

int64_t OboeEngine::getPlaybackHeadFrames() const {
    std::lock_guard<std::mutex> lock(mLock);
    if (mStream) {
        const int64_t read = mStream->getFramesRead();
        if (read > 0) return read;
    }
    return mFramesServed.load(std::memory_order_relaxed);
}

int32_t OboeEngine::getQueuedFrames() const noexcept {
    return static_cast<int32_t>(mRingBuffer.availableReadFrames());
}

OboeStreamInfo OboeEngine::getStreamInfo() const {
    std::lock_guard<std::mutex> lock(mLock);
    return mLastInfo;
}

oboe::DataCallbackResult OboeEngine::onAudioReady(oboe::AudioStream* audioStream,
                                                  void* audioData,
                                                  int32_t numFrames) {
    if (!audioData || numFrames <= 0) {
        return oboe::DataCallbackResult::Continue;
    }

    if (mClearPending.exchange(false, std::memory_order_acq_rel)) {
        mRingBuffer.clear();
    }

    const float vol = mVolume.load(std::memory_order_relaxed);
    const bool isFloat = mStreamIsFloat.load(std::memory_order_relaxed);
    const int32_t channelCount = std::max(1, audioStream ? audioStream->getChannelCount() : 2);

    if (isFloat && channelCount == 2) {
        float* out = static_cast<float*>(audioData);
        const size_t read = mRingBuffer.read(out, static_cast<size_t>(numFrames));
        if (read < static_cast<size_t>(numFrames)) {
            std::fill(out + read * 2, out + numFrames * 2, 0.0f);
            if (mIsPlaying.load(std::memory_order_relaxed) && read == 0) {
                mSoftUnderruns.fetch_add(1, std::memory_order_relaxed);
            }
        }
        if (vol < 0.9999f) {
            const size_t samples = static_cast<size_t>(numFrames) * 2;
            for (size_t i = 0; i < samples; ++i) out[i] *= vol;
        }
    } else if (!isFloat && channelCount == 2) {
        int16_t* out = static_cast<int16_t*>(audioData);
        int32_t offset = 0;
        while (offset < numFrames) {
            const size_t chunk = std::min(kTempFrames, static_cast<size_t>(numFrames - offset));
            const size_t read = mRingBuffer.read(mCallbackScratch, chunk);
            for (size_t i = 0; i < read * 2; ++i) {
                out[offset * 2 + i] = floatToPcm16(mCallbackScratch[i] * vol);
            }
            if (read < chunk) {
                std::fill(out + (offset + read) * 2, out + (offset + chunk) * 2, int16_t{0});
                if (mIsPlaying.load(std::memory_order_relaxed) && read == 0) {
                    mSoftUnderruns.fetch_add(1, std::memory_order_relaxed);
                }
            }
            offset += static_cast<int32_t>(chunk);
        }
    } else {
        // Rare mono or multi-channel stream fallback: zero-fill safely
        const size_t bytesPerFrame = static_cast<size_t>(channelCount) * (isFloat ? sizeof(float) : sizeof(int16_t));
        std::memset(audioData, 0, static_cast<size_t>(numFrames) * bytesPerFrame);
    }

    mFramesServed.fetch_add(numFrames, std::memory_order_relaxed);
    return oboe::DataCallbackResult::Continue;
}

void OboeEngine::onErrorAfterClose(oboe::AudioStream* /*audioStream*/, oboe::Result error) {
    LOGW("Oboe stream error after close: %s", oboe::convertToText(error));
    if (error == oboe::Result::ErrorDisconnected &&
        !mReleased.load(std::memory_order_acquire) &&
        mIsPlaying.load(std::memory_order_acquire)) {
        std::lock_guard<std::mutex> lock(mLock);
        if (mReleased.load(std::memory_order_acquire)) return;
        OboeStreamInfo reopened = openLocked(mLastSampleRate, oboe::kUnspecified, mLastLowLatency, mLastRequestFloat);
        if (reopened.ok && mStream) {
            mIsPlaying.store(true, std::memory_order_release);
            mAbortWrite.store(false, std::memory_order_release);
            mStream->requestStart();
        }
    }
}

} // namespace antu
