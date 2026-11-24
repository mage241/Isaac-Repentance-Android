package com.mage241.isaacandroid

import android.content.Context
import android.os.Build

/**
 * Reports Android device capabilities relevant to choosing a native execution backend.
 * This is device inventory only; it does not claim that x86 Windows execution is supported.
 */
object DeviceRuntimeCapabilities {
    fun summary(context: Context): String {
        val supportedAbis = Build.SUPPORTED_ABIS.joinToString().ifBlank { "unknown" }
        val supported32BitAbis = Build.SUPPORTED_32_BIT_ABIS
            .joinToString().ifBlank { "none reported" }
        val vulkan = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            context.packageManager.hasSystemFeature("android.hardware.vulkan.level")
                .toString()
        } else {
            "not queryable"
        }
        return buildString {
            append("Android API: ").append(Build.VERSION.SDK_INT)
            append("\nDevice ABIs: ").append(supportedAbis)
            append("\n32-bit ABIs: ").append(supported32BitAbis)
            append("\nVulkan feature: ").append(vulkan)
        }
    }
}
