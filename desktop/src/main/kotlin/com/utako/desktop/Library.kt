package com.utako.desktop

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.utako.app.data.Backups
import com.utako.app.data.DownloadRepository
import com.utako.app.data.AccountListening
import com.utako.app.data.HistoryRecorder
import com.utako.app.data.ListenLog
import com.utako.app.data.ListenSink
import com.utako.app.data.Log
import com.utako.app.data.PlaylistOrders
import com.utako.app.data.Prefs
import com.utako.app.data.RestoreQueue
import com.utako.app.data.Settings
import com.utako.app.data.StreamResolver
import com.utako.app.data.db.AppDatabase
import com.utako.app.data.db.AppDatabase_Impl
import com.utako.app.data.source.isLocal
import com.utako.app.data.supabase.AccountSync
import com.utako.app.data.supabase.FileSessionStore
import com.utako.app.data.supabase.Supabase
import com.utako.app.player.Trims
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.OkHttpClient
import java.io.File
import java.util.UUID

const val HOME_PICTURE_KEY = "desktop_home_picture"
const val KEEP_IN_TRAY_KEY = "desktop_keep_in_tray"
const val DISCORD_KEY = "desktop_discord_presence"
const val APP_VERSION = "desktop-1.7.0"
/** The same version as gradle/libs.versions.toml, for the About line. */
const val NEWPIPE_VERSION = "v0.26.5"

