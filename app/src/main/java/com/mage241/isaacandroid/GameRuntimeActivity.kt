package com.mage241.isaacandroid

import android.annotation.SuppressLint
import android.app.Activity
import android.net.Uri
import android.os.Bundle
import android.view.View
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
import java.io.RandomAccessFile
import android.util.Base64
import android.util.Base64OutputStream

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
            isFocusable = true
            isFocusableInTouchMode = true
            requestFocus(View.FOCUS_DOWN)
        }
        setContentView(webView)
        webView.loadUrl("https://isaac.local/play.html")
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
            return serve(url, request.method, request.requestHeaders)
        }

        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            val url = request?.url ?: return true
            return url.host != "isaac.local"
        }

        private data class ByteRange(val start: Long, val endInclusive: Long) {
            val length: Long get() = endInclusive - start + 1
        }

        private fun parseRange(header: String?, size: Long): ByteRange? {
            if (header.isNullOrBlank() || !header.startsWith("bytes=") || header.contains(",")) return null
            val spec = header.removePrefix("bytes=").trim()
            val dash = spec.indexOf('-')
            if (dash < 0) return null
            val left = spec.substring(0, dash).trim()
            val right = spec.substring(dash + 1).trim()
            if (size <= 0) return null

            val start: Long
            val end: Long
            if (left.isEmpty()) {
                val suffix = right.toLongOrNull()?.takeIf { it > 0 } ?: return null
                start = (size - suffix).coerceAtLeast(0L)
                end = size - 1
            } else {
                start = left.toLongOrNull()?.takeIf { it >= 0 } ?: return null
                end = if (right.isEmpty()) size - 1 else right.toLongOrNull() ?: return null
                if (end < start || start >= size) return null
            }
            return ByteRange(start, minOf(end, size - 1))
        }

        private fun rangeError(size: Long): WebResourceResponse = WebResourceResponse(
            "text/plain",
            "UTF-8",
            416,
            "Range Not Satisfiable",
            mapOf(
                "Cache-Control" to "no-store",
                "Accept-Ranges" to "bytes",
                "Content-Range" to "bytes */$size"
            ),
            ByteArrayInputStream(ByteArray(0))
        )

        private fun serve(
            uri: Uri,
            method: String,
            requestHeaders: Map<String, String>
        ): WebResourceResponse {
            return try {
                if (method != "GET" && method != "HEAD") {
                    return WebResourceResponse(
                        "text/plain", "UTF-8", 405, "Method Not Allowed",
                        mapOf("Allow" to "GET, HEAD", "Cache-Control" to "no-store"),
                        ByteArrayInputStream(ByteArray(0))
                    )
                }

                val relative = Uri.decode(uri.encodedPath ?: "/").removePrefix("/").ifBlank { "play.html" }
                if (relative.split('/').any { it == ".." } || relative.contains('\\\\')) {
                    return errorResponse(403, "Blocked path")
                }
                val file = File(root, relative).canonicalFile
                val rootPath = root.canonicalFile.path + File.separator
                if (!file.path.startsWith(rootPath) || !file.isFile) {
                    return errorResponse(404, "File not found")
                }

                val offset = uri.getQueryParameter("off")?.toLongOrNull()
                val length = uri.getQueryParameter("len")?.toLongOrNull()
                val isBase64 = uri.getQueryParameter("b64") == "1"
                val version = uri.getQueryParameter("v")
                val headers = mutableMapOf(
                    "Accept-Ranges" to "bytes",
                    "X-Content-Type-Options" to "nosniff",
                    "Access-Control-Allow-Origin" to "https://isaac.local",
                    "Cross-Origin-Resource-Policy" to "same-origin",
                    "Cache-Control" to if (!isBase64 && !version.isNullOrBlank()) {
                        "public, max-age=31536000, immutable"
                    } else {
                        "no-cache"
                    }
                )

                // Match the upstream host's HTTP range contract. The reader Worker
                // checks for 206 + Content-Range; returning the whole archive as 200
                // is a valid fallback, but needlessly reads huge files into memory.
                val rangeHeader = requestHeaders.entries.firstOrNull {
                    it.key.equals("Range", ignoreCase = true)
                }?.value
                if (offset == null && !isBase64 && !rangeHeader.isNullOrBlank()) {
                    val range = parseRange(rangeHeader, file.length()) ?: return rangeError(file.length())
                    headers["Content-Range"] = "bytes ${range.start}-${range.endInclusive}/${file.length()}"
                    headers["Content-Length"] = range.length.toString()
                    return WebResourceResponse(
                        mimeType(file.name),
                        if (mimeType(file.name).startsWith("text/") || mimeType(file.name).contains("javascript") || mimeType(file.name).contains("json")) "UTF-8" else null,
                        206,
                        "Partial Content",
                        headers,
                        if (method == "HEAD") ByteArrayInputStream(ByteArray(0))
                        else FileSliceInputStream(file, range.start, range.length)
                    )
                }

                val bytes = if (offset != null) {
                    if (offset < 0 || length == null || length < 0 || length > 16L * 1024L * 1024L) {
                        return errorResponse(400, "Invalid byte range")
                    }
                    readSlice(file, offset, length)
                } else {
                    null
                }

                val stream = when {
                    method == "HEAD" -> ByteArrayInputStream(ByteArray(0))
                    isBase64 && bytes != null -> ByteArrayInputStream(Base64.encode(bytes, Base64.NO_WRAP))
                    isBase64 -> base64Stream(FileInputStream(file))
                    bytes != null -> ByteArrayInputStream(bytes)
                    else -> FileInputStream(file)
                }
                val mime = if (isBase64) "text/plain" else mimeType(file.name)
                if (isBase64) {
                    headers["Content-Type"] = "text/plain; charset=utf-8"
                }
                val contentLength = when {
                    bytes != null -> if (isBase64) ((bytes.size + 2L) / 3L) * 4L else bytes.size.toLong()
                    isBase64 -> ((file.length() + 2L) / 3L) * 4L
                    else -> file.length()
                }
                headers["Content-Length"] = contentLength.toString()
                WebResourceResponse(
                    mime,
                    if (mime.startsWith("text/") || mime.contains("javascript") || mime.contains("json")) "UTF-8" else null,
                    200,
                    "OK",
                    headers,
                    stream
                )
            } catch (_: Exception) {
                errorResponse(500, "Could not read runtime file")
            }
        }

        /** Reads a bounded file range without buffering an entire archive in RAM. */
        private class FileSliceInputStream(file: File, offset: Long, length: Long) : InputStream() {
            private val input = RandomAccessFile(file, "r")
            private var remaining = length

            init {
                input.seek(offset)
            }

            override fun read(): Int {
                if (remaining <= 0) return -1
                val value = input.read()
                if (value >= 0) remaining--
                return value
            }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (remaining <= 0) return -1
                if (length == 0) return 0
                val count = input.read(buffer, offset, minOf(length.toLong(), remaining).toInt())
                if (count > 0) remaining -= count
                return count
            }

            override fun close() {
                input.close()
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
            // Match the upstream positional-read contract: offsets beyond EOF
            // return an empty slice instead of turning a valid read into HTTP 500.
            val available = (file.length() - offset).coerceAtLeast(0L)
            val count = minOf(requested, available).toInt()
            if (count == 0) return ByteArray(0)

            val output = ByteArray(count)
            RandomAccessFile(file, "r").use { input ->
                input.seek(offset)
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
            if (code == 404) "Not Found" else "Error",
            mapOf("Cache-Control" to "no-store"),
            ByteArrayInputStream(message.toByteArray())
        )
    }
}
