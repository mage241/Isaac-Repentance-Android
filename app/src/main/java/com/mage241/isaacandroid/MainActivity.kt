package com.mage241.isaacandroid

import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

/**
 * Existing launcher UI. The game runtime is not integrated yet.
 * Runtime probing is the first step toward embedding the Repentance+ WebAssembly port.
 */
class MainActivity : AppCompatActivity() {
    private lateinit var installManager: GameInstallManager
    private lateinit var status: TextView

    private val chooseGame = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri -> uri?.let(::onGameFolderSelected) }

    private val chooseMods = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        uri?.let {
            persistReadPermission(it)
            getSharedPreferences("isaac_launcher", MODE_PRIVATE)
                .edit().putString("mods_uri", it.toString()).apply()
            Toast.makeText(this, "Mods folder saved.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installManager = GameInstallManager(this)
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
        val gameButton = makeButton("SELECT GAME FOLDER") { chooseGame.launch(null) }
        val modsButton = makeButton("SELECT MODS FOLDER (OPTIONAL)") { chooseMods.launch(null) }
        val probeButton = makeButton("TEST ANDROID GAME RUNTIME") {
            startActivity(android.content.Intent(this, RuntimeProbeActivity::class.java))
        }
        val note = TextView(this).apply {
            text = "The launcher is working. The actual Repentance+ runtime is the current development target."
            textSize = 12f
            setTextColor(0xFFB8B1BE.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 0)
        }
        listOf(heading, status, gameButton, modsButton, probeButton, note).forEach {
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
                "Folder saved. The current folder validator expects a Windows executable; this will need updating for the WebAssembly build pipeline.",
                Toast.LENGTH_LONG
            ).show()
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
        val uri = installManager.getGameFolder()
        status.text = if (uri == null) "No game folder selected."
        else "Game folder: " + (installManager.folderName(uri) ?: "selected")
    }
}
