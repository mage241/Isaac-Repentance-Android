package com.mage241.isaacandroid

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile

class GameInstallManager(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("isaac_launcher", Context.MODE_PRIVATE)

    fun saveGameFolder(uri: Uri) {
        prefs.edit().putString("game_uri", uri.toString()).apply()
    }

    fun getGameFolder(): Uri? =
        prefs.getString("game_uri", null)?.let(Uri::parse)

    fun saveAssetsFolder(uri: Uri) {
        prefs.edit().putString("assets_uri", uri.toString()).apply()
    }

    fun getAssetsFolder(): Uri? =
        prefs.getString("assets_uri", null)?.let(Uri::parse)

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
}
