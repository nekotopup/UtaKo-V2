package com.utako.app.data.spotify

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.lifecycle.lifecycleScope
import com.utako.app.MusicApp
import kotlinx.coroutines.launch

/**
 * Spotify sign-in in an embedded browser on Spotify's official page (ported from Auvalys 19.3): done when the page
 * lands on https://open.spotify.com and the "sp_dc" session cookie exists. The cookie is read once, the browser is
 * hidden at once and the encrypted sign-in is stored. No script bridge is added; the password is only ever typed on
 * Spotify's page. The WebView is kept out of screenshots/recents while here and Spotify cookies are removed when the
 * page closes (the YouTube sign-in shares the cookie jar and is left alone).
 */
class SpotifyLoginActivity : ComponentActivity() {
    private lateinit var web: WebView
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private var connecting = false
    private var done = false
    private var painted = false
    private var offline = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 0)
            setBackgroundColor(android.graphics.Color.rgb(0x12, 0x12, 0x12))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(24, 20, 12, 8)
        }
        status = TextView(this).apply {
            text = "Sign in to Spotify"
            setTextColor(android.graphics.Color.WHITE)
            textSize = 18f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        header.addView(status)
        header.addView(Button(this).apply {
            text = "Close"
            setOnClickListener { if (!connecting) finish() }
        })
        root.addView(header)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
        }
        root.addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 6))

        web = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            setBackgroundColor(android.graphics.Color.rgb(0x12, 0x12, 0x12))
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                userAgentString = mobileChromeUa(this@SpotifyLoginActivity)
            }
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, newProgress: Int) {
                    this@SpotifyLoginActivity.progress.progress = newProgress
                    this@SpotifyLoginActivity.progress.visibility = if (newProgress in 1..99 && !offline) View.VISIBLE else View.GONE
                }
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = !allowed(request.url)

                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                    check(url)
                }

                override fun onPageCommitVisible(view: WebView, url: String?) {
                    painted = true
                }

                override fun onPageFinished(view: WebView, url: String?) {
                    painted = true
                    check(url)
                }

                override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                    check(url)
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (request.isForMainFrame && !done) {
                        offline = true
                        showOffline()
                    }
                }
            }
        }
        root.addView(web)
        setContentView(root)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!connecting && web.canGoBack()) web.goBack() else finish()
            }
        })

        // start from a clean Spotify cookie jar (YouTube cookies are left alone)
        runCatching { SpotifyWebData.deleteCookies() }
        web.loadUrl(LOGIN_URL)
        updateStatus()
    }

    private fun updateStatus() {
        status.text = when {
            connecting -> "Connecting…"
            offline -> "No connection. Tap here to try again."
            !painted -> "Opening the sign-in page…"
            else -> "Sign in to Spotify"
        }
    }

    private fun showOffline() {
        progress.visibility = View.GONE
        updateStatus()
        status.setOnClickListener {
            offline = false
            painted = false
            progress.visibility = View.VISIBLE
            updateStatus()
            web.loadUrl(LOGIN_URL)
        }
    }

    private fun check(url: String?) {
        val u = url?.let(Uri::parse) ?: return
        if (u.scheme != "https" || u.host != "open.spotify.com") return
        SpotifyWebData.cookie("sp_dc")?.let(::finishWith)
    }

    private fun finishWith(cookie: String) {
        if (done) return
        done = true
        connecting = true
        updateStatus()
        runCatching {
            web.stopLoading()
            web.visibility = View.INVISIBLE
        }
        val account = (application as MusicApp).container.spotify
        lifecycleScope.launch {
            val ok = runCatching { account.connect(cookie) }.getOrDefault(false)
            if (ok) {
                cleanupWeb()
                finish()
            } else {
                status.text = "Couldn't save your sign-in. Try again."
                done = false
                connecting = false
                runCatching { web.visibility = View.VISIBLE }
            }
        }
    }

    private fun cleanupWeb() {
        runCatching { web.stopLoading() }
        runCatching { SpotifyWebData.deleteCookies() }
        runCatching { SpotifyWebData.wipeStorage() }
        runCatching { CookieManager.getInstance().flush() }
    }

    override fun onDestroy() {
        if (::web.isInitialized) {
            runCatching {
                web.webViewClient = WebViewClient()
                web.stopLoading()
                web.loadUrl("about:blank")
                web.destroy()
            }
        }
        cleanupWeb()
        super.onDestroy()
    }

    private companion object {
        const val LOGIN_URL = "https://accounts.spotify.com/login?continue=https%3A%2F%2Fopen.spotify.com%2F"
        val ALLOWED = listOf("spotify.com", "scdn.co", "google.com", "gstatic.com", "facebook.com", "apple.com")

        fun allowed(url: Uri): Boolean {
            if (url.scheme != "https" || url.userInfo != null) return false
            val h = url.host?.lowercase() ?: return false
            return ALLOWED.any { h == it || h.endsWith(".$it") }
        }

        /** The device's own web-view user agent without the web-view markers, so the page sees mobile Chrome. */
        fun mobileChromeUa(context: android.content.Context): String {
            val fallback = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/142.0.0.0 Mobile Safari/537.36"
            val ua = runCatching { WebSettings.getDefaultUserAgent(context) }.getOrNull() ?: return fallback
            if (!ua.contains("Chrome/")) return fallback
            return ua.replace("; wv)", ")")
                .replace(Regex(" Version/[0-9.]+"), "")
                .replace(Regex("; Build/[^;)]+"), "")
                .replace(Regex(" Build/[^;)]+"), "")
        }
    }
}
