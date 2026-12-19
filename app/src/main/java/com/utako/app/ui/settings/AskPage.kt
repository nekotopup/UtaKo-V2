package com.utako.app.ui.settings

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.utako.app.Routes
import com.utako.app.ui.Icon
import com.utako.app.ui.Icons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalTime

/** One thing the ask page can answer: the question, the reply, its synonyms and where to go. */
private data class Answer(val question: String, val answer: String, val syns: List<String> = emptyList(), val route: String? = null, val problem: Boolean = false)

private sealed interface Turn {
    data class User(val text: String) : Turn
    data class Bot(val reply: Answer, val others: List<Answer> = emptyList()) : Turn
}

/** Kept outside the screen like Auvalys keeps its Tanya chat alive while you visit another page. */
private val chatTurns = mutableStateListOf<Turn>()

private val quickPrompts = listOf(
    "Cara ganti tema", "Lirik tidak muncul", "Dynamic Island tidak tampil",
    "Timer tidur", "Bagaimana cara membuat poster?", "Siapa pembuatnya?",
)

private val ANSWERS = listOf(
    Answer("Kenapa tidak ada suara?", "Cek volume ponsel dan volume Utako, lalu ke mana suara keluar di Sound & playback.", route = Routes.SETTINGS_SOUND),
    Answer("Lagu tidak mau diputar", "Cek internet. Coba lagu lain; kalau satu lagu saja yang gagal, mungkin dibatasi di negaramu.", route = Routes.SETTINGS_SOUND),
    Answer("Musik berhenti sendiri", "Bebaskan Utako dari hemat baterai. Cek Queue ends dan another app di Sound & playback.", route = Routes.SETTINGS_SOUND),
    Answer("Lirik tidak muncul", "Cek internet: lirik datang dari beberapa sumber, tidak semua lagu punya. Cek Lyrics.", route = Routes.SETTINGS_LYRICS),
    Answer("Lirik tidak pas dengan lagu", "Buka Lirik dan geser waktunya, atau aktifkan Ikuti baris yang dinyanyikan.", route = Routes.SETTINGS_LYRICS),
    Answer("Dynamic Island tidak tampil", "Nyalakan Dynamic Island dan beri izin tampil di atas aplikasi lain.", route = Routes.SETTINGS_ISLAND),
    Answer("Lirik layar kunci tidak muncul", "Nyalakan Lirik saat terkunci di halaman Lyrics, beri izin overlay.", route = Routes.SETTINGS_LYRICS),
    Answer("Aplikasi terasa berat", "Pakai Mode performa yang lebih ringan di Performa.", route = Routes.SETTINGS_PERF),
    Answer("Suara kurang bagus", "Pilih kualitas Jernih atau Hi-Fi di Sound & playback, atau atur equalizer.", route = Routes.SETTINGS_SOUND),
    Answer("Tidak bisa masuk akun", "Cek internet, lalu masuk lagi dengan Google di kartu akun di atas Settings.", route = Routes.SETTINGS),
    Answer("Penyimpanan penuh", "Kosongkan simpanan lagu di Storage & backup.", route = Routes.STORAGE),
    Answer("Unduhan gagal", "Cek internet dan ruang penyimpanan, lalu coba unduh ulang.", route = Routes.STORAGE),
    Answer("Widget tidak berubah", "Hapus widget lalu tambahkan lagi dari Dynamic Island & widget.", route = Routes.SETTINGS_ISLAND),
    Answer("Streak hilang", "Streak menyala kalau kamu memutar musik setiap hari."),
    Answer("Bagaimana cara membuat poster?", "Ketuk ⋯ di lagu, lalu Make a poster."),
    Answer("Ganti tema", "Buka Tampilan dan Tema di Settings.", route = Routes.SETTINGS_LOOK),
    Answer("Ubah ukuran huruf", "Buka Tampilan, lalu Ukuran tampilan.", route = Routes.SETTINGS_LOOK),
    Answer("Ganti bahasa", "Utako ikut bahasa ponsel."),
)

private class Tanya(val entries: List<Answer>, val engine: TanyaEngine?)

