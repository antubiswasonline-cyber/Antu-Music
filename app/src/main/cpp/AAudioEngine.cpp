#include "AAudioEngine.h"

#include <android/log.h>
#include <dlfcn.h>
#include <algorithm>
#include <chrono>
#include <cmath>
#include <thread>

#define LOG_TAG "AntuAAudio"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace antu {

namespace {

struct AAudioApiTable {
    bool attempted = false;
    bool loaded = false;
    void* handle = nullptr;

    aaudio_result_t (*createStreamBuilder)(AAudioStreamBuilder**) = nullptr;
    aaudio_result_t (*builderDelete)(AAudioStreamBuilder*) = nullptr;
    void (*builderSetDeviceId)(AAudioStreamBuilder*, int32_t) = nullptr;
    void (*builderSetDirection)(AAudioStreamBuilder*, aaudio_direction_t) = nullptr;
    void (*builderSetSharingMode)(AAudioStreamBuilder*, aaudio_sharing_mode_t) = nullptr;
    void (*builderSetSampleRate)(AAudioStreamBuilder*, int32_t) = nullptr;
    void (*builderSetChannelCount)(AAudioStreamBuilder*, int32_t) = nullptr;
    void (*builderSetFormat)(AAudioStreamBuilder*, aaudio_format_t) = nullptr;
    void (*builderSetPerformanceMode)(AAudioStreamBuilder*, aaudio_performance_mode_t) = nullptr;
    void (*builderSetUsage)(AAudioStreamBuilder*, aaudio_usage_t) = nullptr;
    void (*builderSetContentType)(AAudioStreamBuilder*, aaudio_content_type_t) = nullptr;
    void (*builderSetDataCallback)(AAudioStreamBuilder*, AAudioStream_dataCallback, void*) = nullptr;
    void (*builderSetErrorCallback)(AAudioStreamBuilder*, AAudioStream_errorCallback, void*) = nullptr;
    aaudio_result_t (*builderOpenStream)(AAudioStreamBuilder*, AAudioStream**) = nullptr;

