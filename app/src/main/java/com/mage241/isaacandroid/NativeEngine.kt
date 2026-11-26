package com.mage241.isaacandroid

/** JNI bridge to the C++ simulation core. */
internal object NativeEngine {
    init { System.loadLibrary("isaac_android") }

    external fun nativeCreateWorld(): Long
    external fun nativeSetInput(handle: Long, moveX: Float, moveY: Float, shootX: Float, shootY: Float)
    external fun nativeTick(handle: Long, deltaSeconds: Float)
    external fun nativeClearRoom(handle: Long)
    external fun nativeSetPlayerHealth(handle: Long, health: Float): Boolean
    external fun nativeSpawnEnemy(handle: Long, x: Float, y: Float, health: Float): Int
    /** Packed records: kind, id, x, y, radius, health. */
    external fun nativeSnapshot(handle: Long): FloatArray
    external fun nativePlayerHealth(handle: Long): Float
    external fun nativePlayerX(handle: Long): Float
    external fun nativePlayerY(handle: Long): Float
    external fun nativeDestroyWorld(handle: Long)
}
