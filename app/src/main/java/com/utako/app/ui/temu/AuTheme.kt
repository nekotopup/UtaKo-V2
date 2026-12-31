package com.utako.app.ui.temu

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.utako.app.R
import com.utako.app.ui.theme.isDark

/**
 * Small Auvalys 5.0 look shim for the Titik Temu screens: palette, type scale, corner shapes and pop-up sizes. Values
 * are mapped onto UtaKo's MaterialTheme so the screens follow the app's theme and accent, while keeping Auvalys'
 * layout metrics (row heights, 16 dp cards, pill buttons, 28 dp sheets, etc.).
 */
@Immutable
data class Palette(
    val background: Color = Color(0xFF0B0C0F),
    val surface: Color = Color(0xFF15171C),
    val surfaceHigh: Color = Color(0xFF1E2128),
    val line: Color = Color(0x1AFFFFFF),
    val text: Color = Color(0xFFF2F4F7),
    val muted: Color = Color(0xFFB4BAC6),
    val faint: Color = Color(0xFF8B92A0),
    val accent: Color = Color(0xFFF2F4F7),
    val accentSoft: Color = Color(0x1FF2F4F7),
    val onAccent: Color = Color(0xFF0B0C0F),
    val surfaceHigher: Color = Color(0xFF292D36),
    val scrim: Color = Color(0x8C000000),
    val error: Color = Color(0xFFFF8A80),
    val dark: Boolean = true,
    val tertiary: Color = Color(0xFF6AD1F2),
    val sheet: Color = Color(0xFF15171C),
    val sheetGroup: Color = Color(0xFF313337),
    val onError: Color = Color(0xFF0B0C0F),
    val errorContainer: Color = Color(0xFF281B1D),
)

@Immutable
data class AuType(
    val display: TextStyle = TextStyle(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
    val title: TextStyle = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
    val item: TextStyle = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    val body: TextStyle = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal),
    val small: TextStyle = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    val label: TextStyle = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold),
    val pageTitle: TextStyle = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
    val itemSmall: TextStyle = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    val caption: TextStyle = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
    val button: TextStyle = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    val chip: TextStyle = TextStyle(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
    val hero: TextStyle = TextStyle(fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp),
    val headline: TextStyle = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
)

@Immutable
data class LookState(val glass: Boolean = false, val iosMotion: Boolean = false)

val LocalPalette = staticCompositionLocalOf { Palette() }
val LocalType = staticCompositionLocalOf { AuType() }
val LocalLook = staticCompositionLocalOf { LookState() }

object Au {
    val colors: Palette @Composable get() = LocalPalette.current
    val type: AuType @Composable get() = LocalType.current
    val look: LookState @Composable get() = LocalLook.current
}

@OptIn(ExperimentalTextApi::class)
private val Jakarta: FontFamily = FontFamily(
    (100..900 step 100).map { w ->
        Font(R.font.plus_jakarta_sans, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    },
)

private val JakartaType: AuType = AuType().let { t ->
    fun TextStyle.j() = copy(fontFamily = Jakarta)
    AuType(
        display = t.display.j(), title = t.title.j(), item = t.item.j(), body = t.body.j(), small = t.small.j(),
        label = t.label.j(), pageTitle = t.pageTitle.j(), itemSmall = t.itemSmall.j(), caption = t.caption.j(),
        button = t.button.j(), chip = t.chip.j(), hero = t.hero.j(), headline = t.headline.j(),
    )
}

/** Wraps Titik Temu screens: Auvalys metrics in UtaKo's MaterialTheme colours and accent. */
@Composable
fun ProvideAu(content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDark()
    val palette = Palette(
        background = scheme.background,
        surface = scheme.surface,
        surfaceHigh = scheme.surfaceContainerHigh,
        surfaceHigher = scheme.surfaceContainerHighest,
        line = scheme.outlineVariant,
        text = scheme.onBackground,
        muted = scheme.onSurfaceVariant,
        faint = scheme.onSurfaceVariant.copy(alpha = 0.72f),
        accent = scheme.primary,
        accentSoft = scheme.primary.copy(alpha = 0.14f),
        onAccent = scheme.onPrimary,
        scrim = Color.Black.copy(alpha = 0.45f),
        error = scheme.error,
        dark = dark,
        tertiary = scheme.tertiary,
        sheet = scheme.surface,
        sheetGroup = scheme.surfaceContainerHigh,
        onError = scheme.onError,
        errorContainer = scheme.errorContainer,
    )
    CompositionLocalProvider(LocalPalette provides palette, LocalType provides JakartaType, LocalLook provides LookState()) {
        content()
    }
}

object AuShape {
    fun rounded(radius: Dp): Shape = RoundedCornerShape(radius)
    fun top(radius: Dp): Shape = RoundedCornerShape(topStart = radius, topEnd = radius)
    val Card: Shape = RoundedCornerShape(16.dp)
    val Sheet: Shape = top(38.dp)
    val Dialog: Shape = RoundedCornerShape(14.dp)
    val Pill: Shape = RoundedCornerShape(50)
    val Cover: Shape = RoundedCornerShape(8.dp)
}

/** Sizes and colours of the iOS-style pop-ups (Auvalys IosPop subset). */
object IosPop {
    val AlertWidth = 270.dp
    val AlertBodyWidth = 320.dp
    val AlertRadius = 14.dp
    val AlertButton = 44.dp
    val MenuWidth = 250.dp
    val MenuRadius = 13.dp
    val MenuRow = 44.dp
    val SheetRadius = 38.dp
    val ActionRow = 57.dp
    val SectionGap = 8.dp

    fun solid(dark: Boolean): Color = if (dark) Color(0xFF29292B) else Color(0xFFF0F0F2)
    fun raised(dark: Boolean): Color = if (dark) Color(0xFF2C2C2E) else Color(0xFFFFFFFF)
    fun hairline(dark: Boolean): Color = if (dark) Color(0x80545458) else Color(0x4D3C3C43)
    fun pressed(dark: Boolean): Color = if (dark) Color(0x24FFFFFF) else Color(0x17000000)
    fun red(dark: Boolean): Color = if (dark) Color(0xFFFF453A) else Color(0xFFFF3B30)
    fun grabber(dark: Boolean): Color = if (dark) Color(0x5CEBEBF5) else Color(0x4D3C3C43)
    fun dim(dark: Boolean): Float = if (dark) 0.48f else 0.30f
}

object Ts {
    val display: TextStyle @Composable get() = Au.type.hero
    val pageTitle: TextStyle @Composable get() = Au.type.headline
    val headline: TextStyle @Composable get() = Au.type.pageTitle
    val section: TextStyle @Composable get() = Au.type.title
    val rowTitle: TextStyle @Composable get() = Au.type.item
    val rowTitleSmall: TextStyle @Composable get() = Au.type.itemSmall
    val body: TextStyle @Composable get() = Au.type.body
    val secondary: TextStyle @Composable get() = Au.type.small
    val caption: TextStyle @Composable get() = Au.type.caption
    val button: TextStyle @Composable get() = Au.type.button
    val chip: TextStyle @Composable get() = Au.type.chip
    val navLabel: TextStyle @Composable get() = Au.type.label
    val largeTitle: TextStyle @Composable get() = Au.type.display
}
