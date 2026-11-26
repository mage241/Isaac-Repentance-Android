package com.mage241.isaacandroid

import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

/** Native-only launcher. No browser, WebAssembly runtime, or runtime ZIP is used. */
class MainActivity : AppCompatActivity() {
    private lateinit var installManager: GameInstallManager
    private lateinit var status: TextView
    private lateinit var inspector: GameDataInspector
    private lateinit var resourceLoader: IsaacResourceLoader

    private val chooseGame = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri -> uri?.let(::onGameFolderSelected) }

    private val chooseAssets = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri -> uri?.let(::onAssetsFolderSelected) }

    private val chooseMods = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        uri?.let {
            persistReadPermission(it)
            getSharedPreferences("isaac_native", MODE_PRIVATE)
                .edit().putString("mods_uri", it.toString()).apply()
            Toast.makeText(this, "Mods folder saved. Mod loading is not implemented yet.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installManager = GameInstallManager(this)
        inspector = GameDataInspector(this)
        resourceLoader = IsaacResourceLoader(this)
        buildScreen()
        refreshStatus()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 20, 28, 20)
            setBackgroundColor(0xFF17151B.toInt())
        }
        val heading = TextView(this).apply {
            text = "ISAAC  /  ANDROID"
            textSize = 25f
            setTextColor(0xFFFFD477.toInt())
            gravity = Gravity.CENTER
        }
        status = TextView(this).apply {
            textSize = 15f
            setTextColor(0xFFEAE6EE.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 16, 0, 14)
        }
        val playButton = makeButton("OPEN NATIVE ENGINE TEST ROOM") {
            startActivity(android.content.Intent(this, PrototypeGameActivity::class.java))
        }
        val gameButton = makeButton("SELECT ORIGINAL GAME DATA FOLDER") { chooseGame.launch(null) }
        val assetsButton = makeButton("SELECT CLASSIC REPENTANCE ASSETS") { chooseAssets.launch(null) }
        val scanButton = makeButton("SCAN SELECTED GAME DATA") { scanGameData() }
        val loadButton = makeButton("PARSE GAME RESOURCE METADATA") { loadGameResources() }
        val modsButton = makeButton("SELECT MODS FOLDER") { chooseMods.launch(null) }
        val note = TextView(this).apply {
            text = "Repentance+ native engine development build. Classic Repentance resources are supported as the shared base pack; Repentance+ exclusive content is not included yet. The test room is a prototype. Your game files stay on your device."
            textSize = 12f
            setTextColor(0xFFB8B1BE.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 0)
        }
        listOf(heading, status, playButton, gameButton, assetsButton, scanButton, loadButton, modsButton, note).forEach {
            root.addView(it, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 10 })
        }
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(root) })
    }

    private fun makeButton(label: String, action: () -> Unit) =
        Button(this).apply { text = label; setOnClickListener { action() } }

    private fun onGameFolderSelected(uri: Uri) {
        persistReadPermission(uri)
        installManager.saveGameFolder(uri)
        refreshStatus()
        val valid = installManager.looksLikeGameFolder(uri)
        Toast.makeText(
            this,
            if (valid) "Game data folder saved." else "Folder saved. It will need validation by the native resource loader.",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun onAssetsFolderSelected(uri: Uri) {
        // Save immediately; never enumerate a large SAF tree on the main thread.
        persistReadPermission(uri)
        installManager.saveGameFolder(uri)
        status.text = "Assets folder selected. Checking its structure in the background…"
        Toast.makeText(this, "Folder linked. No asset copy is made; files stay in their original location.", Toast.LENGTH_LONG).show()
        Thread {
            val result = runCatching { findResourcesDirectory(uri) }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess { folder ->
                    status.text = if (folder != null) {
                        "Assets ready: " + (folder.name ?: "resources directory") + "\nFiles will be read in place."
                    } else {
                        "Folder saved, but no resources directory was found. Select a folder containing gfx and rooms/XML."
                    }
                }.onFailure {
                    status.text = "Folder saved, but validation failed: " + (it.message ?: "provider unavailable")
                }
            }
        }.start()
    }

    private fun findResourcesDirectory(uri: Uri): androidx.documentfile.provider.DocumentFile? {
        val selected = androidx.documentfile.provider.DocumentFile.fromTreeUri(this, uri) ?: return null
        fun matches(folder: androidx.documentfile.provider.DocumentFile): Boolean {
            val names = runCatching { folder.listFiles().mapNotNull { it.name?.lowercase() }.toSet() }
                .getOrDefault(emptySet())
            return "gfx" in names && ("rooms" in names || "xml" in names)
        }
        if (matches(selected)) return selected
        data class Pending(val folder: androidx.documentfile.provider.DocumentFile, val depth: Int)
        val queue = java.util.ArrayDeque<Pending>()
        queue.add(Pending(selected, 0))
        var visited = 0
        while (queue.isNotEmpty() && visited < 2_000) {
            val current = queue.removeFirst()
            visited++
            if (!current.folder.isDirectory) continue
            if (matches(current.folder)) return current.folder
            if (current.depth < 8) {
                runCatching { current.folder.listFiles().filter { it.isDirectory } }
                    .getOrDefault(emptyList())
                    .forEach { queue.add(Pending(it, current.depth + 1)) }
            }
        }
        return null
    }

    private fun uriLooksLikeResources(uri: Uri): Boolean {
        val selected = androidx.documentfile.provider.DocumentFile.fromTreeUri(this, uri) ?: return false
        if (!selected.isDirectory) return false
        fun isResourcesRoot(folder: androidx.documentfile.provider.DocumentFile): Boolean {
            val names = runCatching { folder.listFiles().mapNotNull { it.name?.lowercase() }.toSet() }
                .getOrDefault(emptySet())
            return "gfx" in names && ("rooms" in names || "xml" in names)
        }
        if (isResourcesRoot(selected)) return true
        data class Pending(val folder: androidx.documentfile.provider.DocumentFile, val depth: Int)
        val queue = java.util.ArrayDeque<Pending>()
        queue.add(Pending(selected, 0))
        var visited = 0
        while (queue.isNotEmpty() && visited < 30_000) {
            val current = queue.removeFirst()
            visited++
            if (!current.folder.isDirectory) continue
            if (isResourcesRoot(current.folder)) return true
            if (current.depth < 12) {
                runCatching { current.folder.listFiles().filter { it.isDirectory } }
                    .getOrDefault(emptyList())
                    .forEach { queue.add(Pending(it, current.depth + 1)) }
            }
        }
        return false
    }

    private fun scanGameData() {
        val uri = installManager.getGameFolder()
        if (uri == null) {
            Toast.makeText(this, "Select your game data folder first.", Toast.LENGTH_SHORT).show()
            return
        }
        status.text = "Scanning game data…"
        Thread {
            val result = runCatching { inspector.inspect(uri) }
            runOnUiThread {
                result.onSuccess { report ->
                    status.text = report.summary()
                }.onFailure {
                    status.text = "Could not scan this folder: ${it.message ?: "unknown error"}"
                }
            }
        }.start()
    }

    private fun loadGameResources() {
        val uri = installManager.getGameFolder()
        if (uri == null) {
            Toast.makeText(this, "Select your game data folder first.", Toast.LENGTH_SHORT).show()
            return
        }
        status.text = "Parsing local game metadata…"
        Thread {
            val result = runCatching { resourceLoader.load(uri) }
            runOnUiThread {
                result.onSuccess { catalog ->
                    status.text = catalog.summary()
                }.onFailure {
                    status.text = "Resource parsing failed: ${it.message ?: "unknown error"}"
                }
            }
        }.start()
    }

    private fun persistReadPermission(uri: Uri) {
        try {
            contentResolver.takePersistableUriPermission(
                uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            // Some document providers do not offer persistable grants.
        }
    }

    private fun refreshStatus() {
        val uri = installManager.getGameFolder()
        status.text = if (uri == null) {
            "Game data folder: not selected"
        } else {
            "Game data folder: " + (installManager.folderName(uri) ?: "selected")
        }
    }
}
