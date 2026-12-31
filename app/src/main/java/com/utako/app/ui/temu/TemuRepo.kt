package com.utako.app.ui.temu

import android.content.Context
import androidx.compose.ui.graphics.toArgb
import com.utako.app.AppContainer
import com.utako.app.R
import com.utako.app.temu.TasteJson
import com.utako.app.temu.TasteSnapshot
import com.utako.app.temu.TemuMatch
import com.utako.app.temu.TemuMix
import com.utako.app.temu.TemuResult
import com.utako.app.temu.TemuTaste
import com.utako.app.temu.TemuRepo as UtaTemuRepo
import com.utako.app.temu.UploadRules
import com.utako.app.ui.share.poster.support.BrandMark
import com.utako.app.ui.share.poster.support.Gfx
import com.utako.app.ui.share.poster.support.ImageSaver
import com.utako.app.ui.share.poster.support.ImageSaver.Format
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

private const val TAG = "AuvalysTemu"

/** Failure kinds of the Titik Temu backend calls, in the terms the screens need. */
enum class TemuProblem {
    OFFLINE, UNREACHABLE, BAD_REQUEST, UNAUTHORIZED, FORBIDDEN, NOT_FOUND, FULL, TOO_MANY,
    TAKEN, RESERVED, TOO_SOON, TOO_LARGE, RATE_LIMITED, NEED_ACCOUNT, SERVER, UNKNOWN_COPY,
}

class TemuException(val problem: TemuProblem, val status: Int = 0) : Exception("temu call failed: $problem ($status)")

/** Maps UtaKo's Supabase RPC errors (Postgres messages like "not_found", "full", "too_many") to [TemuProblem]. */
object TemuError {
    fun of(throwable: Throwable): TemuProblem {
        if (throwable is TemuException) return throwable.problem
        if (throwable is java.net.UnknownHostException) return TemuProblem.OFFLINE
        if (throwable is java.net.SocketTimeoutException || throwable is java.io.IOException) return TemuProblem.UNREACHABLE
        val t = (throwable.message ?: "").lowercase()
        return when {
            t.contains("sign in first") || t.contains("unauthorized") || t.contains("401") -> TemuProblem.UNAUTHORIZED
            t.contains("not_found") || t.contains("404") || t.contains("410") -> TemuProblem.NOT_FOUND
            t.contains("forbidden") || t.contains("403") -> TemuProblem.FORBIDDEN
            t.contains("full") -> TemuProblem.FULL
            t.contains("too_many") -> TemuProblem.TOO_MANY
            t.contains("bad_request") || t.contains("400") || t.contains("422") -> TemuProblem.BAD_REQUEST
            else -> TemuProblem.SERVER
        }
    }
}

object TemuMessages {
    fun of(p: TemuProblem, place: TemuPlace): Int = when {
        p == TemuProblem.NOT_FOUND && place == TemuPlace.CODE -> R.string.temu_err_code
        (p == TemuProblem.NOT_FOUND || p == TemuProblem.FORBIDDEN) && place == TemuPlace.PAGE -> R.string.temu_err_gone
        p == TemuProblem.FULL -> R.string.temu_err_full
        p == TemuProblem.TOO_MANY -> R.string.temu_err_too_many
        p == TemuProblem.BAD_REQUEST && place == TemuPlace.CODE -> R.string.temu_err_code
        p == TemuProblem.OFFLINE || p == TemuProblem.UNREACHABLE -> R.string.social_err_offline
        p == TemuProblem.UNAUTHORIZED || p == TemuProblem.NEED_ACCOUNT -> R.string.social_err_identity
        else -> R.string.social_err_later
    }
}

enum class TemuPlace { CODE, PAGE, OTHER }

/** When the taste snapshot may be built and sent (battery and quota friendly). Pure. */
object TemuUploadRules {
    const val HOUR = 60L * 60 * 1000
    const val START_AGE = 20L * HOUR
    const val PAGE_AGE = 6L * HOUR
    const val MAX_BYTES = 128 * 1024L

    enum class Reason { JOINED, START, PAGE }

    fun due(reason: Reason, now: Long, lastAt: Long?, groups: Int): Boolean {
        val age = if (lastAt == null || lastAt > now + HOUR) Long.MAX_VALUE else now - lastAt
        return when (reason) {
            Reason.JOINED -> true
            Reason.START -> groups >= 1 && age > START_AGE
            Reason.PAGE -> age > PAGE_AGE
        }
    }

