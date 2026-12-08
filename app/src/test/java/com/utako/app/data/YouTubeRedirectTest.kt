package com.utako.app.data

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.utako.app.data.supabase.AccountRedirectActivity
import com.utako.app.data.supabase.MemorySessionStore
import com.utako.app.data.supabase.Supabase
import com.utako.app.data.youtube.YouTubeAccount
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class YouTubeRedirectTest {
    @Test fun oneGoogleLoginRequestsYouTubeAccessAndReturnsToAndroid() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val supabase = Supabase(OkHttpClient(), "https://example.supabase.co", "public-test-key", MemorySessionStore())
        val authorize = Uri.parse(supabase.oauthUrl("google", AccountRedirectActivity.REDIRECT))
        assertTrue(authorize.getQueryParameter("scopes")!!.split(' ').contains(YouTubeAccount.SCOPE))
        val callback = authorize.getQueryParameter("redirect_to")!!
        assertEquals(AccountRedirectActivity.REDIRECT, callback.substringBefore('?'))
        assertTrue(Uri.parse(callback).getQueryParameter("state")!!.isNotBlank())
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(callback + "&code=test"))
            .addCategory(Intent.CATEGORY_BROWSABLE).setPackage(context.packageName)
        assertEquals(AccountRedirectActivity::class.java.name,
            context.packageManager.resolveActivity(intent, 0)?.activityInfo?.name)
    }
}
