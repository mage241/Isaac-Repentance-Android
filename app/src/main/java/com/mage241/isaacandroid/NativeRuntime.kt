package com.mage241.isaacandroid

/**
 * Small, versioned boundary to the native runtime host.
 *
 * This is only a JNI/CMake smoke test. It does not execute Windows or x86 game code.
 */
object NativeRuntime {
    private val loadError: String?

    init {
        loadError = try {
            System.loadLibrary("isaac_runtime")
            null
        } catch (error: UnsatisfiedLinkError) {
            error.message ?: "Native library could not be loaded"
        }
    }

    private external fun nativeStatus(): String

    fun status(): String = loadError?.let { "Native host unavailable: $it" }
        ?: runCatching { nativeStatus() }.getOrElse {
            "Native host error: ${it.message ?: "unknown error"}"
        }
}
