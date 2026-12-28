#include <jni.h>
#include <string>
#include "OboeEngine.h"

namespace {
antu::OboeEngine* fromHandle(jlong handle) {
    return reinterpret_cast<antu::OboeEngine*>(handle);
}
} // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_example_audio_engine_OboeNativeEngine_nativeProbeCapabilities(JNIEnv* env, jclass /*clazz*/) {
    std::string report = antu::OboeEngine::probeCapabilities();
    return env->NewStringUTF(report.c_str());
}

JNIEXPORT jlong JNICALL
Java_com_example_audio_engine_OboeNativeEngine_nativeCreate(JNIEnv* /*env*/, jclass /*clazz*/) {
    return reinterpret_cast<jlong>(new antu::OboeEngine());
}

JNIEXPORT jstring JNICALL
Java_com_example_audio_engine_OboeNativeEngine_nativeOpen(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong handle,
    jint sampleRateHz,
    jint deviceId,
    jboolean lowLatency,
    jboolean requestFloat
) {
    auto* engine = fromHandle(handle);
    if (!engine) return env->NewStringUTF("ERR|Null Oboe engine handle");

    antu::OboeStreamInfo info = engine->openStream(sampleRateHz, deviceId, lowLatency, requestFloat);
    if (!info.ok) {
        std::string err = "ERR|" + info.errorMessage;
        return env->NewStringUTF(err.c_str());
    }

    // Format: OK|sampleRate|bufferFrames|framesPerBurst|audioApi|sharingMode|formatLabel
    std::string payload = "OK|" +
                          std::to_string(info.sampleRate) + "|" +
                          std::to_string(info.bufferCapacityFrames) + "|" +
                          std::to_string(info.framesPerBurst) + "|" +
                          info.audioApi + "|" +
                          info.sharingMode + "|" +
                          info.formatLabel;
    return env->NewStringUTF(payload.c_str());
}

JNIEXPORT void JNICALL
Java_com_example_audio_engine_OboeNativeEngine_nativePlay(JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    if (auto* engine = fromHandle(handle)) engine->play();
}

JNIEXPORT void JNICALL
Java_com_example_audio_engine_OboeNativeEngine_nativePause(JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    if (auto* engine = fromHandle(handle)) engine->pause();
}

JNIEXPORT void JNICALL
Java_com_example_audio_engine_OboeNativeEngine_nativeStop(JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    if (auto* engine = fromHandle(handle)) engine->stop();
}

JNIEXPORT void JNICALL
Java_com_example_audio_engine_OboeNativeEngine_nativeFlush(JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    if (auto* engine = fromHandle(handle)) engine->flush();
}

JNIEXPORT void JNICALL
Java_com_example_audio_engine_OboeNativeEngine_nativeSetVolume(JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jfloat volume) {
    if (auto* engine = fromHandle(handle)) engine->setVolume(volume);
}

JNIEXPORT void JNICALL
Java_com_example_audio_engine_OboeNativeEngine_nativeSetDevice(JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint deviceId) {
    if (auto* engine = fromHandle(handle)) engine->setPreferredDevice(deviceId);
}

JNIEXPORT jint JNICALL
Java_com_example_audio_engine_OboeNativeEngine_nativeWriteStereoFloat(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong handle,
    jfloatArray buffer,
    jint frameCount
) {
    auto* engine = fromHandle(handle);
    if (!engine || !buffer || frameCount <= 0) return 0;

    jfloat* ptr = env->GetFloatArrayElements(buffer, nullptr);
    if (!ptr) return 0;

    const jint written = engine->writeStereoFloat(ptr, frameCount);
    env->ReleaseFloatArrayElements(buffer, ptr, JNI_ABORT);
    return written;
}

JNIEXPORT jint JNICALL
Java_com_example_audio_engine_OboeNativeEngine_nativeGetUnderrunCount(JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    auto* engine = fromHandle(handle);
    return engine ? engine->getUnderrunCount() : 0;
}

JNIEXPORT jlong JNICALL
Java_com_example_audio_engine_OboeNativeEngine_nativeGetPlaybackHeadFrames(JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    auto* engine = fromHandle(handle);
    return engine ? engine->getPlaybackHeadFrames() : 0L;
}

JNIEXPORT jint JNICALL
Java_com_example_audio_engine_OboeNativeEngine_nativeGetQueuedFrames(JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    auto* engine = fromHandle(handle);
    return engine ? engine->getQueuedFrames() : 0;
}

JNIEXPORT void JNICALL
Java_com_example_audio_engine_OboeNativeEngine_nativeDestroy(JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    if (auto* engine = fromHandle(handle)) {
        engine->release();
        delete engine;
    }
}

} // extern "C"
