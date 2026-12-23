package com.utako.app.ui.share

import android.graphics.Matrix
import android.net.Uri
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.utako.app.ui.share.enhance.EnhanceLevel
import com.utako.app.ui.share.enhance.EnhanceMedia3

/** Matrix placing the playing video (stretched over [viewW] x [viewH]) exactly like the poster's photo layer. */
internal fun posterVideoMatrix(
    viewW: Int, viewH: Int, videoW: Int, videoH: Int, baseW: Int, baseH: Int,
    zoom: Float, shiftX: Float, shiftY: Float, rotate: Float, mirror: Boolean, fill: Boolean,
): Matrix {
    val m = Matrix()
    // TextureView stretches the video over itself: map view pixels back to video pixels first.
    m.setScale(videoW / viewW.toFloat(), videoH / viewH.toFloat())
    m.postConcat(posterPhotoMatrix(baseW, baseH, videoW, videoH, zoom, shiftX, shiftY, rotate, mirror, fill))
    m.postScale(viewW / baseW.toFloat(), viewH / baseH.toFloat())
    return m
}

/**
 * The editor's live video background: the poster's video part plays muted in a loop, placed like the photo layer and
 * shown under the transparent poster overlay. The enhance runs on the GPU through Media3's GL effect; a phone whose
 * chip refuses the effect falls back to plain playback.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun PosterVideoLayer(
    video: PosterVideo, photo: PosterPhoto?, baseW: Int, baseH: Int, lengthMs: Long,
    enhance: EnhanceLevel, modifier: Modifier,
) {
    val context = LocalContext.current
    val start = PosterClip.videoStart(video.startMs, lengthMs, video.durationMs)
    val player = remember(video.uri, start, lengthMs, enhance) {
        ExoPlayer.Builder(context).build().apply {
            trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
            volume = 0f
            repeatMode = Player.REPEAT_MODE_ONE
            EnhanceMedia3.attach(this, enhance)
            setMediaItem(
                MediaItem.Builder()
                    .setUri(Uri.parse(video.uri))
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(start)
                            .setEndPositionMs(start + lengthMs)
                            .build(),
                    )
                    .build(),
            )
            prepare()
            playWhenReady = true
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(player, lifecycle) {
        val watch = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) player.pause() else if (e == Lifecycle.Event.ON_START) player.play()
        }
        lifecycle.addObserver(watch)
        onDispose {
            lifecycle.removeObserver(watch)
            player.release()
        }
    }
    AndroidView(
        factory = { ctx -> TextureView(ctx) },
        update = { tv ->
            if (tv.tag !== player) {
                tv.tag = player
                player.setVideoTextureView(tv)
            }
            if (tv.width > 0 && tv.height > 0) {
                val p = photo ?: PosterPhoto(key = 0)
                tv.setTransform(
                    posterVideoMatrix(
                        tv.width, tv.height, video.width, video.height, baseW, baseH,
                        p.zoom, p.shiftX, p.shiftY, p.rotate, p.mirror, p.fill,
                    ),
                )
            }
        },
        modifier = modifier,
    )
}
