package com.utako.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

internal const val LIQUID_TINT_ALPHA = .90f
internal val LiquidSheen = Color.White.copy(alpha = .04f)
internal fun liquidTint(dark: Boolean): Color =
    Color(if (dark) 0xFF0C0D10 else 0xFFF4F5F7).copy(alpha = LIQUID_TINT_ALPHA)

/** ponytail: static glass on cards/top bar avoids transition flashes; add blur only after profiling. */
fun Modifier.liquidSurface(fallback: Color, shape: Shape = RectangleShape, border: Color? = null): Modifier =
    if (!Palette.liquidGlass) background(fallback).then(if (border == null) Modifier else Modifier.border(1.dp, border, shape))
    else background(liquidTint(Palette.dark)).liquidSheen(shape)

/** Filled primary/accent buttons keep their semantic colour; the sheen does not cover content. */
internal fun Modifier.liquidSheen(shape: Shape): Modifier = if (!Palette.liquidGlass) this else
    background(LiquidSheen).border(1.dp, Brush.linearGradient(listOf(
        Color.White.copy(alpha = if (Palette.dark) .22f else .65f),
        Palette.ink.copy(alpha = .06f),
        Palette.ink.copy(alpha = .14f),
    )), shape)
