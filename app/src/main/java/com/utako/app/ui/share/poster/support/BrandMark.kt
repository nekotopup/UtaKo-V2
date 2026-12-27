package com.utako.app.ui.share.poster.support

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface

/** The Utako mark used on every poster and share picture. */
object BrandMark {
    private const val WORD = "Utako"

    /** The mark: three rounded sound bars in [color], [size] px wide. */
    fun bars(c: Canvas, left: Float, top: Float, size: Float, color: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        val barW = size * 0.2f
        val gap = size * 0.14f
        val heights = floatArrayOf(0.55f, 1f, 0.7f)
        for (i in 0 until 3) {
            val bh = size * heights[i]
            val x = left + i * (barW + gap)
            val r = barW / 2f
            c.drawRoundRect(RectF(x, top + size - bh, x + barW, top + size), r, r, p)
        }
    }

    /** The poster mark: bottom centre, 92 px above the bottom edge, bars and "Utako" in white with a soft shadow. */
    fun posterMark(c: Canvas, posterW: Int, posterH: Int, extraBold: Typeface) {
        val icon = 58f
        val gap = 16f
        val text =
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                typeface = extraBold
                textSize = 44f
                color = Gfx.withAlpha(0xFFF2F4F7.toInt(), 0.97f)
                setShadowLayer(10f, 0f, 3f, Gfx.withAlpha(Color.BLACK, 0.55f))
            }
        val tw = text.measureText(WORD)
        val total = icon + gap + tw
        val left = (posterW - total) / 2f
        val bottom = posterH - 92f
        val top = bottom - icon
        c.drawRoundRect(
            RectF(left - 6f, top + 3f, left + icon + 6f, bottom + 3f), 18f, 18f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Gfx.withAlpha(Color.BLACK, 0.35f)
                maskFilter = android.graphics.BlurMaskFilter(8f, android.graphics.BlurMaskFilter.Blur.NORMAL)
            },
        )
        bars(c, left, top, icon, Gfx.withAlpha(0xFFF2F4F7.toInt(), 0.97f))
        val fm = text.fontMetrics
        val baseline = top + icon / 2f - (fm.ascent + fm.descent) / 2f
        c.drawText(WORD, left + icon + gap, baseline, text)
    }

    /** A footer for share pictures: the mark and the name, centred on [cx] with its middle at [cy]. */
    fun footer(c: Canvas, cx: Float, cy: Float, tileSize: Float, textSize: Float, bold: Typeface, color: Int = 0xFFF2F4F7.toInt()) {
        val text = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = bold; this.textSize = textSize; this.color = color }
        val gap = tileSize * 0.28f
        val tw = text.measureText(WORD)
        val left = cx - (tileSize + gap + tw) / 2f
        bars(c, left, cy - tileSize / 2f, tileSize, color)
        val fm = text.fontMetrics
        c.drawText(WORD, left + tileSize + gap, cy - (fm.ascent + fm.descent) / 2f, text)
    }
}
