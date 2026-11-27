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
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** Native-only launcher. No browser, WebAssembly runtime, or runtime ZIP is used. */
class MainActivity : AppCompatActivity() {
    private lateinit var installManager: GameInstallManager
    private lateinit var status: TextView
    private lateinit var inspector: GameDataInspector
    private lateinit var resourceLoader: IsaacResourceLoader
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val inspectionGeneration = AtomicInteger(0)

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

    override fun onDestroy() {
        inspectionGeneration.incrementAndGet()
        ioExecutor.shutdownNow()
        super.onDestroy()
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
        status.text = "Original game folder saved. Checking it…"
        validateSelectedFolder(uri, "Checking original game folder…")
    }

    private fun onAssetsFolderSelected(uri: Uri) {
        persistReadPermission(uri)
        installManager.saveAssetsFolder(uri)
        status.text = "Classic Repentance asset folder saved. Checking it…"
        Toast.makeText(
            this,
            "Asset folder linked. Checking its contents now; files are not copied.",
            Toast.LENGTH_LONG
        ).show()
        validateSelectedFolder(uri, "Checking classic Repentance assets…")
    }

    /**
     * Folder enumeration can be very slow with cloud-backed or large SAF providers.
     * Never call DocumentFile.listFiles() from the picker callback/UI thread.
     */
    private fun validateSelectedFolder(uri: Uri, initialMessage: String) {
        val request = inspectionGeneration.incrementAndGet()
        status.text = initialMessage
        ioExecutor.execute {
            val result = runCatching { inspector.inspect(uri) }
            runOnUiThread {
                if (isFinishing || isDestroyed || inspectionGeneration.get() != request) return@runOnUiThread
                result.onSuccess { report ->
                    status.text = report.summary()
                    if (!report.resourceRootFound) {
                        Toast.makeText(
                            this,
                            "No resources directory found. Choose the folder containing gfx and rooms/XML.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }.onFailure {
                    status.text = "Folder saved, but validation failed: " +
                        (it.message ?: "storage provider unavailable")
                }
            }
        }
    }

    private fun scanGameData() {
        val uri = installManager.getAssetsFolder() ?: installManager.getGameFolder()
        if (uri == null) {
            Toast.makeText(this, "Select your classic Repentance assets folder first.", Toast.LENGTH_SHORT).show()
            return
        }
        val request = inspectionGeneration.incrementAndGet()
        status.text = "Scanning linked assets in the background…"
        ioExecutor.execute {
            val result = runCatching { inspector.inspect(uri) }
            runOnUiThread {
                if (isFinishing || isDestroyed || inspectionGeneration.get() != request) return@runOnUiThread
                result.onSuccess { status.text = it.summary() }
                    .onFailure { status.text = "Could not scan this folder: ${it.message ?: "unknown error"}" }
            }
        }
    }

    private fun loadGameResources() {
        val uri = installManager.getAssetsFolder() ?: installManager.getGameFolder()
        if (uri == null) {
            Toast.makeText(this, "Select your classic Repentance assets folder first.", Toast.LENGTH_SHORT).show()
            return
        }
        val request = inspectionGeneration.incrementAndGet()
        status.text = "Parsing linked asset metadata in the background…"
        ioExecutor.execute {
            val result = runCatching { resourceLoader.load(uri) }
            runOnUiThread {
                if (isFinishing || isDestroyed || inspectionGeneration.get() != request) return@runOnUiThread
                result.onSuccess { status.text = it.summary() }
                    .onFailure { status.text = "Resource parsing failed: ${it.message ?: "unknown error"}" }
            }
        }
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
        val gameUri = installManager.getGameFolder()
        val assetsUri = installManager.getAssetsFolder()
        status.text = buildString {
            append("Original game folder: ")
            append(gameUri?.let { installManager.folderName(it) } ?: "not selected")
            append('\n')
            append("Classic Repentance assets: ")
            append(assetsUri?.let { installManager.folderName(it) } ?: "not selected")
            append('\n')            append("Select assets, then use SCAN and PARSE to verify them.")
        }
    }
}
