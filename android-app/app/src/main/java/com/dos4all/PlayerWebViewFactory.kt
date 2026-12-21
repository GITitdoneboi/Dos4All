package com.dos4all

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebChromeClient
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewClientCompat
import java.io.ByteArrayInputStream
import java.io.File

/**
 * Creates the locally hosted js-dos WebView and owns its asset and navigation policy.
 *
 * The activity retains ownership of game/session state and supplies the narrow callbacks
 * needed by the player page. The JavaScript bridge remains an activity-owned adapter.
 */
internal class PlayerWebViewFactory(
    private val context: Context,
    private val bundleDirectory: File,
    private val installedDirectory: File,
    private val sessionDirectory: File,
    private val hostedArchiveName: () -> String?,
    private val hostedArchive: () -> ByteArray?,
    private val bridge: Any,
    private val onPlayerReady: () -> Unit
) {
    @SuppressLint("SetJavaScriptEnabled")
    fun create(): WebView {
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
            .addPathHandler("/hosted/") { path ->
                if (path == hostedArchiveName()) {
                    hostedArchive()?.let {
                        WebResourceResponse("application/zip", null, ByteArrayInputStream(it))
                    }
                } else {
                    null
                }
            }
            .addPathHandler(
                "/bundles/",
                WebViewAssetLoader.InternalStoragePathHandler(context, bundleDirectory)
            )
            .addPathHandler(
                "/installed/",
                WebViewAssetLoader.InternalStoragePathHandler(context, installedDirectory)
            )
            .addPathHandler(
                "/sessions/",
                WebViewAssetLoader.InternalStoragePathHandler(context, sessionDirectory)
            )
            .build()

        return WebView(context).apply {
            setBackgroundColor(0xFF11151C.toInt())
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.mediaPlaybackRequiresUserGesture = true
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            addJavascriptInterface(bridge, "Dos4All")
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClientCompat() {
                override fun shouldInterceptRequest(
                    view: WebView,
                    request: android.webkit.WebResourceRequest
                ): WebResourceResponse {
                    if (PlayerWebViewPolicy.shouldBlockResourceRequest(
                            request.url.scheme,
                            request.url.host
                        )
                    ) {
                        return blockedResponse()
                    }

                    val response = loader.shouldInterceptRequest(request.url)
                        ?: return missingAssetResponse()
                    val headers = response.responseHeaders.orEmpty().toMutableMap()
                    headers["Cross-Origin-Opener-Policy"] = "same-origin"
                    headers["Cross-Origin-Embedder-Policy"] = "require-corp"
                    response.responseHeaders = headers
                    return response
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: android.webkit.WebResourceRequest
                ): Boolean = PlayerWebViewPolicy.shouldOverrideNavigation(request.url.host)

                override fun onPageFinished(view: WebView, url: String) {
                    super.onPageFinished(view, url)
                    if (url.endsWith(PlayerWebViewPolicy.PLAYER_PATH)) {
                        onPlayerReady()
                    }
                }
            }
            loadUrl(PlayerWebViewPolicy.PLAYER_URL)
        }
    }

    private fun blockedResponse() = WebResourceResponse(
        "text/plain",
        "utf-8",
        403,
        "Blocked",
        mapOf("Cache-Control" to "no-store"),
        ByteArrayInputStream(ByteArray(0))
    )

    private fun missingAssetResponse() = WebResourceResponse(
        "text/plain",
        "utf-8",
        404,
        "Not Found",
        mapOf("Cache-Control" to "no-store"),
        ByteArrayInputStream(ByteArray(0))
    )
}

/**
 * Pure URL checks kept separate so the allow-list contract can be unit tested without a WebView.
 */
internal object PlayerWebViewPolicy {
    const val ASSET_HOST = "appassets.androidplatform.net"
    const val PLAYER_PATH = "/assets/player/player.html"
    const val PLAYER_URL = "https://$ASSET_HOST$PLAYER_PATH"

    fun shouldBlockResourceRequest(scheme: String?, host: String?): Boolean =
        scheme != "https" || host != ASSET_HOST

    fun shouldOverrideNavigation(host: String?): Boolean = host != ASSET_HOST
}
