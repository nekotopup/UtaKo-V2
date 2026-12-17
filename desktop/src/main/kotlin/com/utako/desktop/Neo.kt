package com.utako.desktop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button as MaterialButton
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonElevation
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.OutlinedButton as MaterialOutlinedButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

// Neo Brutalism after neobrutalism.dev/styling: flat page tinted from the accent picked in Colours,
// white cards, 2 dp ink borders, 4 dp hard offset shadows, 5 dp corners and DM Sans.
// MIT: licenses/neobrutalism-MIT.txt.
internal val NeoMain = Color(0xFF5294FF)
internal val NeoInk = Color(0xFF000000)
internal val NeoRadius = 5.dp
internal val NeoBorderWidth = 2.dp
internal val NeoShadowOffset = 4.dp

/** The page behind the cards: a pale shade of [accent] in the light theme, a deep one in the dark. */
internal fun neoPage(accent: Color, dark: Boolean): Color {
    val (h, s, _) = hsv(accent)
    return if (dark) Color.hsv(h, (s * .3f).coerceAtMost(.25f), .075f) else Color.hsv(h, (s * .16f).coerceAtMost(.18f), .996f)
}

/** The selected fill: the page's tint a step stronger. */
internal fun neoHigh(accent: Color, dark: Boolean): Color {
    val (h, s, _) = hsv(accent)
    return if (dark) Color.hsv(h, (s * .35f).coerceAtMost(.3f), .17f) else Color.hsv(h, (s * .28f).coerceAtMost(.3f), .98f)
}

/** White or near-black, whichever reads better on [c]. */
private fun neoOn(c: Color): Color {
    val l = c.luminance()
    return if (1.05f / (l + .05f) >= (l + .05f) / .05f) Color.White else Color(0xFF15181C)
}

/** Blue's shade for the current theme: Neo's default accent and the one that keeps its exact page. */
internal fun neoBlue(dark: Boolean) = if (dark) AccentChoice.BLUE.dark else AccentChoice.BLUE.light

/** White cards and ink borders; the page and the accent follow the colour picked in Colours. */
internal fun neoColors(dark: Boolean, accent: Color = NeoMain): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val primary = accent
    // Blue keeps neobrutalism.dev's exact page; other accents tint the page from their hue
    val blue = primary == NeoMain || primary == neoBlue(dark)
    val background = if (blue) Color(if (dark) 0xFF121212 else 0xFFDCEBFE) else neoPage(primary, dark)
    val surface = Color(if (dark) 0xFF1E1E1E else 0xFFFFFFFF)
    val high = if (blue) Color(if (dark) 0xFF2C2C2C else 0xFFC7DDFB) else neoHigh(primary, dark)
    val ink = Color(if (dark) 0xFFF5F5F5 else 0xFF000000)
    val muted = Color(if (dark) 0xFFC8C8C8 else 0xFF333333)
    val container = high
    val red = Color(if (dark) 0xFFFFB4AB else 0xFFB3261E)
    val green = Color(if (dark) 0xFF7FDBA8 else 0xFF0A6B43)
    return base.copy(
        primary = primary, onPrimary = neoOn(primary), primaryContainer = container, onPrimaryContainer = ink,
        secondary = red, onSecondary = neoOn(red), secondaryContainer = container, onSecondaryContainer = ink,
        tertiary = green, onTertiary = neoOn(green), tertiaryContainer = container, onTertiaryContainer = ink,
        background = background, onBackground = ink, surface = surface, onSurface = ink,
        surfaceVariant = high, onSurfaceVariant = muted, surfaceTint = Color.Transparent,
        surfaceDim = background, surfaceBright = surface, surfaceContainerLowest = background,
        surfaceContainerLow = surface, surfaceContainer = surface, surfaceContainerHigh = high, surfaceContainerHighest = high,
        outline = ink, outlineVariant = ink,
        inverseSurface = ink, inverseOnSurface = background,
        inversePrimary = primary,
        error = Color(if (dark) 0xFFFFB4AB else 0xFFB3261E), onError = if (dark) Color(0xFF690005) else Color.White,
        errorContainer = Color(if (dark) 0xFF93000A else 0xFFF8DDD5),
        onErrorContainer = if (dark) Color(0xFFFFDAD6) else Color(0xFF5D1710),
        scrim = ink,
    )
}

/** Thick ink border, flat fill and a hard shadow shifted 4 dp right and down. Nothing is clipped, so the shadow shows. */
internal fun Modifier.neoPanel(fill: Color = Palette.surface, shape: Shape = RoundedCornerShape(NeoRadius)): Modifier {
    val line = Palette.line
    return drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val stroke = NeoBorderWidth.toPx()
        val dx = NeoShadowOffset.toPx()
        val dy = NeoShadowOffset.toPx()
        onDrawWithContent {
            // shadow and fill sit behind the content; the border stays on top so a picture inside can't cover it
            translate(dx, dy) { drawOutline(outline, line) }
            drawOutline(outline, fill)
            drawContent()
            drawOutline(outline, line, style = Stroke(stroke))
        }
    }
}

/**
 * Material's Button and OutlinedButton, drawn as Neo Brutalism buttons (2 dp ink border, hard 4 dp shadow, 5 dp
 * corners) while the Neo theme is on, and exactly Material's own buttons otherwise.
 */
@Composable
fun Button(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape, colors: ButtonColors = ButtonDefaults.buttonColors(),
    elevation: ButtonElevation? = ButtonDefaults.buttonElevation(), border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding, interactionSource: androidx.compose.foundation.interaction.MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    if (!Palette.neoStyle) {
        MaterialButton(onClick, modifier, enabled, shape, colors, elevation, border, contentPadding, interactionSource, content)
        return
    }
    val neoShape = if (shape == CircleShape) RoundedCornerShape(NeoRadius) else shape
    val fill = if (enabled) colors.containerColor else colors.disabledContainerColor
    MaterialButton(
        onClick = onClick, modifier = modifier.neoPanel(fill, neoShape), enabled = enabled, shape = neoShape,
        colors = colors.copy(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent),
        elevation = null, border = null, contentPadding = contentPadding, interactionSource = interactionSource, content = content,
    )
}

@Composable
fun OutlinedButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    shape: Shape = ButtonDefaults.outlinedShape, colors: ButtonColors = ButtonDefaults.outlinedButtonColors(),
    elevation: ButtonElevation? = null, border: BorderStroke? = ButtonDefaults.outlinedButtonBorder(enabled),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding, interactionSource: androidx.compose.foundation.interaction.MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    if (!Palette.neoStyle) {
        MaterialOutlinedButton(onClick, modifier, enabled, shape, colors, elevation, border, contentPadding, interactionSource, content)
        return
    }
    val neoShape = if (shape == CircleShape) RoundedCornerShape(NeoRadius) else shape
    MaterialOutlinedButton(
        onClick = onClick, modifier = modifier.neoPanel(Palette.surface, neoShape), enabled = enabled, shape = neoShape,
        colors = colors.copy(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent),
        elevation = null, border = null, contentPadding = contentPadding, interactionSource = interactionSource, content = content,
    )
}
