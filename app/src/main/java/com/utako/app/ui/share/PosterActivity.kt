package com.utako.app.ui.share

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.utako.app.MusicApp
import com.utako.app.data.ThemeMode
import com.utako.app.data.source.Song
import com.utako.app.ui.theme.MusicTheme
import org.json.JSONArray
import org.json.JSONObject

/**
 * The poster maker's own window. It is an activity so Android brings it back after the app was killed (the session id
 * is in its saved state); the editor then reloads the session folder. Ported from Auvalys.
 */
class PosterActivity : ComponentActivity() {
    private var session: PosterSession? = null
    private var leaving = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val payload = intent?.getStringExtra(EXTRA_PAYLOAD)?.let(::decodePayload)
        if (payload == null) {
            finish()
            return
        }
        val (target, available) = payload
        val restored = savedInstanceState?.getString(STATE_SESSION)?.let { PosterSession.open(this, it) }
        val s = restored ?: PosterSession.create(this, target.songs.map { it.id }).also { PosterSession.cleanup(this, keep = it.id) }
        session = s
        setContent {
            MusicTheme(mode = ThemeMode.DARK) {
                PosterEditorPage(target, available, onBack = ::leave, session = s)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        session?.id?.let { outState.putString(STATE_SESSION, it) }
        super.onSaveInstanceState(outState)
    }

    private fun leave() {
        if (leaving) return
        leaving = true
        session?.delete()
        session = null
        finish()
    }

    override fun onDestroy() {
        if (isFinishing) {
            session?.delete()
            session = null
        }
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_PAYLOAD = "poster_payload"
        private const val STATE_SESSION = "session"

        fun intent(context: Context, target: ShareTarget, available: List<Song> = emptyList()): Intent =
            Intent(context, PosterActivity::class.java).putExtra(EXTRA_PAYLOAD, encodePayload(target, available))

        private fun encodePayload(target: ShareTarget, available: List<Song>): String = JSONObject().apply {
            put("target", encodeTarget(target))
            put("available", JSONArray().apply { available.take(60).forEach { put(encodeSong(it)) } })
        }.toString()

        private fun decodePayload(text: String): Pair<ShareTarget, List<Song>>? = runCatching {
            val o = JSONObject(text)
            val target = decodeTarget(o.getJSONObject("target"))
            val arr = o.optJSONArray("available") ?: JSONArray()
            val available = List(arr.length()) { decodeSong(arr.getJSONObject(it)) }
            target to available
        }.getOrNull()

        private fun encodeTarget(t: ShareTarget): JSONObject = JSONObject().apply {
            put("title", t.title)
            put("subtitle", t.subtitle)
            put("playlist", t.playlist)
            put("songs", JSONArray().apply { t.songs.take(60).forEach { put(encodeSong(it)) } })
        }

        private fun decodeTarget(o: JSONObject): ShareTarget {
            val arr = o.optJSONArray("songs") ?: JSONArray()
            val songs = List(arr.length()) { decodeSong(arr.getJSONObject(it)) }
            return ShareTarget(o.optString("title"), o.optString("subtitle"), songs, o.optBoolean("playlist"))
        }

        private fun encodeSong(s: Song): JSONObject = JSONObject().apply {
            put("id", s.id)
            put("title", s.title)
            put("artist", s.artist)
            put("durationSec", s.durationSec)
            put("thumbnailUrl", s.thumbnailUrl ?: JSONObject.NULL)
            put("localThumbPath", s.localThumbPath ?: JSONObject.NULL)
            put("streamUrl", s.streamUrl ?: JSONObject.NULL)
        }

        private fun decodeSong(o: JSONObject): Song = Song(
            id = o.optString("id"),
            title = o.optString("title"),
            artist = o.optString("artist"),
            durationSec = o.optLong("durationSec"),
            thumbnailUrl = if (o.isNull("thumbnailUrl")) null else o.optString("thumbnailUrl"),
            localThumbPath = if (o.isNull("localThumbPath")) null else o.optString("localThumbPath"),
            streamUrl = if (o.isNull("streamUrl")) null else o.optString("streamUrl"),
        )
    }
}
