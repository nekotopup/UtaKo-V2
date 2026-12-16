package com.utako.app.data.supabase

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AccountBrowserTest {
    @Test fun chromiumTabPreservesGooglePkceAndRequiresSupportedProvider() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val pm = shadowOf(activity.packageManager)
        fun install(pkg: String) {
            val info = ServiceInfo().apply { packageName = pkg; name = "$pkg.CustomTabs"; exported = true }
            pm.addOrUpdateService(info)
            pm.addIntentFilterForService(ComponentName(pkg, info.name), IntentFilter("android.support.customtabs.action.CustomTabsService"))
        }
        val store = MemorySessionStore()
        val api = Supabase(OkHttpClient(), "https://example.supabase.co", "test", store)
        val email = "listener+music@example.com"
        install("org.mozilla.firefox")
        assertNotNull(AccountBrowser.openYouTube(activity))
        assertNotNull(AccountBrowser.open(activity, api, email))
        assertNull(store.read())
        assertNull(shadowOf(activity).nextStartedActivity)
        install("com.android.chrome")
        install("org.chromium.chrome")
        assertNull(AccountBrowser.openYouTube(activity))
        val youtube = shadowOf(activity).nextStartedActivity
        assertEquals("org.chromium.chrome", youtube.`package`)
        assertTrue(youtube.hasExtra("android.support.customtabs.extra.SESSION"))
        assertTrue(youtube.getBooleanExtra("androidx.browser.customtabs.extra.ENABLE_EPHEMERAL_BROWSING", false))
        assertEquals("accounts.google.com", youtube.data!!.host)
        assertEquals("/v3/signin/identifier", youtube.data!!.path)
        assertEquals("youtube", youtube.data!!.getQueryParameter("service"))
        assertEquals("login", youtube.data!!.getQueryParameter("prompt"))
        assertEquals("https://music.youtube.com/", youtube.data!!.getQueryParameter("continue"))
        assertNull(store.read())
        for (invalid in listOf("", "listener", "@gmail.com", "one@example.com&prompt=none", "a".repeat(255) + "@example.com")) {
            assertNotNull(AccountBrowser.open(activity, api, invalid))
            assertNull(store.read())
            assertNull(shadowOf(activity).nextStartedActivity)
        }
        assertNull(AccountBrowser.open(activity, api, "  $email  "))
        val tab = shadowOf(activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, tab.action)
        assertEquals("org.chromium.chrome", tab.`package`)
        assertTrue(tab.hasExtra("android.support.customtabs.extra.SESSION"))
        val url = tab.data!!
        assertEquals("https", url.scheme)
        assertEquals("google", url.getQueryParameter("provider"))
        assertEquals(email, url.getQueryParameter("login_hint"))
        assertNull(url.getQueryParameter("prompt"))
        assertEquals("openid email profile", url.getQueryParameter("scopes"))
        assertEquals("s256", url.getQueryParameter("code_challenge_method"))
        assertTrue(url.getQueryParameter("redirect_to")!!.startsWith(AccountRedirectActivity.REDIRECT + "?state="))
    }
}
