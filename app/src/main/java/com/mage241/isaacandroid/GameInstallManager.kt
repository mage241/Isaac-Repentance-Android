package com.mage241.isaacandroid

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.security.MessageDigest

data class ExecutableInspection(
    val fileName: String,
    val sizeBytes: Long,
    val sha256: String,
    val matchesKnownRuntimeInput: Boolean
)

class GameInstallManager(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("isaac_launcher", Context.MODE_PRIVATE)

    fun saveGameFolder(uri: Uri) {
        prefs.edit().putString("game_uri", uri.toString()).apply()
    }

    fun getGameFolder(): Uri? =
        prefs.getString("game_uri", null)?.let(Uri::parse)

    fun folderName(uri: Uri): String? =
        DocumentFile.fromTreeUri(appContext, uri)?.name

    /** A filename hint only; it does not prove compatibility or a valid licence. */
    fun looksLikeGameFolder(uri: Uri): Boolean {
        val folder = DocumentFile.fromTreeUri(appContext, uri) ?: return false
        return folder.listFiles().any { file ->
            val name = file.name.orEmpty().lowercase()
            name.endsWith(".exe") && ("isaac" in name || "repentance" in name)
        }
    }

    /**
     * Fingerprints the selected isaac-ng.exe locally. The recognized digest is
     * the exact pristine Steamless-unpacked input accepted by the current
     * upstream recompiler; it is not a general detector for every game version.
     */
    fun inspectExecutable(uri: Uri): ExecutableInspection? {
        val folder = DocumentFile.fromTreeUri(appContext, uri) ?: return null
        val executable = folder.listFiles().firstOrNull {
            it.isFile && it.name.equals("isaac-ng.exe", ignoreCase = true)
        } ?: return null

        val digest = MessageDigest.getInstance("SHA-256")
        var size = 0L
        val stream = appContext.contentResolver.openInputStream(executable.uri)
            ?: throw IllegalStateException("Android could not read isaac-ng.exe.")
        stream.use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
                size += count
            }
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return ExecutableInspection(
            fileName = executable.name ?: "isaac-ng.exe",
            sizeBytes = size,
            sha256 = hash,
            matchesKnownRuntimeInput = size == EXPECTED_INPUT_SIZE && hash.equals(EXPECTED_INPUT_SHA256, ignoreCase = true)
        )
    }

    companion object {
        // Exact input required by chiikabu/the-browsing-of-isaac prepare-input.py.
        private const val EXPECTED_INPUT_SIZE = 9_176_064L
        private const val EXPECTED_INPUT_SHA256 =
            "b4743967f3d31050f7b4222e42ac6beae6a0b7850b1f1adaac07ef7b94d01ec8"
    }
}
