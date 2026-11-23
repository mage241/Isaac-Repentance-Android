package com.mage241.isaacandroid

import android.content.Context
import android.net.Uri
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream
import org.json.JSONObject

/**
 * Stores a locally-built Repentance+ WebAssembly distribution.
 * The proprietary game data stays in this app's private storage and is never uploaded.
 */
object GameRuntimeStore {
    private const val MAX_ENTRIES = 100_000
    private const val MAX_UNPACKED_BYTES = 16L * 1024L * 1024L * 1024L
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

    fun isInstalled(context: Context): Boolean {
        val root = directory(context)
        return requiredFiles.all { File(root, it).isFile } &&
            runCatching { validateShippingManifest(root) }.isSuccess
    }

    /**
     * dist.json is the authoritative file list produced by upstream ship.py.
     * Checking every listed path and size prevents a partial ZIP from being
     * marked playable just because a few bootstrap files happen to be present.
     */
    private fun validateShippingManifest(root: File) {
        val manifest = try {
            JSONObject(File(root, "dist.json").readText(Charsets.UTF_8))
        } catch (error: Exception) {
            throw IllegalArgumentException("The runtime has an unreadable dist.json manifest.", error)
        }
        val files = manifest.optJSONArray("files")
            ?: throw IllegalArgumentException("The runtime manifest has no file list.")
        if (files.length() == 0) {
            throw IllegalArgumentException("The runtime manifest contains no files.")
        }

        val rootCanonical = root.canonicalFile
        val rootPrefix = rootCanonical.path + File.separator
        val seen = HashSet<String>()
        var hasInstanceContent = false
        for (index in 0 until files.length()) {
            val entry = files.optJSONObject(index)
                ?: throw IllegalArgumentException("The runtime manifest contains an invalid file entry.")
            val relative = entry.optString("path", "")
            val expectedSize = entry.optLong("size", -1L)
            if (relative.isBlank() || relative.startsWith("/") || relative.contains('\\') ||
                relative.contains(':') || relative.split('/').any { it == ".." } ||
                expectedSize < 0L || !seen.add(relative)) {
                throw IllegalArgumentException("The runtime manifest contains an unsafe or duplicate path.")
            }
            val file = File(rootCanonical, relative).canonicalFile
            if (!file.path.startsWith(rootPrefix) || !file.isFile) {
                throw IllegalArgumentException("The runtime build is missing: $relative")
            }
            if (file.length() != expectedSize) {
                throw IllegalArgumentException("The runtime file is incomplete: $relative")
            }
            if (relative.startsWith("instance/")) hasInstanceContent = true
        }
        if (!hasInstanceContent || !File(root, "instance").isDirectory) {
            throw IllegalArgumentException("The runtime build has no bundled game instance files.")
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

                    val rawName = entry.name.replace('\\', '/')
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
                                    throw IllegalArgumentException("The extracted runtime is larger than the 16 GB safety limit.")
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
                "This ZIP is not a complete upstream game runtime build. It must contain the shipping manifest and game instance."
            )

            val missing = requiredFiles.filterNot { File(candidate, it).isFile }
            if (missing.isNotEmpty()) {
                throw IllegalArgumentException("The runtime ZIP is incomplete. Missing: " + missing.joinToString())
            }
            validateShippingManifest(candidate)

            val destination = directory(context)
            val staging = File(context.filesDir, "game-runtime-ready")
            if (staging.exists()) staging.deleteRecursively()
            if (candidate == temp) {
                if (!temp.renameTo(staging)) throw IllegalStateException("Could not finish preparing the runtime.")
            } else {
                if (!candidate.renameTo(staging)) throw IllegalStateException("Could not finish preparing the runtime.")
                temp.deleteRecursively()
            }
            if (destination.exists() && !destination.deleteRecursively()) {
                staging.deleteRecursively()
                throw IllegalStateException("Could not replace the previous runtime.")
            }
            if (!staging.renameTo(destination)) {
                throw IllegalStateException("Could not install the runtime.")
            }
            return destination
        } catch (error: Exception) {
            temp.deleteRecursively()
            throw error
        }
    }
}
