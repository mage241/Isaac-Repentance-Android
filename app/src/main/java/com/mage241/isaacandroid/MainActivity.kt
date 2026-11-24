package com.mage241.isaacandroid

import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.widget.FrameLayout
import android.widget.ScrollView
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

/**
 * Launcher for the locally-built Repentance+ runtime.
 * The user imports a distribution built from their own game copy on a PC.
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
    }

    private fun buildScreen() {
        val frame = FrameLayout(this).apply { setBackgroundColor(0xFF17130F.toInt()) }
        frame.addView(DoodleBackdrop(this), FrameLayout.LayoutParams(-1, -1))

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(28), dp(18), dp(28), dp(24))
        }
        val heading = TextView(this).apply {
            text = "MAGE'S REPENTANCE+"
            textSize = 29f
            typeface = Typeface.create("casual", Typeface.BOLD)
            setTextColor(0xFFFFD98A.toInt())
            gravity = Gravity.CENTER
            letterSpacing = 0.08f
            setShadowLayer(3f, 1f, 2f, 0xCC000000.toInt())
        }
        val subtitle = TextView(this).apply {
            text = "A little door into a very strange basement"
            textSize = 13f
            typeface = Typeface.create("serif", Typeface.ITALIC)
            setTextColor(0xFFD8C7A8.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(14))
        }
        status = TextView(this).apply {
            textSize = 12f
            typeface = Typeface.create("monospace", Typeface.NORMAL)
            setTextColor(0xFFE8DDC9.toInt())
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = panelBackground(0xE82B241F.toInt(), 0xFF9A7952.toInt())
        }
        val gameButton = makeButton("CHOOSE GAME FOLDER") { chooseGame.launch(null) }
        importButton = makeButton("IMPORT RUNTIME (.ZIP)") {
            chooseRuntimeZip.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
        }
        launchButton = makeButton("▶   PLAY REPENTANCE+") {
            startActivity(android.content.Intent(this, GameRuntimeActivity::class.java))
        }
        launchButton.isEnabled = false
        val modsButton = makeButton("CHOOSE MODS FOLDER  ·  SOON") { chooseMods.launch(null) }
        val probeButton = makeButton("DEVICE TEST / DIAGNOSTICS") {
            startActivity(android.content.Intent(this, RuntimeProbeActivity::class.java))
        }
        val note = TextView(this).apply {
            text = "Bring your own game files. Runtime support is still under construction."
            textSize = 11f
            typeface = Typeface.create("serif", Typeface.ITALIC)
            setTextColor(0xFFC2B39C.toInt())
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), 0)
        }
        content.addView(heading, matchWrap().apply { bottomMargin = dp(2) })
        content.addView(subtitle, matchWrap())
        content.addView(status, matchWrap().apply {
            bottomMargin = dp(13); leftMargin = dp(18); rightMargin = dp(18)
        })
        listOf(gameButton, importButton, launchButton, modsButton, probeButton).forEachIndexed { index, button ->
            content.addView(button, matchWrap().apply {
                leftMargin = dp(36); rightMargin = dp(36)
                bottomMargin = dp(if (index == 2) 15 else 8)
            })
        }
        content.addView(note, matchWrap())

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(content)
        }
        frame.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        setContentView(frame)
    }

    private fun matchWrap() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    )

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun panelBackground(fill: Int, stroke: Int) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(fill)
        setStroke(dp(2), stroke)
        cornerRadius = dp(5).toFloat()
    }

    private fun makeButton(label: String, action: () -> Unit) =
        Button(this).apply {
            text = label
            textSize = 14f
            typeface = Typeface.create("casual", Typeface.BOLD)
            letterSpacing = 0.04f
            isAllCaps = false
            setTextColor(0xFFFFE9C2.toInt())
            background = panelBackground(0xFF49382D.toInt(), 0xFFB18A5B.toInt())
            minHeight = dp(46)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            stateListAnimator = null
            setOnClickListener { action() }
        }

    /** Original pencil-like basement doodles; no game artwork is copied. */
    private class DoodleBackdrop(context: android.content.Context) : View(context) {
        private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFB99B73.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 2.2f * resources.displayMetrics.density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            alpha = 125
        }
        private val speck = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFB99B73.toInt(); style = Paint.Style.FILL; alpha = 32
        }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val d = resources.displayMetrics.density
            val w = width.toFloat(); val h = height.toFloat()
            for (i in 0..90) {
                val x = ((i * 97) % 997) / 997f * w
                val y = ((i * 193 + 41) % 991) / 991f * h
                canvas.drawCircle(x, y, (1 + i % 3) * d * 0.45f, speck)
            }
            val border = Path().apply {
                moveTo(13*d,18*d); lineTo(w-17*d,14*d); lineTo(w-12*d,h-18*d)
                lineTo(16*d,h-13*d); close()
            }
            canvas.drawPath(border, ink)
            val eye = Path().apply {
                moveTo(28*d,54*d); cubicTo(43*d,38*d,65*d,39*d,79*d,55*d)
                cubicTo(64*d,70*d,43*d,70*d,28*d,54*d)
            }
            canvas.drawPath(eye, ink)
            canvas.drawCircle(54*d, 54*d, 6*d, ink)
            drawStar(canvas, w-49*d, 54*d, 15*d)
            drawStar(canvas, 39*d, h-52*d, 10*d)
            val candle = RectF(w-72*d,h-61*d,w-58*d,h-26*d)
            canvas.drawRoundRect(candle, 2*d, 2*d, ink)
            val flame = Path().apply {
                moveTo(w-65*d,h-64*d)
                cubicTo(w-79*d,h-77*d,w-57*d,h-81*d,w-65*d,h-64*d)
            }
            canvas.drawPath(flame, ink)
            canvas.drawLine(w-80*d,h-25*d,w-50*d,h-25*d,ink)
        }
        private fun drawStar(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
            val path = Path()
            for (i in 0 until 10) {
                val a = Math.PI * i / 5.0 - Math.PI / 2.0
                val r = if (i % 2 == 0) radius else radius * 0.42f
                val x = cx + (kotlin.math.cos(a) * r).toFloat()
                val y = cy + (kotlin.math.sin(a) * r).toFloat()
                if (i == 0) path.moveTo(x,y) else path.lineTo(x,y)
            }
            path.close(); canvas.drawPath(path, ink)
        }
    }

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
        val runtime = if (runtimeReady) "Runtime: imported and ready"
            else "Runtime: not imported"
        val backend = WinlatorBackend.inspect(this)
        val backendStatus = if (backend.ready) backend.summary
            else backend.summary + "\nMissing: " + backend.missing.joinToString(", ")
        status.text = "$game\n$runtime\n$backendStatus\n${NativeRuntime.initialize()}\n${DeviceRuntimeCapabilities.summary(this)}"
        launchButton.isEnabled = runtimeReady
    }
}
