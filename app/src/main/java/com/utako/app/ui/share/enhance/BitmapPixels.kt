package com.utako.app.ui.share.enhance

import android.graphics.Bitmap

/** A Bitmap (opaque ARGB_8888) as [Pixels]. */
internal class BitmapPixels(private val bitmap: Bitmap) : Pixels {
    override val width: Int get() = bitmap.width
    override val height: Int get() = bitmap.height

    override fun read(dst: IntArray, x: Int, y: Int, w: Int, h: Int) = bitmap.getPixels(dst, 0, w, x, y, w, h)

    override fun write(src: IntArray, x: Int, y: Int, w: Int, h: Int) = bitmap.setPixels(src, 0, w, x, y, w, h)
}

/** Enhances [src] with the fast filter, using OpenGL when possible and the CPU filter otherwise. */
internal object EnhanceEngine {
    fun fast(src: Bitmap, outW: Int, outH: Int, level: EnhanceLevel): Bitmap? {
        val p = FilterParams.of(level) ?: return null
        return EnhanceGl.enhance(src, outW, outH, p).bitmap
    }

    fun enhanceFastOnly(src: Bitmap, level: EnhanceLevel): Bitmap {
        val p = FilterParams.of(level)
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        if (p != null) EnhanceFilter(p).run(BitmapPixels(src), BitmapPixels(out))
        return out
    }
}
