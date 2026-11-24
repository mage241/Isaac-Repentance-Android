package com.mage241.isaacandroid

import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

/**
 * Launcher for the locally-built Repentance+ runtime.
 * Final personal builds can bundle a runtime built locally from the user's own game files.
 */
class MainActivity : AppCompatActivity() {
    private lateinit var installManager: GameInstallManager
    private lateinit var status: TextView
    private lateinit var importButton: Button
    private lateinit var launchButton: Button

    private val chooseGame = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri -> uri?.let(::onGameFolderSelected) }

    private val chooseRuntimeZip = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(::importRuntime) }

    private val chooseMods = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        uri?.let {
            persistReadPermission(it)
            getSharedPreferences("isaac_launcher", MODE_PRIVATE)
                .edit().putString("mods_uri", it.toString()).apply()
            Toast.makeText(this, "Mods folder saved for a later integration step.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installManager = GameInstallManager(this)
        buildScreen()
        refreshStatus()
        installBundledRuntimeInBackground()
    }

    private fun installBundledRuntimeInBackground() {
        if (!GameRuntimeStore.hasBundledRuntime(this) || GameRuntimeStore.isInstalled(this)) return
        status.text = "Installing the runtime included in this APK…"
        Thread {
            val result = runCatching {
                GameRuntimeStore.installBundledRuntime(applicationContext)
            }
            runOnUiThread {
                result.onFailure {
                    Toast.makeText(
                        this,
                        it.message ?: "Could not install the bundled runtime.",
                        Toast.LENGTH_LONG
                    ).show()
                }
                refreshStatus()
            }
        }.start()
    }

    private fun buildScreen() {
        val hasBundledRuntime = GameRuntimeStore.hasBundledRuntime(this)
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
        val gameButton = makeButton("SELECT ORIGINAL GAME FOLDER") { chooseGame.launch(null) }
        importButton = makeButton("IMPORT BUILT GAME RUNTIME (.ZIP)") {
            chooseRuntimeZip.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
        }.apply {
            visibility = if (hasBundledRuntime) View.GONE else View.VISIBLE
        }
        launchButton = makeButton("PLAY REPENTANCE+") {
            startActivity(android.content.Intent(this, GameRuntimeActivity::class.java))
        }
        launchButton.isEnabled = false
        val modsButton = makeButton("SELECT MODS FOLDER (LATER)") { chooseMods.launch(null) }
        val probeButton = makeButton("TEST ANDROID WEBVIEW") {
            startActivity(android.content.Intent(this, RuntimeProbeActivity::class.java))
        }
        val note = TextView(this).apply {
            text = if (hasBundledRuntime) {
                "This personal APK includes its locally built game runtime."
            } else {
                "Import a runtime ZIP built locally from your own game copy."
            }
            textSize = 12f
            setTextColor(0xFFB8B1BE.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 0)
        }
        listOf(heading, status, gameButton, importButton, launchButton, modsButton, probeButton, note).forEach {
            root.addView(it, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 10 })
        }
        setContentView(root)
    }

    private fun makeButton(label: String, action: () -> Unit) =
        Button(this).apply { text = label; setOnClickListener { action() } }

    private fun onGameFolderSelected(uri: Uri) {
        persistReadPermission(uri)
        installManager.saveGameFolder(uri)
        refreshStatus()
        if (!installManager.looksLikeGameFolder(uri)) {
            Toast.makeText(
                this,
                "Folder saved. The PC build pipeline needs the Windows game executable and resources folder.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun importRuntime(uri: Uri) {
        importButton.isEnabled = false
        status.text = "Importing runtime ZIP…"
        Thread {
            val result = runCatching { GameRuntimeStore.importZip(this, uri) }
            runOnUiThread {
                importButton.isEnabled = true
                result.onSuccess {
                    Toast.makeText(this, "Game runtime imported.", Toast.LENGTH_LONG).show()
                }.onFailure {
                    Toast.makeText(this, it.message ?: "Runtime import failed.", Toast.LENGTH_LONG).show()
                }
                refreshStatus()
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
        val game = if (uri == null) "Original game folder: not selected"
            else "Original game folder: " + (installManager.folderName(uri) ?: "selected")
        val runtimeReady = GameRuntimeStore.isInstalled(this)
        val runtime = if (runtimeReady) "Runtime: ready"
            else if (GameRuntimeStore.hasBundledRuntime(this)) "Runtime: installing from APK…"
            else "Runtime: not installed"
        status.text = "$game\n$runtime"
        launchButton.isEnabled = runtimeReady
    }
}
