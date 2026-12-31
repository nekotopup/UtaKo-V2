package com.utako.app.ui.temu

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utako.app.AppContainer
import com.utako.app.R
import com.utako.app.data.source.Song
import kotlinx.coroutines.delay

/**
 * Titik Temu, Auvalys 5.0 UI on UtaKo's engine and Supabase account: list -> page inside one route.
 * Signed-out users get the "sign in first" page (UtaKo's account route). Taste upload runs 20 s after start too.
 */
@Composable
fun TitikTemuHost(
    app: AppContainer,
    onBack: () -> Unit,
    bottomInset: Dp,
    onSignIn: () -> Unit,
    onSavePlaylist: suspend (String, List<Song>) -> Boolean,
) {
    ProvideAu {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val signedIn by app.account.signedIn.collectAsStateWithLifecycle()
        var pageId by remember { mutableStateOf<String?>(null) }
        var pageInvite by remember { mutableStateOf(false) }
        val flow = remember(app) {
            TemuFlow(
                app = app,
                context = context.applicationContext,
                scope = scope,
                openPage = { id, invite -> pageId = id; pageInvite = invite },
                openList = { pageId = null },
            )
        }

        LaunchedEffect(signedIn) {
            if (!signedIn) {
                pageId = null
                TemuRepo.clearLocal(app)
            } else {
                delay(20_000)
                runCatching { TasteSync.run(app, TemuUploadRules.Reason.START) }
                    .onFailure { android.util.Log.w("AuvalysTemu", "start upload failed: ${it.javaClass.simpleName}") }
            }
        }

        Box(Modifier.fillMaxSize()) {
            if (!signedIn) {
                Box(Modifier.fillMaxSize().background(Au.colors.background)) {
                    PushedTopBar(stringResource(R.string.temu_title), onBack = onBack, scrim = { 1f }) {}
                    Column(
                        Modifier.fillMaxSize().padding(horizontal = 32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(stringResource(R.string.temu_sign_in_needed), style = Ts.body, color = Au.colors.muted, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(18.dp))
                        InkPillButton(stringResource(R.string.temu_sign_in_action), icon = AuIcons.User, height = 48.dp, onClick = onSignIn)
                    }
                }
            } else {
                val id = pageId
                if (id == null) {
                    TemuListScreen(
                        app = app,
                        flow = flow,
                        onBack = onBack,
                        onOpenPage = { id, invite -> pageId = id; pageInvite = invite },
                        bottomInset = bottomInset,
                    )
                } else {
                    TemuPage(
                        app = app,
                        id = id,
                        invite = pageInvite,
                        player = app.player,
                        onBack = { pageId = null },
                        bottomInset = bottomInset,
                        onSavePlaylist = onSavePlaylist,
                    )
                }
            }
            ToastHost()
        }
    }
}