    aaudio_result_t (*streamClose)(AAudioStream*) = nullptr;
    aaudio_result_t (*streamRequestStart)(AAudioStream*) = nullptr;
    aaudio_result_t (*streamRequestPause)(AAudioStream*) = nullptr;
    aaudio_result_t (*streamRequestFlush)(AAudioStream*) = nullptr;
    aaudio_result_t (*streamRequestStop)(AAudioStream*) = nullptr;
    aaudio_stream_state_t (*streamGetState)(AAudioStream*) = nullptr;
    aaudio_result_t (*streamWaitForStateChange)(AAudioStream*, aaudio_stream_state_t, aaudio_stream_state_t*, int64_t) = nullptr;
    aaudio_result_t (*streamSetBufferSizeInFrames)(AAudioStream*, int32_t) = nullptr;
    int32_t (*streamGetBufferSizeInFrames)(AAudioStream*) = nullptr;
    int32_t (*streamGetFramesPerBurst)(AAudioStream*) = nullptr;
    int32_t (*streamGetSampleRate)(AAudioStream*) = nullptr;
    int32_t (*streamGetChannelCount)(AAudioStream*) = nullptr;
    aaudio_format_t (*streamGetFormat)(AAudioStream*) = nullptr;
    aaudio_sharing_mode_t (*streamGetSharingMode)(AAudioStream*) = nullptr;
    int32_t (*streamGetXRunCount)(AAudioStream*) = nullptr;
    int64_t (*streamGetFramesRead)(AAudioStream*) = nullptr;
    const char* (*convertResultToText)(aaudio_result_t) = nullptr;
};

std::mutex gApiMutex;
AAudioApiTable gApi;

template <typename Fn>
bool loadSym(void* handle, const char* name, Fn& out) {
    out = reinterpret_cast<Fn>(dlsym(handle, name));
    return out != nullptr;
}

const AAudioApiTable& getApi() {
    std::lock_guard<std::mutex> lock(gApiMutex);
    if (gApi.attempted) return gApi;
    gApi.attempted = true;

    void* h = dlopen("libaaudio.so", RTLD_NOW);
    if (!h) {
        LOGW("dlopen(libaaudio.so) unavailable: %s", dlerror());
        return gApi;
    }
    gApi.handle = h;

    bool ok = true;
    ok &= loadSym(h, "AAudio_createStreamBuilder", gApi.createStreamBuilder);
    ok &= loadSym(h, "AAudioStreamBuilder_delete", gApi.builderDelete);
    ok &= loadSym(h, "AAudioStreamBuilder_setDeviceId", gApi.builderSetDeviceId);
    ok &= loadSym(h, "AAudioStreamBuilder_setDirection", gApi.builderSetDirection);
    ok &= loadSym(h, "AAudioStreamBuilder_setSharingMode", gApi.builderSetSharingMode);
    ok &= loadSym(h, "AAudioStreamBuilder_setSampleRate", gApi.builderSetSampleRate);
    ok &= loadSym(h, "AAudioStreamBuilder_setChannelCount", gApi.builderSetChannelCount);
    ok &= loadSym(h, "AAudioStreamBuilder_setFormat", gApi.builderSetFormat);
    ok &= loadSym(h, "AAudioStreamBuilder_setPerformanceMode", gApi.builderSetPerformanceMode);
    ok &= loadSym(h, "AAudioStreamBuilder_openStream", gApi.builderOpenStream);
    ok &= loadSym(h, "AAudioStreamBuilder_setDataCallback", gApi.builderSetDataCallback);
    ok &= loadSym(h, "AAudioStreamBuilder_setErrorCallback", gApi.builderSetErrorCallback);
    ok &= loadSym(h, "AAudioStream_close", gApi.streamClose);
    ok &= loadSym(h, "AAudioStream_requestStart", gApi.streamRequestStart);
    ok &= loadSym(h, "AAudioStream_requestPause", gApi.streamRequestPause);
    ok &= loadSym(h, "AAudioStream_requestFlush", gApi.streamRequestFlush);
    ok &= loadSym(h, "AAudioStream_requestStop", gApi.streamRequestStop);
    ok &= loadSym(h, "AAudioStream_getState", gApi.streamGetState);
    ok &= loadSym(h, "AAudioStream_waitForStateChange", gApi.streamWaitForStateChange);
    ok &= loadSym(h, "AAudioStream_setBufferSizeInFrames", gApi.streamSetBufferSizeInFrames);
    ok &= loadSym(h, "AAudioStream_getBufferSizeInFrames", gApi.streamGetBufferSizeInFrames);
    ok &= loadSym(h, "AAudioStream_getFramesPerBurst", gApi.streamGetFramesPerBurst);
    ok &= loadSym(h, "AAudioStream_getSampleRate", gApi.streamGetSampleRate);
    ok &= loadSym(h, "AAudioStream_getChannelCount", gApi.streamGetChannelCount);
    ok &= loadSym(h, "AAudioStream_getFormat", gApi.streamGetFormat);
    ok &= loadSym(h, "AAudioStream_getSharingMode", gApi.streamGetSharingMode);
    ok &= loadSym(h, "AAudioStream_getXRunCount", gApi.streamGetXRunCount);
    ok &= loadSym(h, "AAudioStream_getFramesRead", gApi.streamGetFramesRead);
    ok &= loadSym(h, "AAudio_convertResultToText", gApi.convertResultToText);

    // Optional API 28+ setters (do not fail load on API 26-27)
    loadSym(h, "AAudioStreamBuilder_setUsage", gApi.builderSetUsage);
    loadSym(h, "AAudioStreamBuilder_setContentType", gApi.builderSetContentType);

    gApi.loaded = ok;
    if (!ok) {
        LOGE("One or more required libaaudio.so symbols were missing");
    }
    return gApi;
}

inline int16_t floatToPcm16(float sample) noexcept {
    if (!std::isfinite(sample)) return 0;
    const float clamped = std::max(-1.0f, std::min(1.0f, sample));
    return static_cast<int16_t>(clamped * 32767.0f);
}

aaudio_data_callback_result_t sDataCallback(AAudioStream* stream, void* userData, void* audioData, int32_t numFrames) {
    auto* self = static_cast<AAudioEngine*>(userData);
    return self ? self->onData(stream, audioData, numFrames) : AAUDIO_CALLBACK_RESULT_STOP;
}

void sErrorCallback(AAudioStream* stream, void* userData, aaudio_result_t error) {
    if (auto* self = static_cast<AAudioEngine*>(userData)) {
        self->onError(stream, error);
    }
}

std::string resultText(const AAudioApiTable& api, aaudio_result_t res) {
    if (api.convertResultToText) {
        const char* txt = api.convertResultToText(res);
        if (txt) return std::string(txt);
    }
    return "code=" + std::to_string(res);
}

void flushIfValid(const AAudioApiTable& api, AAudioStream* stream, bool waitIfStopping) {
    if (!stream || !api.streamGetState || !api.streamRequestFlush) return;
    aaudio_stream_state_t state = api.streamGetState(stream);
    if (waitIfStopping && state == AAUDIO_STREAM_STATE_STOPPING && api.streamWaitForStateChange) {
        aaudio_stream_state_t nextState = state;
        constexpr int64_t kWaitTimeoutNs = 100LL * 1000LL * 1000LL; // 100 ms
        api.streamWaitForStateChange(stream, AAUDIO_STREAM_STATE_STOPPING, &nextState, kWaitTimeoutNs);
        state = nextState;
    }
    if (state == AAUDIO_STREAM_STATE_OPEN ||
        state == AAUDIO_STREAM_STATE_PAUSED ||
        state == AAUDIO_STREAM_STATE_STOPPED) {
        api.streamRequestFlush(stream);
    }
}

} // namespace

