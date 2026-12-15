package com.utako.app.data.supabase

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Patterns

/** Google OAuth stays in a real Chromium browser; never an embedded WebView. */
internal object AccountBrowser {
    private const val CUSTOM_TABS = "android.support.customtabs.action.CustomTabsService"
    private val chromium = listOf("org.chromium.chrome", "com.android.chrome", "com.brave.browser",
        "com.microsoft.emmx", "com.sec.android.app.sbrowser", "com.vivaldi.browser", "com.chrome.beta",
        "com.chrome.dev", "com.chrome.canary")

    fun validEmail(email: String): Boolean = email.length <= 254 && Patterns.EMAIL_ADDRESS.matcher(email).matches()

    fun open(context: Context, supabase: Supabase, email: String): String? = try {
        val address = email.trim()
        require(validEmail(address))
        val available = context.packageManager.queryIntentServices(Intent(CUSTOM_TABS), 0)
            .mapNotNull { it.serviceInfo?.takeIf { service -> service.exported }?.packageName }
        val browser = chromium.firstOrNull { it in available }
            ?: throw ActivityNotFoundException()
        val uri = Uri.parse(supabase.oauthUrl("google", AccountRedirectActivity.REDIRECT, loginHint = address))
        require(uri.scheme == "https" && !uri.host.isNullOrBlank()) { "Google sign-in requires HTTPS." }
        // Native Custom Tabs protocol: null session binder requests a browser-owned tab.
        val extras = Bundle().apply { putBinder("android.support.customtabs.extra.SESSION", null) }
        context.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage(browser).putExtras(extras)
            .putExtra("android.support.customtabs.extra.TITLE_VISIBILITY", 1))
        null
    } catch (_: ActivityNotFoundException) {
        "Install or enable Chromium, Chrome, Brave or another supported Chromium browser to sign in."
    } catch (_: Exception) {
        "Couldn't start sign-in. Check account configuration and your Chromium browser."
    }
}