    fun send(hash: String, lastHash: String?): Boolean = hash != lastHash

    /** The snapshot's content hash: the time it was built is left out. */
    fun hash(s: TasteSnapshot): String = sha256(TasteJson.write(s.copy(at = 0L)))

    fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 0xff) }
}

/**
 * Titik Temu as the Auvalys screens see it, backed by UtaKo's shared engine ([com.utako.app.temu]) and Supabase RPCs
 * (`utako_temu_list/create/join/get/leave/set_taste`). The list is loaded from the server first (UtaKo keeps no disk
 * cache yet), each room fetched once so cards show member avatars and the group match.
 */
object TemuRepo {
    class ListState(val items: List<TemuInfo>?, val loading: Boolean = false, val problem: TemuProblem? = null)

    private val _list = MutableStateFlow(ListState(null))
    val list: StateFlow<ListState> = _list

    private val _summaries = MutableStateFlow<Map<String, TemuSummary>>(emptyMap())
    val summaries: StateFlow<Map<String, TemuSummary>> = _summaries

    private val memo = HashMap<String, Pair<String, TemuResult>>()

    fun loadCache(app: AppContainer) {
        if (!app.supabase.signedIn && _list.value.items == null) _list.value = ListState(emptyList())
    }

    suspend fun groupCount(app: AppContainer): Int {
        loadCache(app)
        if (_list.value.items == null && app.supabase.signedIn) runCatching { refreshList(app) }
        return _list.value.items?.size ?: 0
    }

    /** Downloads the user's Titik Temu (with each room's members and tastes for the card match). */
    suspend fun refreshList(app: AppContainer): TemuProblem? {
        loadCache(app)
        if (!app.supabase.signedIn) {
            _list.value = ListState(emptyList())
            return null
        }
        _list.update { ListState(it.items, loading = true) }
        return try {
            val repo = UtaTemuRepo(app.supabase)
            val base = repo.list()
            val rooms = withContext(Dispatchers.IO) {
                base.map { r -> runCatching { repo.get(r.id) }.getOrDefault(r) }
            }
            val items = rooms.map { it.toTemuInfo() }
            val sums = rooms.associate { room ->
                val info = room.toTemuInfo()
                info.id to TemuSummary(tasteKey(info), room.groupMatch())
            }
            _list.value = ListState(items)
            _summaries.value = sums
            synchronized(memo) { memo.keys.retainAll(items.mapTo(HashSet()) { it.id }) }
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val p = TemuError.of(e)
            _list.update { ListState(if (p == TemuProblem.UNAUTHORIZED) emptyList() else it.items, problem = p) }
            p
        }
    }

    /** The Titik Temu as last downloaded, or null (UtaKo has no disk cache for Titik Temu). */
    suspend fun cachedFull(app: AppContainer, id: String): TemuFull? = null

    /** Downloads one Titik Temu (its members, tastes) and keeps the list entry and card match in step. */
    suspend fun fetchFull(app: AppContainer, id: String): TemuFull {
        val repo = UtaTemuRepo(app.supabase)
        val room = repo.get(id)
        val full = room.toTemuFull()
        noteInfo(app, full.info)
        val key = tasteKey(full.info)
        if (_summaries.value[id]?.key != key) {
            val match = withContext(Dispatchers.Default) { runCatching { TemuMatch.group(full.tastes.values.toList()) }.getOrNull() }
            _summaries.value = _summaries.value + (id to TemuSummary(key, match))
        }
        return full
    }

    /** The day's mix of [full] (Asia/Jakarta day), built once per day and per state of the members' tastes. */
    suspend fun mix(full: TemuFull, now: Long): TemuResult =
        withContext(Dispatchers.Default) {
            val id = full.info.id
            val day = TemuMix.day(now)
            val key = day + "|" + tasteKey(full.info) + "|" + full.tastes.keys.sorted().joinToString(",")
            synchronized(memo) { memo[id]?.takeIf { it.first == key }?.second }
                ?: TemuMix.build(full.members(), TemuMix.seed(id, day)).also { r -> synchronized(memo) { memo[id] = key to r } }
        }

    suspend fun create(app: AppContainer): TemuInfo {
        val repo = UtaTemuRepo(app.supabase)
        val info = repo.create("Titik Temu").toTemuInfo()
        noteInfo(app, info)
        return info
    }