AAudioEngine::AAudioEngine() = default;

AAudioEngine::~AAudioEngine() {
    release();
}

std::string AAudioEngine::probeCapabilities() {
    const auto& api = getApi();
    if (!api.loaded) {
        return "UNSUPPORTED|libaaudio.so not available on this OS version";
    }

    AAudioStreamBuilder* builder = nullptr;
    aaudio_result_t res = api.createStreamBuilder(&builder);
    if (res != AAUDIO_OK || !builder) {
        return "ERROR|AAudio_createStreamBuilder failed: " + resultText(api, res);
    }

    api.builderSetDirection(builder, AAUDIO_DIRECTION_OUTPUT);
    api.builderSetChannelCount(builder, 2);
    api.builderSetPerformanceMode(builder, AAUDIO_PERFORMANCE_MODE_LOW_LATENCY);
    api.builderSetSharingMode(builder, AAUDIO_SHARING_MODE_EXCLUSIVE);
    api.builderSetFormat(builder, AAUDIO_FORMAT_PCM_FLOAT);

    AAudioStream* stream = nullptr;
    res = api.builderOpenStream(builder, &stream);
    api.builderDelete(builder);

    if (res != AAUDIO_OK || !stream) {
        AAudioStreamBuilder* fb = nullptr;
        if (api.createStreamBuilder(&fb) == AAUDIO_OK && fb) {
            api.builderSetDirection(fb, AAUDIO_DIRECTION_OUTPUT);
            api.builderSetChannelCount(fb, 2);
            api.builderSetPerformanceMode(fb, AAUDIO_PERFORMANCE_MODE_NONE);
            api.builderSetSharingMode(fb, AAUDIO_SHARING_MODE_SHARED);
            api.builderSetFormat(fb, AAUDIO_FORMAT_UNSPECIFIED);
            res = api.builderOpenStream(fb, &stream);
            api.builderDelete(fb);
        }
    }

    if (res != AAUDIO_OK || !stream) {
        return "ERROR|AAudio probe openStream failed: " + resultText(api, res);
    }

    const int32_t sr = api.streamGetSampleRate(stream);
    const int32_t burst = api.streamGetFramesPerBurst(stream);
    const std::string sharing = (api.streamGetSharingMode(stream) == AAUDIO_SHARING_MODE_EXCLUSIVE) ? "Exclusive" : "Shared";
    const std::string fmt = (api.streamGetFormat(stream) == AAUDIO_FORMAT_PCM_FLOAT) ? "Float32" : "PCM16";

    api.streamClose(stream);

    return "OK|AAudio Direct NDK · Mode=" + sharing +
           " · " + fmt +
           " · " + std::to_string(sr) + "Hz" +
           " · burst=" + std::to_string(burst) + "f";
}

