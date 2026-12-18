package com.utako.app.data.supabase

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Patterns

/** YouTube browsing and optional account sync both use browser-owned tabs. */
internal object AccountBrowser {
    private const val CUSTOM_TABS = "android.support.customtabs.action.CustomTabsService"
    private val chromium = listOf("org.chromium.chrome", "com.android.chrome", "com.brave.browser",
        "com.microsoft.emmx", "com.sec.android.app.sbrowser", "com.vivaldi.browser", "com.chrome.beta",
        "com.chrome.dev", "com.chrome.canary")

    fun validEmail(email: String): Boolean = email.length <= 254 && Patterns.EMAIL_ADDRESS.matcher(email).matches()

    fun openYouTube(context: Context): String? = openTab(context) {
        // Google's own email/phone form, forced to ask for credentials instead of listing accounts saved in the browser.
        Uri.parse("https://accounts.google.com/v3/signin/identifier?service=youtube&continue=https%3A%2F%2Fmusic.youtube.com%2F&flowName=GlifWebSignIn&flowEntry=ServiceLogin&prompt=login")
    }

    fun open(context: Context, supabase: Supabase, email: String): String? = openTab(context) {
        val address = email.trim()
        require(validEmail(address))
        Uri.parse(supabase.oauthUrl("google", AccountRedirectActivity.REDIRECT, scopes = "openid email profile", loginHint = address))
    }

    /** Direct sign-in without a pre-filled email: Google's page asks. */
    fun open(context: Context, supabase: Supabase): String? = openTab(context) {
        Uri.parse(supabase.oauthUrl("google", AccountRedirectActivity.REDIRECT, scopes = "openid email profile"))
    }

    private fun openTab(context: Context, destination: () -> Uri): String? = try {
        val available = context.packageManager.queryIntentServices(Intent(CUSTOM_TABS), 0)
            .mapNotNull { it.serviceInfo?.takeIf { service -> service.exported }?.packageName }
        val browser = chromium.firstOrNull { it in available }
        val uri = destination()
        require(uri.scheme == "https" && !uri.host.isNullOrBlank())
        // Native Custom Tabs protocol: null session binder requests a browser-owned tab.
        // Ephemeral browsing asks Chromium for a tab that shares no cookies with the device's signed-in accounts.
        val extras = Bundle().apply {
            putBinder("android.support.customtabs.extra.SESSION", null)
            putBoolean("androidx.browser.customtabs.extra.ENABLE_EPHEMERAL_BROWSING", true)
        }
        val intent = Intent(Intent.ACTION_VIEW, uri)
        if (browser != null) intent.setPackage(browser).putExtras(extras).putExtra("android.support.customtabs.extra.TITLE_VISIBILITY", 1)
        context.startActivity(intent)
        null
    } catch (_: ActivityNotFoundException) {
        "Install or enable Chromium, Chrome, Brave or another supported Chromium browser to sign in."
    } catch (_: Exception) {
        "Couldn't start sign-in. Check your Chromium browser and try again."
    }
}
