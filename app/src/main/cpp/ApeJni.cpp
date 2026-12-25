#include <jni.h>
#include <algorithm>
#include <cstdint>
#include <cstring>
#include <string>
#include <vector>

// Clean C ABI declarations matching the verified exported symbols in libMAC.so (Monkey's Audio 13.72 SDK, 3-Clause BSD).
// Avoids including internal Windows/MACLib.h wrapper headers.
extern "C" {
    const char* GetLibraryVersionString(void);
    void* c_APEDecompress_Create(const char* pFilename, int* pErrorCode);
    void c_APEDecompress_Destroy(void* hAPEDecompress);
    int c_APEDecompress_GetData(void* hAPEDecompress, unsigned char* pBuffer, int64_t nBlocks, int64_t* pBlocksRetrieved);
    int c_APEDecompress_Seek(void* hAPEDecompress, int64_t nBlockOffset);
    int64_t c_APEDecompress_GetInfo(void* hAPEDecompress, int Field, int64_t nParam1, int64_t nParam2);
}

namespace {

constexpr int APE_INFO_FORMAT_FLAGS     = 1002;
constexpr int APE_INFO_SAMPLE_RATE      = 1003;
constexpr int APE_INFO_BITS_PER_SAMPLE  = 1004;
constexpr int APE_INFO_BYTES_PER_SAMPLE = 1005;
constexpr int APE_INFO_CHANNELS         = 1006;
constexpr int APE_INFO_BLOCK_ALIGN      = 1007;
constexpr int APE_INFO_TOTAL_BLOCKS     = 1016;
constexpr int APE_INFO_LENGTH_MS        = 1017;
constexpr int64_t APE_FORMAT_FLAG_FLOATING_POINT = 0x0400;

inline float readSampleNormalized(const uint8_t* p, int bytesPerSample, bool isFloat) {
    if (isFloat && bytesPerSample == 4) {
        float v = 0.0f;
        std::memcpy(&v, p, sizeof(float));
        return std::clamp(v, -1.0f, 1.0f);
    }
    switch (bytesPerSample) {
        case 1:
            return std::clamp((static_cast<int>(p[0]) - 128) / 128.0f, -1.0f, 1.0f);
        case 2: {
            const int16_t s = static_cast<int16_t>(uint16_t(p[0]) | (uint16_t(p[1]) << 8));
            return static_cast<float>(s) / 32768.0f;
        }
        case 3: {
            int32_t s = static_cast<int32_t>(uint32_t(p[0]) | (uint32_t(p[1]) << 8) | (uint32_t(p[2]) << 16));
            if (s & 0x00800000) s |= 0xFF000000;
            return static_cast<float>(s) / 8388608.0f;
        }
        case 4: {
            const int32_t s = static_cast<int32_t>(
                uint32_t(p[0]) | (uint32_t(p[1]) << 8) | (uint32_t(p[2]) << 16) | (uint32_t(p[3]) << 24)
            );
            return static_cast<float>(s) / 2147483648.0f;
        }
        default:
            return 0.0f;
    }
}

class NativeApeDecoder {
public:
    NativeApeDecoder() = default;
    ~NativeApeDecoder() { close(); }

    static std::string versionString() {
        const char* v = GetLibraryVersionString();
        return v ? std::string(v) : "unknown";
    }

    std::string open(const std::string& path) {
        close();
        int err = 0;
        handle_ = c_APEDecompress_Create(path.c_str(), &err);
        if (!handle_ || err != 0) {
            close();
            return "ERR|Monkey's Audio open failed (code=" + std::to_string(err) + ")";
        }

        sampleRate_ = static_cast<int>(c_APEDecompress_GetInfo(handle_, APE_INFO_SAMPLE_RATE, 0, 0));
        bitsPerSample_ = static_cast<int>(c_APEDecompress_GetInfo(handle_, APE_INFO_BITS_PER_SAMPLE, 0, 0));
        bytesPerSample_ = static_cast<int>(c_APEDecompress_GetInfo(handle_, APE_INFO_BYTES_PER_SAMPLE, 0, 0));
        channels_ = static_cast<int>(c_APEDecompress_GetInfo(handle_, APE_INFO_CHANNELS, 0, 0));
        blockAlign_ = static_cast<int>(c_APEDecompress_GetInfo(handle_, APE_INFO_BLOCK_ALIGN, 0, 0));
        totalBlocks_ = c_APEDecompress_GetInfo(handle_, APE_INFO_TOTAL_BLOCKS, 0, 0);
        const int64_t flags = c_APEDecompress_GetInfo(handle_, APE_INFO_FORMAT_FLAGS, 0, 0);
        isFloat_ = (flags & APE_FORMAT_FLAG_FLOATING_POINT) != 0;
        const int64_t lengthMs = c_APEDecompress_GetInfo(handle_, APE_INFO_LENGTH_MS, 0, 0);

        if (sampleRate_ <= 0 || channels_ <= 0 || bytesPerSample_ <= 0 || blockAlign_ <= 0) {
            close();
            return "ERR|Monkey's Audio returned invalid stream metadata";
        }
        const int64_t durationMs = lengthMs > 0
            ? lengthMs
            : (totalBlocks_ > 0 ? (totalBlocks_ * 1000LL) / sampleRate_ : 0);

        return "OK|" + std::to_string(sampleRate_) + "|" +
               std::to_string(channels_) + "|" +
               std::to_string(bitsPerSample_) + "|" +
               std::to_string(durationMs) + "|APE";
    }

