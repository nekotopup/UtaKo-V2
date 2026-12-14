package com.utako.app.data.supabase

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import com.utako.app.MainActivity
import com.utako.app.MusicApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Shared Google account and YouTube consent callback; Supabase exchanges the PKCE code. */
class AccountRedirectActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as MusicApp).container
        val answer = intent?.dataString
        // Application-owned work survives the browser callback activity being recreated.
        callbacks.launch {
            try {
                if (answer != null && container.supabase.finishOAuth(answer)) {
                    container.account.refreshAccount()
                    container.account.syncNow()
                } else {
                    Toast.makeText(applicationContext, container.supabase.authMessage.value
                        ?: "Google sign-in wasn't accepted. Please try again.", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                Toast.makeText(applicationContext, "Google sign-in failed. Please try again.", Toast.LENGTH_LONG).show()
            } finally {
                startActivity(Intent(this@AccountRedirectActivity, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                finish()
            }
        }
    }

    companion object {
        const val REDIRECT = "com.utako.app://account/callback"
        private val callbacks = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    }
}
