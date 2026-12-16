package com.utako.app.data.youtube

import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebStorage
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.utako.app.MusicApp
import kotlinx.coroutines.launch

/** Official web pages only. No password form, JavaScript bridge, UA spoofing or SSL overrides. */
class YouTubeLoginActivity : ComponentActivity() {
    private lateinit var web: WebView
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val account = (application as MusicApp).container.youtubeWeb
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val status = TextView(this).apply {
            text = "Sign in on YouTube, then tap Connect this account. Google may refuse embedded sign-in; Utako cannot bypass that restriction."
            setPadding(24, 16, 24, 16)
        }
        val connect = Button(this).apply { text = "Connect this account" }
        layout.addView(status); layout.addView(connect)
        layout.addView(Button(this).apply { text = "Cancel"; setOnClickListener { finish() } })
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val uri = request.url
                    val host = uri.host.orEmpty()
                    return uri.scheme != "https" || uri.userInfo != null || !(host == "youtube.com" || host.endsWith(".youtube.com") || host == "accounts.google.com" || host == "consent.google.com")
                }
            }
        }
        layout.addView(web, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(layout)
        CookieManager.getInstance().apply {
            setAcceptCookie(true); setAcceptThirdPartyCookies(web, false)
            removeAllCookies { web.loadUrl("https://www.youtube.com/signin?next=https%3A%2F%2Fmusic.youtube.com%2F") }
        }
        connect.setOnClickListener {
            connect.isEnabled = false
            lifecycleScope.launch {
                try {
                    val cookie = CookieManager.getInstance().getCookie(YouTubeWebAccount.ORIGIN).orEmpty()
                    account.connect(cookie)
                    finish()
                } catch (error: kotlinx.coroutines.CancellationException) { throw error }
                catch (_: IllegalArgumentException) { status.text = "Sign-in is not complete. Finish Google verification on YouTube first." }
                catch (error: com.utako.app.data.supabase.AuthError) { status.text = error.message }
                catch (_: Exception) { status.text = "Could not connect or save the YouTube session. Existing account is unchanged." }
                finally { connect.isEnabled = true }
            }
        }
    }
    override fun onDestroy() {
        if (::web.isInitialized) { web.stopLoading(); web.destroy() }
        CookieManager.getInstance().removeAllCookies { CookieManager.getInstance().flush() }
        WebStorage.getInstance().deleteAllData()
        super.onDestroy()
    }
}
