package com.dos4all

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.dos4all.providers.ClassicDosGamesProvider

class ClassicDosGamesActivity : Activity() {
    private lateinit var browser: WebView
    private lateinit var status: TextView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent.getStringExtra(EXTRA_URL) ?: run {
            finish()
            return
        }
        if (url !in setOf(
                ClassicDosGamesProvider.onlineCatalogUrl,
                ClassicDosGamesProvider.alienCarnagePlayerUrl
            )
        ) {
            finish()
            return
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF11151C.toInt())
        }
        layout.addView(Button(this).apply {
            text = "Return to Dos4All"
            setOnClickListener { finish() }
        })
        status = TextView(this).apply {
            setTextColor(0xFFFFB4A9.toInt())
            visibility = View.GONE
        }
        layout.addView(status)
        browser = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    if (!request.isForMainFrame) return false
                    val allowed = ClassicDosGamesProvider.isAllowedPageUrl(request.url.toString())
                    if (!allowed) {
                        status.text = "This link is outside RGB Classic Games and cannot be opened here."
                        status.visibility = View.VISIBLE
                    }
                    return !allowed
                }

                override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                    status.visibility = View.GONE
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (request.isForMainFrame) {
                        status.text = "Could not load RGB Classic Games: ${error.description}"
                        status.visibility = View.VISIBLE
                    }
                }
            }
        }
        layout.addView(browser, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(layout)
        browser.loadUrl(url)
    }

    @Deprecated("Use the system back gesture")
    override fun onBackPressed() {
        if (::browser.isInitialized && browser.canGoBack()) browser.goBack() else super.onBackPressed()
    }

    override fun onPause() {
        if (::browser.isInitialized) browser.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (::browser.isInitialized) browser.onResume()
    }

    override fun onDestroy() {
        if (::browser.isInitialized) {
            browser.stopLoading()
            browser.destroy()
        }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_URL = "classic_dos_games_url"
    }
}
