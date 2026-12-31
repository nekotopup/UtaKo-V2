package com.utako.app.ui.temu

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon as M3Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utako.app.AppContainer
import com.utako.app.R
import com.utako.app.data.source.Song
import com.utako.app.player.MusicPlayer
import com.utako.app.temu.TasteSong
import com.utako.app.temu.TemuMatch
import com.utako.app.temu.TemuResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------------------------------------------------------------
// List screen
// ---------------------------------------------------------------------------------------------------------------------

@Composable
internal fun GatedPage(title: String) {
    Box(Modifier.fillMaxSize().background(Au.colors.background)) {
        PushedTopBar(title, onBack = {}, scrim = { 1f }) {}
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.temu_sign_in_needed), style = Ts.body, color = Au.colors.muted, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 32.dp))
        }
    }
}

internal class Once { var done = false }

/** "Rizal", "Rizal dan Dapz", "Rizal, Dapz, +2" (join order). */
@Composable
internal fun namesLine(info: TemuInfo): String {
    val names = info.ordered.map { it.name.ifBlank { "?" } }
    val two = stringResource(R.string.temu_names_two)
    val more = stringResource(R.string.temu_names_more)
    return TemuNames.join(names, { a, b -> two.format(a, b) }, { a, b, n -> more.format(a, b, n) })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TemuListScreen(
    app: AppContainer,
    flow: TemuFlow,
    onBack: () -> Unit,
    onOpenPage: (String, Boolean) -> Unit,
    bottomInset: Dp,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val c = Au.colors
    val ui = rememberCoroutineScope()
    val state by TemuRepo.list.collectAsState()
    val sums by TemuRepo.summaries.collectAsState()
    val profile by app.account.profile.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val density = LocalDensity.current.density
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        TemuRepo.loadCache(app)
        TemuRepo.refreshList(app)
    }

    Box(Modifier.fillMaxSize().background(c.background)) {
        val pull = rememberPullToRefreshState()
        val top = topRoom()
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = {
                refreshing = true
                ui.launch {
                    val p = TemuRepo.refreshList(app)
                    if (p != null) Toasts.show(appContext.getString(TemuMessages.of(p, TemuPlace.OTHER)), failure = true)
                    refreshing = false
                }
            },
            state = pull,
            indicator = { PullToRefreshDefaults.Indicator(state = pull, isRefreshing = refreshing, modifier = Modifier.align(Alignment.TopCenter).padding(top = top)) },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(top = top + 8.dp, bottom = bottomInset + 24.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(key = "buttons") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                        InkPillButton(stringResource(R.string.temu_create), Modifier.fillMaxWidth(), icon = AuIcons.Add, height = 52.dp) { flow.create() }
                        Spacer(Modifier.height(10.dp))
                        GlassPillButton(stringResource(R.string.temu_join_code), Modifier.fillMaxWidth(), icon = AuIcons.Qr, height = 52.dp) { flow.askCode() }
                    }
                }
                val groups = state.items
                when {
                    groups == null && state.problem == null ->
                        item(key = "loading") { Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) { ContainedLoader() } }
                    groups.isNullOrEmpty() && state.problem != null && state.problem != TemuProblem.UNAUTHORIZED ->
                        item(key = "problem") {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(stringResource(TemuMessages.of(state.problem!!, TemuPlace.OTHER)), style = Ts.body, color = c.text, textAlign = TextAlign.Center)
                                Spacer(Modifier.height(12.dp))
                                InkTextButton(stringResource(R.string.temu_retry), { ui.launch { TemuRepo.refreshList(app) } })
                            }
                        }
                    groups.isNullOrEmpty() ->
                        item(key = "empty") {
                            Text(
                                stringResource(R.string.temu_empty),
                                style = Ts.body,
                                color = c.muted,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
                            )
                        }
                    else -> {
                        if (state.problem == TemuProblem.OFFLINE || state.problem == TemuProblem.UNREACHABLE) {
                            item(key = "stale") {
                                Text(stringResource(R.string.temu_offline_note), style = Ts.secondary, color = c.muted, modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp))
                            }
                        }
                        item(key = "gap") { Spacer(Modifier.height(16.dp)) }
                        items(groups.orEmpty(), key = { it.id }) { info ->
                            TemuListCard(info, sums[info.id]?.match) { onOpenPage(info.id, false) }
                        }
                    }
                }
            }
        }
        if (flow.busy && flow.step == TemuFlow.Step.None) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { ContainedLoader() }
        }
        val scrolled = { pushedScrim(scrolledPx(listState), density) }
        PushedTopBar(stringResource(R.string.temu_title), onBack = onBack, scrim = scrolled) {
            if (profile != null) {
                Box {
                    BarAction(AuIcons.MoreHoriz, stringResource(R.string.library_more), tint = c.text) { menu = true }
                    AuPullDown(menu, { menu = false }) {
                        AuMenuItem(stringResource(R.string.temu_settings_rename), onClick = { menu = false; renaming = true }, icon = AuIcons.Edit)
                    }
                }
            }
        }
    }

    TemuFlowSheets(flow)

    if (renaming) {
        val name = profile?.name.orEmpty().ifBlank { profile?.email.orEmpty() }
        TextInputDialog(
            title = stringResource(R.string.temu_settings_rename),
            initial = name,
            hint = stringResource(R.string.temu_code_hint),
            canSave = { TemuAccount.cleanName(it) != null },
            onSave = { v ->
                ui.launch {
                    try {
                        TemuRepo.rename(app, v)
                        TemuRepo.refreshList(app)
                    } catch (e: TemuException) {
                        Toasts.show(appContext.getString(TemuMessages.of(e.problem, TemuPlace.OTHER)), failure = true)
                    }
                }
            },
            onDismiss = { renaming = false },
        )
    }
}

