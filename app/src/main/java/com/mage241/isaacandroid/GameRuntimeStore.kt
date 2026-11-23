package com.mage241.isaacandroid

import android.content.Context
import android.net.Uri
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

/**
 * Stores a locally-built Repentance+ WebAssembly distribution.
 * Game-derived files stay in app-private storage and are never uploaded by the app.
 */
object GameRuntimeStore {
    private const val MAX_ENTRIES = 100_000
    private const val MAX_UNPACKED_BYTES = 3L * 1024L * 1024L * 1024L
    private val requiredFiles = listOf(
        "play.html",
        "play.mjs",
        "boot_web.mjs",
        "boot.mjs",
        "boot.wasm",
        "isaac.segs.bin",
        "instance_index.json",
        "dist.json"
    )

    fun directory(context: Context) = File(context.filesDir, "game-runtime")

    private fun isCompleteRuntime(root: File): Boolean =
        requiredFiles.all { File(root, it).isFile } &&
            File(root, "instance").isDirectory

    fun isInstalled(context: Context): Boolean = isCompleteRuntime(directory(context))

    /** True when this APK was built locally with a private runtime distribution. */
    fun hasBundledRuntime(context: Context): Boolean =
        context.assets.list("game-runtime")?.isNotEmpty() == true

    /**
     * Copies a runtime embedded by the local Gradle build into private app storage.
     * Existing user-imported runtimes are preserved and never silently overwritten.
     *
     * @return true if a bundled runtime was installed, false if none was bundled
     *         or a runtime was already installed.
     */
    @Throws(Exception::class)
    fun installBundledRuntime(context: Context): Boolean {
        if (isInstalled(context) || !hasBundledRuntime(context)) return false

        val staging = File(context.filesDir, "game-runtime-bundled")
        if (staging.exists()) staging.deleteRecursively()
        if (!staging.mkdirs()) throw IllegalStateException("Could not prepare bundled runtime storage.")

        try {
            copyAssetTree(context, "game-runtime", staging)
            if (!isCompleteRuntime(staging)) {
                throw IllegalArgumentException("The runtime bundled in this APK is incomplete.")
            }
            replaceRuntime(context, staging)
            return true
        } catch (error: Exception) {
            staging.deleteRecursively()
            throw error
        }
    }

    private fun copyAssetTree(context: Context, assetPath: String, target: File) {
        val children = context.assets.list(assetPath).orEmpty()
        if (children.isEmpty()) {
            target.parentFile?.let {
                if (!it.exists() && !it.mkdirs()) {
                    throw IllegalStateException("Could not create bundled runtime folder.")
                }
            }
            context.assets.open(assetPath).use { input ->
                FileOutputStream(target).use { output -> input.copyTo(output, 64 * 1024) }
            }
            return
        }

        if (!target.exists() && !target.mkdirs()) {
            throw IllegalStateException("Could not create bundled runtime folder.")
        }
        children.forEach { child ->
            copyAssetTree(context, "$assetPath/$child", File(target, child))
        }
    }

    @Throws(Exception::class)
    fun importZip(context: Context, uri: Uri): File {
        val resolver = context.contentResolver
        val input = resolver.openInputStream(uri)
            ?: throw IllegalArgumentException("Android could not open that ZIP file.")

        val temp = File(context.filesDir, "game-runtime-importing")
        if (temp.exists()) temp.deleteRecursively()
        if (!temp.mkdirs()) throw IllegalStateException("Could not create the import folder.")

        var entries = 0
        var totalBytes = 0L
        try {
            ZipInputStream(BufferedInputStream(input)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    entries++
                    if (entries > MAX_ENTRIES) throw IllegalArgumentException("The ZIP contains too many files.")

                    val rawName = entry.name.replace('\\\\', '/')
                    if (rawName.startsWith("/") || rawName.contains(':') ||
                        rawName.split('/').any { it == ".." }) {
                        throw IllegalArgumentException("The ZIP contains an unsafe file path.")
                    }

                    val target = File(temp, rawName).canonicalFile
                    val base = temp.canonicalFile.path + File.separator
                    if (!target.path.startsWith(base) && target != temp.canonicalFile) {
                        throw IllegalArgumentException("The ZIP contains an unsafe file path.")
                    }

                    if (entry.isDirectory) {
                        if (!target.exists() && !target.mkdirs()) {
                            throw IllegalStateException("Could not create a folder while importing.")
                        }
                    } else {
                        target.parentFile?.let {
                            if (!it.exists() && !it.mkdirs()) {
                                throw IllegalStateException("Could not create a folder while importing.")
                            }
                        }
                        FileOutputStream(target).use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val count = zip.read(buffer)
                                if (count < 0) break
                                totalBytes += count
                                if (totalBytes > MAX_UNPACKED_BYTES) {
                                    throw IllegalArgumentException("The extracted runtime is larger than 3 GB.")
                                }
                                output.write(buffer, 0, count)
                            }
                        }
                    }
                    zip.closeEntry()
                }
            }

            val candidate = if (File(temp, "play.html").isFile) {
                temp
            } else {
                temp.listFiles()?.filter { it.isDirectory && File(it, "play.html").isFile }?.singleOrNull()
            } ?: throw IllegalArgumentException(
                "This ZIP is not a game runtime build. It must contain the shipping files and instance/ folder."
            )

            if (!isCompleteRuntime(candidate)) {
                val missing = requiredFiles.filterNot { File(candidate, it).isFile }.toMutableList()
                if (!File(candidate, "instance").isDirectory) missing.add("instance/")
                throw IllegalArgumentException("The runtime ZIP is incomplete. Missing: " + missing.joinToString())
            }

            val staging = File(context.filesDir, "game-runtime-ready")
            if (staging.exists()) staging.deleteRecursively()
            if (candidate == temp) {
                if (!temp.renameTo(staging)) throw IllegalStateException("Could not finish preparing the runtime.")
            } else {
                if (!candidate.renameTo(staging)) throw IllegalStateException("Could not finish preparing the runtime.")
                temp.deleteRecursively()
            }
            replaceRuntime(context, staging)
            return directory(context)
        } catch (error: Exception) {
            temp.deleteRecursively()
            throw error
        }
    }

    private fun replaceRuntime(context: Context, staging: File) {
        val destination = directory(context)
        val backup = File(context.filesDir, "game-runtime-previous")
        if (backup.exists()) backup.deleteRecursively()
        if (destination.exists() && !destination.renameTo(backup)) {
            throw IllegalStateException("Could not move the previous runtime.")
        }
        if (!staging.renameTo(destination)) {
            if (backup.exists()) backup.renameTo(destination)
            throw IllegalStateException("Could not install the runtime.")
        }
        backup.deleteRecursively()
    }
}
