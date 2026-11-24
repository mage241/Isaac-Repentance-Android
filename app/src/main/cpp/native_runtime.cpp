#include <jni.h>
#include <android/log.h>

#include <atomic>

namespace {
constexpr char kLogTag[] = "IsaacNativeRuntime";
constexpr jint kNativeApiVersion = 1;
constexpr char kNotInitialized[] = "Native host is loaded but not initialized.";
constexpr char kInitialized[] =
    "Native host initialized (API 1). CPU/Windows compatibility backend is not configured.";

std::atomic<bool> g_initialized{false};
}

extern "C" JNIEXPORT jint JNICALL
Java_com_mage241_isaacandroid_NativeRuntime_nativeApiVersion(
    JNIEnv* /* env */, jobject /* thiz */) {
    return kNativeApiVersion;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_mage241_isaacandroid_NativeRuntime_nativeInitialize(
    JNIEnv* env, jobject /* thiz */) {
    g_initialized.store(true, std::memory_order_release);
    __android_log_print(ANDROID_LOG_INFO, kLogTag, "Native host initialized (API %d).",
                        kNativeApiVersion);
    return env->NewStringUTF(kInitialized);
}

extern "C" JNIEXPORT void JNICALL
Java_com_mage241_isaacandroid_NativeRuntime_nativeShutdown(
    JNIEnv* /* env */, jobject /* thiz */) {
    g_initialized.store(false, std::memory_order_release);
    __android_log_print(ANDROID_LOG_INFO, kLogTag, "Native host shut down.");
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_mage241_isaacandroid_NativeRuntime_nativeStatus(
    JNIEnv* env, jobject /* thiz */) {
    const char* status = g_initialized.load(std::memory_order_acquire)
        ? kInitialized
        : kNotInitialized;
    __android_log_print(ANDROID_LOG_INFO, kLogTag, "%s", status);
    return env->NewStringUTF(status);
}