private fun routeForPage(page: String): String? = when {
    page == "sound_playback" -> Routes.SETTINGS_SOUND
    page == "look" || page == "look_icons" -> Routes.SETTINGS_LOOK
    page == "look_theme" -> Routes.SETTINGS_THEME
    page == "lyrics" || page == "lyrics_languages" -> Routes.SETTINGS_LYRICS
    page == "performance" -> Routes.SETTINGS_PERF
    page.startsWith("island") -> Routes.SETTINGS_ISLAND
    page == "about" -> Routes.SETTINGS_ABOUT
    page == "tanya" -> Routes.SETTINGS_ASK
    page == "data" -> Routes.STORAGE
    page == "auvalys_account" -> Routes.ACCOUNT
    else -> null
}

private fun readAsset(context: Context, path: String): JSONObject =
    context.assets.open(path).bufferedReader().use { JSONObject(it.readText()) }

/** Reads the Tanya catalog and intent model from assets; anything unreadable falls back to the built-in table. */
private fun loadTanya(context: Context): Tanya {
    val engine = TanyaEngine.load(context)
    val catalog = runCatching { readAsset(context, "tanya/catalog.json") }.getOrNull() ?: return Tanya(ANSWERS, engine)
    fun lang(o: JSONObject, key: String) = o.optJSONObject(key)?.optString("id")?.takeIf { it.isNotBlank() } ?: o.optString(key)
    fun list(o: JSONObject, key: String): List<String> {
        val a = o.optJSONArray(key) ?: return emptyList()
        return (0 until a.length()).mapNotNull { i -> a.optString(i).takeIf { it.isNotBlank() } }
    }
    val pageOf = mutableMapOf<String, String>()
    val out = mutableListOf<Answer>()
    catalog.optJSONArray("features")?.let { features ->
        for (i in 0 until features.length()) {
            val f = features.optJSONObject(i) ?: continue
            val page = f.optJSONObject("target")?.optString("page").orEmpty()
            f.optString("id").takeIf { it.isNotBlank() }?.let { pageOf[it] = page }
            val title = lang(f, "title")
            if (title.isBlank()) continue
            val path = lang(f, "path").replace("Auvalys", "Utako")
            out += Answer(title, path, list(f, "syn") + title, routeForPage(page))
        }
    }
    catalog.optJSONArray("problems")?.let { problems ->
        for (i in 0 until problems.length()) {
            val p = problems.optJSONObject(i) ?: continue
            val title = lang(p, "title")
            if (title.isBlank()) continue
            val how = p.optJSONObject("how")?.let { h ->
                val a = h.optJSONArray("id")
                if (a == null) emptyList() else (0 until a.length()).mapNotNull { j -> a.optString(j).takeIf { it.isNotBlank() } }
            }.orEmpty().joinToString(" ").replace("Auvalys", "Utako")
            val route = list(p, "features").firstNotNullOfOrNull { id -> pageOf[id]?.let(::routeForPage) }
            out += Answer(title, how.ifBlank { title }, list(p, "syn") + title, route, problem = true)
        }
    }
    return Tanya(ANSWERS + out, engine)
}

private fun score(query: String, a: Answer): Int {
    if (query.isBlank()) return 0
    var s = 0
    for (p in a.syns + a.question) {
        val pn = p.lowercase()
        if (pn.length >= 3 && query.contains(pn)) s += 4 + pn.count { it == ' ' }
    }
    val text = (a.syns + a.question).joinToString(" ").lowercase()
    for (t in query.split(' ')) if (t.length > 2 && text.contains(t)) s++
    return s
}

/** Replies for the intents that aren't about a setting or a problem. */
private fun smalltalk(intent: String?): Answer? = when (intent) {
    "GREETING" -> Answer("Halo!", "Halo! Tanya apa saja tentang Utako: fitur, pengaturan, atau kalau ada masalah.")
    "THANKS" -> Answer("Sama-sama!", "Sama-sama! Semoga musiknya enak terus.")
    "BYE" -> Answer("Sampai jumpa!", "Sampai jumpa! Selamat mendengarkan.")
    "ABOUT_DEV" -> Answer("Developer", "Info tentang pembuat Utako ada di Settings › About.", route = Routes.SETTINGS_ABOUT)
    "ABOUT_APP" -> Answer("Tentang Utako", "Utako memutar musik dari YouTube, file di ponsel, dan radio. Detail ada di Settings › About.", route = Routes.SETTINGS_ABOUT)
    "SUPPORT_DEV" -> Answer("Dukung pengembang", "Info dukungan ada di Settings › About.", route = Routes.SETTINGS_ABOUT)
    "WHO_ARE_YOU" -> Answer("Tanya Utako", "Aku Tanya, asisten bawaan Utako. Tanya soal fitur atau masalah.")
    "HELP" -> Answer("Bantuan", "Ketik keluhan atau nama fitur, misalnya \"lirik tidak muncul\" atau \"ganti tema\".")
    "SMALLTALK" -> Answer("Utako di sini", "Santai! Kalau ada yang ingin ditanyakan soal Utako, ketik saja.")
    else -> null
}

