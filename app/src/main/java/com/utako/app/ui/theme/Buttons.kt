package com.utako.app.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button as MaterialButton
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonElevation
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton as MaterialOutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape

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
    if (!LocalNeoStyle.current) {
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
    if (!LocalNeoStyle.current) {
        MaterialOutlinedButton(onClick, modifier, enabled, shape, colors, elevation, border, contentPadding, interactionSource, content)
        return
    }
    val neoShape = if (shape == CircleShape) RoundedCornerShape(NeoRadius) else shape
    MaterialOutlinedButton(
        onClick = onClick, modifier = modifier.neoPanel(MaterialTheme.colorScheme.surface, neoShape), enabled = enabled, shape = neoShape,
        colors = colors.copy(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent),
        elevation = null, border = null, contentPadding = contentPadding, interactionSource = interactionSource, content = content,
    )
}
