#include <jni.h>
#include <algorithm>
#include <cstdint>
#include <string>
#include <vector>
#include <FLAC/format.h>
#include <FLAC/stream_decoder.h>

namespace {

class NativeFlacDecoder {
public:
    NativeFlacDecoder() = default;
    ~NativeFlacDecoder() { close(); }

    static std::string versionString() {
        return FLAC__VERSION_STRING ? std::string(FLAC__VERSION_STRING) : "unknown";
    }

    std::string open(const std::string& path) {
        close();
        decoder_ = FLAC__stream_decoder_new();
        if (!decoder_) return "ERR|Failed to allocate FLAC__StreamDecoder";

        FLAC__stream_decoder_set_metadata_respond(decoder_, FLAC__METADATA_TYPE_STREAMINFO);
        const FLAC__StreamDecoderInitStatus st = FLAC__stream_decoder_init_file(
            decoder_,
            path.c_str(),
            &NativeFlacDecoder::onWrite,
            &NativeFlacDecoder::onMetadata,
            &NativeFlacDecoder::onError,
            this
        );
        if (st != FLAC__STREAM_DECODER_INIT_STATUS_OK) {
            const char* errStr = FLAC__StreamDecoderInitStatusString[st];
            close();
            return std::string("ERR|libFLAC init failed: ") + (errStr ? errStr : "unknown");
        }

        if (!FLAC__stream_decoder_process_until_end_of_metadata(decoder_) || sampleRate_ <= 0) {
            close();
            return "ERR|libFLAC failed to parse STREAMINFO metadata";
        }

        const int64_t durationMs = totalSamples_ > 0
            ? static_cast<int64_t>((totalSamples_ * 1000ULL) / static_cast<uint64_t>(sampleRate_))
            : 0;

        return "OK|" + std::to_string(sampleRate_) + "|" +
               std::to_string(channels_) + "|" +
               std::to_string(bitsPerSample_) + "|" +
               std::to_string(durationMs) + "|FLAC " + versionString();
    }

    int readStereoFloat(float* outStereo, int maxFrames) {
        if (!decoder_ || !outStereo || maxFrames <= 0) return -1;

        while (availableFrames() < maxFrames && !eof_) {
            const FLAC__StreamDecoderState state = FLAC__stream_decoder_get_state(decoder_);
            if (state == FLAC__STREAM_DECODER_END_OF_STREAM ||
                state == FLAC__STREAM_DECODER_ABORTED ||
                state == FLAC__STREAM_DECODER_UNINITIALIZED) {
                eof_ = true;
                break;
            }
            if (!FLAC__stream_decoder_process_single(decoder_)) {
                eof_ = true;
                break;
            }
            if (FLAC__stream_decoder_get_state(decoder_) == FLAC__STREAM_DECODER_END_OF_STREAM) {
                eof_ = true;
            }
        }

        const int frames = std::min(maxFrames, availableFrames());
        if (frames <= 0) return -1;

        const size_t samples = static_cast<size_t>(frames) * 2;
        std::copy_n(fifo_.data() + readPos_, samples, outStereo);
        readPos_ += samples;
        if (readPos_ >= fifo_.size()) {
            fifo_.clear();
            readPos_ = 0;
        }
        return frames;
    }

    bool seekToMs(int64_t targetMs) {
        if (!decoder_ || sampleRate_ <= 0) return false;
        const int64_t clampedMs = std::max<int64_t>(0, targetMs);
        uint64_t targetSample = (static_cast<uint64_t>(clampedMs) * static_cast<uint64_t>(sampleRate_)) / 1000ULL;
        if (totalSamples_ > 0 && targetSample >= totalSamples_) {
            targetSample = totalSamples_ - 1;
        }
        fifo_.clear();
        readPos_ = 0;
        eof_ = false;
        const FLAC__bool ok = FLAC__stream_decoder_seek_absolute(decoder_, targetSample);
        if (!ok && FLAC__stream_decoder_get_state(decoder_) == FLAC__STREAM_DECODER_SEEK_ERROR) {
            FLAC__stream_decoder_flush(decoder_);
        }
        return ok != 0;
    }

    void close() {
        if (decoder_) {
            FLAC__stream_decoder_finish(decoder_);
            FLAC__stream_decoder_delete(decoder_);
            decoder_ = nullptr;
        }
        fifo_.clear();
        readPos_ = 0;
        eof_ = false;
        sampleRate_ = 0;
        channels_ = 0;
        bitsPerSample_ = 0;
        totalSamples_ = 0;
    }

private:
    int availableFrames() const {
        return static_cast<int>((fifo_.size() - readPos_) / 2);
    }