    int readStereoFloat(float* outStereo, int maxFrames) {
        if (!handle_ || !outStereo || maxFrames <= 0) return -1;
        raw_.resize(static_cast<size_t>(maxFrames) * static_cast<size_t>(blockAlign_));
        int64_t retrieved = 0;
        const int rc = c_APEDecompress_GetData(handle_, raw_.data(), maxFrames, &retrieved);
        if (rc != 0 || retrieved <= 0) return -1;

        for (int64_t i = 0; i < retrieved; ++i) {
            const uint8_t* framePtr = raw_.data() + static_cast<size_t>(i) * static_cast<size_t>(blockAlign_);
            const float l = readSampleNormalized(framePtr, bytesPerSample_, isFloat_);
            const float r = (channels_ >= 2)
                ? readSampleNormalized(framePtr + bytesPerSample_, bytesPerSample_, isFloat_)
                : l;
            outStereo[i * 2] = l;
            outStereo[i * 2 + 1] = r;
        }
        return static_cast<int>(retrieved);
    }

    bool seekToMs(int64_t targetMs) {
        if (!handle_ || sampleRate_ <= 0) return false;
        const int64_t clampedMs = std::max<int64_t>(0, targetMs);
        int64_t block = (clampedMs * sampleRate_) / 1000LL;
        if (totalBlocks_ > 0 && block >= totalBlocks_) block = totalBlocks_ - 1;
        return c_APEDecompress_Seek(handle_, block) == 0;
    }

    void close() {
        if (handle_) {
            c_APEDecompress_Destroy(handle_);
            handle_ = nullptr;
        }
        raw_.clear();
        sampleRate_ = 0;
        bitsPerSample_ = 0;
        bytesPerSample_ = 0;
        channels_ = 0;
        blockAlign_ = 0;
        totalBlocks_ = 0;
        isFloat_ = false;
    }

private:
    void* handle_ = nullptr;
    std::vector<uint8_t> raw_;
    int sampleRate_ = 0;
    int bitsPerSample_ = 0;
    int bytesPerSample_ = 0;
    int channels_ = 0;
    int blockAlign_ = 0;
    int64_t totalBlocks_ = 0;
    bool isFloat_ = false;
};

NativeApeDecoder* asApe(jlong h) { return reinterpret_cast<NativeApeDecoder*>(h); }

} // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_example_audio_engine_ApeNativeBridge_nativeGetVersion(JNIEnv* env, jclass /*clazz*/) {
    return env->NewStringUTF(NativeApeDecoder::versionString().c_str());
}

JNIEXPORT jlong JNICALL
Java_com_example_audio_engine_ApeNativeBridge_nativeCreate(JNIEnv* /*env*/, jclass /*clazz*/) {
    return reinterpret_cast<jlong>(new NativeApeDecoder());
}

JNIEXPORT jstring JNICALL
Java_com_example_audio_engine_ApeNativeBridge_nativeOpen(JNIEnv* env, jobject /*thiz*/, jlong handle, jstring path) {
    auto* dec = asApe(handle);
    if (!dec || !path) return env->NewStringUTF("ERR|Invalid handle or path");
    const char* raw = env->GetStringUTFChars(path, nullptr);
    if (!raw) return env->NewStringUTF("ERR|Failed to read path");
    std::string p(raw);
    env->ReleaseStringUTFChars(path, raw);
    return env->NewStringUTF(dec->open(p).c_str());
}

JNIEXPORT jint JNICALL
Java_com_example_audio_engine_ApeNativeBridge_nativeReadStereoFloat(
    JNIEnv* env, jobject /*thiz*/, jlong handle, jfloatArray outBuffer, jint maxFrames
) {
    auto* dec = asApe(handle);
    if (!dec || !outBuffer || maxFrames <= 0) return -1;
    jfloat* ptr = env->GetFloatArrayElements(outBuffer, nullptr);
    if (!ptr) return -1;
    const jint n = dec->readStereoFloat(ptr, maxFrames);
    env->ReleaseFloatArrayElements(outBuffer, ptr, 0);
    return n;
}

JNIEXPORT jboolean JNICALL
Java_com_example_audio_engine_ApeNativeBridge_nativeSeekToMs(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jlong targetMs
) {
    auto* dec = asApe(handle);
    return (dec && dec->seekToMs(targetMs)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_audio_engine_ApeNativeBridge_nativeDestroy(JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    if (auto* dec = asApe(handle)) {
        dec->close();
        delete dec;
    }
}

} // extern "C"