@Composable
private fun TemuListCard(info: TemuInfo, match: Int?, onClick: () -> Unit) {
    val c = Au.colors
    val interactions = remember { MutableInteractionSource() }
    val line =
        when {
            info.members.size < 2 -> stringResource(R.string.temu_waiting_friends)
            match != null -> stringResource(R.string.temu_match, match)
            else -> pluralStringResource(R.plurals.temu_n_members, info.members.size, info.members.size)
        }
    Row(
        Modifier
            .padding(horizontal = 20.dp, vertical = 5.dp)
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(c.surface)
            .specClick(interactions, scale = 0.985f, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MemberStack(info)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(namesLine(info), style = Ts.rowTitle, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(line, style = Ts.secondary, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        M3Icon(AuIcons.ChevronRight, null, tint = c.faint, modifier = Modifier.size(20.dp))
    }
}

@Composable
internal fun TemuFlowSheets(flow: TemuFlow) {
    when (val s = flow.step) {
        TemuFlow.Step.None -> {}
        TemuFlow.Step.Code -> JoinCodeAlert(flow.busy, flow.codeError, onSubmit = flow::submitCode, onEdit = { flow.codeError = null }, onDismiss = flow::dismiss)
        is TemuFlow.Step.Confirm -> ConfirmSheet(s.invite, flow.busy, onJoin = flow::confirm, onDismiss = flow::dismiss)
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Page screen
// ---------------------------------------------------------------------------------------------------------------------

internal class TemuPageModel(private val app: AppContainer, val id: String, private val scope: CoroutineScope) {
    var full by mutableStateOf<TemuFull?>(null)
        private set
    var result by mutableStateOf<TemuResult?>(null)
        private set
    var loading by mutableStateOf(true)
        private set
    var problem by mutableStateOf<TemuProblem?>(null)
        private set
    var gone by mutableStateOf(false)
        private set
    var meId by mutableStateOf<String?>(null)
        private set
    private var forced = false

    init {
        scope.launch {
            meId = app.supabase.userId
            refresh()
        }
    }

    private suspend fun show(f: TemuFull) {
        result = runCatching { TemuRepo.mix(f, System.currentTimeMillis()) }.getOrNull()
        full = f
    }

    suspend fun refresh() {
        problem = null
        try {
            runCatching { TasteSync.run(app, TemuUploadRules.Reason.PAGE) }
            var f = TemuRepo.fetchFull(app, id)
            val me = meId
            if (me != null && !forced && f.info.members.any { it.id == me && it.tasteAt == null }) {
                forced = true
                if (runCatching { TasteSync.run(app, TemuUploadRules.Reason.JOINED, force = true) }.getOrDefault(false)) f = TemuRepo.fetchFull(app, id)
            }
            show(f)
        } catch (e: TemuException) {
            problem = e.problem
            if (e.problem == TemuProblem.NOT_FOUND || e.problem == TemuProblem.FORBIDDEN) gone = true
        } catch (e: Exception) {
            android.util.Log.w("AuvalysTemu", "page refresh failed: ${e.javaClass.simpleName}")
            problem = TemuProblem.SERVER
        } finally {
            loading = false
        }
    }
}

@Composable
internal fun TemuPage(
    app: AppContainer,
    id: String,
    invite: Boolean,
    player: MusicPlayer,
    onBack: () -> Unit,
    bottomInset: Dp,
    onSavePlaylist: suspend (String, List<Song>) -> Boolean,
) {
    if (!app.supabase.signedIn) {
        GatedPage(stringResource(R.string.temu_title))
        return
    }
    TemuPageContent(app, id, invite, player, onBack, bottomInset, onSavePlaylist)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TemuPageContent(
    app: AppContainer,
    id: String,
    invite: Boolean,
    player: MusicPlayer,
    onBack: () -> Unit,
    bottomInset: Dp,
    onSavePlaylist: suspend (String, List<Song>) -> Boolean,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val c = Au.colors
    val ui = rememberCoroutineScope()
    val model = remember(id) { TemuPageModel(app, id, ui) }
    val state by TemuRepo.list.collectAsState()
    val info = model.full?.info ?: state.items?.firstOrNull { it.id == id }
    val result = model.result
    val listState = rememberLazyListState()
    val density = LocalDensity.current.density
    var inviting by remember { mutableStateOf(false) }
    var members by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    val playback by player.state.collectAsStateWithLifecycle()
    val nowPlaying = playback.current?.id

    val inviteOnce = remember { Once() }
    LaunchedEffect(Unit) {
        if (invite && !inviteOnce.done) {
            inviteOnce.done = true
            inviting = true
        }
    }

    val names = info?.let { namesLine(it) }.orEmpty()
    val queueTitle = stringResource(R.string.temu_playlist_name, names)
    val many = (info?.members?.size ?: 0) >= 2
    val songs = remember(result, many) { if (many && result?.enough == true) result.songs.distinctBy { it.song.id } else emptyList() }
    val tracks = remember(songs) { songs.map { s -> s.song.toSong() } }
    val ids = remember(tracks) { tracks.mapTo(HashSet()) { it.id } }
    val colors = remember(info) { info?.let { TemuLook.colors(it) }.orEmpty() }
    val fromHere = nowPlaying != null && nowPlaying in ids
    val canPlay = tracks.isNotEmpty()

    fun play(start: Int, shuffle: Boolean?) {
        if (tracks.isEmpty()) return
        if (shuffle == true) player.shuffleList(tracks, queueTitle) else player.playList(tracks, start, queueTitle)
    }

    Box(Modifier.fillMaxSize().background(c.background)) {
        val pull = rememberPullToRefreshState()
        val top = topRoom()
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = {
                refreshing = true
                ui.launch {
                    model.refresh()
                    model.problem?.let { Toasts.show(appContext.getString(TemuMessages.of(it, TemuPlace.PAGE)), failure = true) }
                    refreshing = false
                }
            },
            state = pull,
            indicator = { PullToRefreshDefaults.Indicator(state = pull, isRefreshing = refreshing, modifier = Modifier.align(Alignment.TopCenter).padding(top = top)) },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(top = top + 8.dp, bottom = bottomInset + 24.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(key = "header") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (info != null) TemuCover(info, Modifier.size(208.dp)) else Box(Modifier.size(208.dp).clip(RoundedCornerShape(24.dp)).background(c.surfaceHigh))
                        Spacer(Modifier.height(18.dp))
                        Text(stringResource(R.string.temu_title), style = Ts.pageTitle, color = c.text, textAlign = TextAlign.Center, maxLines = 1)
                        if (names.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text(names, style = Ts.rowTitle, color = c.muted, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        val full = model.full
                        val missing = full?.let { f -> f.info.ordered.filter { f.tastes[it.id] == null } }.orEmpty()
                        when {
                            !many || model.gone -> {}
                            result?.match != null -> {
                                Spacer(Modifier.height(12.dp))
                                Text(stringResource(R.string.temu_match, result.match!!), style = Ts.display, color = c.text, textAlign = TextAlign.Center, maxLines = 1)
                            }
                            missing.isNotEmpty() -> {
                                Spacer(Modifier.height(10.dp))
                                Text(stringResource(R.string.temu_waiting_data, missingNames(missing)), style = Ts.secondary, color = c.muted, textAlign = TextAlign.Center)
                            }
                        }
                        val bridge = result?.takeIf { many && it.enough }?.bridge
                        if (bridge != null) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                stringResource(R.string.temu_bridge, bridge.t),
                                style = Ts.secondary,
                                color = c.muted,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { tracks.indexOfFirst { it.id == bridge.id }.takeIf { it >= 0 }?.let { play(it, null) } }.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        if (model.problem == TemuProblem.OFFLINE || model.problem == TemuProblem.UNREACHABLE) {
                            if (full != null) {
                                Spacer(Modifier.height(8.dp))
                                Text(stringResource(R.string.temu_offline_note), style = Ts.secondary, color = c.faint, textAlign = TextAlign.Center)
                            }
                        }
                        Spacer(Modifier.height(20.dp))
                        if (!model.gone) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                val playing = fromHere && playback.isPlaying
                                InkPillButton(
                                    stringResource(if (playing) R.string.library_pause else R.string.library_play),
                                    Modifier.weight(1f),
                                    icon = if (playing) AuIcons.Pause else AuIcons.Play,
                                    enabled = canPlay,
                                    height = 48.dp,
                                ) { if (fromHere) player.toggle() else play(0, false) }
                                GlassPillButton(stringResource(R.string.library_shuffle), Modifier.weight(1f).alpha(if (canPlay) 1f else 0.4f), icon = AuIcons.Shuffle, height = 48.dp) {
                                    if (canPlay) play(0, true)
                                }
                                Box {
                                    GlassCircle(AuIcons.MoreHoriz, stringResource(R.string.library_more)) { menu = true }
                                    AuPullDown(menu, { menu = false }) {
                                        AuMenuItem(stringResource(R.string.temu_menu_invite), onClick = { menu = false; inviting = true }, icon = AuIcons.Add, enabled = info != null)
                                        AuMenuItem(
                                            stringResource(R.string.temu_menu_save),
                                            onClick = {
                                                menu = false
                                                ui.launch {
                                                    val ok = onSavePlaylist(queueTitle, tracks)
                                                    Toasts.show(appContext.getString(if (ok) R.string.temu_saved_playlist else R.string.social_err_later), failure = !ok)
                                                }
                                            },
                                            icon = AuIcons.PlaylistAdd,
                                            enabled = canPlay,
                                        )
                                        AuMenuItem(
                                            stringResource(R.string.temu_menu_card),
                                            onClick = {
                                                menu = false
                                                val i = info ?: return@AuMenuItem
                                                ui.launch {
                                                    val ok = TemuCard.share(context, i, names, result?.match.takeIf { many }, result?.bridge.takeIf { many && result?.enough == true })
                                                    if (!ok) Toasts.show(appContext.getString(R.string.temu_card_failed), failure = true)
                                                }
                                            },
                                            icon = AuIcons.Share,
                                            enabled = info != null,
                                        )
                                        AuMenuItem(stringResource(R.string.temu_menu_members), onClick = { menu = false; members = true }, icon = AuIcons.User, enabled = model.full != null)
                                        MenuSectionBreak()
                                        AuMenuItem(stringResource(R.string.temu_menu_leave), onClick = { menu = false; leaving = true }, icon = AuIcons.Logout, destructive = true)
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                }
                when {
                    model.gone -> item(key = "gone") { PageMessage(stringResource(R.string.temu_err_gone)) }
                    info == null && model.loading -> item(key = "loading") { Box(Modifier.fillMaxWidth().padding(top = 32.dp), contentAlignment = Alignment.Center) { ContainedLoader() } }
                    info == null -> item(key = "problem") { PageMessage(stringResource(TemuMessages.of(model.problem ?: TemuProblem.SERVER, TemuPlace.PAGE))) }
                    !many ->
                        item(key = "waiting") {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(stringResource(R.string.temu_waiting_friends), style = Ts.rowTitle, color = c.text, textAlign = TextAlign.Center)
                                Spacer(Modifier.height(16.dp))
                                InkPillButton(stringResource(R.string.temu_menu_invite), icon = AuIcons.Add, height = 48.dp) { inviting = true }
                            }
                        }
                    result == null && model.full == null -> item(key = "loading") { Box(Modifier.fillMaxWidth().padding(top = 32.dp), contentAlignment = Alignment.Center) { ContainedLoader() } }
                    result == null || !result.enough -> item(key = "few") { PageMessage(stringResource(R.string.temu_not_enough)) }
                    else ->
                        itemsIndexed(songs, key = { _, s -> s.song.id }, contentType = { _, _ -> "song" }) { i, s ->
                            val song = s.song
                            val active = song.id == nowPlaying
                            SpecRow(
                                title = song.t,
                                subtitle = listOfNotNull(joinArtists(song.a).takeIf { it.isNotBlank() }, formatDuration(song.d).takeIf { it.isNotEmpty() }).joinToString(" • "),
                                state = if (active) RowState.ACTIVE else RowState.NORMAL,
                                badges = { MemberDots(s.from, colors) },
                                leading = { RowCover(song.th, active = active, playing = playback.isPlaying) },
                                onClick = { if (active) player.toggle() else play(i, null) },
                            )
                        }
                }
            }
        }
        val scrim = { pushedScrim(scrolledPx(listState), density) }
        PushedTopBar(stringResource(R.string.temu_title), onBack = onBack, scrim = scrim, titleAlpha = scrim)
    }

    if (inviting && info != null) InviteSheet(info) { inviting = false }
    val f = model.full
    if (members && f != null) MembersSheet(app, f, model.meId) { members = false }
    if (leaving) {
        val last = (info?.members?.size ?: 0) <= 1
        ConfirmDialog(
            title = stringResource(R.string.temu_leave_question),
            message = stringResource(if (last) R.string.temu_leave_last else R.string.temu_leave_message),
            onConfirm = {
                ui.launch {
                    try {
                        TemuRepo.leave(app, id)
                        ui.launch { onBack() }
                    } catch (e: TemuException) {
                        Toasts.show(appContext.getString(TemuMessages.of(e.problem, TemuPlace.PAGE)), failure = true)
                    }
                }
            },
            onDismiss = { leaving = false },
            confirm = stringResource(R.string.temu_leave),
            destructive = true,
        )
    }
}

@Composable
private fun missingNames(missing: List<TemuMemberInfo>): String {
    val two = stringResource(R.string.temu_names_two)
    val more = stringResource(R.string.temu_names_more)
    return TemuNames.join(missing.map { it.name.ifBlank { "?" } }, { a, b -> two.format(a, b) }, { a, b, n -> more.format(a, b, n) })
}

@Composable
private fun PageMessage(text: String) {
    Text(text, style = Ts.body, color = Au.colors.muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp))
}

// ---------------------------------------------------------------------------------------------------------------------
// Sheets
// ---------------------------------------------------------------------------------------------------------------------

@Composable
internal fun ConfirmSheet(invite: TemuInvite, busy: Boolean, onJoin: () -> Unit, onDismiss: () -> Unit) {
    AuMenuSheet(onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 20.dp)) {
            SheetTitle(stringResource(if (invite.inviter.isNotBlank()) R.string.temu_join_title else R.string.temu_join_generic, invite.inviter.ifBlank { stringResource(R.string.temu_title) }))
            Spacer(Modifier.height(8.dp))
            if (invite.members > 0) SheetNote(pluralStringResource(R.plurals.temu_n_members, invite.members, invite.members))
            Spacer(Modifier.height(12.dp))
            SheetNote(stringResource(R.string.temu_shared_line))
            Spacer(Modifier.height(20.dp))
            if (invite.full) {
                Text(stringResource(R.string.temu_err_full), style = Ts.rowTitleSmall, color = Au.colors.error, modifier = Modifier.padding(horizontal = 20.dp))
                Spacer(Modifier.height(16.dp))
            }
            SheetButton(stringResource(R.string.temu_join), busy = busy, enabled = !invite.full, modifier = Modifier.padding(horizontal = 20.dp), onClick = onJoin)
            Spacer(Modifier.height(10.dp))
            GlassPillButton(stringResource(R.string.look_cancel), Modifier.fillMaxWidth().padding(horizontal = 20.dp), height = 52.dp, onClick = onDismiss)
        }
    }
}

@Composable
private fun SheetTitle(text: String) {
    Text(text, style = Ts.section, color = Au.colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 20.dp))
}

@Composable
private fun SheetNote(text: String, modifier: Modifier = Modifier) {
    Text(text, style = Ts.secondary, color = Au.colors.muted, modifier = modifier.padding(horizontal = 20.dp))
}

@Composable
internal fun SheetButton(text: String, busy: Boolean = false, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = Au.colors
    val interactions = remember { MutableInteractionSource() }
    val on = enabled && !busy
    Box(
        modifier
            .fillMaxWidth()
            .height(52.dp)
            .pressScale(interactions)
            .clip(AuShape.Pill)
            .background(if (enabled) c.accent else c.accent.copy(alpha = 0.45f))
            .then(if (on) Modifier.clickable(interactionSource = interactions, indication = null, onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (busy) BrandLoader(size = 26.dp, accent = c.onAccent) else Text(text, style = Au.type.button, color = c.onAccent, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun InviteSheet(info: TemuInfo, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val c = Au.colors
    val link = TemuCodes.link(info.code)
    AuMenuSheet(onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.temu_invite_title), style = Ts.section, color = c.text, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp))
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.temu_invite_count, info.members.size, MAX_MEMBERS), style = Ts.secondary, color = c.muted, textAlign = TextAlign.Center)
            Spacer(Modifier.height(18.dp))
            Text(
                TemuCodes.pretty(info.code),
                style = Au.type.hero.copy(fontSize = 40.sp, lineHeight = 46.sp, letterSpacing = 2.sp),
                color = c.text,
                maxLines = 1,
            )
            Spacer(Modifier.height(18.dp))
            com.utako.app.ui.qr.QrImage(link, Modifier.size(208.dp))
            Spacer(Modifier.height(22.dp))
            SheetButton(stringResource(R.string.temu_invite_share), modifier = Modifier.padding(horizontal = 20.dp)) { shareLink(context, link, info.code) }
            Spacer(Modifier.height(10.dp))
            GlassPillButton(stringResource(R.string.temu_invite_copy), Modifier.fillMaxWidth().padding(horizontal = 20.dp), icon = AuIcons.Copy, height = 52.dp) {
                copyCode(context, info.code)
            }
        }
    }
}

internal const val MAX_MEMBERS = 10

private fun shareLink(context: Context, link: String, code: String) {
    val text = context.getString(R.string.temu_invite_text, link, code)
    runCatching {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(send, null).apply { if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
    }
}

private fun copyCode(context: Context, code: String) {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return
    runCatching { cm.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.temu_title), code)) }
    if (Build.VERSION.SDK_INT < 33) Toasts.show(context.getString(R.string.temu_invite_copied))
}

