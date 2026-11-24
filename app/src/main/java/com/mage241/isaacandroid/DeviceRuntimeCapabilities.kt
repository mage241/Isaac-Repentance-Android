package com.mage241.isaacandroid

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.util.Locale

/**
 * Reports Android device capabilities relevant to choosing a native execution backend.
 * This is device inventory only; it does not claim that x86 Windows execution is supported.
 */
object DeviceRuntimeCapabilities {
    fun summary(context: Context): String {
        val supportedAbis = Build.SUPPORTED_ABIS.joinToString().ifBlank { "unknown" }
        val supported32BitAbis = Build.SUPPORTED_32_BIT_ABIS
            .joinToString().ifBlank { "none reported" }
        val memory = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager)
            .getMemoryInfo(memory)
        val totalRamGb = memory.totalMem / (1024.0 * 1024.0 * 1024.0)

        val features = context.packageManager.systemAvailableFeatures
        val vulkanLevel = features.firstOrNull {
            it.name == PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL
        }?.version
        val vulkanVersion = features.firstOrNull {
            it.name == PackageManager.FEATURE_VULKAN_HARDWARE_VERSION
        }?.version
        val vulkanVersionText = vulkanVersion?.let { encoded ->
            val major = encoded shr 22
            val minor = (encoded shr 12) and 0x3ff
            val patch = encoded and 0xfff
            "$major.$minor.$patch"
        } ?: "not reported"

        return buildString {
            append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
            append("\nAndroid API: ").append(Build.VERSION.SDK_INT)
            append("\nDevice ABIs: ").append(supportedAbis)
            append("\n32-bit ABIs: ").append(supported32BitAbis)
            append("\nRAM: ").append(String.format(Locale.US, "%.1f GB", totalRamGb))
            append("\nVulkan level: ").append(vulkanLevel?.toString() ?: "not reported")
            append("\nVulkan version: ").append(vulkanVersionText)
        }
    }
}