AAudioStreamInfo AAudioEngine::openStream(int32_t sampleRateHz,
                                          int32_t deviceId,
                                          bool lowLatency,
                                          bool requestFloat) {
    std::lock_guard<std::mutex> lock(mLock);
    return openLocked(sampleRateHz, deviceId, lowLatency, requestFloat);
}

AAudioStreamInfo AAudioEngine::openLocked(int32_t sampleRateHz,
                                          int32_t deviceId,
                                          bool lowLatency,
                                          bool requestFloat) {
    closeLocked();

    AAudioStreamInfo info;
    const auto& api = getApi();
    if (!api.loaded) {
        info.errorMessage = "AAudio runtime library (libaaudio.so) unavailable";
        mLastInfo = info;
        return info;
    }

    const int32_t clampedRate = std::max(8000, std::min(384000, sampleRateHz));
    mLastSampleRate = clampedRate;
    mLastDeviceId = (deviceId > 0) ? deviceId : AAUDIO_UNSPECIFIED;
    mLastLowLatency = lowLatency;
    mLastRequestFloat = requestFloat;

    mRingBuffer.resetAll();
    mSoftUnderruns.store(0, std::memory_order_relaxed);
    mFramesServed.store(0, std::memory_order_relaxed);
    mAbortWrite.store(false, std::memory_order_release);
    mClearPending.store(false, std::memory_order_release);
    mDisconnected.store(false, std::memory_order_release);

    auto tryOpen = [&](aaudio_sharing_mode_t sharing,
                       aaudio_format_t format,
                       aaudio_performance_mode_t perf,
                       AAudioStream** outStream) -> aaudio_result_t {
        AAudioStreamBuilder* builder = nullptr;
        aaudio_result_t r = api.createStreamBuilder(&builder);
        if (r != AAUDIO_OK || !builder) return r;

        api.builderSetDirection(builder, AAUDIO_DIRECTION_OUTPUT);
        api.builderSetChannelCount(builder, 2);
        api.builderSetSampleRate(builder, clampedRate);
        api.builderSetFormat(builder, format);
        api.builderSetSharingMode(builder, sharing);
        api.builderSetPerformanceMode(builder, perf);
        if (api.builderSetUsage) api.builderSetUsage(builder, AAUDIO_USAGE_MEDIA);
        if (api.builderSetContentType) api.builderSetContentType(builder, AAUDIO_CONTENT_TYPE_MUSIC);
        if (mLastDeviceId != AAUDIO_UNSPECIFIED) {
            api.builderSetDeviceId(builder, mLastDeviceId);
        }
        api.builderSetDataCallback(builder, sDataCallback, this);
        api.builderSetErrorCallback(builder, sErrorCallback, this);

        r = api.builderOpenStream(builder, outStream);
        api.builderDelete(builder);
        return r;
    };

    AAudioStream* stream = nullptr;
    const aaudio_format_t primaryFmt = requestFloat ? AAUDIO_FORMAT_PCM_FLOAT : AAUDIO_FORMAT_PCM_I16;
    const aaudio_performance_mode_t perf = lowLatency ? AAUDIO_PERFORMANCE_MODE_LOW_LATENCY : AAUDIO_PERFORMANCE_MODE_NONE;

    aaudio_result_t res = tryOpen(AAUDIO_SHARING_MODE_EXCLUSIVE, primaryFmt, perf, &stream);
    if (res != AAUDIO_OK || !stream) {
        LOGW("AAudio Exclusive failed (%s); retrying Shared", resultText(api, res).c_str());
        res = tryOpen(AAUDIO_SHARING_MODE_SHARED, AAUDIO_FORMAT_UNSPECIFIED, AAUDIO_PERFORMANCE_MODE_NONE, &stream);
    }

    if (res != AAUDIO_OK || !stream) {
        info.errorMessage = "AAudio openStream failed: " + resultText(api, res);
        mLastInfo = info;
        LOGE("%s", info.errorMessage.c_str());
        return info;
    }

    const int32_t bursts = lowLatency ? 2 : 4;
    const int32_t burstFrames = std::max(1, api.streamGetFramesPerBurst(stream));
    api.streamSetBufferSizeInFrames(stream, burstFrames * bursts);

    mStream = stream;
    const aaudio_format_t actualFmt = api.streamGetFormat(stream);
    mStreamIsFloat.store(actualFmt == AAUDIO_FORMAT_PCM_FLOAT, std::memory_order_release);

    info.ok = true;
    info.sampleRate = api.streamGetSampleRate(stream);
    info.bufferSizeFrames = api.streamGetBufferSizeInFrames(stream);
    info.framesPerBurst = burstFrames;
    info.channelCount = api.streamGetChannelCount(stream);
    info.sharingMode = (api.streamGetSharingMode(stream) == AAUDIO_SHARING_MODE_EXCLUSIVE) ? "Exclusive" : "Shared";
    info.formatLabel = (actualFmt == AAUDIO_FORMAT_PCM_FLOAT)
        ? "PCM 32-bit Float"
        : (actualFmt == AAUDIO_FORMAT_PCM_I16 ? "PCM 16-bit Int" : "PCM Other");
    mLastInfo = info;

    LOGI("Opened AAudio stream: sharing=%s fmt=%s sr=%d burst=%d buf=%d",
         info.sharingMode.c_str(), info.formatLabel.c_str(),
         info.sampleRate, info.framesPerBurst, info.bufferSizeFrames);
    return info;
}

