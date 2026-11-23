package com.mage241.isaacandroid

import android.annotation.SuppressLint
import android.app.Activity
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.util.Base64OutputStream
import android.util.Log
import android.view.View
import android.view.WindowManager
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream

/**
 * Runs the imported distribution from app-private storage under a secure local origin.
 * Requests are served locally; game files are not sent to a remote server.
 */
class GameRuntimeActivity : Activity() {
    private lateinit var runtimeRoot: File

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runtimeRoot = GameRuntimeStore.directory(this)
        if (!GameRuntimeStore.isInstalled(this)) {
            Toast.makeText(this, "Import a complete game runtime build first.", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        applyImmersiveMode()

        val webView = WebView(this).apply {
            setBackgroundColor(0xFF000000.toInt())
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mediaPlaybackRequiresUserGesture = false
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.setSupportMultipleWindows(false)
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.setSupportZoom(false)
            webViewClient = RuntimeFileClient(runtimeRoot)
            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                    val line = "${message.message()} (${message.sourceId()}:${message.lineNumber()})"
                    when (message.messageLevel()) {
                        ConsoleMessage.MessageLevel.ERROR -> Log.e(TAG, line)
                        ConsoleMessage.MessageLevel.WARNING -> Log.w(TAG, line)
                        else -> Log.d(TAG, line)
                    }
                    return true
                }
            }
            isFocusable = true
            isFocusableInTouchMode = true
            requestFocus(View.FOCUS_DOWN)
        }
        setContentView(webView)
        webView.loadUrl("https://isaac.local/play.html")
    }

    @Suppress("DEPRECATION")
    private fun applyImmersiveMode() {
        window.decorView.systemUiVisibility =
            (View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersiveMode()
    }

    override fun onDestroy() {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        super.onDestroy()
    }

    private class RuntimeFileClient(private val root: File) : WebViewClient() {
        override fun shouldInterceptRequest(
            view: WebView?,
            request: WebResourceRequest?
        ): WebResourceResponse? {
            val url = request?.url ?: return null
            if (url.host != "isaac.local") return errorResponse(403, "Blocked")
            if (request.method != "GET") return errorResponse(405, "Method not allowed")
            return serve(url)
        }

        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            val url = request?.url ?: return true
            return url.host != "isaac.local"
        }

        private fun serve(uri: Uri): WebResourceResponse {
            return try {
                val relative = Uri.decode(uri.encodedPath ?: "/").removePrefix("/").ifBlank { "play.html" }
                if (relative.split('/').any { it == ".." } || relative.contains('\\')) {
                    return errorResponse(403, "Blocked path")
                }
                val file = File(root, relative).canonicalFile
                val rootPath = root.canonicalFile.path + File.separator
                if (!file.path.startsWith(rootPath) || !file.isFile) {
                    return errorResponse(404, "File not found: $relative")
                }

                val offset = uri.getQueryParameter("off")?.toLongOrNull()
                val length = uri.getQueryParameter("len")?.toLongOrNull()
                val bytes = if (offset != null) {
                    if (offset < 0 || length == null || length < 0 || length > 16L * 1024L * 1024L) {
                        return errorResponse(400, "Invalid byte range")
                    }
                    readSlice(file, offset, length)
                } else {
                    null
                }

                val isBase64 = uri.getQueryParameter("b64") == "1"
                val stream = when {
                    isBase64 && bytes != null -> ByteArrayInputStream(Base64.encode(bytes, Base64.NO_WRAP))
                    isBase64 -> base64Stream(FileInputStream(file))
                    bytes != null -> ByteArrayInputStream(bytes)
                    else -> FileInputStream(file)
                }
                val mime = if (isBase64) "text/plain" else mimeType(file.name)
                WebResourceResponse(
                    mime,
                    if (mime.startsWith("text/") || mime.contains("javascript") || mime.contains("json")) "UTF-8" else null,
                    200,
                    "OK",
                    mapOf(
                        "Cache-Control" to "no-cache",
                        "Access-Control-Allow-Origin" to "https://isaac.local",
                        "X-Content-Type-Options" to "nosniff"
                    ),
                    stream
                )
            } catch (error: Exception) {
                Log.e(TAG, "Runtime request failed: $uri", error)
                errorResponse(500, "Could not read runtime file")
            }
        }

        /**
         * The upstream host uses synchronous XHR and expects base64 text. Stream
         * the encoding so large archives do not need to be copied into RAM.
         */
        private fun base64Stream(source: InputStream): InputStream {
            val pipeIn = PipedInputStream(64 * 1024)
            val pipeOut = PipedOutputStream(pipeIn)
            Thread({
                try {
                    Base64OutputStream(pipeOut, Base64.NO_WRAP).use { encoded ->
                        source.use { it.copyTo(encoded) }
                    }
                } catch (error: Exception) {
                    Log.w(TAG, "Base64 runtime stream closed early", error)
                    runCatching { pipeOut.close() }
                }
            }, "isaac-base64-stream").apply { isDaemon = true }.start()
            return pipeIn
        }

        private fun readSlice(file: File, offset: Long, requested: Long): ByteArray {
            val available = (file.length() - offset).coerceAtLeast(0L)
            val count = minOf(requested, available).toInt()
            val output = ByteArray(count)
            FileInputStream(file).use { input ->
                var skipped = 0L
                while (skipped < offset) {
                    val step = input.skip(offset - skipped)
                    if (step <= 0) throw IllegalArgumentException("Could not seek to requested archive offset")
                    skipped += step
                }
                var read = 0
                while (read < count) {
                    val n = input.read(output, read, count - read)
                    if (n < 0) break
                    read += n
                }
                return if (read == count) output else output.copyOf(read)
            }
        }

        private fun mimeType(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
            "html" -> "text/html"
            "mjs", "js" -> "text/javascript"
            "wasm" -> "application/wasm"
            "json" -> "application/json"
            "css" -> "text/css"
            "svg" -> "image/svg+xml"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "wav" -> "audio/wav"
            "mp3" -> "audio/mpeg"
            "ogg" -> "audio/ogg"
            "txt" -> "text/plain"
            else -> "application/octet-stream"
        }

        private fun errorResponse(code: Int, message: String) = WebResourceResponse(
            "text/plain",
            "UTF-8",
            code,
            when (code) {
                403 -> "Forbidden"
                404 -> "Not Found"
                405 -> "Method Not Allowed"
                else -> "Error"
            },
            mapOf("Cache-Control" to "no-store"),
            ByteArrayInputStream(message.toByteArray())
        )
    }

    companion object {
        private const val TAG = "IsaacRuntime"
    }
}
