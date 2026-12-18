package com.utako.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.utako.app.Routes
import com.utako.app.ui.Icon
import com.utako.app.ui.Icons
import com.utako.app.ui.components.ScreenHeader
import com.utako.app.ui.home.SearchField

/** One thing the ask page can answer: a question and where to go. */
private data class Answer(val question: String, val answer: String, val route: String? = null)

private val ANSWERS = listOf(
    Answer("Kenapa tidak ada suara?", "Cek volume ponsel dan volume Utako, lalu ke mana suara keluar di Sound & playback.", Routes.SETTINGS_SOUND),
    Answer("Lagu tidak mau diputar", "Cek internet. Coba lagu lain; kalau satu lagu saja yang gagal, mungkin dibatasi di negaramu.", Routes.SETTINGS_SOUND),
    Answer("Musik berhenti sendiri", "Bebaskan Utako dari hemat baterai. CekQueue ends dan another app di Sound & playback.", Routes.SETTINGS_SOUND),
    Answer("Lirik tidak muncul", "Cek internet: lirik datang dari beberapa sumber, tidak semua lagu punya. Cek Lyrics.", Routes.SETTINGS_LYRICS),
    Answer("Lirik tidak pas dengan lagu", "Buka Lirik dan geser waktunya, atau aktifkan Ikuti baris yang dinyanyikan.", Routes.SETTINGS_LYRICS),
    Answer("Dynamic Island tidak tampil", "Nyalakan Dynamic Island dan beri izin tampil di atas aplikasi lain.", Routes.SETTINGS_ISLAND),
    Answer("Lirik layar kunci tidak muncul", "Nyalakan Lirik saat terkunci di halaman Lyrics, beri izin overlay.", Routes.SETTINGS_LYRICS),
    Answer("Aplikasi terasa berat", "Pakai Mode performa yang lebih ringan di Performa.", Routes.SETTINGS_PERF),
    Answer("Suara kurang bagus", "Pilih kualitas Jernih atau Hi-Fi di Sound & playback, atau atur equalizer.", Routes.SETTINGS_SOUND),
    Answer("Tidak bisa masuk akun", "Cek internet, lalu masuk lagi dengan Google di kartu akun di atas Settings.", Routes.SETTINGS),
    Answer("Penyimpanan penuh", "Kosongkan simpanan lagu di Storage & backup.", Routes.STORAGE),
    Answer("Unduhan gagal", "Cek internet dan ruang penyimpanan, lalu coba unduh ulang.", Routes.STORAGE),
    Answer("Widget tidak berubah", "Hapus widget lalu tambahkan lagi dari Dynamic Island & widget.", Routes.SETTINGS_ISLAND),
    Answer("Streak hilang", "Streak menyala kalau kamu memutar musik setiap hari.", null),
    Answer("Bagaimana cara membuat poster?", "Ketuk ⋯ di lagu, lalu Make a poster.", null),
    Answer("Ganti tema", "Buka Tampilan dan Tema di Settings.", Routes.SETTINGS_LOOK),
    Answer("Ubah ukuran huruf", "Buka Tampilan, lalu Ukuran tampilan.", Routes.SETTINGS_LOOK),
    Answer("Ganti bahasa", "Utako ikut bahasa ponsel.", null),
)

/**
 * Tanya: ask Utako about itself. Type a question; the closest answers show, tap one to open its page.
 * ponytail: keyword match over a small table; swap for the ONNX intent model when accuracy asks for it.
 */
@Composable
fun AskPage(onBack: () -> Unit, bottomInset: Dp, onOpen: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    val matches = remember(query) {
        if (query.isBlank()) emptyList()
        else {
            val words = query.lowercase().split(Regex("\\W+")).filter { it.length > 2 }
            ANSWERS.filter { a -> words.any { a.question.lowercase().contains(it) || a.answer.lowercase().contains(it) } }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 24.dp)) {
        item { ScreenHeader("Tanya Utako", onBack = onBack) }
        item {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SearchField(query, { query = it }, {}, hint = "Tanya sesuatu, misalnya: kenapa tidak ada suara?")
                Text("Utako menjawab dari daftar pertanyaan yang umum. Ketuk jawaban untuk buka halamannya.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (query.isNotBlank() && matches.isEmpty()) {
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