void AAudioEngine::closeLocked() {
    mIsPlaying.store(false, std::memory_order_release);
    mAbortWrite.store(true, std::memory_order_release);
    const auto& api = getApi();
    if (mStream && api.loaded) {
        api.streamRequestStop(mStream);
        api.streamClose(mStream);
    }
    mStream = nullptr;
    mRingBuffer.clear();
}

void AAudioEngine::play() {
    std::lock_guard<std::mutex> lock(mLock);
    const auto& api = getApi();
    if (!mStream || !api.loaded) return;
    mAbortWrite.store(false, std::memory_order_release);
    mIsPlaying.store(true, std::memory_order_release);
    aaudio_result_t r = api.streamRequestStart(mStream);
    if (r != AAUDIO_OK) {
        LOGW("AAudio requestStart returned %s", resultText(api, r).c_str());
    }
}

void AAudioEngine::pause() {
    std::lock_guard<std::mutex> lock(mLock);
    mIsPlaying.store(false, std::memory_order_release);
    const auto& api = getApi();
    if (mStream && api.loaded) {
        api.streamRequestPause(mStream);
    }
}

void AAudioEngine::stop() {
    std::lock_guard<std::mutex> lock(mLock);
    mIsPlaying.store(false, std::memory_order_release);
    mAbortWrite.store(true, std::memory_order_release);
    const auto& api = getApi();
    if (mStream && api.loaded) {
        api.streamRequestStop(mStream);
        flushIfValid(api, mStream, /*waitIfStopping=*/true);
    }
    mClearPending.store(true, std::memory_order_release);
}

void AAudioEngine::flush() {
    mClearPending.store(true, std::memory_order_release);
    std::lock_guard<std::mutex> lock(mLock);
    const auto& api = getApi();
    if (mStream && api.loaded && !mIsPlaying.load(std::memory_order_acquire)) {
        mRingBuffer.clear();
        mClearPending.store(false, std::memory_order_release);
        flushIfValid(api, mStream, /*waitIfStopping=*/false);
    }
}

void AAudioEngine::release() {
    std::lock_guard<std::mutex> lock(mLock);
    closeLocked();
}

void AAudioEngine::setVolume(float volume) {
    mVolume.store(std::max(0.0f, std::min(1.0f, volume)), std::memory_order_release);
}