@Composable
internal fun MembersSheet(app: AppContainer, full: TemuFull, meId: String?, onDismiss: () -> Unit) {
    val c = Au.colors
    val colors = remember(full.info) { TemuLook.colors(full.info) }
    val mine = meId?.let { full.tastes[it] }
    val pairs by produceState<Map<String, Int>>(emptyMap(), full) {
        value = withContext(Dispatchers.Default) {
            if (mine == null) emptyMap()
            else full.info.members.mapNotNull { m ->
                if (m.id == meId) null
                else full.tastes[m.id]?.let { t -> runCatching { m.id to TemuMatch.score(mine, t) }.getOrNull() }
            }.toMap()
        }
    }
    var profileFor by remember { mutableStateOf<String?>(null) }
    AuMenuSheet(onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 16.dp)) {
            SheetTitle(stringResource(R.string.temu_members_title))
            Spacer(Modifier.height(8.dp))
            for (m in full.info.ordered) {
                key(m.id) {
                    val you = m.id == meId
                    val line =
                        when {
                            full.tastes[m.id] == null -> stringResource(R.string.temu_no_data)
                            you -> null
                            pairs[m.id] != null -> stringResource(R.string.temu_pair_match, pairs[m.id]!!)
                            else -> null
                        }
                    val interactions = remember { MutableInteractionSource() }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .popPress(interactions)
                            .clickable(interactions, null, role = Role.Button, onClickLabel = stringResource(R.string.library_more)) { profileFor = m.id }
                            .padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MemberDisc(m.name, colors[m.id] ?: TemuLook.colorAt(0), 40.dp, avatar = m.avatar)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(if (you) stringResource(R.string.temu_member_you, m.name) else m.name, style = Ts.rowTitle, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (line != null) Text(line, style = Ts.secondary.copy(fontWeight = FontWeight.Medium), color = c.muted, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
    profileFor?.let { id -> PublicProfileSheet(app, id, onDismiss = { profileFor = null }) }
}

// ---------------------------------------------------------------------------------------------------------------------
// Join code alert (Auvalys LiveJoin)
// ---------------------------------------------------------------------------------------------------------------------

@Composable
internal fun JoinCodeAlert(busy: Boolean, error: String?, onSubmit: (String) -> Unit, onEdit: () -> Unit, onDismiss: () -> Unit) {
    val c = Au.colors
    var text by remember { mutableStateOf("") }
    val typed = TemuCodes.parse(text)
    val invalid = typed == null && text.count { it.isLetterOrDigit() } >= TemuCodes.LENGTH
    val focus = remember { FocusRequester() }
    val context = LocalContext.current
    val appContext = context.applicationContext
    var scanning by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf<String?>(null) }
    val denied = stringResource(R.string.temu_camera_denied)
    val failed = stringResource(R.string.temu_camera_failed)
    val askCamera = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) { scanError = null; scanning = true } else scanError = denied
    }
    fun startScan() {
        if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            scanError = null; scanning = true
        } else askCamera.launch(android.Manifest.permission.CAMERA)
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val submit: () -> Unit = { if (!busy) typed?.let { onSubmit(it) } }
    if (scanning) {
        com.utako.app.ui.qr.QrScanDialog(
            onCode = { raw ->
                val code = TemuCodes.parse(raw)
                if (code == null) false else {
                    text = code
                    onEdit()
                    scanning = false
                    if (!busy) onSubmit(code)
                    true
                }
            },
            onCameraError = { scanning = false; scanError = failed },
            onCancel = { scanning = false },
            prompt = stringResource(R.string.temu_scan_prompt),
        )
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = IosPop.solid(c.dark),
        title = { Text(stringResource(R.string.temu_join_entry_title), style = Au.type.item.copy(fontSize = 17.sp), color = c.text) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { v -> if (v.length <= 120) { text = v; onEdit() } },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.temu_code_hint)) },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                    isError = invalid || error != null,
                )
                val line = when {
                    busy -> stringResource(R.string.social_err_later)
                    scanError != null -> scanError
                    error != null -> error
                    invalid -> stringResource(R.string.temu_code_invalid)
                    else -> null
                }
                Text(
                    line.orEmpty(),
                    style = Ts.secondary,
                    color = if (!busy && (error != null || invalid)) c.error else c.muted,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 22.dp).padding(top = 6.dp),
                )
                Row(
                    Modifier.align(Alignment.CenterHorizontally).heightIn(min = 32.dp).padding(top = 4.dp).clickable(role = Role.Button) { if (!busy) startScan() },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    M3Icon(AuIcons.Qr, null, tint = c.accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.temu_code_scan), style = Ts.rowTitleSmall, color = c.accent)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = submit, enabled = typed != null && !busy) { Text(stringResource(R.string.temu_join), color = c.accent, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = { if (!busy) onDismiss() }) { Text(stringResource(R.string.look_cancel), color = c.accent) } },
    )
}

private fun TasteSong.toSong(): Song =
    Song(
        id = id,
        title = t,
        artist = a.joinToString(", "),
        durationSec = (d ?: 0).toLong(),
        thumbnailUrl = th,
    )
