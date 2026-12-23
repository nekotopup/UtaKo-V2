package com.utako.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.utako.app.data.supabase.AccountSync
import com.utako.app.data.supabase.Supabase
import com.utako.app.data.supabase.SyncState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun AccountSettings(services: Services) {
    val lib = services.library
    val supabase = lib.supabase
    val account = lib.account
    val listening = lib.accountListening
    if (supabase == null || account == null) {
        Section("Utako account") { Item("Sign in with Google", "Account sign-in isn't available in this build.") }
        return
    }
    val signedIn by account.signedIn.collectAsState()
    val email by account.email.collectAsState()
    val profile by account.profile.collectAsState()
    val state by account.state.collectAsState()
    val authMessage by supabase.authMessage.collectAsState()
    val scope = rememberCoroutineScope()
    var login by remember { mutableStateOf<DesktopAccountSignIn?>(null) }
    var waiting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var linkConfirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { login?.close() } }

    fun start() {
        if (!supabase.configured || waiting) return
        error = null
        login?.close()
        waiting = true
        try {
            login = DesktopAccountSignIn(supabase, scope) { ok, message ->
                waiting = false
                if (ok) { error = null; account.refreshAccount(); account.syncNow() }
                else error = message
            }
        } catch (e: Exception) {
            waiting = false
            error = "Couldn't start Google sign-in. Check your browser and try again."
        }
    }

    Section("Utako account") {
        if (signedIn) {
            val name = profile?.name?.takeIf { it.isNotBlank() } ?: email.orEmpty()
            Item(name, profile?.username?.takeIf { it.isNotBlank() }?.let { "@$it" } ?: email.orEmpty())
            Item("Account sync", when (val s = state) {
                is SyncState.Busy -> "Syncing..."
                is SyncState.Done -> "Synced: playlists, what you listened to, where you stopped."
                is SyncState.Failed -> "Couldn't sync: ${s.message}"
                SyncState.SignedOut -> ""
            }, onClick = { account.syncNow() }) { Action("Sync now") }
            if (listening != null) Item("Link this device's old listening history", "Copy this computer's old listening history and streak recoveries to the signed-in account. The local copy is kept.", onClick = { linkConfirm = true }) {
                Action(if (busy) "Linking..." else "Link")
            }
            Item("Sign out", "Sign out of this device. Your data stays in the account.", onClick = {
                runCatching { supabase.signOut(); account.refreshAccount(); error = null }
                    .onFailure { error = "Couldn't save sign-out on this device. Please try again." }
            }) { Action("Sign out") }
        } else if (!supabase.configured) {
            Item("Sign in with Google", "Account sign-in isn't configured for this build.")
        } else {
            Item("Sign in with Google", "Sync playlists, listening history and last position across devices.",
                onClick = if (waiting) null else { { start() } }) { Action(if (waiting) "Waiting..." else "Sign in") }
            if (waiting) Item("Waiting for Google sign-in", "Finish in the browser tab, then return here.", onClick = {
                login?.close(); login = null; waiting = false
            }) { Action("Cancel") }
        }
        (error ?: authMessage)?.let { Text(it, Modifier.padding(start = 18.dp, top = 8.dp, end = 18.dp, bottom = 12.dp), color = Palette.danger, fontSize = 13.sp) }
    }

    if (linkConfirm && listening != null && supabase.userId != null) {
        AlertDialog(
            onDismissRequest = { linkConfirm = false },
            containerColor = Palette.surface,
            title = { Text("Link this device's listening history?", fontSize = 22.sp) },
            text = { Text("Copy this computer's old listening history and streak recoveries to the currently signed-in account. Only continue if this history belongs to you. The local copy is kept.", color = Palette.ink2) },
            confirmButton = {
                TextButton({
                    linkConfirm = false
                    val owner = supabase.userId ?: return@TextButton
                    busy = true
                    scope.launch {
                        try {
                            val ok = listening.importGuest(owner)
                            if (ok) { error = null; account.syncNow() } else error = "Couldn't link history. Check the signed-in account and try again."
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { error = "Couldn't link history. The local copy is unchanged." }
                        finally { busy = false }
                    }
                }) { Text("Link history", color = Palette.accent) }
            },
            dismissButton = { TextButton({ linkConfirm = false }) { Text("Cancel", color = Palette.ink2) } },
        )
    }
}

/** The same Google sign-in button the phone uses, for the desktop first launch. */
@Composable
internal fun GoogleSignInButton(supabase: Supabase, account: AccountSync, onSignedIn: () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    var login by remember { mutableStateOf<DesktopAccountSignIn?>(null) }
    var waiting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val authMessage by supabase.authMessage.collectAsState()
    DisposableEffect(Unit) { onDispose { login?.close() } }

    fun start() {
        if (waiting) return
        error = null
        login?.close()
        waiting = true
        try {
            login = DesktopAccountSignIn(supabase, scope) { ok, message ->
                waiting = false
                if (ok) { error = null; account.refreshAccount(); account.syncNow(); onSignedIn() }
                else error = message
            }
        } catch (e: Exception) {
            waiting = false
            error = "Couldn't start Google sign-in. Check your browser and try again."
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = ::start, enabled = !waiting) { Text(if (waiting) "Waiting for Google..." else "Sign in with Google") }
        if (waiting) TextButton({ login?.close(); login = null; waiting = false }) { Text("Cancel", color = Palette.ink2) }
        (error ?: authMessage)?.let { Text(it, color = Palette.danger, fontSize = 13.sp) }
    }
}