void AAudioEngine::setPreferredDevice(int32_t deviceId) {
    std::lock_guard<std::mutex> lock(mLock);
    const int32_t target = (deviceId > 0) ? deviceId : AAUDIO_UNSPECIFIED;
    if (target == mLastDeviceId || !mStream) {
        mLastDeviceId = target;
        return;
    }
    const bool wasPlaying = mIsPlaying.load(std::memory_order_acquire);
    AAudioStreamInfo info = openLocked(mLastSampleRate, target, mLastLowLatency, mLastRequestFloat);
    const auto& api = getApi();
    if (info.ok && wasPlaying && mStream && api.loaded) {
        mIsPlaying.store(true, std::memory_order_release);
        mAbortWrite.store(false, std::memory_order_release);
        api.streamRequestStart(mStream);
    }
}

int32_t AAudioEngine::writeStereoFloat(const float* samples, int32_t frameCount) {
    if (!samples || frameCount <= 0) return 0;
    if (mDisconnected.load(std::memory_order_acquire)) return -1;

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
                std::this_thread::sleep_for(std::chrono::milliseconds(4));
                if (++stallLoops > 25) break;
            } else {
                std::this_thread::sleep_for(std::chrono::milliseconds(2));
                if (++stallLoops > 150) break;
            }
        }
    }
    if (totalWritten == 0 && mDisconnected.load(std::memory_order_acquire)) {
        return -1;
    }
    return totalWritten;
}

int32_t AAudioEngine::getUnderrunCount() const {
    std::lock_guard<std::mutex> lock(mLock);
    int32_t osXruns = 0;
    const auto& api = getApi();
    if (mStream && api.loaded) {
        osXruns = std::max(0, api.streamGetXRunCount(mStream));
    }
    return osXruns + mSoftUnderruns.load(std::memory_order_relaxed);
}

int64_t AAudioEngine::getPlaybackHeadFrames() const {
    std::lock_guard<std::mutex> lock(mLock);
    const auto& api = getApi();
    if (mStream && api.loaded) {
        const int64_t read = api.streamGetFramesRead(mStream);
        if (read > 0) return read;
    }
    return mFramesServed.load(std::memory_order_relaxed);
}

int32_t AAudioEngine::getQueuedFrames() const noexcept {
    return static_cast<int32_t>(mRingBuffer.availableReadFrames());
}

AAudioStreamInfo AAudioEngine::getStreamInfo() const {
    std::lock_guard<std::mutex> lock(mLock);
    return mLastInfo;
}

aaudio_data_callback_result_t AAudioEngine::onData(AAudioStream* stream, void* audioData, int32_t numFrames) {
    if (!audioData || numFrames <= 0) {
        return AAUDIO_CALLBACK_RESULT_CONTINUE;
    }

    if (mClearPending.exchange(false, std::memory_order_acq_rel)) {
        mRingBuffer.clear();
    }

    const float vol = mVolume.load(std::memory_order_relaxed);
    const bool isFloat = mStreamIsFloat.load(std::memory_order_relaxed);
    const auto& api = getApi();
    const int32_t channelCount = (stream && api.loaded) ? std::max(1, api.streamGetChannelCount(stream)) : 2;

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
        const size_t bytesPerFrame = static_cast<size_t>(channelCount) * (isFloat ? sizeof(float) : sizeof(int16_t));
        std::memset(audioData, 0, static_cast<size_t>(numFrames) * bytesPerFrame);
    }

    mFramesServed.fetch_add(numFrames, std::memory_order_relaxed);
    return AAUDIO_CALLBACK_RESULT_CONTINUE;
}

void AAudioEngine::onError(AAudioStream* /*stream*/, aaudio_result_t error) {
    const auto& api = getApi();
    LOGW("AAudio stream error callback: %s", resultText(api, error).c_str());
    // Stop writer cleanly so PlaybackController can recover or fall back without deadlocking callback thread
    if (error == AAUDIO_ERROR_DISCONNECTED) {
        mIsPlaying.store(false, std::memory_order_release);
        mAbortWrite.store(true, std::memory_order_release);
        mDisconnected.store(true, std::memory_order_release);
    }
}

} // namespace antu
