#include <jni.h>
#include <android/log.h>

namespace {
constexpr char kLogTag[] = "IsaacNativeRuntime";
constexpr char kStatus[] =
    "Native Android host loaded. CPU/Windows compatibility backend not selected yet.";
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_mage241_isaacandroid_NativeRuntime_nativeStatus(JNIEnv* env, jobject /* thiz */) {
    __android_log_print(ANDROID_LOG_INFO, kLogTag, "%s", kStatus);
    return env->NewStringUTF(kStatus);
}
