package com.mage241.isaacandroid

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

/**
 * Main launcher screen. This is a native Android UI; game execution remains in
 * GameRuntimeActivity and the imported, locally-built WebAssembly runtime.
 */
class MainActivity : AppCompatActivity() {
    private lateinit var installManager: GameInstallManager
    private lateinit var gameStatus: TextView
    private lateinit var runtimeStatus: TextView
    private lateinit var importButton: Button
    private lateinit var launchButton: Button
    private var executableInspection: String? = null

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
            Toast.makeText(this, "Mods folder saved. Mod loading is not wired up yet.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installManager = GameInstallManager(this)
        buildScreen()
        refreshStatus()
        installManager.getGameFolder()?.let(::inspectGameFolder)
    }

    override fun onResume() {
        super.onResume()
        if (::installManager.isInitialized && ::runtimeStatus.isInitialized) refreshStatus()
    }

    private fun buildScreen() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(18), dp(24), dp(18))
            setBackgroundColor(0xFF100F14.toInt())
        }

        val eyebrow = text("THE BINDING OF ISAAC  /  ANDROID", 11f, 0xFFFFD477.toInt(), true).apply {
            letterSpacing = 0.12f
        }
        page.addView(eyebrow, matchWrap())

        val title = text("REPENTANCE+", 34f, 0xFFF8F3E9.toInt(), true).apply {
            typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
            setPadding(0, dp(2), 0, 0)
        }
        page.addView(title, matchWrap())

        val subtitle = text("A local launcher for your own game installation", 14f, 0xFFB9B2C2.toInt())
        subtitle.setPadding(0, 0, 0, dp(18))
        page.addView(subtitle, matchWrap())

        val columns = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }

        val actions = panel()
        actions.addView(sectionTitle("PLAY"))
        actions.addView(body("Import a runtime build, then launch the game offline on this device."), spaced())
        importButton = actionButton("IMPORT RUNTIME  ·  ZIP", 0xFFFFD477.toInt(), 0xFF211A12.toInt()) {
            chooseRuntimeZip.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
        }
        actions.addView(importButton, spaced())
        launchButton = actionButton("PLAY REPENTANCE+", 0xFF59452C.toInt(), 0xFFFFE9B8.toInt()) {
            startActivity(android.content.Intent(this, GameRuntimeActivity::class.java))
        }
        launchButton.isEnabled = false
        actions.addView(launchButton, spaced())

        actions.addView(sectionTitle("GAME FILES").apply { setPadding(0, dp(18), 0, dp(4)) })
        actions.addView(body("Select the folder containing isaac-ng.exe and resources. The launcher can identify the file, but cannot convert an unsupported EXE by itself."), spaced())
        actions.addView(actionButton("SELECT GAME FOLDER", 0xFF34303B.toInt(), 0xFFF2EDF6.toInt()) {
            chooseGame.launch(null)
        }, spaced())

        actions.addView(sectionTitle("TOOLS").apply { setPadding(0, dp(18), 0, dp(4)) })
        actions.addView(actionButton("SELECT MODS FOLDER", 0xFF34303B.toInt(), 0xFFF2EDF6.toInt()) {
            chooseMods.launch(null)
        }, spaced())
        actions.addView(actionButton("ANDROID WEBVIEW TEST", 0xFF34303B.toInt(), 0xFFF2EDF6.toInt()) {
            startActivity(android.content.Intent(this, RuntimeProbeActivity::class.java))
        })

        val statusPanel = panel().apply {
            setBackgroundColor(0xFF211E27.toInt())
        }
        statusPanel.addView(sectionTitle("INSTALL STATUS"))
        statusPanel.addView(text("GAME SOURCE", 10f, 0xFFAAA1B1.toInt(), true).apply {
            setPadding(0, dp(14), 0, dp(4))
        })
        gameStatus = body("No game folder selected.")
        statusPanel.addView(gameStatus, matchWrap())
        statusPanel.addView(text("RUNTIME", 10f, 0xFFAAA1B1.toInt(), true).apply {
            setPadding(0, dp(18), 0, dp(4))
        })
        runtimeStatus = body("No runtime imported.")
        statusPanel.addView(runtimeStatus, matchWrap())

        val divider = View(this).apply { setBackgroundColor(0xFF393440.toInt()) }
        statusPanel.addView(divider, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(1)
        ).apply { topMargin = dp(18); bottomMargin = dp(14) })
        statusPanel.addView(sectionTitle("COMPATIBILITY"))
        statusPanel.addView(body("EXE version: not verified\nRuntime target: determined by the build pipeline\nMods: not enabled yet"), spaced())
        statusPanel.addView(body("A larger EXE file does not prove it is newer. Compatibility must be checked against the executable's actual fingerprint and the runtime's supported build."), matchWrap())

        columns.addView(actions, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.15f).apply {
            marginEnd = dp(10)
        })
        columns.addView(statusPanel, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.85f))
        page.addView(columns, matchWrap())

        val footer = text("PRIVATE • OFFLINE • YOUR GAME FILES STAY ON YOUR DEVICE", 10f, 0xFF77717F.toInt(), true)
        footer.gravity = Gravity.CENTER
        footer.setPadding(0, dp(18), 0, dp(4))
        page.addView(footer, matchWrap())

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(page)
            setBackgroundColor(0xFF100F14.toInt())
        }
        setContentView(scroll)
    }

    private fun onGameFolderSelected(uri: Uri) {
        persistReadPermission(uri)
        installManager.saveGameFolder(uri)
        executableInspection = "Checking isaac-ng.exe fingerprint…"
        refreshStatus()
        inspectGameFolder(uri)
    }

    private fun inspectGameFolder(uri: Uri) {
        Thread {
            val result = runCatching { installManager.inspectExecutable(uri) }
            runOnUiThread {
                executableInspection = result.fold(
                    onSuccess = { info ->
                        when {
                            info == null -> "isaac-ng.exe not found in this folder."
                            info.matchesKnownRuntimeInput -> "Exact known input matched (1.9.7.17.J460 target)."
                            else -> "Not recognised by the current recompiler.\n${info.sizeBytes} bytes · SHA-256 ${info.sha256.take(16)}…\nThis does not identify the game version."
                        }
                    },
                    onFailure = { "Could not inspect EXE: ${it.message ?: "read failed"}" }
                )
                refreshStatus()
            }
        }.start()
    }

    private fun importRuntime(uri: Uri) {
        importButton.isEnabled = false
        runtimeStatus.text = "Importing runtime…"
        Thread {
            val result = runCatching { GameRuntimeStore.importZip(this, uri) }
            runOnUiThread {
                importButton.isEnabled = true
                result.onSuccess {
                    Toast.makeText(this, "Runtime imported. This confirms package structure, not successful gameplay.", Toast.LENGTH_LONG).show()
                }.onFailure {
                    Toast.makeText(this, it.message ?: "Runtime import failed.", Toast.LENGTH_LONG).show()
                }
                refreshStatus()
            }
        }.start()
    }

    private fun refreshStatus() {
        val uri = installManager.getGameFolder()
        if (uri == null) {
            gameStatus.text = "No game folder selected."
        } else {
            val name = installManager.folderName(uri) ?: "Selected folder"
            val detected = installManager.looksLikeGameFolder(uri)
            gameStatus.text = if (detected) {
                "$name\nIsaac executable detected\nVersion: not verified"
            } else {
                "$name\nNo Isaac executable detected at the folder's top level"
            }
        }

        val ready = GameRuntimeStore.isInstalled(this)
        runtimeStatus.text = if (ready) {
            "Runtime package installed\nReady for a device launch test"
        } else {
            "No runtime imported\nImport a compatible build to enable Play"
        }
        launchButton.isEnabled = ready
        launchButton.alpha = if (ready) 1f else 0.48f
    }

    private fun panel() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = rounded(0xFF19171F.toInt(), dp(14))
    }

    private fun sectionTitle(value: String) =
        text(value, 12f, 0xFFFFD477.toInt(), true)

    private fun body(value: String) =
        text(value, 13f, 0xFFD1CBD7.toInt())

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setLineSpacing(dp(2).toFloat(), 1f)
        }

    private fun actionButton(label: String, backgroundColor: Int, textColor: Int, action: () -> Unit) =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(textColor)
            background = rounded(backgroundColor, dp(9))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            minHeight = dp(48)
            setOnClickListener { action() }
        }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius.toFloat()
    }

    private fun matchWrap() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    )

    private fun spaced() = matchWrap().apply { bottomMargin = dp(8) }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun persistReadPermission(uri: Uri) {
        try {
            contentResolver.takePersistableUriPermission(
                uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            // Some document providers do not offer persistable grants.
        }
    }
}
