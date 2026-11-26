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

/** Native-only launcher. No browser, WebAssembly runtime, or runtime ZIP is used. */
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
            getSharedPreferences("isaac_native", MODE_PRIVATE)
                .edit().putString("mods_uri", it.toString()).apply()
            Toast.makeText(this, "Mods folder saved. Mod loading is not implemented yet.", Toast.LENGTH_LONG).show()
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
        val playButton = makeButton("OPEN NATIVE ENGINE TEST ROOM") {
            startActivity(android.content.Intent(this, PrototypeGameActivity::class.java))
        }
        val gameButton = makeButton("SELECT ORIGINAL GAME DATA FOLDER") { chooseGame.launch(null) }
        val modsButton = makeButton("SELECT MODS FOLDER") { chooseMods.launch(null) }
        val note = TextView(this).apply {
            text = "Native engine development build. The test room is a prototype, not yet Repentance+ gameplay. Your game files stay on your device."
            textSize = 12f
            setTextColor(0xFFB8B1BE.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 0)
        }
        listOf(heading, status, playButton, gameButton, modsButton, note).forEach {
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
        val valid = installManager.looksLikeGameFolder(uri)
        Toast.makeText(
            this,
            if (valid) "Game data folder saved." else "Folder saved. It will need validation by the native resource loader.",
            Toast.LENGTH_LONG
        ).show()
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