/** Everything the desktop app keeps: the database, the settings, the saved songs and the backup tools. */
class Library(
    val db: AppDatabase, val prefs: Prefs, trimPrefs: Prefs, restorePrefs: Prefs, val dir: File, val client: OkHttpClient, resolver: StreamResolver,
    val supabase: Supabase? = null, val account: AccountSync? = null, val accountListening: AccountListening? = null,
    val deviceId: String = "", val accountScope: CoroutineScope? = null,
) {
    val settings = Settings(prefs)
    internal val desktopAudio = DesktopAudioPrefs(prefs)
    /** Where saved songs are kept: a folder named songs inside the app's data folder. */
    val saveFolder = File(dir, "songs")
    val orders = PlaylistOrders(prefs)
    /** Live radio: the open station list, and the stations starred (kept in the settings, so a backup carries them). */
    val radio = com.utako.app.data.source.RadioBrowser(client)
    val radioFavourites = com.utako.app.data.RadioFavourites(prefs)
    val trims = Trims(trimPrefs)
    val smartTrims = com.utako.app.player.SmartTrims(FilePrefs(File(dir, "smart_trims.json")), client)
    val downloads = DownloadRepository(dir, client, resolver, db.songs(), lowQuality = { settings.saveLow.value })
    val lyrics = com.utako.app.data.LyricsSource(client) { settings.lyricsOff.value }
    val history = HistoryRecorder(db.history(), db.songs())
    /** Account listens when signed in; the device-only log otherwise. */
    val listenLog: ListenSink = accountListening?.writer ?: ListenLog(db.listens())
    val listens: com.utako.app.data.db.ListenDao get() = accountListening?.dao ?: db.listens()
    val restoreQueue = RestoreQueue(restorePrefs, db.songs(), downloads::save, metered = { false })
    val updates = Updates(client, prefs)
    val changeLog = ChangeLog(client, File(dir, "change_log.json"))
    /** The last ten searches, kept under the phone's key so a backup carries them both ways. */
    val recentSearches = com.utako.app.data.RecentSearches(prefs.getString("recent_searches", "").orEmpty().split('\n').filter { it.isNotEmpty() }) {
        prefs.edit().putString("recent_searches", it.joinToString("\n")).apply()
    }
    /** The pictures chosen as playlist covers; a backup carries them. */
    val playlistCovers = PlaylistCovers(File(dir, "playlist_covers"))
    val backups = Backups(db.backup(), prefs, trimPrefs, restoreQueue, APP_VERSION, covers = playlistCovers.dir)

    /** The music folder's songs, shown under Saved, On this computer. */
    val musicFolder = MusicFolder(File(dir, "music_folder.json"), prefs, settings.hideNonMusic)

    /** A picture of your own for Home's banner, instead of the one for the time of day; a desktop-only setting. */
    val homePicture = kotlinx.coroutines.flow.MutableStateFlow(prefs.getString(HOME_PICTURE_KEY, null)?.takeIf { File(it).isFile })
    fun setHomePicture(path: String?) {
        prefs.edit().apply { if (path == null) remove(HOME_PICTURE_KEY) else putString(HOME_PICTURE_KEY, path) }.apply()
        homePicture.value = path
    }

    /** Closing the window hides it and the music goes on, with an icon in the tray. Off by default; a desktop-only setting. */
    val keepInTray = kotlinx.coroutines.flow.MutableStateFlow(prefs.getBoolean(KEEP_IN_TRAY_KEY, false))
    fun setKeepInTray(on: Boolean) { prefs.edit().putBoolean(KEEP_IN_TRAY_KEY, on).apply(); keepInTray.value = on }

    /** The playing song shows on your Discord profile. Off by default: others see it. */
    val discord = kotlinx.coroutines.flow.MutableStateFlow(prefs.getBoolean(DISCORD_KEY, false))
    fun setDiscord(on: Boolean) { prefs.edit().putBoolean(DISCORD_KEY, on).apply(); discord.value = on }

    val recorder = PlayRecorder(history, listenLog) { id -> db.plays().count(id, System.currentTimeMillis()) }

    /** Songs marked "Not this song": Smart shuffle never suggests them again. The phone's key, so a backup carries it. */
    fun notSuggested(): Set<String> = prefs.getStringSet("not_suggested", null).orEmpty()
    fun setNotSuggested(id: String, no: Boolean) {
        prefs.edit().putStringSet("not_suggested", if (no) notSuggested() + id else notSuggested() - id).apply()
        if (no) forYou?.dontSuggest(id)
    }
    /** The For you row on Home; set at start, once the music source exists. Null in tests. */
    var forYou: com.utako.app.data.ForYouShelf? = null

    /** The file of a song saved on this computer, if it is still there. */
    suspend fun localFile(song: com.utako.app.data.source.Song): String? =
        if (song.isLocal) song.id.removePrefix(com.utako.app.data.LOCAL_PREFIX).takeIf { File(it).isFile }
        else db.songs().get(song.id)?.filePath?.takeIf { File(it).isFile }

    /** Cancels account sync before the database closes, so it never touches a closed Room file. */
    fun closeAccount() { accountScope?.cancel() }

    companion object {
        /** The real library in [dir]: a database file and a few settings files. */
        fun open(dir: File, client: OkHttpClient, resolver: StreamResolver): Library {
            val db = Room.databaseBuilder<AppDatabase>(File(dir, "music.db").path, factory = { AppDatabase_Impl() })
                .setDriver(BundledSQLiteDriver()).addMigrations(*AppDatabase.driverMigrations()).setQueryCoroutineContext(Dispatchers.IO).build()
            val prefs = FilePrefs(File(dir, "settings.json"))
            val trims = FilePrefs(File(dir, "trims.json"))
            val restore = FilePrefs(File(dir, "restore_pending.json"))
            val deviceId = prefs.getString("device_id", null) ?: UUID.randomUUID().toString().also { prefs.edit().putString("device_id", it).apply() }
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val supabase = Supabase(client, SupabaseConfig.URL, SupabaseConfig.KEY, FileSessionStore(File(dir, "private/account.json")), log = { Log.w("account", it) })
            val listening = AccountListening(supabase, db, deviceId, scope)
            val account = AccountSync(
                supabase, db.playlists(), db.songs(), db.listens(), deviceId, scope = scope,
                lastQueue = { runCatching { File(dir, "last_queue.json").readText() }.getOrNull() },
                accountListening = listening,
            ).also { it.start() }
            return Library(db, prefs, trims, restore, dir, client, resolver, supabase, account, listening, deviceId, scope)
        }
    }
}
