#include <jni.h>
#include <algorithm>
#include <cstdint>
#include <cstdio>
#include <string>
#include <vector>
#include <libopenmpt/libopenmpt.h>

namespace {

constexpr int kOutputSampleRate = 48000;

class NativeOpenMptDecoder {
public:
    NativeOpenMptDecoder() = default;
    ~NativeOpenMptDecoder() { close(); }

    static std::string versionString() {
        const char* v = openmpt_get_string("library_version");
        if (!v) return "unknown";
        std::string s(v);
        openmpt_free_string(v);
        return s;
    }

    std::string open(const std::string& path) {
        close();
        FILE* f = std::fopen(path.c_str(), "rb");
        if (!f) return "ERR|Failed to open tracker module file";
        std::fseek(f, 0, SEEK_END);
        const long fileSize = std::ftell(f);
        std::fseek(f, 0, SEEK_SET);
        if (fileSize <= 0 || fileSize > 128L * 1024L * 1024L) {
            std::fclose(f);
            return "ERR|Invalid tracker module size";
        }
        std::vector<uint8_t> data(static_cast<size_t>(fileSize));
        const size_t nRead = std::fread(data.data(), 1, data.size(), f);
        std::fclose(f);
        if (nRead != data.size()) return "ERR|Short read on tracker module";

        int err = 0;
        const char* errMsg = nullptr;
        mod_ = openmpt_module_create_from_memory2(
            data.data(), data.size(),
            openmpt_log_func_silent, nullptr,
            openmpt_error_func_default, nullptr,
            &err, &errMsg, nullptr
        );
        if (!mod_) {
            std::string msg = errMsg ? std::string(errMsg) : ("error=" + std::to_string(err));
            if (errMsg) openmpt_free_string(errMsg);
            return "ERR|libopenmpt failed: " + msg;
        }

        durationSec_ = openmpt_module_get_duration_seconds(mod_);
        std::string typeStr = "TRACKER";
        if (const char* t = openmpt_module_get_metadata(mod_, "type")) {
            if (t[0] != '\0') typeStr = t;
            openmpt_free_string(t);
        }
        std::transform(typeStr.begin(), typeStr.end(), typeStr.begin(), ::toupper);

        const int64_t durationMs = durationSec_ > 0.0
            ? static_cast<int64_t>(durationSec_ * 1000.0)
            : 0;
        return "OK|" + std::to_string(kOutputSampleRate) + "|2|32|" +
               std::to_string(durationMs) + "|" + typeStr;
    }

    int readStereoFloat(float* outStereo, int maxFrames) {
        if (!mod_ || !outStereo || maxFrames <= 0) return -1;
        const size_t frames = openmpt_module_read_interleaved_float_stereo(
            mod_, kOutputSampleRate, static_cast<size_t>(maxFrames), outStereo
        );
        return frames > 0 ? static_cast<int>(frames) : -1;
    }

    bool seekToMs(int64_t targetMs) {
        if (!mod_) return false;
        double sec = std::max(0.0, static_cast<double>(targetMs) / 1000.0);
        if (durationSec_ > 0.0 && sec > durationSec_) sec = durationSec_;
        openmpt_module_set_position_seconds(mod_, sec);
        return true;
    }

    void close() {
        if (mod_) {
            openmpt_module_destroy(mod_);
            mod_ = nullptr;
        }
        durationSec_ = 0.0;
    }

private:
    openmpt_module* mod_ = nullptr;
    double durationSec_ = 0.0;
};

NativeOpenMptDecoder* asMpt(jlong h) { return reinterpret_cast<NativeOpenMptDecoder*>(h); }

} // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_example_audio_engine_OpenMptNativeBridge_nativeGetVersion(JNIEnv* env, jclass /*clazz*/) {
    return env->NewStringUTF(NativeOpenMptDecoder::versionString().c_str());
}

JNIEXPORT jlong JNICALL
Java_com_example_audio_engine_OpenMptNativeBridge_nativeCreate(JNIEnv* /*env*/, jclass /*clazz*/) {
    return reinterpret_cast<jlong>(new NativeOpenMptDecoder());
}

JNIEXPORT jstring JNICALL
Java_com_example_audio_engine_OpenMptNativeBridge_nativeOpen(JNIEnv* env, jobject /*thiz*/, jlong handle, jstring path) {
    auto* dec = asMpt(handle);
    if (!dec || !path) return env->NewStringUTF("ERR|Invalid handle or path");
    const char* raw = env->GetStringUTFChars(path, nullptr);
    if (!raw) return env->NewStringUTF("ERR|Failed to read path");
    std::string p(raw);
    env->ReleaseStringUTFChars(path, raw);
    return env->NewStringUTF(dec->open(p).c_str());
}

JNIEXPORT jint JNICALL
Java_com_example_audio_engine_OpenMptNativeBridge_nativeReadStereoFloat(
    JNIEnv* env, jobject /*thiz*/, jlong handle, jfloatArray outBuffer, jint maxFrames
) {
    auto* dec = asMpt(handle);
    if (!dec || !outBuffer || maxFrames <= 0) return -1;
    jfloat* ptr = env->GetFloatArrayElements(outBuffer, nullptr);
    if (!ptr) return -1;
    const jint n = dec->readStereoFloat(ptr, maxFrames);
    env->ReleaseFloatArrayElements(outBuffer, ptr, 0);
    return n;
}

JNIEXPORT jboolean JNICALL
Java_com_example_audio_engine_OpenMptNativeBridge_nativeSeekToMs(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jlong targetMs
) {
    auto* dec = asMpt(handle);
    return (dec && dec->seekToMs(targetMs)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_audio_engine_OpenMptNativeBridge_nativeDestroy(JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    if (auto* dec = asMpt(handle)) {
        dec->close();
        delete dec;
    }
}

} // extern "C"
