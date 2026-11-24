package com.mage241.isaacandroid

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.IOException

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

    /** Reads the user's own EXE locally and checks its PE/J511 identity in native code. */
    fun inspectJ511Executable(uri: Uri): String {
        val folder = DocumentFile.fromTreeUri(appContext, uri)
            ?: return "Android could not open the selected game folder."
        val executable = folder.listFiles().firstOrNull {
            it.isFile && it.name.orEmpty().equals("isaac-ng.exe", ignoreCase = true)
        } ?: return "isaac-ng.exe was not found in the selected folder."
        val bytes = appContext.contentResolver.openInputStream(executable.uri)?.use { input ->
            input.readBytes()
        } ?: throw IOException("Android could not read isaac-ng.exe.")
        if (bytes.size > 16 * 1024 * 1024) {
            return "The selected executable is unexpectedly large; inspection was stopped."
        }
        return NativeRuntime.inspectExecutable(bytes)
    }
}