    static FLAC__StreamDecoderWriteStatus onWrite(
        const FLAC__StreamDecoder* /*decoder*/,
        const FLAC__Frame* frame,
        const FLAC__int32* const buffer[],
        void* clientData
    ) {
        auto* self = static_cast<NativeFlacDecoder*>(clientData);
        if (!self || !frame || !buffer) return FLAC__STREAM_DECODER_WRITE_STATUS_ABORT;

        const uint32_t blockSize = frame->header.blocksize;
        const uint32_t ch = frame->header.channels;
        const uint32_t bps = frame->header.bits_per_sample > 0 ? frame->header.bits_per_sample : 16;
        const float scale = (bps >= 32) ? (1.0f / 2147483648.0f) : (1.0f / static_cast<float>(1ULL << (bps - 1)));

        if (self->readPos_ > 0 && self->readPos_ * 2 >= self->fifo_.size()) {
            self->fifo_.erase(self->fifo_.begin(), self->fifo_.begin() + static_cast<ptrdiff_t>(self->readPos_));
            self->readPos_ = 0;
        }

        const size_t oldSize = self->fifo_.size();
        self->fifo_.resize(oldSize + static_cast<size_t>(blockSize) * 2);
        float* dst = self->fifo_.data() + oldSize;

        for (uint32_t i = 0; i < blockSize; ++i) {
            const float l = (ch >= 1) ? std::clamp(static_cast<float>(buffer[0][i]) * scale, -1.0f, 1.0f) : 0.0f;
            const float r = (ch >= 2) ? std::clamp(static_cast<float>(buffer[1][i]) * scale, -1.0f, 1.0f) : l;
            dst[i * 2] = l;
            dst[i * 2 + 1] = r;
        }
        return FLAC__STREAM_DECODER_WRITE_STATUS_CONTINUE;
    }

    static void onMetadata(
        const FLAC__StreamDecoder* /*decoder*/,
        const FLAC__StreamMetadata* metadata,
        void* clientData
    ) {
        auto* self = static_cast<NativeFlacDecoder*>(clientData);
        if (!self || !metadata) return;
        if (metadata->type == FLAC__METADATA_TYPE_STREAMINFO) {
            self->sampleRate_ = static_cast<int>(metadata->data.stream_info.sample_rate);
            self->channels_ = static_cast<int>(metadata->data.stream_info.channels);
            self->bitsPerSample_ = static_cast<int>(metadata->data.stream_info.bits_per_sample);
            self->totalSamples_ = metadata->data.stream_info.total_samples;
        }
    }

    static void onError(
        const FLAC__StreamDecoder* /*decoder*/,
        FLAC__StreamDecoderErrorStatus /*status*/,
        void* /*clientData*/
    ) {
        // Non-fatal frame errors let stream decoder resync cleanly.
    }

    FLAC__StreamDecoder* decoder_ = nullptr;
    std::vector<float> fifo_;
    size_t readPos_ = 0;
    bool eof_ = false;
    int sampleRate_ = 0;
    int channels_ = 0;
    int bitsPerSample_ = 0;
    uint64_t totalSamples_ = 0;
};

NativeFlacDecoder* asFlac(jlong h) { return reinterpret_cast<NativeFlacDecoder*>(h); }

} // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_example_audio_engine_FlacNativeBridge_nativeGetVersion(JNIEnv* env, jclass /*clazz*/) {
    return env->NewStringUTF(NativeFlacDecoder::versionString().c_str());
}

JNIEXPORT jlong JNICALL
Java_com_example_audio_engine_FlacNativeBridge_nativeCreate(JNIEnv* /*env*/, jclass /*clazz*/) {
    return reinterpret_cast<jlong>(new NativeFlacDecoder());
}

JNIEXPORT jstring JNICALL
Java_com_example_audio_engine_FlacNativeBridge_nativeOpen(JNIEnv* env, jobject /*thiz*/, jlong handle, jstring path) {
    auto* dec = asFlac(handle);
    if (!dec || !path) return env->NewStringUTF("ERR|Invalid handle or path");
    const char* raw = env->GetStringUTFChars(path, nullptr);
    if (!raw) return env->NewStringUTF("ERR|Failed to read path");
    std::string p(raw);
    env->ReleaseStringUTFChars(path, raw);
    return env->NewStringUTF(dec->open(p).c_str());
}

JNIEXPORT jint JNICALL
Java_com_example_audio_engine_FlacNativeBridge_nativeReadStereoFloat(
    JNIEnv* env, jobject /*thiz*/, jlong handle, jfloatArray outBuffer, jint maxFrames
) {
    auto* dec = asFlac(handle);
    if (!dec || !outBuffer || maxFrames <= 0) return -1;
    jfloat* ptr = env->GetFloatArrayElements(outBuffer, nullptr);
    if (!ptr) return -1;
    const jint n = dec->readStereoFloat(ptr, maxFrames);
    env->ReleaseFloatArrayElements(outBuffer, ptr, 0);
    return n;
}

JNIEXPORT jboolean JNICALL
Java_com_example_audio_engine_FlacNativeBridge_nativeSeekToMs(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jlong targetMs
) {
    auto* dec = asFlac(handle);
    return (dec && dec->seekToMs(targetMs)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_audio_engine_FlacNativeBridge_nativeDestroy(JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    if (auto* dec = asFlac(handle)) {
        dec->close();
        delete dec;
    }
}

} // extern "C"
