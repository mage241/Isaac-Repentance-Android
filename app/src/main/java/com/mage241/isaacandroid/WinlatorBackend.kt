package com.mage241.isaacandroid

import android.content.Context
import java.io.File
import java.io.RandomAccessFile

/**
 * Validates the on-device Winlator-style userspace before attempting to start it.
 * This does not download or bundle proprietary game files or backend binaries.
 */
object WinlatorBackend {
    private const val ROOTFS_DIR = "winlator-rootfs"
    private const val BOX64_PATH = "usr/local/bin/box64"
    private const val WINE_PATH = "opt/wine/bin/wine"
    private const val WINE64_PATH = "opt/wine/bin/wine64"
    private const val WINE_I386_DIR = "opt/wine/lib/wine/i386-windows"
    private const val WINE_X64_DIR = "opt/wine/lib/wine/x86_64-windows"
    private const val GUEST_LIB_DIR = "lib/x86_64-linux-gnu"

    data class Report(val ready: Boolean, val summary: String, val missing: List<String>)

    fun root(context: Context): File = File(context.filesDir, ROOTFS_DIR)

    fun inspect(context: Context): Report {
        val root = root(context)
        val missing = mutableListOf<String>()
        if (!android.os.Build.SUPPORTED_ABIS.any { it == "arm64-v8a" }) {
            missing += "Android arm64-v8a host support"
        }

        val box64 = File(root, BOX64_PATH)
        val wine = File(root, WINE_PATH)
        val wine64 = File(root, WINE64_PATH)
        val i386 = File(root, WINE_I386_DIR)
        val x64 = File(root, WINE_X64_DIR)
        val guestLibs = File(root, GUEST_LIB_DIR)

        if (!box64.isFile) missing += BOX64_PATH
        else {
            if (!box64.canExecute()) missing += "$BOX64_PATH (not executable)"
            if (elfMachine(box64) != ELF_AARCH64) missing += "$BOX64_PATH (expected AArch64 ELF)"
        }
        if (!wine.isFile) missing += WINE_PATH
        val wineLoader = if (wine64.isFile) wine64 else wine
        if (!wineLoader.isFile) missing += WINE64_PATH
        else {
            if (!wineLoader.canExecute()) missing += "${wineLoader.relativeTo(root).path} (not executable)"
            if (elfMachine(wineLoader) != ELF_X86_64) {
                missing += "${wineLoader.relativeTo(root).path} (expected x86_64 ELF)"
            }
        }
        if (!i386.isDirectory || i386.list()?.isEmpty() != false) {
            missing += "$WINE_I386_DIR (32-bit Windows modules)"
        }
        if (!x64.isDirectory || x64.list()?.isEmpty() != false) {
            missing += "$WINE_X64_DIR (64-bit Windows modules)"
        }
        if (!guestLibs.isDirectory || guestLibs.list()?.isEmpty() != false) {
            missing += GUEST_LIB_DIR
        }

        return if (missing.isEmpty()) {
            Report(true, "Backend files detected; a real J511 launch test is still required.", emptyList())
        } else {
            Report(false, "Winlator backend not ready (${missing.size} requirements missing).", missing)
        }
    }

    private fun elfMachine(file: File): Int? = try {
        RandomAccessFile(file, "r").use { input ->
            if (input.readUnsignedByte() != 0x7f ||
                input.readUnsignedByte() != 'E'.code ||
                input.readUnsignedByte() != 'L'.code ||
                input.readUnsignedByte() != 'F'.code
            ) return null
            if (input.readUnsignedByte() != ELFCLASS64 ||
                input.readUnsignedByte() != ELFDATA2LSB
            ) return null
            input.seek(18)
            val low = input.readUnsignedByte()
            val high = input.readUnsignedByte()
            low or (high shl 8)
        }
    } catch (_: Exception) {
        null
    }

    private const val ELFCLASS64 = 2
    private const val ELFDATA2LSB = 1
    private const val ELF_AARCH64 = 183
    private const val ELF_X86_64 = 62
}
