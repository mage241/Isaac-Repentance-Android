package com.mage241.isaacandroid

import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.ProgressBar
import android.widget.FrameLayout
import androidx.appcompat.app.AlertDialog
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.documentfile.provider.DocumentFile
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
    private val prefs by lazy { getSharedPreferences("isaac_native", MODE_PRIVATE) }

    private val chooseGame = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri -> uri?.let(::onGameFolderSelected) }

    private val chooseAssets = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri -> uri?.let(::onAssetsFolderSelected) }

    private val chooseMods = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri -> uri?.let(::onModsFolderSelected) }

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
        val checkButton = makeButton("CHECK ALL SAVED FOLDERS") { checkSavedFolders() }
        val clearAssetsButton = makeButton("CLEAR SAVED ASSET FOLDER") { clearSavedFolder("assets") }
        val clearModsButton = makeButton("CLEAR SAVED MODS FOLDER") { clearSavedFolder("mods") }
        val deviceButton = makeButton("DEVICE COMPATIBILITY REPORT") {
            status.text = DeviceCompatibility.createReport(this)
        }
        val saveButton = makeButton("CHECK CONTINUE SAVE") {
            val exists = RunSaveFileRepository(this).hasSave()
            status.text = if (exists) {
                "A native continue save exists in app storage. Resume still requires compatible room data from your selected assets."
            } else {
                "No native continue save is currently stored on this device."
            }
        }

        val note = TextView(this).apply {
            text = "Native Repentance+ development build. Classic Repentance resources are the shared base pack; Repentance+ exclusive content is not included yet. The test room is a prototype. Your game files stay on your device."
            textSize = 12f
            setTextColor(0xFFB8B1BE.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 0)
        }
        listOf(
            heading, status, playButton, gameButton, assetsButton, scanButton,
            loadButton, modsButton, checkButton, clearAssetsButton, clearModsButton,
            deviceButton, saveButton, note
        ).forEach {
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
        status.text = "Original game folder saved. Checking access…"
        validateSelectedFolder(uri, "Checking original game folder…")
    }

    private fun onAssetsFolderSelected(uri: Uri) {
        persistReadPermission(uri)
        installManager.saveAssetsFolder(uri)
        status.text = "Classic Repentance asset folder saved. Checking access…"
        Toast.makeText(
            this,
            "Asset folder linked. Checking its contents now; files are not copied.",
            Toast.LENGTH_LONG
        ).show()
        validateSelectedFolder(uri, "Checking classic Repentance assets…")
    }

    private fun onModsFolderSelected(uri: Uri) {
        persistReadPermission(uri)
        prefs.edit().putString("mods_uri", uri.toString()).apply()
        val request = inspectionGeneration.incrementAndGet()
        status.text = "Mods folder saved. Checking whether Android can read it…"
        ioExecutor.execute {
            val result = runCatching {
                val folder = DocumentFile.fromTreeUri(this, uri)
                    ?: throw IllegalStateException("Android could not open this folder")
                if (!folder.isDirectory) throw IllegalArgumentException("The selected location is not a folder")
                val children = folder.listFiles()
                val directories = children.count { it.isDirectory }
                val files = children.count { it.isFile }
                "Mods folder is readable: ${folder.name ?: "selected folder"}" +
                    "\nTop-level mod folders: $directories" +
                    "\nTop-level files: $files" +
                    "\nMod execution is not implemented yet; this only verifies folder access."
            }
            runOnUiThread {
                if (isFinishing || isDestroyed || inspectionGeneration.get() != request) return@runOnUiThread
                status.text = result.getOrElse {
                    "Mods folder was saved, but Android could not read it: ${it.message ?: "unknown storage error"}"
                }
                refreshStatusFooter()
            }
        }
    }

    /**
     * Folder enumeration can be slow with cloud-backed or large SAF providers.
     * Never call DocumentFile.listFiles() from a picker callback/UI thread.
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
                            "No resources directory found. Select the folder containing gfx and rooms/XML, or a parent folder.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }.onFailure {
                    status.text = "Folder was saved, but validation failed: ${it.message ?: "storage provider unavailable"}"
                }
                refreshStatusFooter()
            }
        }
    }

    private fun showProgress(title: String): Pair<AlertDialog, TextView> {
        val message = TextView(this).apply {
            text = "Starting…"
            textSize = 14f
            setPadding(0, 14, 0, 12)
        }
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 8, 28, 8)
            addView(message, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))
            addView(bar, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                12
            ))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setView(content)
            .setCancelable(false)
            .create()
        dialog.show()
        return dialog to message
    }

    private fun updateProgress(dialog: AlertDialog, message: TextView, text: String) {
        runOnUiThread {
            if (!isFinishing && !isDestroyed && dialog.isShowing) message.text = text
        }
    }

    private fun scanGameData() {
        val uri = installManager.getAssetsFolder() ?: installManager.getGameFolder()
        if (uri == null) {
            Toast.makeText(this, "Select your classic Repentance assets folder first.", Toast.LENGTH_SHORT).show()
            return
        }
        val request = inspectionGeneration.incrementAndGet()
        val (dialog, progressText) = showProgress("Scanning game data")
        status.text = "Scanning linked assets in the background…"
        ioExecutor.execute {
            val result = runCatching {
                inspector.inspect(uri) { count ->
                    updateProgress(dialog, progressText, "Searching for the resources folder…\nEntries checked: $count")
                }
            }
            runOnUiThread {
                if (isFinishing || isDestroyed || inspectionGeneration.get() != request) {
                    dialog.dismiss()
                    return@runOnUiThread
                }
                dialog.dismiss()
                result.onSuccess { status.text = it.summary() }
                    .onFailure { status.text = "Could not scan this folder: ${it.message ?: "unknown error"}" }
                refreshStatusFooter()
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
        val (dialog, progressText) = showProgress("Parsing game data")
        status.text = "Parsing linked asset metadata in the background…"
        ioExecutor.execute {
            val result = runCatching {
                resourceLoader.load(uri) { phase, count ->
                    updateProgress(dialog, progressText, "$phase\nEntries processed: $count")
                }
            }
            runOnUiThread {
                if (isFinishing || isDestroyed || inspectionGeneration.get() != request) {
                    dialog.dismiss()
                    return@runOnUiThread
                }
                dialog.dismiss()
                result.onSuccess { status.text = it.summary() }
                    .onFailure { status.text = "Resource parsing failed: ${it.message ?: "unknown error"}" }
                refreshStatusFooter()
            }
        }
    }

    private fun checkSavedFolders() {
        val gameUri = installManager.getGameFolder()
        val assetsUri = installManager.getAssetsFolder()
        val modsUri = prefs.getString("mods_uri", null)?.let(Uri::parse)
        if (gameUri == null && assetsUri == null && modsUri == null) {
            status.text = "No folders have been linked yet. Select your game data and classic assets folders."
            return
        }
        val request = inspectionGeneration.incrementAndGet()
        status.text = "Checking saved folder access…"
        ioExecutor.execute {
            fun check(label: String, uri: Uri?): String {
                if (uri == null) return "$label: not selected"
                return runCatching {
                    val folder = DocumentFile.fromTreeUri(this, uri)
                        ?: throw IllegalStateException("cannot open folder")
                    if (!folder.isDirectory) throw IllegalStateException("not a directory")
                    val count = folder.listFiles().size
                    "$label: readable (${folder.name ?: "unnamed"}, $count direct entries)"
                }.getOrElse { "$label: NOT READABLE (${it.message ?: "permission or provider error"})" }
            }
            val report = listOf(
                check("Original game folder", gameUri),
                check("Classic Repentance assets", assetsUri),
                check("Mods folder", modsUri)
            ).joinToString("\n")
            runOnUiThread {
                if (isFinishing || isDestroyed || inspectionGeneration.get() != request) return@runOnUiThread
                status.text = report + "\n\nFolder links are separate. Scanning/parsing uses the classic assets folder first."
            }
        }
    }

    private fun clearSavedFolder(which: String) {
        val uri = when (which) {
            "assets" -> installManager.getAssetsFolder()
            "mods" -> prefs.getString("mods_uri", null)?.let(Uri::parse)
            else -> null
        }
        if (uri == null) {
            Toast.makeText(this, "There is no saved $which folder link.", Toast.LENGTH_SHORT).show()
            return
        }
        when (which) {
            "assets" -> getSharedPreferences("isaac_launcher", MODE_PRIVATE)
                .edit().remove("assets_uri").apply()
            "mods" -> prefs.edit().remove("mods_uri").apply()
        }
        runCatching {
            contentResolver.releasePersistableUriPermission(
                uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        inspectionGeneration.incrementAndGet()
        refreshStatus()
        Toast.makeText(this, "Saved $which folder link cleared. Original game folder was left unchanged.", Toast.LENGTH_LONG).show()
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
        val modsUri = prefs.getString("mods_uri", null)?.let(Uri::parse)
        status.text = buildString {
            append("Original game folder: ")
            append(gameUri?.let { installManager.folderName(it) } ?: "not selected")
            append('\n')
            append("Classic Repentance assets: ")
            append(assetsUri?.let { installManager.folderName(it) } ?: "not selected")
            append('\n')
            append("Mods folder: ")
            append(modsUri?.let { installManager.folderName(it) } ?: "not selected")
            append("\n\nSelect assets, then use SCAN and PARSE to verify them.")
        }
    }

    private fun refreshStatusFooter() {
        val savedMods = prefs.getString("mods_uri", null)?.let(Uri::parse)
        val footer = "\n\nSaved mods folder: " +
            (savedMods?.let { installManager.folderName(it) } ?: "not selected")
        if (!status.text.toString().contains("Saved mods folder:")) {
            status.append(footer)
        }
    }
}
