package com.mage241.isaacandroid

/** JNI bridge to the C++ simulation core. */
internal object NativeEngine {
    init { System.loadLibrary("isaac_android") }

    external fun nativeCreateWorld(): Long
    external fun nativeSetInput(handle: Long, moveX: Float, moveY: Float, shootX: Float, shootY: Float)
    external fun nativeTick(handle: Long, deltaSeconds: Float)
    external fun nativePlayerX(handle: Long): Float
    external fun nativePlayerY(handle: Long): Float
    external fun nativeDestroyWorld(handle: Long)
}
