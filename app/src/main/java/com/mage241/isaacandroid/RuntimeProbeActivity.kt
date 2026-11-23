package com.mage241.isaacandroid

import android.app.Activity
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream

/**
 * Checks the exact secure-origin browser capabilities required by the
 * Repentance+ WebAssembly runtime. This is a device test, not the game.
 */
class RuntimeProbeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            webViewClient = ProbeClient()
        }
        setContentView(webView)

        val webViewVersion = WebView.getCurrentWebViewPackage()?.versionName ?: "unknown"
        val url = Uri.parse("https://isaac.local/__probe__/runtime_probe.html").buildUpon()
            .appendQueryParameter("webview", webViewVersion)
            .appendQueryParameter("android", Build.VERSION.RELEASE ?: "unknown")
            .appendQueryParameter("sdk", Build.VERSION.SDK_INT.toString())
            .build()
        webView.loadUrl(url.toString())
    }

    private class ProbeClient : WebViewClient() {
        override fun shouldInterceptRequest(
            view: WebView?,
            request: WebResourceRequest?
        ): WebResourceResponse? {
            val uri = request?.url ?: return null
            if (uri.host != "isaac.local") return blocked()
            return when (uri.path) {
                "/__probe__/runtime_probe.html" -> WebResourceResponse(
                    "text/html",
                    "UTF-8",
                    200,
                    "OK",
                    mapOf("Cache-Control" to "no-store"),
                    view?.context?.assets?.open("runtime_probe.html")
                        ?: ByteArrayInputStream(ByteArray(0))
                )
                "/__probe__/probe.wasm" -> WebResourceResponse(
                    "application/wasm",
                    null,
                    200,
                    "OK",
                    mapOf("Cache-Control" to "no-store"),
                    ByteArrayInputStream(byteArrayOf(0, 97, 115, 109, 1, 0, 0, 0))
                )
                else -> WebResourceResponse(
                    "text/plain", "UTF-8", 404, "Not Found", emptyMap(),
                    ByteArrayInputStream("Not found".toByteArray())
                )
            }
        }

        override fun shouldOverrideUrlLoading(
            view: WebView?,
            request: WebResourceRequest?
        ): Boolean = request?.url?.host != "isaac.local"

        private fun blocked() = WebResourceResponse(
            "text/plain", "UTF-8", 403, "Blocked", emptyMap(),
            ByteArrayInputStream("Blocked".toByteArray())
        )
    }
}
