package com.utako.app.data.spotify

import org.json.JSONArray
import org.json.JSONObject

/** Small null-safe readers for Spotify's JSON answers; every "missing" read yields null rather than an exception. */
internal fun JSONObject.str(key: String): String? =
    if (!has(key) || isNull(key)) null else opt(key)?.toString()?.takeIf { it != "null" && it.isNotEmpty() }

internal fun JSONObject.num(key: String): Long? =
    if (!has(key) || isNull(key)) null else opt(key)?.let {
        if (it is Number) it.toLong()
        else it.toString().toLongOrNull()
    }

internal fun JSONObject.obj(key: String): JSONObject? = opt(key)?.let { if (it is JSONObject) it else null }

internal fun JSONArray.items(): List<JSONObject> = (0 until length()).mapNotNull { opt(it)?.let { x -> if (x is JSONObject) x else null } }

private fun pickCover(sources: JSONArray?, min: Int = 300): String? {
    val all = sources?.items()?.mapNotNull { s ->
        val url = s.str("url") ?: return@mapNotNull null
        if (!url.startsWith("https://")) return@mapNotNull null
        (s.num("width") ?: s.num("maxWidth") ?: 0L) to url
    } ?: return null
    val widest = all.maxByOrNull { it.first } ?: return null
    return (all.filter { it.first >= min }.minByOrNull { it.first } ?: widest).second
}

private fun widestCover(sources: org.json.JSONArray?): String? = pickCover(sources, 1)

private fun artistsOf(node: org.json.JSONObject?): List<String> {
    val items = node?.optJSONArray("items") ?: return emptyList()
    return (0 until items.length()).mapNotNull { i ->
        val it = items.optJSONObject(i) ?: return@mapNotNull null
        it.optJSONObject("profile")?.optString("name")?.takeIf { it.isNotBlank() } ?: it.optString("name").takeIf { it.isNotBlank() }
    }.filter { it.isNotBlank() }
}

private fun trackOf(data: org.json.JSONObject?): SpotifyTrack? {
    val t = data ?: return null
    if (t.str("__typename") != "Track") return null
    val name = t.str("name")?.takeIf { it.isNotBlank() } ?: return null
    val duration =
        t.obj("trackDuration")?.num("totalMilliseconds") ?: t.obj("duration")?.num("totalMilliseconds")
    val album = t.obj("albumOfTrack")
    return SpotifyTrack(
        title = name,
        artists = artistsOf(t.obj("artists")),
        album = album?.str("name"),
        durationMs = duration,
        uri = t.str("uri") ?: t.str("_uri"),
        albumUri = album?.str("uri"),
        coverUrl = pickCover(album?.obj("coverArt")?.optJSONArray("sources")),
    )
}

private fun requireData(root: org.json.JSONObject, vararg path: String): org.json.JSONObject {
    var node: Any? = root.opt("data")
    for (part in path) {
        node = (node as? org.json.JSONObject)?.opt(part) ?: break
    }
    val data = node as? org.json.JSONObject ?: throw SpotifyException.Changed("unexpected answer: ${path.joinToString(".")}")
    return data
}

fun isRetiredQuery(text: String): Boolean =
    text.contains("PersistedQueryNotFound", ignoreCase = true) ||
        text.contains("persisted query", ignoreCase = true) ||
        text.contains("Invalid query hash", ignoreCase = true)

object SpotifyParsers {
    fun parse(text: String): org.json.JSONObject = org.json.JSONObject(text)

