package com.mage241.isaacandroid

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

/**
 * Stores a locally-built Repentance+ WebAssembly distribution.
 * The proprietary game data stays in this app's private storage and is never uploaded.
 */
object GameRuntimeStore {
    private const val MAX_ENTRIES = 100_000
    private const val MAX_UNPACKED_BYTES = 3L * 1024L * 1024L * 1024L
    private val requiredFiles = listOf(
        // Every module shipped by scripts/recomp/assets/ship.py is part of
        // the browser module graph. Missing one otherwise produces a blank
        // WebView before the game can report a useful boot error.
        "play.html",
        "play.mjs",
        "boot_web.mjs",
        "gamepad.mjs",
        "menu_overlay.mjs",
        "zip.mjs",
        "mod_browser.mjs",
        "mods.mjs",
        "touch_input.mjs",
        "touch_game.mjs",
        "touch_controls.mjs",
        "boot.mjs",
        "boot.wasm",
        "isaac.segs.bin",
        "instance_index.json",
        "dist.json"
    )

    fun directory(context: Context) = File(context.filesDir, "game-runtime")

    private fun hasCompleteDistribution(root: File): Boolean {
        return requiredFiles.all { File(root, it).isFile } &&
            File(root, "instance").isDirectory
    }

    fun isInstalled(context: Context): Boolean {
        return hasCompleteDistribution(directory(context))
    }

    /**
     * Check the ship.py manifest before replacing the currently installed runtime.
     * This catches mixed/truncated ZIPs without hashing multi-gigabyte game assets.
     */
    private fun validateManifest(root: File) {
        val manifestFile = File(root, "dist.json")
        val manifest = try {
            JSONObject(manifestFile.readText(Charsets.UTF_8))
        } catch (_: Exception) {
            throw IllegalArgumentException("dist.json is missing or is not valid JSON.")
        }
        if (manifest.optString("format") != "isaac-recomp-dist/1") {
            throw IllegalArgumentException("This runtime uses an unsupported distribution format.")
        }

        val files = manifest.optJSONArray("files")
            ?: throw IllegalArgumentException("dist.json does not contain a file list.")
        val seen = HashSet<String>(files.length())
        val missing = ArrayList<String>()
        for (i in 0 until files.length()) {
            val entry = files.optJSONObject(i)
                ?: throw IllegalArgumentException("dist.json contains a malformed file entry.")
            val relative = entry.optString("path")
            val size = entry.optLong("size", -1L)
            if (relative.isBlank() || relative.startsWith("/") ||
                relative.split('/').any { it == "." || it == ".." } ||
                size < 0L || !seen.add(relative)) {
                throw IllegalArgumentException("dist.json contains an invalid or duplicate file entry.")
            }
            val file = File(root, relative).canonicalFile
            val base = root.canonicalFile.path + File.separator
            if (!file.path.startsWith(base)) {
                throw IllegalArgumentException("dist.json contains an unsafe file path.")
            }
            if (!file.isFile || file.length() != size) {
                if (missing.size < 8) missing += relative
            }
        }
        if (missing.isNotEmpty()) {
            throw IllegalArgumentException(
                "The runtime ZIP is incomplete or damaged. Check: " + missing.joinToString()
            )
        }
        val unlistedRequired = requiredFiles.filter { it != "dist.json" && it !in seen }
        if (unlistedRequired.isNotEmpty()) {
            throw IllegalArgumentException(
                "dist.json does not list required files: " + unlistedRequired.joinToString()
            )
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
                "This ZIP is not a game runtime build. It must contain play.html, boot.wasm and the game files."
            )

            val missing = requiredFiles.filterNot { File(candidate, it).isFile }.toMutableList()
            if (!File(candidate, "instance").isDirectory) missing += "instance/"
            if (missing.isNotEmpty()) {
                throw IllegalArgumentException("The runtime ZIP is incomplete. Missing: " + missing.joinToString())
            }
            validateManifest(candidate)

            val destination = directory(context)
            val staging = File(context.filesDir, "game-runtime-ready")
            if (staging.exists()) staging.deleteRecursively()
            if (candidate == temp) {
                if (!temp.renameTo(staging)) throw IllegalStateException("Could not finish preparing the runtime.")
            } else {
                if (!candidate.renameTo(staging)) throw IllegalStateException("Could not finish preparing the runtime.")
                temp.deleteRecursively()
            }
            // Keep the previous runtime recoverable until the new directory is in place.
            val backup = File(context.filesDir, "game-runtime-previous")
            if (backup.exists() && !backup.deleteRecursively()) {
                staging.deleteRecursively()
                throw IllegalStateException("Could not clear the previous runtime backup.")
            }
            val hadPrevious = destination.exists()
            if (hadPrevious && !destination.renameTo(backup)) {
                staging.deleteRecursively()
                throw IllegalStateException("Could not move the previous runtime safely.")
            }
            if (!staging.renameTo(destination)) {
                if (hadPrevious) backup.renameTo(destination)
                staging.deleteRecursively()
                throw IllegalStateException("Could not install the runtime; the previous version was restored.")
            }
            if (backup.exists()) backup.deleteRecursively()
            return destination
        } catch (error: Exception) {
            temp.deleteRecursively()
            throw error
        }
    }
}
