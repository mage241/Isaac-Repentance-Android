package com.mage241.isaacandroid

/**
 * Versioned JNI boundary to the native Android host.
 *
 * API 1 currently provides host lifecycle and J511 PE inspection only. It does not
 * execute the game; the planned route is static recompilation to Android ARM64 code.
 */
object NativeRuntime {
    const val EXPECTED_API_VERSION = 1

    private val loadError: String?

    init {
        loadError = try {
            System.loadLibrary("isaac_runtime")
            null
        } catch (error: UnsatisfiedLinkError) {
            error.message ?: "Native library could not be loaded"
        }
    }

    private external fun nativeApiVersion(): Int
    private external fun nativeInitialize(): String
    private external fun nativeShutdown()
    private external fun nativeStatus(): String
    private external fun nativeInspectExecutable(bytes: ByteArray): String

    fun initialize(): String = loadError?.let { "Native host unavailable: $it" }
        ?: runCatching {
            val version = nativeApiVersion()
            if (version != EXPECTED_API_VERSION) {
                "Native host API mismatch: expected $EXPECTED_API_VERSION, got $version"
            } else {
                nativeInitialize()
            }
        }.getOrElse {
            "Native host error: ${it.message ?: "unknown error"}"
        }

    fun inspectExecutable(bytes: ByteArray): String = loadError?.let { "Native inspector unavailable: $it" }
        ?: runCatching { nativeInspectExecutable(bytes) }.getOrElse {
            "Native inspector error: ${it.message ?: "unknown error"}"
        }

    fun shutdown() {
        if (loadError == null) runCatching { nativeShutdown() }
    }

    fun status(): String = loadError?.let { "Native host unavailable: $it" }
        ?: runCatching { nativeStatus() }.getOrElse {
            "Native host error: ${it.message ?: "unknown error"}"
        }
}