    /**
     * Who invites to [code] (for the confirm sheet). Uses `utako_temu_invite` when deployed; UtaKo's base schema has no
     * invite lookup RPC, so a missing function falls back to a generic invite (checked again on "Join").
     */
    suspend fun invite(app: AppContainer, code: String): TemuInvite {
        val text = runCatching { app.supabase.socialRpc("utako_temu_invite", JSONObject().put("p_code", code)) }.getOrNull()
        val o = text?.let { runCatching { JSONObject(it) }.getOrNull() }
        if (o != null) {
            return TemuInvite(
                temuId = o.optString("temuId", o.optString("id", "")),
                inviter = o.optString("inviter", ""),
                members = o.optInt("members", 0),
                full = o.optBoolean("full", false),
            )
        }
        return TemuInvite(temuId = "", inviter = "", members = 0, full = false)
    }

    suspend fun join(app: AppContainer, code: String): TemuInfo {
        val repo = UtaTemuRepo(app.supabase)
        val info = repo.join(code).toTemuInfo()
        noteInfo(app, info)
        return info
    }

    /** Leaves [id] (the last member leaving deletes it on the server). Already gone there counts as done. */
    suspend fun leave(app: AppContainer, id: String) {
        try {
            UtaTemuRepo(app.supabase).leave(id)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
        forget(app, id)
    }

    /** Changes the display name on the server (`utako_patch_my_profile` + account profile refresh). */
    suspend fun rename(app: AppContainer, raw: String) {
        val clean = TemuAccount.cleanName(raw) ?: throw TemuException(TemuProblem.BAD_REQUEST)
        app.supabase.socialRpc("utako_patch_my_profile", JSONObject().put("name", clean))
        app.account.refreshAccount()
    }

    private suspend fun noteInfo(app: AppContainer, info: TemuInfo) {
        loadCache(app)
        val items = _list.value.items.orEmpty()
        val i = items.indexOfFirst { it.id == info.id }
        val next = if (i >= 0) items.toMutableList().also { it[i] = info } else listOf(info) + items
        _list.value = ListState(next, _list.value.loading, _list.value.problem)
    }

    private fun forget(app: AppContainer, id: String) {
        val items = _list.value.items
        if (items != null && items.any { it.id == id }) {
            _list.value = ListState(items.filter { it.id != id }, _list.value.loading, _list.value.problem)
        }
        _summaries.value = _summaries.value - id
        synchronized(memo) { memo.remove(id) }
    }

    /** The signed-out state (or deleted account): every Titik Temu state and upload mark goes too. */
    suspend fun clearLocal(app: AppContainer) {
        _list.value = ListState(emptyList())
        _summaries.value = emptyMap()
        synchronized(memo) { memo.clear() }
        app.prefs.edit().remove("temu_upload_at").remove("temu_upload_hash").apply()
    }
}

/**
 * Builds the taste snapshot from UtaKo's listening tables ([TemuTaste]) and uploads it through UtaKo's
 * `utako_temu_set_taste` RPC, when [TemuUploadRules] allow it and the content changed since the last upload.
 */
object TasteSync {
    private val lock = Mutex()

    suspend fun run(app: AppContainer, reason: TemuUploadRules.Reason, force: Boolean = false): Boolean =
        lock.withLock {
            if (!app.supabase.signedIn) return@withLock false
            val now = System.currentTimeMillis()
            val prefs = app.prefs
            val groups = if (reason == TemuUploadRules.Reason.START) TemuRepo.groupCount(app) else 1
            val lastAt = prefs.getLong("temu_upload_at", 0L).takeIf { it > 0 }
            val lastHash = prefs.getString("temu_upload_hash", null)
            if (!force && !TemuUploadRules.due(reason, now, lastAt, groups)) return@withLock false
            val snapshot = build(app, now)
            val hash = TemuUploadRules.hash(snapshot)
            if (!force && !TemuUploadRules.send(hash, lastHash)) {
                withContext(Dispatchers.IO) { prefs.edit().putLong("temu_upload_at", now).putString("temu_upload_hash", hash).apply() }
                return@withLock false
            }
            val body = TasteJson.write(snapshot)
            if (body.toByteArray(Charsets.UTF_8).size > TemuUploadRules.MAX_BYTES) {
                android.util.Log.w(TAG, "taste snapshot too large (${snapshot.songs.size} songs), not sent")
                return@withLock false
            }
            val ok = try {
                UtaTemuRepo(app.supabase).setTaste(snapshot)
            } catch (_: Exception) {
                false
            }
            if (ok) {
                withContext(Dispatchers.IO) { prefs.edit().putLong("temu_upload_at", now).putString("temu_upload_hash", hash).apply() }
            }
            ok
        }

