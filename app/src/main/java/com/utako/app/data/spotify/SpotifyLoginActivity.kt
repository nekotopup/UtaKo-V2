package com.utako.app.data.spotify

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import com.utako.app.MusicApp
import com.utako.app.R
import com.utako.app.ui.temu.Au
import com.utako.app.ui.temu.AuIcons
import com.utako.app.ui.temu.ProvideAu
import com.utako.app.ui.theme.AlwaysDark
import com.utako.app.ui.theme.MusicTheme
import kotlinx.coroutines.launch

/**
 * Spotify sign-in in an embedded browser on Spotify's official page (ported from Auvalys 19.3): done when the page
 * lands on https://open.spotify.com and the "sp_dc" session cookie exists. The cookie is read once, the browser is
 * hidden at once and the encrypted sign-in is stored. No script bridge is added; the password is only ever typed on
 * Spotify's page. The WebView is kept out of screenshots/recents while here and Spotify cookies are removed when the
 * page closes (the YouTube sign-in shares the cookie jar and is left alone).
 *
 * The page uses Auvalys' sign-in frame: a back arrow and the page's own web title on top, a thin loading line, the
 * page in a 24 dp rounded card, and covers for opening, offline, saving and failure.
 */
class SpotifyLoginActivity : ComponentActivity() {
    private var web: WebView? = null
    private var connecting by mutableStateOf(false)
    private var done = false
    private var painted by mutableStateOf(false)
    private var offline by mutableStateOf(false)
    private var title by mutableStateOf<String?>(null)
    private var loading by mutableStateOf(0)
    private var failed by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.setFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE, android.view.WindowManager.LayoutParams.FLAG_SECURE)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val w = web
                if (!connecting && w != null && w.canGoBack()) w.goBack() else finish()
            }
        })

        // start from a clean Spotify cookie jar (YouTube cookies are left alone)
        runCatching { SpotifyWebData.deleteCookies() }

        setContent {
            MusicTheme {
                AlwaysDark(MaterialTheme.colorScheme.background) {
                    ProvideAu { LoginScreen() }
                }
            }
        }
    }

    @Composable
    private fun LoginScreen() {
        val c = Au.colors
        val bar = animateFloatAsState(if (loading in 1..99) 1f else 0f, label = "bar").value
        Column(Modifier.fillMaxSize().background(c.background)) {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable {
                        if (!connecting) { val w = web; if (w != null && w.canGoBack()) w.goBack() else finish() }
                    },
                    contentAlignment = Alignment.Center,
                ) { Icon(AuIcons.Back, stringResource(R.string.spec_back), tint = c.text, modifier = Modifier.size(24.dp)) }
                SpotifyMark(Modifier.size(26.dp))
                Spacer(Modifier.width(12.dp))
                Text(
                    title ?: stringResource(R.string.spotify_login_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
                    color = c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
            }
            if (bar > 0f) {
                LinearProgressIndicator(
                    { loading / 100f },
                    Modifier.fillMaxWidth().height(2.dp),
                    color = SpotifyGreen,
                    trackColor = Color.Transparent,
                )
            } else {
                Spacer(Modifier.height(2.dp))
            }
            Box(
                Modifier.weight(1f).fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(c.surface),
            ) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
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
                                    this@SpotifyLoginActivity.loading = newProgress
                                }

                                override fun onReceivedTitle(view: WebView, t: String?) {
                                    this@SpotifyLoginActivity.title = t?.takeIf { it.isNotBlank() }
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
                                    if (request.isForMainFrame && !done) offline = true
                                }
                            }
                            loadUrl(LOGIN_URL)
                            web = this
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                when {
                    offline -> Cover {
                        Icon(AuIcons.Warning, null, tint = c.muted, modifier = Modifier.size(40.dp))
                        Spacer(Modifier.height(12.dp))
                        Text(stringResource(R.string.spotify_login_offline_title), style = MaterialTheme.typography.titleMedium, color = c.text)
                        Spacer(Modifier.height(4.dp))
                        Text(stringResource(R.string.spotify_login_offline_text), style = MaterialTheme.typography.bodySmall, color = c.muted, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(16.dp))
                        Box(
                            Modifier.width(180.dp).height(48.dp).clip(RoundedCornerShape(24.dp)).background(c.accent).clickable {
                                offline = false
                                painted = false
                                web?.loadUrl(LOGIN_URL)
                            },
                            contentAlignment = Alignment.Center,
                        ) { Text(stringResource(R.string.temu_retry), style = MaterialTheme.typography.labelLarge, color = c.onAccent) }
                    }
                    connecting || !painted -> Cover { CircularProgressIndicator(color = c.accent) }
                }
            }
            Spacer(Modifier.height(8.dp).navigationBarsPadding())
        }
        if (failed) {
            AlertDialog(
                onDismissRequest = {},
                containerColor = c.surfaceHigh,
                titleContentColor = c.text,
                textContentColor = c.muted,
                title = { Text(stringResource(R.string.spotify_login_failed_title)) },
                text = { Text(stringResource(R.string.spotify_login_failed)) },
                confirmButton = {
                    TextButton(onClick = {
                        failed = false
                        done = false
                        connecting = false
                        web?.visibility = View.VISIBLE
                        web?.loadUrl(LOGIN_URL)
                    }) { Text(stringResource(R.string.temu_retry)) }
                },
            )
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
        runCatching {
            web?.stopLoading()
            web?.visibility = View.INVISIBLE
        }
        val account = (application as MusicApp).container.spotify
        lifecycleScope.launch {
            val ok = runCatching { account.connect(cookie) }.getOrDefault(false)
            if (ok) {
                cleanupWeb()
                finish()
            } else {
                failed = true
                done = false
                connecting = false
            }
        }
    }

    private fun cleanupWeb() {
        runCatching { web?.stopLoading() }
        runCatching { SpotifyWebData.deleteCookies() }
        runCatching { SpotifyWebData.wipeStorage() }
        runCatching { CookieManager.getInstance().flush() }
    }

    override fun onDestroy() {
        web?.let { w ->
            runCatching {
                w.webViewClient = WebViewClient()
                w.stopLoading()
                w.loadUrl("about:blank")
                w.destroy()
            }
        }
        web = null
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

private val SpotifyGreen = Color(0xFF1ED760)

/** The Spotify mark: green circle with three black arcs, drawn without a drawable. */
@Composable
private fun SpotifyMark(modifier: Modifier = Modifier) {
    Canvas(modifier.clip(CircleShape).background(SpotifyGreen)) {
        val w = size.width
        val stroke = w * 0.085f
        fun arc(y: Float, half: Float, curve: Float) = drawArc(
            color = Color.Black,
            startAngle = 200f,
            sweepAngle = 140f,
            useCenter = false,
            topLeft = Offset(w / 2 - half, y - curve / 2),
            size = androidx.compose.ui.geometry.Size(half * 2, curve),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke, cap = StrokeCap.Round),
        )
        arc(w * 0.40f, w * 0.34f, w * 0.20f)
        arc(w * 0.55f, w * 0.28f, w * 0.16f)
        arc(w * 0.68f, w * 0.22f, w * 0.12f)
    }
}

/** The centred cover over the page (Auvalys Cover). */
@Composable
private fun Cover(content: @Composable () -> Unit) {
    val c = Au.colors
    Box(
        Modifier.fillMaxSize().background(c.background.copy(alpha = 0.94f)).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) { content() }
    }
}
