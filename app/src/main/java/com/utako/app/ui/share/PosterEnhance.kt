package com.utako.app.ui.share

import android.content.Context
import android.graphics.Bitmap
import com.utako.app.ui.share.enhance.EnhanceEngine
import com.utako.app.ui.share.enhance.EnhanceLevel
import com.utako.app.ui.share.enhance.SuperResolution
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Enhances the poster's photo: Tajam (fast GL/CPU filter) or HD (Real-ESRGAN when available, else the strong filter). */
internal object PosterEnhance {
    const val MAX_SIDE = 1600f

    fun run(context: Context, src: Bitmap, level: EnhanceLevel, progress: (Float) -> Unit): Bitmap? {
        if (level == EnhanceLevel.OFF) return null
        if (level == EnhanceLevel.SHARP) {
            val scale = min(2f, MAX_SIDE / max(src.width, src.height).toFloat()).coerceAtLeast(1f)
            val ow = max(2, (src.width * scale).roundToInt())
            val oh = max(2, (src.height * scale).roundToInt())
            progress(.2f)
            return EnhanceEngine.fast(src, ow, oh, level).also { progress(1f) }
        }
        val outScale = min(1f, MAX_SIDE / max(src.width * 4f, src.height * 4f))
        val ow = max(2, (src.width * 4f * outScale).roundToInt())
        val oh = max(2, (src.height * 4f * outScale).roundToInt())
        if (SuperResolution.supported) {
            val cancel = SuperResolution.Cancel()
            val net = runCatching {
                SuperResolution.run(context, src, ow, oh, cancel) { progress(.05f + .95f * it) }
            }.getOrNull()
            if (net != null) return net
        }
        // Fallback: the strong fast filter, scaled to at most twice the source.
        val scale = min(2f, MAX_SIDE / max(src.width, src.height).toFloat()).coerceAtLeast(1f)
        val fw = max(2, (src.width * scale).roundToInt())
        val fh = max(2, (src.height * scale).roundToInt())
        progress(.2f)
        return EnhanceEngine.fast(src, fw, fh, level).also { progress(1f) }
    }
}
