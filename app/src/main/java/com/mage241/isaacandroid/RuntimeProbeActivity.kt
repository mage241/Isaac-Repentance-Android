package com.mage241.isaacandroid

import android.app.Activity
import android.os.Bundle
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream

/**
 * Tests the browser primitives required by the upstream Repentance+ WebAssembly port.
 * The probe is served from the same HTTPS origin as the game runtime so secure-context
 * APIs such as Origin Private File System are tested accurately.
 */
class RuntimeProbeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mediaPlaybackRequiresUserGesture = false
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse {
                    val url = request?.url
                    if (url?.host == "isaac.local" && url.path == "/runtime_probe.html") {
                        return try {
                            WebResourceResponse(
                                "text/html",
                                "UTF-8",
                                assets.open("runtime_probe.html")
                            )
                        } catch (_: Exception) {
                            errorResponse(500, "Could not load runtime probe")
                        }
                    }
                    return errorResponse(404, "Not found")
                }
            }
        }
        setContentView(webView)
        webView.loadUrl("https://isaac.local/runtime_probe.html")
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
