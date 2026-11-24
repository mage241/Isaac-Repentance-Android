#include <jni.h>
#include <android/log.h>

#include "native_runtime_state.h"

namespace {
constexpr char kLogTag[] = "IsaacNativeRuntime";
}

extern "C" JNIEXPORT jint JNICALL
Java_com_mage241_isaacandroid_NativeRuntime_nativeApiVersion(
    JNIEnv* /* env */, jobject /* thiz */) {
    return isaac::runtime::kNativeApiVersion;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_mage241_isaacandroid_NativeRuntime_nativeInitialize(
    JNIEnv* env, jobject /* thiz */) {
    auto& state = isaac::runtime::hostState();
    state.initialize();
    __android_log_print(ANDROID_LOG_INFO, kLogTag, "Native host initialized (API %d).",
                        isaac::runtime::kNativeApiVersion);
    return env->NewStringUTF(state.status());
}

extern "C" JNIEXPORT void JNICALL
Java_com_mage241_isaacandroid_NativeRuntime_nativeShutdown(
    JNIEnv* /* env */, jobject /* thiz */) {
    isaac::runtime::hostState().shutdown();
    __android_log_print(ANDROID_LOG_INFO, kLogTag, "Native host shut down.");
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_mage241_isaacandroid_NativeRuntime_nativeStatus(
    JNIEnv* env, jobject /* thiz */) {
    const char* status = isaac::runtime::hostState().status();
    __android_log_print(ANDROID_LOG_INFO, kLogTag, "%s", status);
    return env->NewStringUTF(status);
}