    /** The snapshot of the last 180 days: UtaKo's listening rows and saved songs, built by the shared engine. */
    suspend fun build(app: AppContainer, now: Long): TasteSnapshot {
        val w = TemuTaste.windows(now)
        val listens = app.listens.since(w.olderFrom)
        val saved = app.db.songs().savedSongs()
        return withContext(Dispatchers.Default) { TemuTaste.build(listens, saved, now) }
    }
}

/** "Share card": a 1080 x 1920 PNG through the share sheet (UtaKo's [Gfx], [ImageSaver] and [BrandMark]). */
object TemuCard {
    private const val W = 1080
    private const val H = 1920
    private const val PAGE = 0xFF101216.toInt()
    private const val INK = 0xFFF2F4F7.toInt()
    private const val MUTED = 0xFF9AA1AE.toInt()
    private const val SURFACE = 0xFF1C1F26.toInt()

    suspend fun share(context: Context, info: TemuInfo, names: String, match: Int?, bridge: com.utako.app.temu.TasteSong?): Boolean {
        val bmp = runCatching { render(context, info, names, match, bridge) }.getOrNull() ?: return false
        val uri = withContext(Dispatchers.IO) { ImageSaver.shareCopy(context, bmp, ImageSaver.timestampName("Utako-TitikTemu"), Format.PNG) }
        bmp.recycle()
        if (uri == null) return false
        return withContext(Dispatchers.Main) { ImageSaver.openShareSheet(context, uri, "image/png", context.getString(R.string.share_sheet_title)) }
    }

    private suspend fun render(context: Context, info: TemuInfo, names: String, match: Int?, bridge: com.utako.app.temu.TasteSong?): android.graphics.Bitmap {
        val cover = withContext(Dispatchers.IO) { bridge?.th?.let { Gfx.loadBitmap(context, Gfx.sized(it, 600), 600) } }
        return withContext(Dispatchers.Default) {
            val out = android.graphics.Bitmap.createBitmap(W, H, android.graphics.Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(out)
            c.drawColor(PAGE)
            val bold = Gfx.jakarta(context, 700)
            val extra = Gfx.jakarta(context, 800)
            val medium = Gfx.jakarta(context, 500)

            val label = paint(bold, 34f, MUTED).apply { letterSpacing = 0.18f }
            centered(c, context.getString(R.string.temu_title).uppercase(), W / 2f, 170f, label)

            constellation(c, info, W / 2f, 470f, 560f, bold)

            val namePaint = android.text.TextPaint(paint(bold, 66f, INK))
            val nameLayout = layout(names, namePaint, W - 200, 2, android.text.Layout.Alignment.ALIGN_CENTER)
            c.save()
            c.translate(100f, 800f)
            nameLayout.draw(c)
            c.restore()
            var y = 800f + nameLayout.height + 50f

            if (match != null) {
                val big = paint(extra, 230f, INK)
                val fm = big.fontMetrics
                centered(c, "$match%", W / 2f, y - fm.ascent * 0.82f, big)
                y += -fm.ascent * 0.82f + 24f
                centered(c, context.getString(R.string.temu_card_match), W / 2f, y + 52f, paint(medium, 52f, MUTED))
                y += 120f
            }

            if (bridge != null) {
                y = max(y + 30f, 1340f)
                centered(c, context.getString(R.string.temu_card_bridge).uppercase(), W / 2f, y, paint(bold, 34f, MUTED).apply { letterSpacing = 0.1f })
                val box = android.graphics.RectF(110f, y + 40f, W - 110f, y + 40f + 220f)
                c.drawRoundRect(box, 44f, 44f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = SURFACE })
                val art = android.graphics.RectF(box.left + 30f, box.top + 30f, box.left + 190f, box.top + 190f)
                roundImage(c, cover, art, 28f)
                val textLeft = art.right + 34f
                val textW = (box.right - 34f - textLeft).toInt()
                val titleLayout = layout(bridge.t, android.text.TextPaint(paint(bold, 48f, INK)), textW, 2, android.text.Layout.Alignment.ALIGN_NORMAL)
                val artistLayout = layout(bridge.a.joinToString(", "), android.text.TextPaint(paint(medium, 38f, MUTED)), textW, 1, android.text.Layout.Alignment.ALIGN_NORMAL)
                val block = titleLayout.height + 10f + artistLayout.height
                c.save()
                c.translate(textLeft, box.centerY() - block / 2f)
                titleLayout.draw(c)
                c.translate(0f, titleLayout.height + 10f)
                artistLayout.draw(c)
                c.restore()
            }

            BrandMark.posterMark(c, W, H, extra)
            out
        }
    }

