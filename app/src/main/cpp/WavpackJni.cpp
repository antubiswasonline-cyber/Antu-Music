#include <jni.h>
#include <algorithm>
#include <cstdint>
#include <cstring>
#include <string>
#include <vector>
#include <wavpack/wavpack.h>

namespace {

class NativeWavpackDecoder {
public:
    NativeWavpackDecoder() = default;
    ~NativeWavpackDecoder() { close(); }

    static std::string versionString() {
        const char* v = WavpackGetLibraryVersionString();
        return v ? std::string(v) : "unknown";
    }

    std::string open(const std::string& path) {
        close();
        char err[128] = {0};
        const int flags = OPEN_2CH_MAX | OPEN_WVC | OPEN_NORMALIZE | OPEN_DSD_AS_PCM;
        wpc_ = WavpackOpenFileInput(path.c_str(), err, flags, 0);
        if (!wpc_) {
            return std::string("ERR|WavPack open failed: ") + (err[0] ? err : "unsupported file");
        }
        sampleRate_ = static_cast<int>(WavpackGetSampleRate(wpc_));
        channels_ = WavpackGetReducedChannels(wpc_);
        bitsPerSample_ = WavpackGetBitsPerSample(wpc_);
        isFloat_ = (WavpackGetMode(wpc_) & MODE_FLOAT) != 0;
        totalSamples_ = WavpackGetNumSamples64(wpc_);
        if (sampleRate_ <= 0 || channels_ <= 0) {
            close();
            return "ERR|WavPack returned invalid stream format";
        }
        const int64_t durationMs = totalSamples_ > 0
            ? (totalSamples_ * 1000LL) / sampleRate_
            : 0;
        return "OK|" + std::to_string(sampleRate_) + "|" +
               std::to_string(channels_) + "|" +
               std::to_string(bitsPerSample_) + "|" +
               std::to_string(durationMs) + "|WAVPACK";
    }

    int readStereoFloat(float* outStereo, int maxFrames) {
        if (!wpc_ || !outStereo || maxFrames <= 0) return -1;
        const int ch = std::max(1, channels_);
        scratch_.resize(static_cast<size_t>(maxFrames) * static_cast<size_t>(ch));
        const uint32_t unpacked = WavpackUnpackSamples(wpc_, scratch_.data(), static_cast<uint32_t>(maxFrames));
        if (unpacked == 0) return -1;

        if (isFloat_) {
            for (uint32_t i = 0; i < unpacked; ++i) {
                float l = 0.0f;
                float r = 0.0f;
                std::memcpy(&l, &scratch_[static_cast<size_t>(i * ch)], sizeof(float));
                if (ch >= 2) {
                    std::memcpy(&r, &scratch_[static_cast<size_t>(i * ch + 1)], sizeof(float));
                } else {
                    r = l;
                }
                outStereo[i * 2] = std::clamp(l, -1.0f, 1.0f);
                outStereo[i * 2 + 1] = std::clamp(r, -1.0f, 1.0f);
            }
        } else {
            const int bps = std::clamp(bitsPerSample_, 8, 32);
            const float scale = (bps >= 32)
                ? (1.0f / 2147483648.0f)
                : (1.0f / static_cast<float>(1ULL << (bps - 1)));
            for (uint32_t i = 0; i < unpacked; ++i) {
                const float l = std::clamp(static_cast<float>(scratch_[static_cast<size_t>(i * ch)]) * scale, -1.0f, 1.0f);
                const float r = (ch >= 2)
                    ? std::clamp(static_cast<float>(scratch_[static_cast<size_t>(i * ch + 1)]) * scale, -1.0f, 1.0f)
                    : l;
                outStereo[i * 2] = l;
                outStereo[i * 2 + 1] = r;
            }
        }
        return static_cast<int>(unpacked);
    }

    bool seekToMs(int64_t targetMs) {
        if (!wpc_ || sampleRate_ <= 0) return false;
        const int64_t clampedMs = std::max<int64_t>(0, targetMs);
        int64_t sample = (clampedMs * sampleRate_) / 1000LL;
        if (totalSamples_ > 0 && sample >= totalSamples_) sample = totalSamples_ - 1;
        return WavpackSeekSample64(wpc_, sample) != 0;
    }

    void close() {
        if (wpc_) {
            WavpackCloseFile(wpc_);
            wpc_ = nullptr;
        }
        scratch_.clear();
        sampleRate_ = 0;
        channels_ = 0;
        bitsPerSample_ = 0;
        isFloat_ = false;
        totalSamples_ = 0;
    }

private:
    WavpackContext* wpc_ = nullptr;
    std::vector<int32_t> scratch_;
    int sampleRate_ = 0;
    int channels_ = 0;
    int bitsPerSample_ = 0;
    bool isFloat_ = false;
    int64_t totalSamples_ = 0;
};

NativeWavpackDecoder* asWv(jlong h) { return reinterpret_cast<NativeWavpackDecoder*>(h); }

} // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_example_audio_engine_WavpackNativeBridge_nativeGetVersion(JNIEnv* env, jclass /*clazz*/) {
    return env->NewStringUTF(NativeWavpackDecoder::versionString().c_str());
}

JNIEXPORT jlong JNICALL
Java_com_example_audio_engine_WavpackNativeBridge_nativeCreate(JNIEnv* /*env*/, jclass /*clazz*/) {
    return reinterpret_cast<jlong>(new NativeWavpackDecoder());
}

JNIEXPORT jstring JNICALL
Java_com_example_audio_engine_WavpackNativeBridge_nativeOpen(JNIEnv* env, jobject /*thiz*/, jlong handle, jstring path) {
    auto* dec = asWv(handle);
    if (!dec || !path) return env->NewStringUTF("ERR|Invalid handle or path");
    const char* raw = env->GetStringUTFChars(path, nullptr);
    if (!raw) return env->NewStringUTF("ERR|Failed to read path");
    std::string p(raw);
    env->ReleaseStringUTFChars(path, raw);
    return env->NewStringUTF(dec->open(p).c_str());
}

JNIEXPORT jint JNICALL
Java_com_example_audio_engine_WavpackNativeBridge_nativeReadStereoFloat(
    JNIEnv* env, jobject /*thiz*/, jlong handle, jfloatArray outBuffer, jint maxFrames
) {
    auto* dec = asWv(handle);
    if (!dec || !outBuffer || maxFrames <= 0) return -1;
    jfloat* ptr = env->GetFloatArrayElements(outBuffer, nullptr);
    if (!ptr) return -1;
    const jint n = dec->readStereoFloat(ptr, maxFrames);
    env->ReleaseFloatArrayElements(outBuffer, ptr, 0);
    return n;
}

JNIEXPORT jboolean JNICALL
Java_com_example_audio_engine_WavpackNativeBridge_nativeSeekToMs(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jlong targetMs
) {
    auto* dec = asWv(handle);
    return (dec && dec->seekToMs(targetMs)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_audio_engine_WavpackNativeBridge_nativeDestroy(JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    if (auto* dec = asWv(handle)) {
        dec->close();
        delete dec;
    }
}

} // extern "C"
