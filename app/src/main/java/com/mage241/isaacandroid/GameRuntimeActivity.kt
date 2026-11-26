package com.mage241.isaacandroid

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.ValueCallback
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import android.util.Log
import android.util.Base64
import android.util.Base64OutputStream

/**
 * Runs the imported distribution from app-private storage under a secure local origin.
 * Requests are served locally; game files are not sent to a remote server.
 */
class GameRuntimeActivity : Activity() {
    private lateinit var runtimeRoot: File
    private var pendingFileCallback: ValueCallback<Array<Uri>>? = null

    companion object {
        private const val FILE_CHOOSER_REQUEST = 7412
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runtimeRoot = GameRuntimeStore.directory(this)
        if (!GameRuntimeStore.isInstalled(this)) {
            Toast.makeText(this, "Import a built game runtime ZIP first.", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        window.decorView.systemUiVisibility =
            (View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION)

        val webView = WebView(this).apply {
            setBackgroundColor(0xFF000000.toInt())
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
                    if (message.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                        Log.e("IsaacRuntime", "JS ${message.sourceId()}:${message.lineNumber()}: ${message.message()}")
                    }
                    return true
                }

                override fun onShowFileChooser(
                    webView: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?
                ): Boolean {
                    if (filePathCallback == null || fileChooserParams == null) return false
                    pendingFileCallback?.onReceiveValue(null)
                    pendingFileCallback = filePathCallback

                    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/*"
                        val accepted = fileChooserParams.acceptTypes
                            .filter { it.contains("/") && it != "*/*" }
                            .toMutableSet()
                        accepted += "application/zip"
                        accepted += "application/x-zip-compressed"
                        if (accepted.isNotEmpty()) {
                            putExtra(Intent.EXTRA_MIME_TYPES, accepted.toTypedArray())
                        }
                        putExtra(
                            Intent.EXTRA_ALLOW_MULTIPLE,
                            fileChooserParams.mode == FileChooserParams.MODE_OPEN_MULTIPLE
                        )
                    }
                    return try {
                        startActivityForResult(intent, FILE_CHOOSER_REQUEST)
                        true
                    } catch (error: Exception) {
                        Log.e("IsaacRuntime", "Could not open the Android file picker", error)
                        pendingFileCallback = null
                        filePathCallback.onReceiveValue(null)
                        false
                    }
                }
            }
            isFocusable = true
            isFocusableInTouchMode = true
            requestFocus(View.FOCUS_DOWN)
        }
        setContentView(webView)
        // The upstream reader Worker expects HTTP 206 + Content-Range for
        // ranged archive windows. Our private WebView file bridge currently
        // serves ?off=&len= slices directly as 200 responses, so keep the
        // worker disabled until the bridge implements true HTTP byte ranges.
        // The synchronous XHR fallback uses the bridge's exact byte-slice API.
        webView.loadUrl("https://isaac.local/play.html?reader=0")
    }

    @Deprecated("Deprecated in Android, retained for WebView file chooser compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == FILE_CHOOSER_REQUEST) {
            val callback = pendingFileCallback
            pendingFileCallback = null
            callback?.onReceiveValue(
                if (resultCode == RESULT_OK) WebChromeClient.FileChooserParams.parseResult(resultCode, data)
                else null
            )
        }
    }

    override fun onDestroy() {
        pendingFileCallback?.onReceiveValue(null)
        pendingFileCallback = null
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            window.decorView.systemUiVisibility =
                (View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION)
        }
    }

    private class RuntimeFileClient(private val root: File) : WebViewClient() {
        override fun shouldInterceptRequest(
            view: WebView?,
            request: WebResourceRequest?
        ): WebResourceResponse? {
            val url = request?.url ?: return null
            if (url.host != "isaac.local") return errorResponse(403, "Blocked")
            return serve(url, request.requestHeaders)
        }

        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            val url = request?.url ?: return true
            return url.host != "isaac.local"
        }
        override fun onReceivedHttpError(
            view: WebView?,
            request: WebResourceRequest?,
            response: WebResourceResponse?
        ) {
            val status = response?.statusCode ?: return
            if (status >= 400) {
                Log.e("IsaacRuntime", "HTTP $status for ${request?.url}")
            }
        }

        override fun onReceivedError(
            view: WebView?,
            request: WebResourceRequest?,
            error: android.webkit.WebResourceError?
        ) {
            if (request?.isForMainFrame == true) {
                Log.e(
                    "IsaacRuntime",
                    "Main page load failed: ${error?.errorCode} ${error?.description}"
                )
            }
        }

        private fun serve(uri: Uri, requestHeaders: Map<String, String>): WebResourceResponse {
            return try {
                val relative = Uri.decode(uri.encodedPath ?: "/").removePrefix("/").ifBlank { "play.html" }
                if (relative.split('/').any { it == ".." } || relative.contains('\\')) {
                    return errorResponse(403, "Blocked path")
                }
                val file = File(root, relative).canonicalFile
                val rootPath = root.canonicalFile.path + File.separator
                if (!file.path.startsWith(rootPath) || !file.isFile) {
                    return errorResponse(404, "File not found")
                }

                val rangeHeader = requestHeaders.entries
                    .firstOrNull { it.key.equals("Range", ignoreCase = true) }?.value
                if (rangeHeader != null) {
                    val match = Regex("^bytes=(\\d+)-(\\d*)$").matchEntire(rangeHeader.trim())
                        ?: return rangeErrorResponse(file.length())
                    val start = match.groupValues[1].toLongOrNull()
                        ?: return rangeErrorResponse(file.length())
                    val requestedEnd = match.groupValues[2].takeIf { it.isNotEmpty() }?.toLongOrNull()
                        ?: (file.length() - 1L)
                    if (start < 0L || start >= file.length() || requestedEnd < start ||
                        requestedEnd - start + 1L > 16L * 1024L * 1024L) {
                        return rangeErrorResponse(file.length())
                    }
                    val end = minOf(requestedEnd, file.length() - 1L)
                    val bytes = readSlice(file, start, end - start + 1L)
                    val mime = mimeType(file.name)
                    return WebResourceResponse(
                        mime,
                        if (mime.startsWith("text/") || mime.contains("javascript") || mime.contains("json")) "UTF-8" else null,
                        206,
                        "Partial Content",
                        mapOf(
                            "Cache-Control" to "no-cache",
                            "Access-Control-Allow-Origin" to "https://isaac.local",
                            "Accept-Ranges" to "bytes",
                            "Content-Range" to "bytes $start-$end/${file.length()}",
                            "Content-Length" to bytes.size.toString(),
                            "X-Content-Type-Options" to "nosniff"
                        ),
                        ByteArrayInputStream(bytes)
                    )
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
            } catch (_: Exception) {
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
            Thread {
                try {
                    Base64OutputStream(pipeOut, Base64.NO_WRAP).use { encoded ->
                        source.use { it.copyTo(encoded) }
                    }
                } catch (_: Exception) {
                    runCatching { pipeOut.close() }
                }
            }.start()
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
                    if (step <= 0) break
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

        private fun rangeErrorResponse(total: Long) = WebResourceResponse(
            "text/plain",
            "UTF-8",
            416,
            "Range Not Satisfiable",
            mapOf(
                "Cache-Control" to "no-store",
                "Content-Range" to "bytes */$total",
                "Accept-Ranges" to "bytes"
            ),
            ByteArrayInputStream(ByteArray(0))
        )

        private fun errorResponse(code: Int, message: String) = WebResourceResponse(
            "text/plain",
            "UTF-8",
            code,
            if (code == 404) "Not Found" else "Error",
            mapOf("Cache-Control" to "no-store"),
            ByteArrayInputStream(message.toByteArray())
        )
    }
}
