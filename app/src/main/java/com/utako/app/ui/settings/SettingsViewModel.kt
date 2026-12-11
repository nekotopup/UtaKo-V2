package com.utako.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.utako.app.data.RecentSearches
import com.utako.app.data.Settings
import com.utako.app.data.db.HistoryDao
import com.utako.app.data.db.PlayCountDao
import com.utako.app.data.db.SongDao
import com.utako.app.ui.components.clearCoverMemory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import com.utako.app.data.listeningStreak
import com.utako.app.data.recoverListeningStreak
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import okhttp3.Cache
import java.io.File

data class Storage(val savedCount: Int, val savedBytes: Long, val coverBytes: Long, val songCacheBytes: Long = 0, val dbBytes: Long = 0, val phoneTotal: Long = 0)

class SettingsViewModel(
    val settings: Settings,
    val recentSearches: RecentSearches,
    private val history: HistoryDao,
    private val plays: PlayCountDao,
    private val listens: com.utako.app.data.db.ListenDao,
    private val songs: SongDao,
    private val songsDir: File,
    private val covers: Cache?,
    private val songCache: androidx.media3.datasource.cache.Cache? = null,
    private val forgetLinks: () -> Unit = {},
    private val dbDir: File? = null,
    /** Saves the fanart.tv key; a new key also forgets the "no logo found" answers of the old one. */
    val setFanartKey: (String) -> Unit = settings::setFanartKey,
    private val streakPrefs: android.content.SharedPreferences? = null,
    private val accountListening: com.utako.app.data.AccountListening? = null,
) : ViewModel() {
    private val _storage = MutableStateFlow<Storage?>(null)
    /** Null while counting. Counted each time the page opens and after clearing covers. */
    val storage: StateFlow<Storage?> = _storage

    private var listenRows = emptyList<com.utako.app.data.db.ListenRow>()
    private var listensLoaded = false
    private var recovered = streakPrefs?.getStringSet("streak_recovered_dates", emptySet()).orEmpty()
        .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet()
    private val _streak = MutableStateFlow(listeningStreak(emptySet(), emptySet(), LocalDate.now()))
    val streak: StateFlow<com.utako.app.data.ListeningStreak> = _streak

    init {
        count()
        viewModelScope.launch {
            if (accountListening != null) accountListening.snapshot.collect { refreshStreak() }
            else listens.observeAll().collect { rows -> listenRows = rows; listensLoaded = true; refreshStreak() }
        }
    }

    fun refreshStreak(recover: Boolean = false) {
        val snapshot = accountListening?.snapshot?.value
        if (snapshot?.loading == true) {
            _streak.value = listeningStreak(emptySet(), emptySet(), LocalDate.now())
            return
        }
        if (snapshot == null && !listensLoaded) return
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        if (snapshot?.userId != null && recover) {
            val owner = snapshot.userId
            viewModelScope.launch {
                accountListening?.recover(today, zone, expectedUserId = owner)
                refreshStreak()
            }
            return
        }
        val rows = snapshot?.rows ?: listenRows
        val ledger = if (snapshot?.userId != null) snapshot.recoveryDates else recovered
        val days = rows.filter { it.secondsHeard > 0 && it.startedAt <= System.currentTimeMillis() }
            .groupBy { Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate() }
            .filterValues { day -> day.sumOf { it.secondsHeard.toLong() } >= 30 }.keys
        val next = if (recover) recoverListeningStreak(days, ledger, today) else listeningStreak(days, ledger, today)
        // Guest recovery dates must never be merged into a signed-in account.
        if (snapshot?.userId == null) {
            val spent = recovered + next.recoveredDates
            if (spent != recovered) {
                streakPrefs?.edit()?.putStringSet("streak_recovered_dates", spent.map { it.toString() }.toSet())?.apply()
                recovered = spent
            }
        }
        _streak.value = next
    }

    fun count() = viewModelScope.launch(Dispatchers.IO) {
        // the songs folder holds the saved audio and its covers, nothing else
        val bytes = songsDir.listFiles()?.filter { it.extension != "part" }?.sumOf { it.length() } ?: 0
        val db = dbDir?.listFiles()?.filter { it.name.startsWith("music.db") }?.sumOf { it.length() } ?: 0
        val phone = runCatching { android.os.StatFs(songsDir.parentFile?.path ?: songsDir.path).totalBytes }.getOrNull() ?: 0
        _storage.value = Storage(songs.savedCount(), bytes, runCatching { covers?.size() }.getOrNull() ?: 0, runCatching { songCache?.cacheSpace }.getOrNull() ?: 0, db, phone)
    }

    fun clearCovers() = viewModelScope.launch(Dispatchers.IO) {
        runCatching { covers?.evictAll() }
        clearCoverMemory()
        count()
    }

    /** Songs being played right now may keep a few MB until they finish; the rest goes at once. */
    fun clearSongCache() = viewModelScope.launch(Dispatchers.IO) {
        songCache?.let { c -> runCatching { c.keys.toList().forEach(c::removeResource) } }
        count()
    }

    fun setJioSaavn(on: Boolean) { settings.setJioSaavn(on); forgetLinks() }
    fun setMonochrome(on: Boolean) { settings.setMonochrome(on); forgetLinks() }

    fun clearSearches() = recentSearches.clear()

    fun clearHistory(): kotlinx.coroutines.Job {
        val owner = accountListening?.snapshot?.value?.userId
        return viewModelScope.launch {
            history.clear(); plays.clear()
            if (accountListening != null) accountListening.clear(expectedUserId = owner) else listens.clear()
            if (owner == null) {
                recovered = emptySet()
                streakPrefs?.edit()?.remove("streak_recovered_dates")?.apply()
            }
            listenRows = emptyList()
            refreshStreak()
        }
    }
}
