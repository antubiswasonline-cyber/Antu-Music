#include <jni.h>
#include <algorithm>
#include <cstdint>
#include <string>
#include <vector>
#include <sndfile/sndfile.h>

namespace {

int bitDepthFromFormat(int format) {
    switch (format & SF_FORMAT_SUBMASK) {
        case SF_FORMAT_PCM_S8:
        case SF_FORMAT_PCM_U8:  return 8;
        case SF_FORMAT_PCM_16:  return 16;
        case SF_FORMAT_PCM_24:  return 24;
        case SF_FORMAT_PCM_32:
        case SF_FORMAT_FLOAT:   return 32;
        case SF_FORMAT_DOUBLE:  return 64;
        default:                return 16;
    }
}

const char* formatLabel(int format) {
    switch (format & SF_FORMAT_TYPEMASK) {
        case SF_FORMAT_WAV:
        case SF_FORMAT_WAVEX: return "WAV";
        case SF_FORMAT_RF64:  return "RF64";
        case SF_FORMAT_AIFF:  return "AIFF";
        case SF_FORMAT_CAF:   return "CAF";
        case SF_FORMAT_FLAC:  return "FLAC";
        case SF_FORMAT_W64:   return "W64";
        default:              return "PCM";
    }
}

class NativeSndfileDecoder {
public:
    NativeSndfileDecoder() = default;
    ~NativeSndfileDecoder() { close(); }

    static std::string versionString() {
        const char* v = sf_version_string();
        return v ? std::string(v) : "unknown";
    }

    std::string open(const std::string& path) {
        close();
        info_ = SF_INFO{};
        sf_ = sf_open(path.c_str(), SFM_READ, &info_);
        if (!sf_) {
            const char* err = sf_strerror(nullptr);
            return std::string("ERR|libsndfile open failed: ") + (err ? err : "unsupported format");
        }
        if (info_.samplerate <= 0 || info_.channels <= 0) {
            close();
            return "ERR|libsndfile returned invalid audio parameters";
        }
        const int64_t durationMs = info_.frames > 0
            ? static_cast<int64_t>((info_.frames * 1000LL) / info_.samplerate)
            : 0;
        const int bits = bitDepthFromFormat(info_.format);
        return "OK|" + std::to_string(info_.samplerate) + "|" +
               std::to_string(info_.channels) + "|" +
               std::to_string(bits) + "|" +
               std::to_string(durationMs) + "|" +
               formatLabel(info_.format);
    }

    int readStereoFloat(float* outStereo, int maxFrames) {
        if (!sf_ || !outStereo || maxFrames <= 0) return -1;
        const int ch = info_.channels;
        if (ch == 2) {
            const sf_count_t n = sf_readf_float(sf_, outStereo, maxFrames);
            return n > 0 ? static_cast<int>(n) : -1;
        }
        scratch_.resize(static_cast<size_t>(maxFrames) * static_cast<size_t>(ch));
        const sf_count_t n = sf_readf_float(sf_, scratch_.data(), maxFrames);
        if (n <= 0) return -1;
        for (sf_count_t i = 0; i < n; ++i) {
            const float l = scratch_[static_cast<size_t>(i * ch)];
            const float r = (ch >= 2) ? scratch_[static_cast<size_t>(i * ch + 1)] : l;
            outStereo[i * 2] = l;
            outStereo[i * 2 + 1] = r;
        }
        return static_cast<int>(n);
    }

    bool seekToMs(int64_t targetMs) {
        if (!sf_ || info_.samplerate <= 0) return false;
        const int64_t clampedMs = std::max<int64_t>(0, targetMs);
        sf_count_t frame = (clampedMs * info_.samplerate) / 1000LL;
        if (info_.frames > 0 && frame >= info_.frames) frame = info_.frames - 1;
        return sf_seek(sf_, frame, SEEK_SET) >= 0;
    }

    void close() {
        if (sf_) {
            sf_close(sf_);
            sf_ = nullptr;
        }
        info_ = SF_INFO{};
        scratch_.clear();
    }

private:
    SNDFILE* sf_ = nullptr;
    SF_INFO info_{};
    std::vector<float> scratch_;
};

NativeSndfileDecoder* asSnd(jlong h) { return reinterpret_cast<NativeSndfileDecoder*>(h); }

} // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_example_audio_engine_SndfileNativeBridge_nativeGetVersion(JNIEnv* env, jclass /*clazz*/) {
    return env->NewStringUTF(NativeSndfileDecoder::versionString().c_str());
}

JNIEXPORT jlong JNICALL
Java_com_example_audio_engine_SndfileNativeBridge_nativeCreate(JNIEnv* /*env*/, jclass /*clazz*/) {
    return reinterpret_cast<jlong>(new NativeSndfileDecoder());
}

JNIEXPORT jstring JNICALL
Java_com_example_audio_engine_SndfileNativeBridge_nativeOpen(JNIEnv* env, jobject /*thiz*/, jlong handle, jstring path) {
    auto* dec = asSnd(handle);
    if (!dec || !path) return env->NewStringUTF("ERR|Invalid handle or path");
    const char* raw = env->GetStringUTFChars(path, nullptr);
    if (!raw) return env->NewStringUTF("ERR|Failed to read path");
    std::string p(raw);
    env->ReleaseStringUTFChars(path, raw);
    return env->NewStringUTF(dec->open(p).c_str());
}

JNIEXPORT jint JNICALL
Java_com_example_audio_engine_SndfileNativeBridge_nativeReadStereoFloat(
    JNIEnv* env, jobject /*thiz*/, jlong handle, jfloatArray outBuffer, jint maxFrames
) {
    auto* dec = asSnd(handle);
    if (!dec || !outBuffer || maxFrames <= 0) return -1;
    jfloat* ptr = env->GetFloatArrayElements(outBuffer, nullptr);
    if (!ptr) return -1;
    const jint n = dec->readStereoFloat(ptr, maxFrames);
    env->ReleaseFloatArrayElements(outBuffer, ptr, 0);
    return n;
}

JNIEXPORT jboolean JNICALL
Java_com_example_audio_engine_SndfileNativeBridge_nativeSeekToMs(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jlong targetMs
) {
    auto* dec = asSnd(handle);
    return (dec && dec->seekToMs(targetMs)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_audio_engine_SndfileNativeBridge_nativeDestroy(JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    if (auto* dec = asSnd(handle)) {
        dec->close();
        delete dec;
    }
}

} // extern "C"
