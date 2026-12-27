package com.utako.app.ui.share.poster

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.utako.app.MusicApp
import com.utako.app.data.db.toEntity
import com.utako.app.data.source.Song
import com.utako.app.ui.share.ShareTarget
import com.utako.app.ui.share.poster.support.AuvalysTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject

/**
 * The poster maker's own window. It is an activity so Android brings it back after the app was killed
 * (the session id is in its saved state); the editor then reloads the session folder.
 */
class PosterActivity : ComponentActivity() {
    private val vm: PosterViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val sessionId = savedInstanceState?.getString(STATE_SESSION)
        var ids = intent?.getStringArrayListExtra(EXTRA_SONGS)
        intent?.getStringExtra(EXTRA_PAYLOAD)?.let { payload ->
            val songs = decodePayload(payload)
            if (songs.isNotEmpty()) {
                val app = (application as MusicApp).container
                runBlocking(Dispatchers.IO) {
                    val dao = app.db.songs()
                    songs.take(PosterSession.MAX_SOURCES).forEach { runCatching { dao.upsert(it.toEntity()) } }
                }
                ids = ArrayList(songs.take(PosterSession.MAX_SOURCES).map { it.id })
            }
        }
        if (sessionId == null && ids.isNullOrEmpty()) {
            finish()
            return
        }
        vm.start(sessionId, ids)
        setContent {
            AuvalysTheme {
                PosterRoot(vm, onFinish = ::leave)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.setVisible(true)
    }

    override fun onStop() {
        vm.setVisible(false)
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        vm.session?.id?.let { outState.putString(STATE_SESSION, it) }
    }

    private fun leave() {
        vm.leave()
        finish()
    }

    override fun onDestroy() {
        if (isFinishing) vm.leave()
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_SONGS = "songs"
        private const val EXTRA_PAYLOAD = "poster_payload"
        private const val STATE_SESSION = "session"

        /** Opens the poster maker for songs already stored in the database. */
        fun intent(context: Context, songIds: List<String>): Intent =
            Intent(context, PosterActivity::class.java).putStringArrayListExtra(EXTRA_SONGS, ArrayList(songIds.distinct().take(PosterSession.MAX_SOURCES)))

        /** Opens the poster maker from the player or a song menu; queue songs are stored first, so the picker lists them. */
        fun intent(context: Context, target: ShareTarget, available: List<Song> = emptyList()): Intent {
            val songs = (target.songs + available).distinctBy { it.id }.take(PosterSession.MAX_SOURCES)
            val arr = JSONArray()
            songs.forEach { s ->
                arr.put(JSONObject().apply {
                    put("id", s.id); put("title", s.title); put("artist", s.artist)
                    put("durationSec", s.durationSec); put("thumbnailUrl", s.thumbnailUrl ?: JSONObject.NULL)
                })
            }
            return Intent(context, PosterActivity::class.java).putExtra(EXTRA_PAYLOAD, arr.toString())
        }

        private fun decodePayload(text: String): List<Song> = runCatching {
            val arr = JSONArray(text)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                Song(
                    id = o.optString("id"), title = o.optString("title"), artist = o.optString("artist"),
                    durationSec = o.optLong("durationSec"),
                    thumbnailUrl = if (o.isNull("thumbnailUrl")) null else o.optString("thumbnailUrl"),
                )
            }
        }.getOrDefault(emptyList())
    }
}
