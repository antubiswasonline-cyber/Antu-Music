#include <jni.h>
#include <mutex>
#include <string>
#include <unistd.h>
#include "FFmpegDecoder.h"

namespace {
antu::FFmpegDecoder* fromHandle(jlong handle) {
    return reinterpret_cast<antu::FFmpegDecoder*>(handle);
}

std::mutex gStdioMutex;
int gSavedStdoutFd = -1;
int gSavedStderrFd = -1;
} // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_example_audio_engine_FfmpegNativeBridge_nativeIsLinked(JNIEnv* /*env*/, jclass /*clazz*/) {
    return antu::FFmpegDecoder::isLinked() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_example_audio_engine_FfmpegNativeBridge_nativeProbeInfo(JNIEnv* env, jclass /*clazz*/) {
    std::string info = antu::FFmpegDecoder::probeInfo();
    return env->NewStringUTF(info.c_str());
}

JNIEXPORT jlong JNICALL
Java_com_example_audio_engine_FfmpegNativeBridge_nativeCreate(JNIEnv* /*env*/, jclass /*clazz*/) {
    return reinterpret_cast<jlong>(new antu::FFmpegDecoder());
}

JNIEXPORT jstring JNICALL
Java_com_example_audio_engine_FfmpegNativeBridge_nativeOpen(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong handle,
    jstring pathOrUrl,
    jint targetSampleRateHz,
    jint outputFormatOrdinal
) {
    auto* dec = fromHandle(handle);
    if (!dec || !pathOrUrl) return env->NewStringUTF("ERR|Invalid FFmpeg handle or path");

    const char* rawPath = env->GetStringUTFChars(pathOrUrl, nullptr);
    if (!rawPath) return env->NewStringUTF("ERR|Failed to read path string");
    std::string path(rawPath);
    env->ReleaseStringUTFChars(pathOrUrl, rawPath);

    const auto fmt = static_cast<antu::FfmpegOutputFormat>(outputFormatOrdinal);
    antu::FfmpegStreamInfo info = dec->open(path, targetSampleRateHz, fmt);
    if (!info.ok) {
        std::string err = "ERR|" + info.errorMessage;
        return env->NewStringUTF(err.c_str());
    }

    // Format: OK|sampleRate|channels|bitDepth|durationMs|codecName
    std::string payload = "OK|" +
                          std::to_string(info.sampleRateHz) + "|" +
                          std::to_string(info.channels) + "|" +
                          std::to_string(info.sourceBitDepth) + "|" +
                          std::to_string(info.durationMs) + "|" +
                          info.codecName;
    return env->NewStringUTF(payload.c_str());
}

JNIEXPORT jint JNICALL
Java_com_example_audio_engine_FfmpegNativeBridge_nativeDecodeStereoFloat(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong handle,
    jfloatArray outBuffer,
    jint maxFrames
) {
    auto* dec = fromHandle(handle);
    if (!dec || !outBuffer || maxFrames <= 0) return -1;
    jfloat* ptr = env->GetFloatArrayElements(outBuffer, nullptr);
    if (!ptr) return -1;
    const jint decoded = dec->decodeToStereoFloat(ptr, maxFrames);
    env->ReleaseFloatArrayElements(outBuffer, ptr, 0);
    return decoded;
}

JNIEXPORT jint JNICALL
Java_com_example_audio_engine_FfmpegNativeBridge_nativeDecodePcmBytes(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong handle,
    jbyteArray outBuffer,
    jint maxFrames
) {
    auto* dec = fromHandle(handle);
    if (!dec || !outBuffer || maxFrames <= 0) return -1;
    jbyte* ptr = env->GetByteArrayElements(outBuffer, nullptr);
    if (!ptr) return -1;
    const jint decoded = dec->decodeToPcmBytes(reinterpret_cast<uint8_t*>(ptr), maxFrames);
    env->ReleaseByteArrayElements(outBuffer, ptr, 0);
    return decoded;
}

JNIEXPORT jboolean JNICALL
Java_com_example_audio_engine_FfmpegNativeBridge_nativeSeekToMs(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jlong targetMs
) {
    auto* dec = fromHandle(handle);
    return (dec && dec->seekToMs(targetMs)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_audio_engine_FfmpegNativeBridge_nativeDestroy(JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    if (auto* dec = fromHandle(handle)) {
        dec->close();
        delete dec;
    }
}

JNIEXPORT jboolean JNICALL
Java_com_example_audio_engine_FfmpegNativeBridge_nativeSaveStdio(JNIEnv* /*env*/, jclass /*clazz*/) {
    std::lock_guard<std::mutex> lock(gStdioMutex);
    if (gSavedStdoutFd >= 0 || gSavedStderrFd >= 0) {
        return JNI_FALSE;
    }
    const int outDup = dup(STDOUT_FILENO);
    const int errDup = dup(STDERR_FILENO);
    if (outDup < 0 && errDup < 0) {
        return JNI_FALSE;
    }
    gSavedStdoutFd = outDup;
    gSavedStderrFd = errDup;
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_com_example_audio_engine_FfmpegNativeBridge_nativeRestoreStdio(JNIEnv* /*env*/, jclass /*clazz*/) {
    std::lock_guard<std::mutex> lock(gStdioMutex);
    if (gSavedStdoutFd >= 0) {
        dup2(gSavedStdoutFd, STDOUT_FILENO);
        close(gSavedStdoutFd);
        gSavedStdoutFd = -1;
    }
    if (gSavedStderrFd >= 0) {
        dup2(gSavedStderrFd, STDERR_FILENO);
        close(gSavedStderrFd);
        gSavedStderrFd = -1;
    }
}

} // extern "C"
