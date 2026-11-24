#include <jni.h>
#include <android/log.h>

#include "native_runtime_state.h"
#include "j511_pe_inspector.h"

#include <vector>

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


extern "C" JNIEXPORT jstring JNICALL
Java_com_mage241_isaacandroid_NativeRuntime_nativeInspectExecutable(
    JNIEnv* env, jobject /* thiz */, jbyteArray bytes) {
    if (bytes == nullptr) {
        return env->NewStringUTF("No executable data was supplied.");
    }
    const jsize length = env->GetArrayLength(bytes);
    if (length <= 0) {
        return env->NewStringUTF("The executable file is empty.");
    }
    std::vector<uint8_t> data(static_cast<size_t>(length));
    env->GetByteArrayRegion(bytes, 0, length,
                            reinterpret_cast<jbyte*>(data.data()));
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        return env->NewStringUTF("Could not read executable data.");
    }
    const auto result = isaac::runtime::inspectJ511Pe(data.data(), data.size());
    return env->NewStringUTF(result.message);
}
