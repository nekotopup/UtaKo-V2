package com.utako.app.player

import androidx.media3.common.Player
import com.utako.app.data.Lyrics
import com.utako.app.data.source.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class LockLyricsSnapshot(
    val active: Boolean = false,
    val song: Song? = null,
    val lyrics: Lyrics.Timed? = null,
    val loading: Boolean = false,
    val playing: Boolean = false,
    val wantsPlay: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val trimStartMs: Long = 0,
    val shiftMs: Int = 0,
    val speed: Float = 1f,
    val canPrevious: Boolean = false,
    val canNext: Boolean = false,
    val canSeek: Boolean = false,
    val canPlay: Boolean = false,
)

/** Same-process bridge, owned and cleared by PlaybackService; never starts or restores a queue. */
internal object LockScreenLyricsHost {
    private val current = MutableStateFlow(LockLyricsSnapshot())
    val state = current.asStateFlow()
    var player: Player? = null
        private set
    private val visible = MutableStateFlow(false)
    val visibility = visible.asStateFlow()
    val showing: Boolean get() = visible.value
    private var screen: Any? = null
    var dismissed = false
        private set
    fun allowNextScreen() { dismissed = false }
    fun show(owner: Any) { screen = owner; visible.value = true }
    fun hide(owner: Any) {
        if (screen !== owner) return
        screen = null
        visible.value = false
    }
    fun dismiss(owner: Any) {
        if (screen !== owner) return
        dismissed = true
        current.value = LockLyricsSnapshot()
        hide(owner)
    }
    fun attach(player: Player) {
        this.player = player
        screen = null
        visible.value = false
        dismissed = false
        current.value = LockLyricsSnapshot()
    }
    fun publish(player: Player, snapshot: LockLyricsSnapshot) { if (this.player === player) current.value = snapshot }
    fun detach(player: Player) {
        if (this.player !== player) return
        this.player = null
        current.value = LockLyricsSnapshot()
        screen = null
        visible.value = false
    }
}