    private fun constellation(c: android.graphics.Canvas, info: TemuInfo, cx: Float, cy: Float, size: Float, bold: android.graphics.Typeface) {
        val members = info.ordered
        val colors = TemuLook.colors(info)
        val n = members.size
        val r = when {
            n <= 2 -> size * 0.16f
            n <= 4 -> size * 0.135f
            n <= 6 -> size * 0.115f
            else -> size * 0.095f
        }
        val ring = if (n <= 2) size * 0.28f else size * 0.33f
        val spots =
            if (n <= 1) listOf(cx - ring to cy)
            else List(n) { i ->
                val a = if (n == 2) Math.PI * i else -Math.PI / 2 + 2 * Math.PI * i / n
                (cx + (ring * kotlin.math.cos(a)).toFloat()) to (cy + (ring * kotlin.math.sin(a)).toFloat())
            }
        val stroke = size * 0.012f
        val line = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = Gfx.withAlpha(INK, 0.3f); strokeWidth = stroke; strokeCap = android.graphics.Paint.Cap.ROUND; style = android.graphics.Paint.Style.STROKE }
        if (n <= 1) {
            c.drawLine(spots[0].first, spots[0].second, cx, cy, line)
            val dashed = android.graphics.Paint(line).apply { pathEffect = android.graphics.DashPathEffect(floatArrayOf(stroke * 2.5f, stroke * 2.5f), 0f) }
            c.drawLine(cx, cy, cx + ring, cy, dashed)
            c.drawCircle(cx + ring, cy, r, dashed)
        } else {
            for ((x, y) in spots) c.drawLine(x, y, cx, cy, line)
        }
        c.drawCircle(cx, cy, size * 0.04f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = PAGE })
        c.drawCircle(cx, cy, size * 0.028f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = INK })
        members.forEachIndexed { i, m ->
            val (x, y) = spots.getOrNull(i) ?: return@forEachIndexed
            val col = (colors[m.id] ?: TemuLook.colorAt(i)).toArgb()
            c.drawCircle(x, y, r + stroke * 1.5f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = PAGE })
            c.drawCircle(x, y, r, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = col })
            val ink = TemuLook.ink(androidx.compose.ui.graphics.Color(col)).toArgb()
            val p = paint(bold, r * 0.95f, ink)
            val fm = p.fontMetrics
            centered(c, TemuNames.initial(m.name), x, y - (fm.ascent + fm.descent) / 2f, p)
        }
    }

    private fun paint(face: android.graphics.Typeface, size: Float, color: Int): android.graphics.Paint =
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = face
            textSize = size
            this.color = color
        }

    private fun centered(c: android.graphics.Canvas, text: String, cx: Float, baseline: Float, p: android.graphics.Paint) {
        c.drawText(text, cx - p.measureText(text) / 2f, baseline, p)
    }

    private fun layout(text: String, p: android.text.TextPaint, width: Int, maxLines: Int, align: android.text.Layout.Alignment): android.text.StaticLayout =
        android.text.StaticLayout.Builder.obtain(text, 0, text.length, p, max(1, width))
            .setAlignment(align)
            .setMaxLines(maxLines)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .setLineSpacing(0f, 1.05f)
            .build()

    private fun roundImage(c: android.graphics.Canvas, img: android.graphics.Bitmap?, rect: android.graphics.RectF, radius: Float) {
        if (img == null) {
            c.drawRoundRect(rect, radius, radius, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2A2E37.toInt() })
            return
        }
        val sh = android.graphics.BitmapShader(img, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
        val side = min(img.width, img.height).toFloat()
        val k = max(rect.width(), rect.height()) / side
        sh.setLocalMatrix(android.graphics.Matrix().apply { setScale(k, k); postTranslate(rect.left - (img.width - side) / 2f * k, rect.top - (img.height - side) / 2f * k) })
        c.drawRoundRect(rect, radius, radius, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG).apply { shader = sh })
    }
}

@Suppress("unused")
private fun uploadRulesGuard() = UploadRules.MAX_BYTES