    fun playlists(root: org.json.JSONObject): SpotifyPlaylistsPage {
        val lib = requireData(root, "me", "libraryV3")
        val items = lib.optJSONArray("items")?.items() ?: emptyList()
        val out = items.mapNotNull { e ->
            val wrapper = e.obj("item") ?: return@mapNotNull null
            if (wrapper.str("__typename") != "PlaylistResponseWrapper") return@mapNotNull null
            val p = wrapper.obj("data") ?: return@mapNotNull null
            if (p.str("__typename") != "Playlist") return@mapNotNull null
            val uri = p.str("uri") ?: wrapper.str("_uri") ?: return@mapNotNull null
            if (!uri.startsWith("spotify:playlist:")) return@mapNotNull null
            SpotifyPlaylistInfo(
                uri = uri,
                name = p.str("name").orEmpty(),
                owner = p.obj("ownerV2")?.obj("data")?.str("name"),
                coverUrl = pickCover(p.obj("images")?.optJSONArray("items")?.optJSONObject(0)?.optJSONArray("sources")),
            )
        }
        return SpotifyPlaylistsPage(out, lib.optInt("totalCount").let { if (lib.isNull("totalCount")) null else it }, items.size)
    }

    fun playlistPage(root: org.json.JSONObject): SpotifyTrackPage {
        val p = requireData(root, "playlistV2")
        val type = p.str("__typename")
        if (type == "NotFound" || type == "GenericError") throw SpotifyException.Failed("playlist not found")
        if (type != null && type != "Playlist") throw SpotifyException.Changed("unexpected playlist type")
        val items = p.obj("content")?.optJSONArray("items")?.items() ?: emptyList()
        var skipped = 0
        val tracks = items.mapNotNull { e ->
            val w = e.obj("itemV2")
            val t = if (w?.str("__typename") == "TrackResponseWrapper") trackOf(w.obj("data")) else null
            if (t == null) skipped++
            t
        }
        val content = p.obj("content")
        return SpotifyTrackPage(
            name = p.str("name"),
            owner = p.obj("ownerV2")?.obj("data")?.str("name"),
            coverUrl = widestCover(p.obj("images")?.optJSONArray("items")?.optJSONObject(0)?.optJSONArray("sources")),
            total = if (content?.isNull("totalCount") == true) null else content?.optInt("totalCount") ?: null,
            tracks = tracks,
            skipped = skipped,
            received = items.size,
        )
    }

    fun likedPage(root: org.json.JSONObject): SpotifyTrackPage {
        val page = requireData(root, "me", "library", "tracks")
        val items = page.optJSONArray("items")?.items() ?: emptyList()
        var skipped = 0
        val tracks = items.mapNotNull { e ->
            val track = e.obj("track")
            val t = trackOf(track?.obj("data"))?.let { if (it.uri == null) it.copy(uri = track?.str("_uri")) else it }
            if (t == null) skipped++
            t
        }
        return SpotifyTrackPage(
            total = if (page.isNull("totalCount")) null else page.optInt("totalCount"),
            tracks = tracks,
            skipped = skipped,
            received = items.size,
        )
    }

    fun profile(root: org.json.JSONObject): SpotifyProfile {
        val p = requireData(root, "me", "profile")
        val avatar = pickCover(p.obj("avatar")?.optJSONArray("sources"), 160)
        return SpotifyProfile(p.str("name"), p.str("username"), avatar)
    }

    /** Token answer of open.spotify.com/api/token; null when unusable. [anonymous] tells a signed-out token apart. */
    fun tokenAnswer(text: String, nowMs: Long = System.currentTimeMillis()): TokenAnswer? {
        val o = runCatching { parse(text) }.getOrNull() ?: return null
        val access = o.str("accessToken") ?: return null
        val client = o.str("clientId") ?: return null
        val anonymous = o.optBoolean("isAnonymous", false)
        if (access.isEmpty() || client.isEmpty()) return TokenAnswer(null, anonymous)
        val expires = o.optLong("accessTokenExpirationTimestampMs", 0L)
        val now = nowMs
        return TokenAnswer(
            SpotifyToken(access, client, if (expires > now) expires else now + 3_600_000L),
            anonymous,
        )
    }

    class TokenAnswer(val token: SpotifyToken?, val anonymous: Boolean)
}

private fun JSONObject.optBoolean(key: String, default: Boolean): Boolean =
    if (!has(key) || isNull(key)) default else runCatching { opt(key)!!.toString().toBoolean() }.getOrDefault(default)
