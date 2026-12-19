package com.utako.app.player

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings as AndroidSettings
import android.text.TextPaint
import android.text.TextUtils
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.utako.app.MusicApp
import com.utako.app.data.IslandCardPart
import com.utako.app.data.IslandContent
import com.utako.app.data.Settings
import com.utako.app.data.source.Song
import com.utako.app.data.source.isRadio
import com.utako.app.ui.components.coverBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Dynamic Island, ported from Auvalys' island engine: a black glass capsule that hugs the camera cutout,
 * shows the cover, title/equaliser, and opens into a card with cover, artist, progress and controls.
 * Owned by PlaybackService; shows whenever the island setting is on and the overlay permission is granted.
 */
@UnstableApi
internal class IslandOverlay(
    context: Context,
    private val player: Player,
    private val settings: Settings,
    private val songOf: (Int) -> Song?,
    private val scope: CoroutineScope,
) {
    private val appContext = context.applicationContext
    private val container = (appContext as? MusicApp)?.container
    private var wm: WindowManager? = null
    private var view: IslandView? = null
    private var params: WindowManager.LayoutParams? = null
    private val handler = Handler(Looper.getMainLooper())

    private var song: Song? = null
    private var cover: Bitmap? = null
    private var accent = 0xFFFF8A3D.toInt()
    private var liked = false
    private var expanded = false
    private var hiddenFor: String? = null
    private var coverJob: Job? = null
    private var lastOrientation = -1
    private var collapsed = true
    private var offsetX = 0f
    private var destroyed = false

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            updateSong()
            view?.invalidate()
        }
        override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
            // a new song gets a fresh island; hidden or expanded state follows it
            hiddenFor = null
            updateSong()
            postAutoClose()
            sync()
        }
    }

    private val ticker = scope.launch {
        while (isActive) {
            delay(if (player.isPlaying) 33 else 250)
            if (destroyed) break
            val landscape = appContext.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
            if (lastOrientation != landscape.hashCode()) sync()
            view?.invalidate()
        }
    }

    init {
        player.addListener(listener)
        updateSong()
        scope.launch {
            combine(
                listOf(
                    settings.island, settings.islandContent, settings.islandCardParts,
                    settings.islandPillWidth, settings.islandPillHeight, settings.islandPillCorner,
                    settings.islandDocked, settings.islandCardWidth, settings.islandCardCorner,
                    settings.islandDrop, settings.islandScale, settings.islandTap, settings.islandHold,
                    settings.islandStay, settings.islandHaptics, settings.islandShowLandscape,
                    settings.islandShowFullscreen, settings.accentColor,
                ),
            ) { sync() }.collectLatest { }
        }
        scope.launch {
            while (isActive) {
                delay(200)
                if (destroyed) break
                val s = currentSong()
                if (s?.id != song?.id) updateSong()
            }
        }
    }

    private fun currentSong(): Song? = if (player.currentMediaItem != null) songOf(player.currentMediaItemIndex) else null

    private fun updateSong() {
        val next = currentSong()
        if (next == song) return
        song = next
        cover = null
        liked = false
        coverJob?.cancel()
        val s = next ?: run { accent = settings.accentColor.value; view?.invalidate(); sync(); return }
        accent = settings.accentColor.value
        hiddenFor?.let { if (it != s.id) hiddenFor = null }
        coverJob = scope.launch {
            val c = container
            val bmp = if (c != null) withContext(Dispatchers.IO) {
                runCatching { coverBitmap(c.imageClient, s.thumbnailUrl, s.localThumbPath, appContext.contentResolver) }.getOrNull()
            } else null
            val acc = withContext(Dispatchers.Default) { accentOf(bmp, settings.accentColor.value) }
            val isSaved = if (c != null) withContext(Dispatchers.IO) {
                runCatching { c.db.songs().get(s.id)?.filePath != null }.getOrDefault(false)
            } else false
            if (song?.id != s.id || destroyed) return@launch
            cover = bmp
            accent = acc
            liked = isSaved
            view?.invalidate()
            sync()
        }
        if (expanded && hiddenFor == s.id) expanded = false
        view?.invalidate()
        sync()
    }

    private fun visible(): Boolean {
        if (!settings.island.value || destroyed) return false
        if (song == null) return false
        if (!AndroidSettings.canDrawOverlays(appContext)) return false
        if (hiddenFor != null && hiddenFor == song?.id) return false
        val landscape = appContext.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        if (landscape && !settings.islandShowLandscape.value) return false
        return true
    }

    private fun density() = appContext.resources.displayMetrics.density
    private fun screenSize(): Pair<Int, Int> {
        val dm = appContext.resources.displayMetrics
        var w = dm.widthPixels
        var h = dm.heightPixels
        if (Build.VERSION.SDK_INT >= 30) {
            wm?.currentWindowMetrics?.bounds?.let { w = it.width(); h = it.height() }
        }
        return w to h
    }

    private fun sync() {
        if (destroyed) return
        if (!visible()) {
            view?.let { runCatching { wm?.removeViewImmediate(it) } }
            view = null
            params = null
            return
        }
        val manager = wm ?: appContext.getSystemService(WindowManager::class.java)
        if (manager == null) { Log.w("IslandOverlay", "No WindowManager"); return }
        wm = manager
        val (sw, sh) = screenSize()
        val d = density()
        val scale = settings.islandScale.value
        val dp = d * scale
        val landscape = sw > sh
        lastOrientation = landscape.hashCode()

        val docked = settings.islandDocked.value
        val pillW = (settings.islandPillWidth.value * scale * d).toInt().coerceAtLeast((80 * d).toInt())
        val pillH = (settings.islandPillHeight.value * scale * d).toInt().coerceAtLeast((24 * d).toInt())
        val cardW = min((settings.islandCardWidth.value * scale * d).toInt(), sw - (16 * d).toInt()).coerceAtLeast((200 * d).toInt())
        val parts = settings.islandCardParts.value
        val hasProgress = IslandCardPart.PROGRESS.name in parts
        val hasButtons = IslandCardPart.BUTTONS.name in parts
        val cardH = cardHeight(cardW.toFloat(), parts, dp).toInt()
        val vw = if (expanded) cardW else pillW
        val vh = if (expanded) cardH else pillH
        val dropY = if (docked) 0 else (settings.islandDrop.value * scale * d).toInt()
        val centerX = sw / 2f
        val left = (centerX - vw / 2f + offsetX).toInt().coerceIn(0, max(0, sw - vw))

        val p = params ?: WindowManager.LayoutParams(
            vw, vh,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = android.view.Gravity.TOP or android.view.Gravity.START
            windowAnimations = 0
            title = "Utako island"
            if (Build.VERSION.SDK_INT >= 30) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            else if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
        }
        val changed = p.width != vw || p.height != vh || p.x != left || p.y != dropY
        p.width = vw; p.height = vh; p.x = left; p.y = dropY
        val v = view ?: IslandView(appContext).also { view = it }
        if (v.parent == null) {
            try {
                manager.addView(v, p)
                params = p
            } catch (e: RuntimeException) {
                Log.w("IslandOverlay", "Could not add island window", e)
                view = null
                params = null
                return
            }
        } else if (changed) {
            try { manager.updateViewLayout(v, p) } catch (_: RuntimeException) { }
            params = p
        }
        v.requestLayout()
        v.invalidate()
    }

    private fun cardHeight(width: Float, parts: Set<String>, dp: Float): Float {
        val top = 14f * dp
        val cover = 56f * dp
        var bottom = top + cover
        if (IslandCardPart.PROGRESS.name in parts) bottom += 12f * dp + 28f * dp
        if (IslandCardPart.BUTTONS.name in parts) bottom += 10f * dp + 44f * dp
        return bottom + 14f * dp
    }

    private fun togglePlay() {
        if (player.isPlaying || (player.playWhenReady && player.playbackState == Player.STATE_BUFFERING)) player.pause() else player.play()
    }

    private fun expand() {
        if (song == null) { openApp(); return }
        if (expanded) return
        expanded = true
        haptic()
        sync()
        postAutoClose()
    }

    private fun collapse() {
        if (!expanded) return
        expanded = false
        handler.removeCallbacks(autoClose)
        sync()
    }

    private val autoClose = Runnable { if (expanded) collapse() }
    private fun postAutoClose() {
        handler.removeCallbacks(autoClose)
        val stay = settings.islandStay.value
        if (expanded && stay > 0) handler.postDelayed(autoClose, stay * 1000L)
    }

    private fun toggleLike() {
        val s = song ?: return
        if (s.isRadio) return
        val c = container ?: return
        val target = !liked
        liked = target
        view?.invalidate()
        scope.launch {
            val ok = runCatching {
                if (target) c.downloads.save(s) else c.downloads.remove(s.id)
            }.isSuccess
            if (!ok && song?.id == s.id) {
                liked = !target
                view?.invalidate()
            }
        }
    }

    private fun openApp() {
        runCatching {
            val i = appContext.packageManager.getLaunchIntentForPackage(appContext.packageName) ?: Intent()
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(i)
        }
    }

    private fun haptic() {
        if (!settings.islandHaptics.value) return
        view?.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    private fun onPillTap() {
        if (song == null) { openApp(); return }
        when (settings.islandTap.value) {
            "play" -> togglePlay()
            "next" -> player.seekToNextMediaItem()
            else -> expand()
        }
        haptic()
    }

    private fun onHold() {
        when (settings.islandHold.value) {
            "like" -> toggleLike()
            "dislike" -> player.seekToNextMediaItem()
            else -> {
                hiddenFor = song?.id
                view?.let { runCatching { wm?.removeViewImmediate(it) } }
                view = null
                params = null
            }
        }
        haptic()
    }

    private fun seekToFraction(f: Float) {
        val dur = player.duration
        if (dur > 0) player.seekTo((f.coerceIn(0f, 1f) * dur).toLong())
        view?.invalidate()
    }

    private fun accentOf(bitmap: Bitmap?, fallback: Int): Int {
        val fb = ensureBright(fallback)
        if (bitmap == null || bitmap.isRecycled) return fb
        val small = runCatching { Bitmap.createScaledBitmap(bitmap, 16, 16, true) }.getOrNull() ?: return fb
        val px = IntArray(16 * 16).also { small.getPixels(it, 0, 16, 0, 0, 16, 16) }
        if (small !== bitmap) small.recycle()
        val hsv = FloatArray(3)
        var best = 0f
        var bestColor = fb
        for (c in px) {
            if (Color.alpha(c) < 128) continue
            Color.colorToHSV(c, hsv)
            if (hsv[1] < 0.22f || hsv[2] < 0.18f) continue
            val score = hsv[1] * (0.45f + 0.55f * hsv[2])
            if (score > best) { best = score; bestColor = Color.HSVToColor(floatArrayOf(hsv[0], hsv[1].coerceAtLeast(0.5f), hsv[2].coerceAtLeast(0.82f))) }
        }
        return ensureBright(bestColor)
    }

    private fun ensureBright(c: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(c, hsv)
        if (hsv[1] > 0.08f) hsv[1] = hsv[1].coerceIn(0.45f, 0.82f)
        hsv[2] = hsv[2].coerceAtLeast(0.82f)
        return Color.HSVToColor(hsv)
    }

    fun destroy() {
        destroyed = true
        ticker.cancel()
        coverJob?.cancel()
        handler.removeCallbacksAndMessages(null)
        player.removeListener(listener)
        view?.let { runCatching { wm?.removeViewImmediate(it) } }
        view = null
        params = null
    }

    /** Draws the island in one window: the pill when collapsed, the card when expanded. */
    private inner class IslandView(context: Context) : View(context) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val text = TextPaint(Paint.ANTI_ALIAS_FLAG)
        private val timePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { fontFeatureSettings = "tnum" }
        private val shaderMatrix = Matrix()
        private val coverPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val rect = RectF()
        private val path = Path()
        private val btnPrev = RectF()
        private val btnPlay = RectF()
        private val btnNext = RectF()
        private val btnLike = RectF()
        private val barRect = RectF()
        private val progressHit = RectF()

        // touch state
        private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        private var downRawX = 0f
        private var downRawY = 0f
        private var downX = 0f
        private var downY = 0f
        private var moved = false
        private var longFired = false
        private var draggingProgress = false
        private var startOffsetX = 0f
        private val longPress = Runnable {
            if (!moved && !expanded && !longFired) {
                longFired = true
                onHold()
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX; downRawY = event.rawY
                    downX = event.x; downY = event.y
                    moved = false; longFired = false
                    startOffsetX = offsetX
                    draggingProgress = expanded && progressHit.contains(event.x, event.y)
                    handler.removeCallbacks(autoClose)
                    if (!expanded) handler.postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!moved && hypot(dx, dy) > touchSlop) {
                        moved = true
                        handler.removeCallbacks(longPress)
                        handler.removeCallbacks(autoClose)
                    }
                    if (draggingProgress && expanded && barRect.width() > 1f) {
                        seekToFraction((event.x - barRect.left) / barRect.width())
                    } else if (!expanded && abs(dx) > touchSlop && abs(dx) > abs(dy)) {
                        offsetX = startOffsetX + dx
                        moved = true
                        sync()
                    }
                    if (expanded && dy > 24f * density() && abs(dy) > abs(dx)) {
                        collapse()
                        return true
                    }
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(longPress)
                    handler.removeCallbacks(autoClose)
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (draggingProgress) {
                        draggingProgress = false
                        if (expanded) postAutoClose()
                        return true
                    }
                    if (expanded) {
                        if (!moved && !longFired) onCardTap(downX, downY)
                        if (expanded) postAutoClose()
                    } else if (!moved && !longFired) {
                        onPillTap()
                    } else if (!longFired && dy < -16f * density() && abs(dy) > abs(dx)) {
                        expand()
                    }
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(longPress)
                    handler.removeCallbacks(autoClose)
                    draggingProgress = false
                    if (expanded) postAutoClose()
                    return true
                }
            }
            return super.onTouchEvent(event)
        }

        private fun onCardTap(x: Float, y: Float) {
            when {
                btnPrev.contains(x, y) -> { haptic(); player.seekToPreviousMediaItem() }
                btnPlay.contains(x, y) -> { haptic(); togglePlay() }
                btnNext.contains(x, y) -> { haptic(); player.seekToNextMediaItem() }
                btnLike.contains(x, y) -> { haptic(); toggleLike() }
                progressHit.contains(x, y) && barRect.width() > 1f -> seekToFraction((x - barRect.left) / barRect.width())
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (expanded) drawCard(canvas) else drawPill(canvas)
        }

        private fun rounded(rect: RectF, radius: Float, docked: Boolean) {
            path.reset()
            if (docked) {
                val r = min(radius, rect.height() / 2f)
                path.moveTo(rect.left, rect.top)
                path.lineTo(rect.right, rect.top)
                path.lineTo(rect.right, rect.bottom - r)
                path.quadTo(rect.right, rect.bottom, rect.right - r, rect.bottom)
                path.lineTo(rect.left + r, rect.bottom)
                path.quadTo(rect.left, rect.bottom, rect.left, rect.bottom - r)
                path.close()
            } else {
                path.addRoundRect(rect, radius, radius, Path.Direction.CW)
            }
        }

        private fun drawCover(canvas: Canvas, r: RectF, corner: Float, label: String) {
            val bmp = cover
            if (bmp != null && !bmp.isRecycled && bmp.width > 0 && bmp.height > 0) {
                val shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                val s = max(r.width() / bmp.width, r.height() / bmp.height)
                shaderMatrix.setScale(s, s)
                shaderMatrix.postTranslate(r.centerX() - bmp.width * s / 2f, r.centerY() - bmp.height * s / 2f)
                shader.setLocalMatrix(shaderMatrix)
                coverPaint.shader = shader
                coverPaint.alpha = 255
                canvas.drawRoundRect(r, corner, corner, coverPaint)
                coverPaint.shader = null
            } else {
                fill.shader = null
                fill.color = withAlpha(accent, 0.28f)
                canvas.drawRoundRect(r, corner, corner, fill)
                fill.color = Color.WHITE
                text.color = Color.WHITE
                text.typeface = android.graphics.Typeface.DEFAULT_BOLD
                text.textAlign = Paint.Align.CENTER
                text.textSize = r.height() * 0.42f
                val l = label.trim().take(1).uppercase()
                val fm = text.fontMetrics
                canvas.drawText(l, r.centerX(), r.centerY() - (fm.ascent + fm.descent) / 2f, text)
                text.textAlign = Paint.Align.LEFT
            }
        }

        private fun drawPill(canvas: Canvas) {
            val d = density() * settings.islandScale.value
            val w = width.toFloat()
            val h = height.toFloat()
            val docked = settings.islandDocked.value
            val radius = (settings.islandPillCorner.value * settings.islandScale.value * density()).coerceIn(0f, h / 2f)
            rect.set(0f, 0f, w, h)
            rounded(rect, radius, docked)
            val bg = LinearGradient(0f, 0f, 0f, h, intArrayOf(0xFF1A1B20.toInt(), 0xFF060607.toInt(), 0xFF000000.toInt()), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            fill.shader = bg; fill.alpha = 255
            canvas.drawPath(path, fill)
            fill.shader = null
            // soft accent glow along the top like Auvalys' halo/sheen
            val halo = RadialGradient(w / 2f, 0f, max(w * 0.62f, h * 2.4f), intArrayOf(withAlpha(accent, 0.22f), withAlpha(accent, 0.05f), Color.TRANSPARENT), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            fill.shader = halo
            canvas.drawPath(path, fill)
            fill.shader = null
            // rim
            stroke.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(0x48FFFFFF, 0x22FFFFFF, 0x16FFFFFF), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            stroke.strokeWidth = max(1f, d)
            canvas.drawPath(path, stroke)
            stroke.shader = null

            val content = settings.islandContent.value
            val coverSide = (h - 8f * d).coerceAtLeast(1f)
            val showCover = cover != null || song != null
            val coverLeft = if (content == IslandContent.COVER && showCover) (w - coverSide) / 2f else 4f * d
            if (showCover) {
                val cr = RectF(coverLeft, (h - coverSide) / 2f, coverLeft + coverSide, (h + coverSide) / 2f)
                drawCover(canvas, cr, min(coverSide * 0.32f, 10f * d), song?.title ?: "U")
            }
            when (content) {
                IslandContent.COVER -> Unit
                IslandContent.TEXT -> {
                    val left = coverLeft + coverSide + 9f * d
                    val right = w - 12f * d
                    if (right > left) {
                        text.typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
                        text.textSize = min(13.5f * d, h * 0.42f)
                        text.color = Color.WHITE
                        text.textAlign = Paint.Align.LEFT
                        val label = song?.title ?: "Utako"
                        val fm = text.fontMetrics
                        val fit = TextUtils.ellipsize(label, text, max(1f, right - left), TextUtils.TruncateAt.END).toString()
                        canvas.drawText(fit, left, h / 2f - (fm.ascent + fm.descent) / 2f, text)
                    }
                }
                IslandContent.BARS -> drawBars(canvas, w - 14f * d, h / 2f, d)
            }
        }

        private fun drawBars(canvas: Canvas, rightX: Float, cy: Float, d: Float) {
            val playing = player.isPlaying
            val t = SystemClock.uptimeMillis() / 1000f
            val barW = 2.4f * d
            val gap = 2.2f * d
            val maxH = min(height * 0.46f, 16f * d)
            fill.shader = null
            fill.color = accent
            repeat(4) { i ->
                val level = if (playing) 0.42f + 0.58f * abs(sin(t * 4.2f + i * 1.15f)) else floatArrayOf(0.32f, 0.58f, 0.45f, 0.28f)[i]
                val bh = maxH * level
                val x = rightX - (4 - i) * (barW + gap) + gap
                canvas.drawRoundRect(x, cy - bh / 2f, x + barW, cy + bh / 2f, barW / 2f, barW / 2f, fill)
            }
        }

        private fun drawCard(canvas: Canvas) {
            val d = density() * settings.islandScale.value
            val w = width.toFloat()
            val h = height.toFloat()
            val radius = (settings.islandCardCorner.value * settings.islandScale.value * density()).coerceIn(8f * d, h / 2f)
            rect.set(0f, 0f, w, h)
            rounded(rect, radius, false)
            val bg = LinearGradient(0f, 0f, 0f, h, intArrayOf(0xFF1B1C22.toInt(), 0xFF08080A.toInt(), 0xFF000000.toInt()), floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP)
            fill.shader = bg; fill.alpha = 255
            canvas.drawPath(path, fill)
            fill.shader = null
            val halo = RadialGradient(w * 0.25f, 0f, max(w * 0.8f, h * 1.6f), intArrayOf(withAlpha(accent, 0.20f), withAlpha(accent, 0.05f), Color.TRANSPARENT), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            fill.shader = halo
            canvas.drawPath(path, fill)
            fill.shader = null
            stroke.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(0x55FFFFFF, 0x22FFFFFF, 0x1AFFFFFF), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            stroke.strokeWidth = max(1f, d)
            canvas.drawPath(path, stroke)
            stroke.shader = null

            val pad = 14f * d
            val coverSide = 56f * d
            val coverRect = RectF(pad, pad, pad + coverSide, pad + coverSide)
            drawCover(canvas, coverRect, 12f * d, song?.title ?: "U")

            val parts = settings.islandCardParts.value
            val showLike = IslandCardPart.LIKE.name in parts
            val showArtist = IslandCardPart.ARTIST.name in parts
            val showLyrics = IslandCardPart.LYRICS.name in parts
            val showProgress = IslandCardPart.PROGRESS.name in parts
            val showButtons = IslandCardPart.BUTTONS.name in parts

            // like heart in the top-right corner
            btnLike.setEmpty()
            if (showLike) {
                val lc = pad + coverSide + 8f * d + 20f * d
                val cx = w - pad - 20f * d
                val cy = pad + 20f * d
                btnLike.set(cx - 24f * d, cy - 24f * d, cx + 24f * d, cy + 24f * d)
                drawHeart(canvas, cx, cy, 22f * d, if (liked) accent else withAlpha(Color.WHITE, 0.78f), liked)
            }

            val tx = coverRect.right + 12f * d
            val rightLimit = w - pad - (if (showLike) 44f * d else 0f)
            val maxW = max(1f, rightLimit - tx)
            text.typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
            text.textSize = 16f * d
            text.color = Color.WHITE
            text.textAlign = Paint.Align.LEFT
            val title = song?.title ?: "Utako"
            val titleFit = TextUtils.ellipsize(title, text, maxW, TextUtils.TruncateAt.END).toString()
            canvas.drawText(titleFit, tx, coverRect.top + 19f * d, text)
            var lineY = coverRect.top + 39f * d
            if (showArtist) {
                val artist = song?.artist.orEmpty().ifBlank { "Utako" }
                text.typeface = android.graphics.Typeface.DEFAULT
                text.textSize = 13f * d
                text.color = withAlpha(Color.WHITE, 0.64f)
                canvas.drawText(TextUtils.ellipsize(artist, text, maxW, TextUtils.TruncateAt.END).toString(), tx, lineY, text)
                lineY += 16f * d
            }
            if (showLyrics) {
                val lyric = "Lyrics in Utako"
                text.typeface = android.graphics.Typeface.DEFAULT
                text.textSize = 11.5f * d
                text.color = withAlpha(accent, 0.9f)
                canvas.drawText(TextUtils.ellipsize(lyric, text, maxW, TextUtils.TruncateAt.END).toString(), tx, min(lineY, coverRect.bottom - 2f * d), text)
            }

            var bottom = coverRect.bottom
            progressHit.setEmpty(); barRect.setEmpty()
            if (showProgress) {
                val y0 = bottom + 12f * d
                val dur = player.duration.coerceAtLeast(0L)
                val pos = player.currentPosition.coerceAtLeast(0L).let { if (dur > 0) it.coerceAtMost(dur) else 0L }
                val frac = if (dur > 0) pos.toFloat() / dur else 0f
                timePaint.typeface = android.graphics.Typeface.DEFAULT
                timePaint.textSize = 11f * d
                timePaint.color = withAlpha(Color.WHITE, 0.64f)
                timePaint.textAlign = Paint.Align.LEFT
                val leftX = pad
                val rightX = w - pad
                val fm = timePaint.fontMetrics
                val baseY = y0 + 10f * d - (fm.ascent + fm.descent) / 2f
                canvas.drawText(clock(pos), leftX, baseY, timePaint)
                timePaint.textAlign = Paint.Align.RIGHT
                canvas.drawText("-" + clock(max(0L, dur - pos)), rightX, baseY, timePaint)
                timePaint.textAlign = Paint.Align.LEFT
                val barY = y0 + 22f * d
                val barMax = max(1f, rightX - leftX)
                barRect.set(leftX, barY, rightX, barY + 4f * d)
                progressHit.set(leftX - 8f * d, y0, rightX + 8f * d, y0 + 32f * d)
                fill.shader = null
                fill.color = withAlpha(Color.WHITE, 0.18f)
                canvas.drawRoundRect(barRect, 2f * d, 2f * d, fill)
                val progRight = leftX + barMax * frac.coerceIn(0f, 1f)
                fill.color = accent
                if (progRight > leftX + 0.5f) canvas.drawRoundRect(RectF(leftX, barY, progRight, barY + 4f * d), 2f * d, 2f * d, fill)
                fill.color = accent
                canvas.drawCircle(progRight.coerceIn(leftX, rightX), barY + 2f * d, 5.5f * d, fill)
                bottom = barRect.bottom + 8f * d
            } else bottom += 0f

            btnPrev.setEmpty(); btnPlay.setEmpty(); btnNext.setEmpty()
            if (showButtons) {
                val rowTop = bottom + 10f * d
                val cy = rowTop + 22f * d
                val cx = w / 2f
                val gap = 58f * d
                drawButtonCircle(canvas, cx - gap, cy, 18f * d, withAlpha(Color.WHITE, 0.10f))
                drawButtonCircle(canvas, cx, cy, 22f * d, accent)
                drawButtonCircle(canvas, cx + gap, cy, 18f * d, withAlpha(Color.WHITE, 0.10f))
                val playing = player.isPlaying || (player.playWhenReady && player.playbackState == Player.STATE_BUFFERING)
                drawPrev(canvas, cx - gap, cy, 20f * d, withAlpha(Color.WHITE, 0.92f))
                if (playing) drawPause(canvas, cx, cy, 22f * d, Color.BLACK) else drawPlay(canvas, cx, cy, 22f * d, Color.BLACK)
                drawNext(canvas, cx + gap, cy, 20f * d, withAlpha(Color.WHITE, 0.92f))
                btnPrev.set(cx - gap - 28f * d, cy - 28f * d, cx - gap + 28f * d, cy + 28f * d)
                btnPlay.set(cx - 32f * d, cy - 32f * d, cx + 32f * d, cy + 32f * d)
                btnNext.set(cx + gap - 28f * d, cy - 28f * d, cx + gap + 28f * d, cy + 28f * d)
            }
        }

        private fun drawButtonCircle(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
            fill.shader = null
            fill.color = color
            canvas.drawCircle(cx, cy, r, fill)
        }

        private fun drawPlay(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
            fill.color = color
            path.reset()
            path.moveTo(cx - s * 0.27f, cy - s * 0.34f)
            path.lineTo(cx + s * 0.38f, cy)
            path.lineTo(cx - s * 0.27f, cy + s * 0.34f)
            path.close()
            canvas.drawPath(path, fill)
        }

        private fun drawPause(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
            fill.color = color
            val bw = s * 0.18f
            val bh = s * 0.62f
            val gap = s * 0.12f
            rect.set(cx - gap - bw, cy - bh / 2f, cx - gap, cy + bh / 2f)
            canvas.drawRoundRect(rect, bw * 0.35f, bw * 0.35f, fill)
            rect.set(cx + gap, cy - bh / 2f, cx + gap + bw, cy + bh / 2f)
            canvas.drawRoundRect(rect, bw * 0.35f, bw * 0.35f, fill)
        }

        private fun drawPrev(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
            fill.color = color
            path.reset()
            path.moveTo(cx + s * 0.26f, cy - s * 0.30f)
            path.lineTo(cx - s * 0.20f, cy)
            path.lineTo(cx + s * 0.26f, cy + s * 0.30f)
            path.close()
            canvas.drawPath(path, fill)
            rect.set(cx - s * 0.36f, cy - s * 0.32f, cx - s * 0.20f, cy + s * 0.32f)
            canvas.drawRoundRect(rect, s * 0.06f, s * 0.06f, fill)
        }

        private fun drawNext(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
            fill.color = color
            path.reset()
            path.moveTo(cx - s * 0.26f, cy - s * 0.30f)
            path.lineTo(cx + s * 0.20f, cy)
            path.lineTo(cx - s * 0.26f, cy + s * 0.30f)
            path.close()
            canvas.drawPath(path, fill)
            rect.set(cx + s * 0.20f, cy - s * 0.32f, cx + s * 0.36f, cy + s * 0.32f)
            canvas.drawRoundRect(rect, s * 0.06f, s * 0.06f, fill)
        }

        private fun drawHeart(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int, filled: Boolean) {
            path.reset()
            path.moveTo(cx, cy + s * 0.36f)
            path.cubicTo(cx - s * 0.72f, cy - s * 0.10f, cx - s * 0.38f, cy - s * 0.62f, cx, cy - s * 0.26f)
            path.cubicTo(cx + s * 0.38f, cy - s * 0.62f, cx + s * 0.72f, cy - s * 0.10f, cx, cy + s * 0.36f)
            path.close()
            if (filled) {
                fill.color = color
                canvas.drawPath(path, fill)
            } else {
                stroke.color = color
                stroke.strokeWidth = max(1.6f * density() * settings.islandScale.value, 1.5f)
                stroke.strokeCap = Paint.Cap.ROUND
                stroke.strokeJoin = Paint.Join.ROUND
                canvas.drawPath(path, stroke)
            }
        }
    }

    private fun clock(ms: Long): String {
        val total = (ms / 1000L).coerceAtLeast(0L)
        val h = total / 3600L
        val m = (total % 3600L) / 60L
        val s = total % 60L
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    private fun withAlpha(color: Int, alpha: Float): Int = Color.argb((alpha.coerceIn(0f, 1f) * 255).toInt(), Color.red(color), Color.green(color), Color.blue(color))
}
