package com.utako.app

import com.utako.app.data.asPrefs

import android.content.Context
import com.utako.app.data.DownloadRepository
import com.utako.app.data.HistoryRecorder
import com.utako.app.data.RecentSearches
import com.utako.app.data.Settings
import com.utako.app.data.StreamResolver
import com.utako.app.data.db.AppDatabase
import com.utako.app.data.db.create
import com.utako.app.data.source.MusicSource
import com.utako.app.data.source.NewPipeSource
import com.utako.app.data.source.Song
import com.utako.app.player.PlaybackEvents
import com.utako.app.player.PlayerController
import com.utako.app.player.outputInfo
import com.utako.app.player.soundSetFor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

/** The one place the app's long-lived pieces are created. */
class AppContainer(private val context: Context) {
    val filesDir: java.io.File get() = context.filesDir
    /** Warnings and crashes kept on this phone for About > Copy error log; never sent anywhere. */
    val errorLog = com.utako.app.data.ErrorLog(java.io.File(context.filesDir, "error_log.txt"))
    /**
     * Drops a connection after 10 s unused: the phone's network silently cuts idle ones (measured: well under a
     * minute), and reusing a dead one costs a 10 s timeout per try, so a song took 20 s to start after a pause.
     */
    val client: OkHttpClient = OkHttpClient.Builder().connectionPool(okhttp3.ConnectionPool(5, 10, java.util.concurrent.TimeUnit.SECONDS)).build()
    val youtubeWeb by lazy { com.utako.app.data.youtube.YouTubeWebAccount(client, com.utako.app.data.youtube.YouTubeSessionStore(context)) }
    /** Spotify web session (sp_dc cookie, encrypted outside backup); Spotify audio is never played here. */
    val spotify by lazy {
        com.utako.app.data.spotify.SpotifyAccount(
            client,
            com.utako.app.data.spotify.SpotifySessionStore(context),
            com.utako.app.data.spotify.SpotifyTokenPage(context.applicationContext, client)::fetch,
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default),
            java.io.File(context.noBackupFilesDir, "spotify/queries.json"),
        )
    }
    /** Covers only: keeps up to 50 MB on disk, so a cover seen once loads instantly next time, even offline. */
    val imageClient: OkHttpClient = client.newBuilder().cache(okhttp3.Cache(java.io.File(context.cacheDir, "covers"), 50L * 1024 * 1024)).build()
    /** Songs played but not saved: up to the size chosen in Settings (1 GB at first), least recently played go first. Replays start at once and use no data. */
    @get:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    val songCache by lazy {
        androidx.media3.datasource.cache.SimpleCache(
            java.io.File(context.cacheDir, "songs"),
            settings.cacheMb.value.let { mb ->
                if (mb == 0) androidx.media3.datasource.cache.NoOpCacheEvictor() else androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor(mb * 1024L * 1024)
            },
            androidx.media3.database.StandaloneDatabaseProvider(context),
        )
    }
    val db: AppDatabase = AppDatabase.create(context)
    /** Each song's own start and end. Every queue the app or the service builds plays the trimmed part (see toMediaItem). */
    val trims = com.utako.app.player.Trims(context.getSharedPreferences("trims", Context.MODE_PRIVATE))
    /** Talking skipped at the start and end of music videos, when the user's own trim doesn't say otherwise. */
    val smartTrims = com.utako.app.player.SmartTrims(context.getSharedPreferences("smart_trims", Context.MODE_PRIVATE), client)
    private val choosing = com.utako.app.data.source.ChoosingSource(
        NewPipeSource(), com.utako.app.data.source.JioSaavnSource(client)::find, { settings.jioSaavn.value },
        com.utako.app.data.source.MonochromeSource(client, log = { android.util.Log.i("lossless", it) })::find, { settings.monochrome.value },
    )
    val source: MusicSource = choosing
    private val apiUserAgent = "Utako/${BuildConfig.VERSION_NAME} (https://github.com/nekotopup/Utako-App)"
    val musicBrainz = com.utako.app.data.spotifried.MusicBrainz(client, userAgent = apiUserAgent)
    val resolver = StreamResolver(source)
    /** Swaps a song's stored copy for a better one found after it started, between plays and not on mobile data. */
    @get:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    val upgrader by lazy {
        com.utako.app.player.QualityUpgrader(
            songCache, choosing, resolver, context.getSharedPreferences("better_copy", Context.MODE_PRIVATE),
            onUnmetered = { !connectivity.isActiveNetworkMetered }, isSaved = { db.songs().get(it)?.filePath != null },
            http = androidx.media3.datasource.okhttp.OkHttpDataSource.Factory(client).setUserAgent(com.utako.app.data.source.OkHttpDownloader.USER_AGENT),
            dir = java.io.File(context.cacheDir, "upgrades"),
        )
    }
    init { choosing.onBetter = { song, stream -> upgrader.offer(song, stream) } }
    // "Play the whole song" means whole: the smart trim is turned off for that song too
    private val _roomGuest = kotlinx.coroutines.flow.MutableStateFlow(false)
    val roomGuest: kotlinx.coroutines.flow.StateFlow<Boolean> = _roomGuest
    val player by lazy { PlayerController(context.applicationContext, recentlyPlayed = ::recentlyPlayed, knownKbps = ::streamKbps, saveTrim = { id, t -> trims[id] = t; if (t == null) smartTrims.turnOff(id) }, onRoomGuest = { _roomGuest.value = it }) }
    /**
     * The playing song's bitrate for the quality label: YouTube's figure when it was looked up this run, otherwise
     * worked out from the saved file's or the cached song's size over its whole length ([wholeMs]).
     */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun streamKbps(id: String, wholeMs: Long): Int? {
        resolver.knownKbps(id, songOrigin(id))?.let { return it }
        if (wholeMs <= 0) return null
        val songs = java.io.File(context.filesDir, "songs")
        val bytes = listOf("webm", "m4a", "flac").map { java.io.File(songs, "$id.$it") }.firstOrNull { it.exists() }?.length()
            ?: androidx.media3.datasource.cache.ContentMetadata.getContentLength(songCache.getContentMetadata(id)).takeIf { it > 0 }
        return bytes?.let { (it * 8 / wholeMs).toInt() } // bits per millisecond is kbps
    }

    /** The service the playing song's cached copy came from; null when it isn't in the cache (a file on the phone). */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun songOrigin(id: String): String? =
        if (songCache.getCachedSpans(id).isEmpty()) null else songCache.getContentMetadata(id).get(com.utako.app.player.SONG_SOURCE_KEY, null as String?) ?: "youtube"

    /** Songs listened to in the last 24 hours: Shuffle plays them in the second half. */
    suspend fun recentlyPlayed(): Set<String> = db.plays().playedSince(System.currentTimeMillis() - 24 * 60 * 60 * 1000L).toSet()
    /** One lyrics lookup for Now playing and Share, so a song's lyrics are fetched once. */
    val lyrics = com.utako.app.data.LyricsSource(client) { settings.lyricsOff.value }
    val historyRecorder = HistoryRecorder(db.history(), db.songs())
    val listenLog get() = accountListening.writer
    val listens get() = accountListening.dao
    val events = PlaybackEvents()
    val sleepTimer = com.utako.app.player.SleepTimer()
    /** Live picture of the sound, drawn on the Equalizer page. */
    val spectrum = com.utako.app.player.SpectrumTap()
    /** What the player says about the sound now, for the Audio pipeline sheet. */
    val audioTap = com.utako.app.player.AudioTap()
    val playbackOutput = com.utako.app.player.PlaybackOutput()
    val currentOutput = MutableStateFlow(outputInfo(context))
    val autoEq = com.utako.app.data.AutoEqSource(client, java.io.File(filesDir, "autoeq"))
    val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)
    val settings = Settings(prefs)
        .also { s -> com.utako.app.player.trimOf = { if (roomGuest.value) null else com.utako.app.player.trimFor(trims[it], smartTrims[it], s.smartTrim.value) } }
    val discord = com.utako.app.data.discord.PhoneDiscord(client, context.noBackupFilesDir)
    /** Created only when opened; the socket starts only after Create or Join. Session tokens stay in memory. */
    private val listeningRoom = lazy {
        com.utako.app.listentogether.ListenTogether(
            client, context.getSharedPreferences("listen_together", Context.MODE_PRIVATE).asPrefs(), player,
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate),
            getVolume = { player.volumeLevel }, setVolume = player::setVolumeLevel,
        )
    }
    val listenTogether get() = listeningRoom.value
    fun leaveListeningRoomIfStarted() { if (listeningRoom.isInitialized()) listeningRoom.value.leave() }
    val radioBrowser = com.utako.app.data.source.RadioBrowser(client)
    val radioFavourites = com.utako.app.data.RadioFavourites(prefs.asPrefs())
    val artistLogos by lazy { com.utako.app.data.spotifried.ArtistLogos(client, java.io.File(context.cacheDir, "artist_logos_official"), apiUserAgent, { settings.fanartKey.value }, projectKey = BuildConfig.FANART_PROJECT_KEY) }
    /** A different key may find logos the old one couldn't, so "none found" answers are dropped. */
    fun setFanartKey(k: String) { if (k.trim() != settings.fanartKey.value) { settings.setFanartKey(k); artistLogos.forgetNoneFound() } }
    // headphones in or out, connected or gone: with Separate sound for headphones on, the sound follows. Android calls this
    // once at once with what is there, which also catches up on a change made while the app was closed.
    init {
        fun follow() {
            val device = playbackOutput.status.value?.usbOutput ?: outputInfo(context)
            currentOutput.value = device
            settings.useSoundSet(soundSetFor(device.kind))
        }
        context.getSystemService(android.media.AudioManager::class.java).registerAudioDeviceCallback(object : android.media.AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out android.media.AudioDeviceInfo>?) = follow()
            override fun onAudioDevicesRemoved(removed: Array<out android.media.AudioDeviceInfo>?) = follow()
        }, android.os.Handler(android.os.Looper.getMainLooper()))
        // USB host playback bypasses Android's media route and its device callbacks.
        kotlinx.coroutines.MainScope().launch { playbackOutput.status.collect { follow() } }
    }
    // A switch for Lossless or JioSaavn takes effect at once: links remembered from before are dropped, and when a better
    // source was just allowed, songs kept from a poorer one are forgotten so they come again from the better one.
    init {
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO).launch {
            var before: Int? = null
            kotlinx.coroutines.flow.combine(settings.monochrome, settings.jioSaavn) { _, _ -> choosing.bestRank() }.distinctUntilChanged().collect { now ->
                val was = before
                if (was != null) { resolver.clear(); if (now > was) upgrader.forgetBelow(now) }
                before = now
            }
        }
    }
    val updates = com.utako.app.data.Updates(context.applicationContext, client, prefs, BuildConfig.VERSION_NAME)
    /** The listener's account: sign-in, playlists, listening log and last position, on Supabase. Signed out = unused. */
    val supabase by lazy {
        com.utako.app.data.supabase.Supabase(
            client, BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_KEY,
            com.utako.app.data.supabase.FileSessionStore(java.io.File(context.noBackupFilesDir, "account.json")),
            log = { com.utako.app.data.Log.w("account", it) },
        )
    }
    /** A name for this install in the listening log, so two phones' lines never claim the same key. */
    val deviceId: String get() = prefs.getString("device_id", null) ?: java.util.UUID.randomUUID().toString().also { prefs.edit().putString("device_id", it).apply() }
    val accountListening by lazy { com.utako.app.data.AccountListening(supabase, db, deviceId) }
    val account by lazy {
        com.utako.app.data.supabase.AccountSync(
            supabase, db.playlists(), db.songs(), db.listens(), deviceId,
            accountListening = accountListening,
            lastQueue = { runCatching { java.io.File(context.filesDir, "last_queue.json").readText() }.getOrNull() },
        ).also { it.start() }
    }
    /** YouTube uses Google's provider token from the same account sign-in; never Supabase's access token. */
    val youtube by lazy {
        com.utako.app.data.youtube.YouTubeAccount(client) { supabase.providerToken }
    }
    val localMusic = com.utako.app.data.LocalMusic(context.applicationContext, settings.hideNonMusic)
    val downloads = DownloadRepository(context.filesDir, client, resolver, db.songs(), lowQuality = { settings.saveLow.value })
    private val connectivity = context.getSystemService(android.net.ConnectivityManager::class.java)
    val restoreQueue = com.utako.app.data.RestoreQueue(context.getSharedPreferences("restore_pending", Context.MODE_PRIVATE), db.songs(), downloads::save, { connectivity.isActiveNetworkMetered })
    val backups = com.utako.app.data.Backups(db.backup(), prefs, context.getSharedPreferences("trims", Context.MODE_PRIVATE), restoreQueue, BuildConfig.VERSION_NAME, covers = java.io.File(context.filesDir, "playlist_covers"), playlistLogos = java.io.File(context.filesDir, "playlist_logos"), artistLogos = java.io.File(context.filesDir, "artist_logos"))

    /** Data saver is on and the phone is on mobile data (or any connection that counts data). */
    fun streamLow(): Boolean = settings.dataSaver.value && connectivity.isActiveNetworkMetered
    /** Fetches the links of songs likely to be tapped next; not with data saver on mobile data. */
    fun warm(songs: List<Song>) { if (!streamLow()) resolver.warm(songs) }
    /** Songs marked "Not this song": Smart shuffle never suggests them again. */
    fun notSuggested(): Set<String> = prefs.getStringSet("not_suggested", null).orEmpty()
    fun setNotSuggested(id: String, no: Boolean) {
        prefs.edit().putStringSet("not_suggested", if (no) notSuggested() + id else notSuggested() - id).apply()
        if (no) forYou.dontSuggest(id)
    }
    /** The For you row on Home. */
    val forYou: com.utako.app.data.ForYouShelf by lazy {
        com.utako.app.data.ForYouShelf(db, source, prefs.asPrefs(), settings, ::notSuggested,
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)).also { it.start() }
    }
    val recentSearches = RecentSearches(prefs.getString("recent_searches", "").orEmpty().split('\n').filter { it.isNotEmpty() }) {
        prefs.edit().putString("recent_searches", it.joinToString("\n")).apply()
    }
}
