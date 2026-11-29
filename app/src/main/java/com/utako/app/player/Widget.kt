package com.utako.app.player

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.SizeF
import android.view.KeyEvent
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaButtonReceiver
import com.utako.app.MainActivity
import com.utako.app.MusicApp
import com.utako.app.R
import com.utako.app.data.ThemeMode
import com.utako.app.ui.theme.AccentChoice
import com.utako.app.ui.theme.accentFor
import com.utako.app.ui.theme.darkColors
import com.utako.app.ui.theme.lightColors
import java.io.File

/** The home screen widget. Android asks it to draw when placed or resized; the player redraws it on every change. */
class MusicWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = Widget.draw(context)
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: android.os.Bundle) = Widget.draw(context)
}

/**
 * What the widget shows, kept on the phone so it still shows the last song after the app was closed or the phone restarted.
 * The cover is saved as a small picture next to it.
 */
@androidx.annotation.OptIn(UnstableApi::class)
object Widget {
    private fun prefs(c: Context) = c.getSharedPreferences("widget", Context.MODE_PRIVATE)
    private fun coverFile(c: Context) = File(c.filesDir, "widget_cover.png")

    /** Called by the player: new song, play or pause. [cover] null keeps the saved one when the song is the same. */
    fun show(c: Context, id: String?, title: String, artist: String, playing: Boolean, cover: Bitmap? = null) {
        val p = prefs(c)
        if (id != p.getString("id", null)) coverFile(c).delete()
        p.edit().putString("id", id).putString("title", title).putString("artist", artist).putBoolean("playing", playing).apply()
        // small enough for the widget's memory limit, sharp enough for a 120 dp cover
        cover?.let { b -> runCatching { coverFile(c).outputStream().use { Bitmap.createScaledBitmap(b, 300, 300 * b.height / b.width, true).compress(Bitmap.CompressFormat.PNG, 100, it) } } }
        draw(c)
    }

    fun draw(c: Context) {
        // the widget draws with Android 12 features; older phones never show it (see bool/widget_enabled)
        if (Build.VERSION.SDK_INT < 31) return
        val manager = AppWidgetManager.getInstance(c)
        val ids = manager.getAppWidgetIds(ComponentName(c, MusicWidget::class.java))
        if (ids.isEmpty()) return
        val p = prefs(c)
        val settings = (c.applicationContext as MusicApp).container.settings
        val dark = when (settings.theme.value) {
            ThemeMode.DARK -> true; ThemeMode.LIGHT -> false
            ThemeMode.PHONE -> c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        }
        val accent = accentFor(AccentChoice.of(settings.accent.value), settings.accentColor.value, c)
        val scheme = if (dark) darkColors(accent, settings.pureBlack.value) else lightColors(accent)
        val cover = coverFile(c).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
        val playing = p.getBoolean("playing", false)

        fun views(layout: Int, coverDp: Float? = null) = RemoteViews(c.packageName, layout).apply {
            coverDp?.let {
                setViewLayoutWidth(R.id.widget_cover, it, android.util.TypedValue.COMPLEX_UNIT_DIP)
                setViewLayoutHeight(R.id.widget_cover, it, android.util.TypedValue.COMPLEX_UNIT_DIP)
                setViewLayoutHeight(R.id.widget_info, it, android.util.TypedValue.COMPLEX_UNIT_DIP)
            }
            setColorStateList(R.id.widget_root, "setBackgroundTintList", ColorStateList.valueOf(scheme.surface.toArgb()))
            setTextViewText(R.id.widget_title, p.getString("title", null) ?: "Utako")
            setTextViewText(R.id.widget_artist, p.getString("artist", null) ?: "Tap to open")
            setTextColor(R.id.widget_title, scheme.onSurface.toArgb())
            setTextColor(R.id.widget_artist, scheme.onSurfaceVariant.toArgb())
            if (cover != null) setImageViewBitmap(R.id.widget_cover, cover) else setImageViewResource(R.id.widget_cover, R.drawable.widget_cover_bg)
            setImageViewResource(R.id.widget_play, if (playing) R.drawable.widget_pause else R.drawable.widget_play)
            setContentDescription(R.id.widget_play, if (playing) "Pause" else "Play")
            setColorStateList(R.id.widget_play, "setBackgroundTintList", ColorStateList.valueOf(scheme.primary.toArgb()))
            setColorStateList(R.id.widget_play, "setImageTintList", ColorStateList.valueOf(scheme.onPrimary.toArgb()))
            for (b in listOf(R.id.widget_prev, R.id.widget_next)) {
                setColorStateList(b, "setBackgroundTintList", ColorStateList.valueOf(scheme.surfaceContainerHigh.toArgb()))
                setColorStateList(b, "setImageTintList", ColorStateList.valueOf(scheme.onSurface.toArgb()))
            }
            setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(
                c, 0, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE,
            ))
            setOnClickPendingIntent(R.id.widget_play, key(c, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
            setOnClickPendingIntent(R.id.widget_next, key(c, KeyEvent.KEYCODE_MEDIA_NEXT))
            setOnClickPendingIntent(R.id.widget_prev, key(c, KeyEvent.KEYCODE_MEDIA_PREVIOUS))
        }
        // the launcher picks the biggest that fits: one row gets the small layout; taller ones the big layout with a
        // square cover as tall as the card allows (height less the 28 dp padding), up to 160 dp
        val sizes = mapOf(SizeF(200f, 50f) to views(R.layout.widget_small)) +
            listOf(110f, 140f, 170f, 200f).associate { h -> SizeF(200f, h) to views(R.layout.widget_big, minOf(h - 28f, 160f)) }
        manager.updateAppWidget(ids, RemoteViews(sizes))
    }

    /**
     * A press of a media key, the same as a headset button. Play goes through the media button receiver, which can
     * start the player when the app was closed; it drops every other key, so back and next go straight to the player
     * (they only mean something while it runs), the way the media notification sends them.
     */
    private fun key(c: Context, code: Int): PendingIntent {
        val intent = Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, code))
        return if (code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            PendingIntent.getBroadcast(c, code, intent.setComponent(ComponentName(c, MediaButtonReceiver::class.java)), PendingIntent.FLAG_IMMUTABLE)
        else PendingIntent.getService(c, code, intent.setComponent(ComponentName(c, PlaybackService::class.java)), PendingIntent.FLAG_IMMUTABLE)
    }
}