private fun greeting(hour: Int): String = when (hour) {
    in 4..10 -> "Selamat pagi"
    in 11..14 -> "Selamat siang"
    in 15..17 -> "Selamat sore"
    else -> "Selamat malam"
}

private fun replyFor(query: String, d: Tanya): List<Turn.Bot> {
    val guess = d.engine?.predict(query)?.takeIf { it.confidence >= 0.3f }
    val intent = guess?.intent?.takeIf { it != "UNKNOWN" }
    val q = d.engine?.normalizedWords(query)?.joinToString(" ") ?: query.lowercase()
    val ranked = d.entries.map { a ->
        var s = score(q, a)
        if (s > 0) {
            if (intent == "TROUBLESHOOT" && a.problem) s += 2
            if ((intent == "FIND_FEATURE" || intent == "SETTING_SET") && !a.problem) s += 1
        }
        a to s
    }.filter { it.second > 0 }.sortedByDescending { it.second }.map { it.first }.distinctBy { it.question }
    val direct = smalltalk(intent)
    return when {
        direct != null -> listOf(Turn.Bot(direct, ranked.filter { it.question != direct.question }.take(3)))
        ranked.isNotEmpty() -> listOf(Turn.Bot(ranked.first(), ranked.drop(1).take(4)))
        else -> listOf(Turn.Bot(Answer("", "Belum ketemu jawabannya. Coba kata lain, atau jelaskan masalahnya dengan singkat.")))
    }
}

