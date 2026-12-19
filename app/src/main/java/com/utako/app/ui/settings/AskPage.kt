package com.utako.app.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.utako.app.Routes
import com.utako.app.ui.Icon
import com.utako.app.ui.Icons
import com.utako.app.ui.components.ScreenHeader
import com.utako.app.ui.home.SearchField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** One thing the ask page can answer: the question, the reply, its synonyms and where to go. */
private data class Answer(val question: String, val answer: String, val syns: List<String> = emptyList(), val route: String? = null, val problem: Boolean = false)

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

/** Tanya: ask Utako about itself. The intent model picks smalltalk/troubleshooting, the catalog gives the answers. */
@Composable
fun AskPage(onBack: () -> Unit, bottomInset: Dp, onOpen: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    val context = LocalContext.current
    val data by produceState<Tanya?>(null) { value = withContext(Dispatchers.IO) { runCatching { loadTanya(context) }.getOrNull() } }
    val loading = query.isNotBlank() && data == null
    val matches = remember(query, data) {
        val d = data
        if (query.isBlank() || d == null) emptyList()
        else {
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
            }.filter { it.second > 0 }.sortedByDescending { it.second }.map { it.first }
            val direct = smalltalk(intent)
            (if (direct != null) listOf(direct) else emptyList()) + ranked.filter { it.question != direct?.question }.distinctBy { it.question }.take(8)
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 24.dp)) {
        item { ScreenHeader("Tanya Utako", onBack = onBack) }
        item {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SearchField(query, { query = it }, {}, hint = "Tanya sesuatu, misalnya: kenapa tidak ada suara?")
                Text("Utako menjawab dari katalog Tanya. Ketuk jawaban untuk buka halamannya.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (loading) {
                    Text("Mencari…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else if (query.isNotBlank() && matches.isEmpty()) {
                    Text("Belum ketemu jawabannya. Coba kata lain, atau cari di Search settings.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        items(matches) { a ->
            Item(a.question, a.answer, onClick = { a.route?.let(onOpen) }) {
                if (a.route != null) Icon(Icons.Chevron, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
