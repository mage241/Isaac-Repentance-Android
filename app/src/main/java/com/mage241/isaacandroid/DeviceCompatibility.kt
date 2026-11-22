package com.mage241.isaacandroid

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.util.Locale

/**
 * Read-only diagnostics used to decide which Windows compatibility runtime
 * could be viable on this Android device. This does not claim compatibility.
 */
object DeviceCompatibility {
    fun createReport(context: Context): String {
        val memory = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager)
            .getMemoryInfo(memory)

        val abis = Build.SUPPORTED_ABIS.joinToString()
        val soc = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else Build.HARDWARE
        val pm = context.packageManager
        val vulkanLevel = pm.systemAvailableFeatures
            .firstOrNull { it.name == PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL }
            ?.version
        val vulkanVersion = pm.systemAvailableFeatures
            .firstOrNull { it.name == PackageManager.FEATURE_VULKAN_HARDWARE_VERSION }
            ?.version
        val ramGb = memory.totalMem / (1024.0 * 1024.0 * 1024.0)

        return buildString {
            appendLine("DEVICE COMPATIBILITY")
            appendLine("Model: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Chipset: ${soc.ifBlank { "Not reported by Android" }}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("CPU ABI: $abis")
            appendLine(String.format(Locale.US, "RAM: %.1f GB", ramGb))
            append("Vulkan: ")
            if (vulkanLevel == null || vulkanVersion == null) {
                append("Hardware feature not reported")
            } else {
                append("level $vulkanLevel, version $vulkanVersion")
            }
        }
    }
}
