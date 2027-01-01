package com.utako.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.utako.app.R
import com.utako.app.data.AppFont

/** Albert Sans (variable). Bold for titles and section names, regular for reading. */
@OptIn(ExperimentalTextApi::class)
val Albert = FontFamily(
    (200..900 step 100).map { w ->
        Font(R.font.albertsans, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    }
)

/** Plus Jakarta Sans (variable), the font of Auvalys: the app's default. */
@OptIn(ExperimentalTextApi::class)
val Jakarta = FontFamily(
    (200..900 step 100).map { w ->
        Font(R.font.plus_jakarta_sans, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    }
)

private fun bold(size: Int, line: Int) =
    TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Bold, fontSize = size.sp, lineHeight = line.sp, letterSpacing = (-0.02f * size).sp)
private fun text(size: Int, line: Int, w: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = Jakarta, fontWeight = w, fontSize = size.sp, lineHeight = line.sp)

val MusicTypography = Typography(
    displayLarge = bold(57, 60), displayMedium = bold(44, 48), displaySmall = bold(34, 40),
    headlineLarge = bold(30, 34), headlineMedium = bold(28, 32), headlineSmall = bold(21, 26),
    titleLarge = text(20, 26), titleMedium = text(16, 22, FontWeight.SemiBold), titleSmall = text(15, 20, FontWeight.SemiBold),
    bodyLarge = text(16, 22), bodyMedium = text(14, 20), bodySmall = text(13, 18),
    labelLarge = text(15, 20, FontWeight.SemiBold), labelMedium = text(12, 16, FontWeight.Medium), labelSmall = text(11, 16, FontWeight.Medium),
)

internal val PaperTypography = MusicTypography.let { base ->
    fun TextStyle.title() = copy(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold)
    fun TextStyle.mono() = copy(fontFamily = FontFamily.Monospace)
    base.copy(
        displayLarge = base.displayLarge.title(), displayMedium = base.displayMedium.title(), displaySmall = base.displaySmall.title(),
        headlineLarge = base.headlineLarge.title(), headlineMedium = base.headlineMedium.title(), headlineSmall = base.headlineSmall.title(),
        titleLarge = base.titleLarge.title(), titleMedium = base.titleMedium.title(), titleSmall = base.titleSmall.title(),
        bodyLarge = base.bodyLarge.mono(), bodyMedium = base.bodyMedium.mono(), bodySmall = base.bodySmall.mono(),
        labelLarge = base.labelLarge.mono(), labelMedium = base.labelMedium.mono(), labelSmall = base.labelSmall.mono(),
    )
}

private val RoundedFont = FontFamily(Font(R.font.tiltneon))

/** DM Sans (variable), the neobrutalism.dev font: bold headings over medium text. */
@OptIn(ExperimentalTextApi::class)
val DmSans = FontFamily(
    (200..900 step 100).map { w ->
        Font(R.font.dmsans, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    }
)

internal val NeoTypography = MusicTypography.let { base ->
    fun TextStyle.heading() = copy(fontFamily = DmSans, fontWeight = FontWeight.Bold)
    fun TextStyle.body() = copy(fontFamily = DmSans, fontWeight = FontWeight.Medium)
    base.copy(
        displayLarge = base.displayLarge.heading(), displayMedium = base.displayMedium.heading(), displaySmall = base.displaySmall.heading(),
        headlineLarge = base.headlineLarge.heading(), headlineMedium = base.headlineMedium.heading(), headlineSmall = base.headlineSmall.heading(),
        titleLarge = base.titleLarge.heading(), titleMedium = base.titleMedium.heading(), titleSmall = base.titleSmall.heading(),
        bodyLarge = base.bodyLarge.body(), bodyMedium = base.bodyMedium.body(), bodySmall = base.bodySmall.body(),
        labelLarge = base.labelLarge.body(), labelMedium = base.labelMedium.body(), labelSmall = base.labelSmall.body(),
    )
}

internal fun appTypography(font: AppFont, weight: Int): Typography {
    val base = MusicTypography
    if (font == AppFont.DEFAULT && weight == 0) return base
    val family = when (font) {
        AppFont.DEFAULT -> Jakarta
        AppFont.ALBERT -> Albert
        AppFont.SYSTEM -> FontFamily.SansSerif
        AppFont.ROUNDED -> RoundedFont
    }
    fun TextStyle.adjust() = copy(
        fontFamily = family,
        fontWeight = if (font == AppFont.ROUNDED) FontWeight.Normal else FontWeight(((fontWeight ?: FontWeight.Normal).weight + weight).coerceIn(100, 900)),
    )
    return base.copy(
        displayLarge = base.displayLarge.adjust(), displayMedium = base.displayMedium.adjust(), displaySmall = base.displaySmall.adjust(),
        headlineLarge = base.headlineLarge.adjust(), headlineMedium = base.headlineMedium.adjust(), headlineSmall = base.headlineSmall.adjust(),
        titleLarge = base.titleLarge.adjust(), titleMedium = base.titleMedium.adjust(), titleSmall = base.titleSmall.adjust(),
        bodyLarge = base.bodyLarge.adjust(), bodyMedium = base.bodyMedium.adjust(), bodySmall = base.bodySmall.adjust(),
        labelLarge = base.labelLarge.adjust(), labelMedium = base.labelMedium.adjust(), labelSmall = base.labelSmall.adjust(),
    )
}
