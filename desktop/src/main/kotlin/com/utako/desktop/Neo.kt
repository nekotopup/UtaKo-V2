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
import androidx.compose.ui.unit.dp

// Neo Brutalism after neobrutalism.dev/styling: flat blue page, white cards, 2 dp black borders,
// 4 dp hard offset shadows, 5 dp corners and DM Sans. MIT: licenses/neobrutalism-MIT.txt.
internal val NeoMain = Color(0xFF5294FF)
internal val NeoInk = Color(0xFF000000)
internal val NeoRadius = 5.dp
internal val NeoBorderWidth = 2.dp
internal val NeoShadowOffset = 4.dp

internal fun neoColors(dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val background = Color(if (dark) 0xFF121212 else 0xFFDCEBFE)
    val surface = Color(if (dark) 0xFF1E1E1E else 0xFFFFFFFF)
    val high = Color(if (dark) 0xFF2C2C2C else 0xFFC7DDFB)
    val ink = Color(if (dark) 0xFFF5F5F5 else 0xFF000000)
    val muted = Color(if (dark) 0xFFC8C8C8 else 0xFF333333)
    val primary = Color(if (dark) 0xFF8AB4FF else 0xFF1D4ED8)
    val container = Color(if (dark) 0xFF2A3B5C else 0xFFC7DDFB)
    val red = Color(if (dark) 0xFFFFB4AB else 0xFFB3261E)
    val green = Color(if (dark) 0xFF7FDBA8 else 0xFF0A6B43)
    return base.copy(
        primary = primary, onPrimary = if (dark) Color(0xFF0A0A0A) else Color.White,
        primaryContainer = container, onPrimaryContainer = ink,
        secondary = red, onSecondary = if (dark) Color(0xFF3B0905) else Color.White,
        secondaryContainer = container, onSecondaryContainer = ink,
        tertiary = green, onTertiary = if (dark) Color(0xFF00210F) else Color.White,
        tertiaryContainer = container, onTertiaryContainer = ink,
        background = background, onBackground = ink, surface = surface, onSurface = ink,
        surfaceVariant = high, onSurfaceVariant = muted, surfaceTint = Color.Transparent,
        surfaceDim = background, surfaceBright = surface, surfaceContainerLowest = background,
        surfaceContainerLow = surface, surfaceContainer = surface, surfaceContainerHigh = high, surfaceContainerHighest = high,
        outline = ink, outlineVariant = ink,
        inverseSurface = ink, inverseOnSurface = background,
        inversePrimary = Color(if (dark) 0xFF1D4ED8 else 0xFF8AB4FF),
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
