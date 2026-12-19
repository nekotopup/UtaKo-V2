package com.utako.app.player

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.provider.Settings as AndroidSettings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.utako.app.data.Settings
import com.utako.app.data.source.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * The Dynamic Island: a small pill over other apps showing the current song.
 * Owned by PlaybackService; shows only while the island setting is on and the overlay permission is granted.
 */
@UnstableApi
internal class IslandOverlay(
    private val context: Context,
    private val player: Player,
    private val settings: Settings,
    private val songOf: (Int) -> Song?,
    private val scope: CoroutineScope,
) {
    private val song = MutableStateFlow<Song?>(null)
    private var wm: WindowManager? = null
    private var view: ComposeView? = null
    private var showing = false
    /** True while a song plays; the pill hides when nothing plays, like Auvalys. */
    private var playingNow = false

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            playingNow = player.currentMediaItem != null
            song.value = songOf(player.currentMediaItemIndex)
            rebuild()
        }
        override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
            song.value = songOf(player.currentMediaItemIndex)
            rebuild()
        }
    }

    init {
        player.addListener(listener)
        playingNow = player.currentMediaItem != null
        song.value = songOf(player.currentMediaItemIndex)
        scope.launch {
            settings.island.collectLatest { on ->
                if (on && AndroidSettings.canDrawOverlays(context)) rebuild() else remove()
            }
        }
    }

    /** Re-add the view whenever a setting or the song changed; cheap, only while a song plays. */
    @SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
    private fun rebuild() {
        runCatching {
            remove()
            if (!settings.island.value || !playingNow) return@runCatching
            val manager = wm ?: context.getSystemService(WindowManager::class.java) ?: return@runCatching
            if (!AndroidSettings.canDrawOverlays(context)) return@runCatching
            val content = settings.islandContent.value
            val width = settings.islandPillWidth.value
            val height = settings.islandPillHeight.value
            val corner = settings.islandPillCorner.value
            val drop = settings.islandDrop.value
            val scale = settings.islandScale.value
            val current = song.value
            val cv = ComposeView(context).apply {
                // a service has no activity: give the view its own lifecycle and stores
                val owner = object : androidx.lifecycle.LifecycleOwner, ViewModelStoreOwner, androidx.savedstate.SavedStateRegistryOwner {
                    override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
                    override val viewModelStore = ViewModelStore()
                    override val savedStateRegistry = SavedStateRegistryController.create(this).also { it.performRestore(null) }.savedStateRegistry
                }
                setViewTreeLifecycleOwner(owner)
                setViewTreeViewModelStoreOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setContent { MaterialTheme { IslandPill(current, content, width, height, corner, scale) } }
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = (drop * scale).toInt()
            }
            runCatching { manager.addView(cv, params) }
                .onSuccess { wm = manager; view = cv; showing = true }
                .onFailure { /* overlay permission or window gone */ }
        }
    }

    private fun remove() {
        view?.let { runCatching { wm?.removeView(it) } }
        view = null
        showing = false
    }

    fun destroy() {
        player.removeListener(listener)
        remove()
    }
}