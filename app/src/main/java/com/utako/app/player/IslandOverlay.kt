package com.utako.app.player

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.provider.Settings as AndroidSettings
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.utako.app.data.IslandContent
import com.utako.app.data.Settings
import com.utako.app.data.source.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * The Dynamic Island: a small pill over other apps showing the current song.
 * Owned by PlaybackService; shows whenever the island setting is on and the overlay permission is granted,
 * with "Utako" while nothing plays.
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
    private val song = MutableStateFlow<Song?>(null)
    private var wm: WindowManager? = null
    private var view: View? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            song.value = songOf(player.currentMediaItemIndex)
        }
        override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
            song.value = if (mediaItem != null) songOf(player.currentMediaItemIndex) else null
        }
    }

    init {
        player.addListener(listener)
        song.value = songOf(player.currentMediaItemIndex)
        scope.launch {
            // rebuild on the toggle, shape and content settings
            combine(
                listOf(
                    settings.island, settings.islandContent, settings.islandPillWidth, settings.islandPillHeight,
                    settings.islandPillCorner, settings.islandDrop, settings.islandScale,
                    settings.islandDocked, settings.islandTap, settings.islandHold,
                    settings.islandShowLandscape, settings.islandShowFullscreen,
                ),
            ) { rebuild() }.collectLatest { }
        }
        scope.launch { song.collectLatest { rebuild() } }
    }

    /** Re-add the view whenever a setting or the song changed; cheap. */
    private fun rebuild() {
        if (!settings.island.value || !AndroidSettings.canDrawOverlays(appContext)) {
            remove()
            return
        }
        val manager = wm ?: appContext.getSystemService(WindowManager::class.java)
        if (manager == null) { Log.w("IslandOverlay", "No WindowManager"); return }
        wm = manager
        val scale = settings.islandScale.value
        val widthDp = (settings.islandPillWidth.value * scale).coerceAtLeast(80f)
        val heightDp = (settings.islandPillHeight.value * scale).coerceAtLeast(24f)
        val cornerDp = (settings.islandPillCorner.value * scale).coerceAtLeast(0f)
        val density = appContext.resources.displayMetrics.density
        val width = (widthDp * density).toInt().coerceAtLeast(1)
        val height = (heightDp * density).toInt().coerceAtLeast(1)
        val corner = (cornerDp * density).coerceAtLeast(0f)
        val pill = FrameLayout(appContext).apply {
            background = GradientDrawable().apply {
                setColor(Color.rgb(0x1F, 0x22, 0x28))
                this.cornerRadius = corner
            }
            contentDescription = song.value?.let { "${it.title} - ${it.artist}" } ?: "Utako"
            addView(buildContent(appContext, song.value, settings.islandContent.value, widthDp, heightDp, density))
        }
        val params = WindowManager.LayoutParams(
            width, height,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (settings.islandDrop.value * scale * density).toInt()
        }
        remove()
        try {
            manager.addView(pill, params)
            view = pill
        } catch (e: RuntimeException) {
            Log.w("IslandOverlay", "Could not add island window", e)
        }
    }

    private fun buildContent(context: Context, song: Song?, content: IslandContent, widthDp: Float, heightDp: Float, density: Float): View {
        val accent = 0xFFFF8A3D.toInt()
        return when (content) {
            IslandContent.COVER -> View(context).apply {
                layoutParams = FrameLayout.LayoutParams((heightDp * .55f * density).toInt(), (heightDp * .55f * density).toInt(), Gravity.CENTER)
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(accent) }
            }
            IslandContent.TEXT -> TextView(context).apply {
                text = song?.title ?: "Utako"
                setTextColor(Color.WHITE)
                textSize = 12f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT).apply {
                    marginStart = (12 * density).toInt(); marginEnd = (12 * density).toInt()
                }
            }
            IslandContent.BARS -> LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
                repeat(4) { i ->
                    addView(View(context).apply {
                        val barW = (3 * density).toInt().coerceAtLeast(1)
                        val barH = ((7 + i * 2.5f) * density).toInt().coerceAtLeast(1)
                        layoutParams = LinearLayout.LayoutParams(barW, barH).apply { marginStart = (1 * density).toInt(); marginEnd = (1 * density).toInt() }
                        setBackgroundColor(accent)
                    })
                }
            }
        }
    }

    private fun remove() {
        view?.let { runCatching { wm?.removeView(it) } }
        view = null
    }

    fun destroy() {
        player.removeListener(listener)
        remove()
    }
}