/** Tanya: ask Utako about itself, styled like Auvalys's Ask screen: greeting, prompt chips, chat bubbles and an input bar. */
@Composable
fun AskPage(onBack: () -> Unit, bottomInset: Dp, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var query by remember { mutableStateOf("") }
    var thinking by remember { mutableStateOf(false) }
    var confirmNew by remember { mutableStateOf(false) }
    val turns = chatTurns
    val data by produceState<Tanya?>(null) { value = withContext(Dispatchers.IO) { runCatching { loadTanya(context) }.getOrNull() } }
    val hour = remember { LocalTime.now().hour }

    fun ask(raw: String) {
        val q = raw.trim().take(300)
        if (q.isEmpty() || thinking) return
        val d = data ?: return
        query = ""
        turns += Turn.User(q)
        thinking = true
        scope.launch {
            val replies = withContext(Dispatchers.Default) { replyFor(q, d) }
            turns += replies
            thinking = false
        }
    }

    fun pick(a: Answer) {
        if (thinking) return
        turns += Turn.User(a.question)
        turns += Turn.Bot(a)
    }

    LaunchedEffect(turns.size, thinking) {
        if (turns.isNotEmpty()) runCatching { listState.animateScrollToItem(turns.size + if (thinking) 1 else 0) }
    }

    if (confirmNew) AlertDialog(
        onDismissRequest = { confirmNew = false },
        title = { Text("Mulai percakapan baru?") },
        text = { Text("Percakapan ini akan dihapus.") },
        confirmButton = { TextButton({ turns.clear(); confirmNew = false }) { Text("Hapus") } },
        dismissButton = { TextButton({ confirmNew = false }) { Text("Batal") } },
    )

    Column(Modifier.fillMaxSize().background(scheme.background)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.Back, "Kembali") }
            Text("Tanya Utako", Modifier.padding(start = 4.dp).weight(1f), style = MaterialTheme.typography.titleLarge)
            if (turns.isNotEmpty()) IconButton({ confirmNew = true }) { Icon(Icons.Trash, "Hapus percakapan", tint = scheme.onSurfaceVariant) }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState, contentPadding = PaddingValues(bottom = 8.dp)) {
            item(key = "hello") {
                Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp)) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(scheme.primaryContainer), contentAlignment = Alignment.Center) {
                        Icon(Icons.TanyaGlyph, "Tanya", Modifier.size(24.dp), tint = scheme.onPrimaryContainer)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(greeting(hour), style = MaterialTheme.typography.headlineSmall, color = scheme.onSurface)
                    Text("Ada yang bisa aku bantu?", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        quickPrompts.forEach { prompt ->
                            Box(
                                Modifier.height(32.dp).clip(RoundedCornerShape(50)).background(scheme.secondaryContainer)
                                    .clickable { ask(prompt) }.padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) { Text(prompt, style = MaterialTheme.typography.labelLarge, color = scheme.onSecondaryContainer, maxLines = 1) }
                        }
                    }
                }
            }
            itemsIndexed(turns) { _, turn ->
                when (turn) {
                    is Turn.User -> Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Box(Modifier.fillMaxWidth(0.75f), contentAlignment = Alignment.CenterEnd) {
                            Text(
                                turn.text,
                                Modifier.clip(RoundedCornerShape(topStart = 17.dp, topEnd = 17.dp, bottomEnd = 5.dp, bottomStart = 17.dp))
                                    .background(scheme.primary).padding(horizontal = 14.dp, vertical = 9.dp),
                                color = scheme.onPrimary, style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                    is Turn.Bot -> BotTurn(turn, scheme, onOpen, ::pick)
                }
            }
            if (thinking) item(key = "thinking") {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp), horizontalArrangement = Arrangement.Start) {
                    Text(
                        "Sebentar…",
                        Modifier.fillMaxWidth(0.9f).clip(RoundedCornerShape(topStart = 17.dp, topEnd = 17.dp, bottomEnd = 17.dp, bottomStart = 5.dp))
                            .background(scheme.primaryContainer).padding(horizontal = 14.dp, vertical = 10.dp),
                        color = scheme.onPrimaryContainer, style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = bottomInset + 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp))
                    .background(scheme.onSurface.copy(alpha = if (isSystemInDarkTheme()) .07f else .04f))
                    .padding(start = 14.dp, top = 9.5.dp, end = 4.dp, bottom = 9.5.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (query.isEmpty()) Text("Tanya atau suruh sesuatu", style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant.copy(alpha = .7f), maxLines = 1)
                BasicTextField(
                    value = query,
                    onValueChange = { query = it.replace('\n', ' ').take(300) },
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
                    singleLine = true,
                    cursorBrush = SolidColor(scheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { ask(query) }),
                )
            }
            if (query.isNotBlank()) {
                val canSend = !thinking && data != null
                Box(
                    Modifier.padding(start = 8.dp, bottom = 4.dp).size(32.dp).clip(CircleShape)
                        .background(if (canSend) scheme.primary else scheme.primary.copy(alpha = .4f))
                        .clickable(enabled = canSend) { ask(query) },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Send, "Kirim", Modifier.size(18.dp), tint = scheme.onPrimary) }
            }
        }
    }
}

@Composable
private fun BotTurn(turn: Turn.Bot, scheme: androidx.compose.material3.ColorScheme, onOpen: (String) -> Unit, onPick: (Answer) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp), horizontalArrangement = Arrangement.Start) {
        Column(
            Modifier.fillMaxWidth(0.9f).clip(RoundedCornerShape(topStart = 17.dp, topEnd = 17.dp, bottomEnd = 17.dp, bottomStart = 5.dp))
                .background(scheme.primaryContainer).padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            if (turn.reply.answer.isNotBlank()) Text(turn.reply.answer, color = scheme.onPrimaryContainer, style = MaterialTheme.typography.bodyMedium)
            if (turn.reply.route != null) {
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier.height(32.dp).clip(RoundedCornerShape(50)).background(scheme.primary)
                        .clickable { onOpen(turn.reply.route) }.padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("Tunjukkan", color = scheme.onPrimary, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
            }
            if (turn.others.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text("Mungkin maksudnya", color = scheme.onPrimaryContainer.copy(alpha = .75f), style = MaterialTheme.typography.labelSmall)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    turn.others.forEach { a ->
                        Box(
                            Modifier.height(32.dp).clip(RoundedCornerShape(50)).background(scheme.surface.copy(alpha = .75f))
                                .clickable { onPick(a) }.padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text(a.question, style = MaterialTheme.typography.labelLarge, color = scheme.onSurface, maxLines = 1) }
                    }
                }
            }
        }
    }
}
