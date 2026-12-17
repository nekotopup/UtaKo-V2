package com.utako.app.ui.theme

import android.os.Build
import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.liquidglass.BlurMethod
import com.example.liquidglass.GlassMaterial
import com.example.liquidglass.LiquidGlassView
import com.utako.app.data.EffectLevel

object GlassTint {
    val dark = darkColors.background.copy(alpha = 0.84f)
    val light = lightColors.background.copy(alpha = 0.86f)
    // Minimum tint strengths preserving secondary text contrast over bright artwork.
    const val LIQUID_ALPHA = 0.86f
    const val NAV_ALPHA = 0.87f
    const val INNER_ALPHA = 0.55f
    const val SHEEN_ALPHA = 0.04f
    const val BACKDROP_GLOW = 0.35f
}

fun contrastRatio(fg: Color, bg: Color): Double {
    val a = fg.luminance().toDouble() + 0.05
    val b = bg.luminance().toDouble() + 0.05
    return maxOf(a, b) / minOf(a, b)
}

internal fun themeGlowAlpha(level: EffectLevel, dark: Boolean) = when (level) {
    EffectLevel.OFF -> 0f
    EffectLevel.SOFT -> if (dark) .30f else .40f
    EffectLevel.STRONG -> if (dark) .48f else .60f
}

/** How far the cover's colour reaches; the same steps the desktop window uses. */
fun themeGlowStrength(level: EffectLevel) = when (level) {
    EffectLevel.OFF -> 0f
    EffectLevel.SOFT -> 1f
    EffectLevel.STRONG -> 1.5f
}

/** The page under everything, leant towards [tint] (the cover's colour) as on desktop. */
fun themeBase(background: Color, tint: Color, level: EffectLevel, dark: Boolean): Color {
    val strength = themeGlowStrength(level)
    return if (strength == 0f) background
    else androidx.compose.ui.graphics.lerp(background, tint, (if (dark) .12f else .10f) * strength)
}

/** The glow's opacity in the corner: desktop's (dark ? .42 : .22) × strength. */
fun themeGlowAmount(level: EffectLevel, dark: Boolean) = themeGlowStrength(level) * (if (dark) .42f else .22f)

@Composable
fun LiquidGlassBackdrop(glow: EffectLevel, modifier: Modifier = Modifier, shade: Color? = null) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDark()
    val tint = shade ?: scheme.primary
    val base = androidx.compose.animation.animateColorAsState(themeBase(scheme.background, tint, glow, dark), androidx.compose.animation.core.tween(600), label = "shading base")
    Box(modifier.fillMaxSize().background(base.value).drawBehind {
        val amount = themeGlowAmount(glow, dark)
        if (amount > 0f) drawRect(Brush.radialGradient(
            listOf(tint.copy(alpha = amount), Color.Transparent),
            center = androidx.compose.ui.geometry.Offset(size.width * .85f, 0f), radius = size.width * .9f,
        ))
    })
}

private val LocalGlassSource = staticCompositionLocalOf<android.view.View?> { null }

/** Capture a separate background-only composition, never a root containing glass or controls. */
@Composable
internal fun GlassBackdrop(
    modifier: Modifier = Modifier,
    background: @Composable () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val composition = rememberCompositionContext()
    val latestBackground by rememberUpdatedState(background)
    var source by remember { mutableStateOf<android.view.View?>(null) }
    Box(modifier) {
        AndroidView(
            factory = { context ->
                androidx.compose.ui.platform.ComposeView(context).apply {
                    setParentCompositionContext(composition)
                    setViewCompositionStrategy(androidx.compose.ui.platform.ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                    importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    setContent { latestBackground() }
                    source = this
                }
            },
            modifier = Modifier.matchParentSize(),
        )
        CompositionLocalProvider(LocalGlassSource provides source) { content() }
    }
}

private class ComposeGlassView(context: android.content.Context) : LiquidGlassView(context) {
    var updateShape: () -> Unit = {}
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateShape()
    }
    override fun onTouchEvent(event: MotionEvent): Boolean = false
}

/** Background-only native renderer; all input and accessible content stay in Compose. */
@Composable
fun GlassSurface(
    shape: Shape,
    modifier: Modifier = Modifier,
    alpha: Float = GlassTint.LIQUID_ALPHA,
    content: @Composable BoxScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val host = LocalGlassSource.current
    if (LocalSakugaStyle.current) {
        Box(modifier.sakugaPanel(shape = shape), content = content)
        return
    }
    if (LocalNeoStyle.current) {
        Box(modifier.neoPanel(shape = shape), content = content)
        return
    }
    if (!LocalLiquidGlass.current || host == null) {
        // ponytail: standalone surfaces without an isolated source use tint; wrap their background in GlassBackdrop to blur.
        Box(modifier.clip(shape).background(scheme.surface), content = content)
        return
    }
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val blur = LocalGlassBlur.current
    val lens = LocalGlassLens.current
    Box(modifier.clip(shape)) {
        AndroidView(
            factory = { context ->
                ComposeGlassView(context).apply {
                    enableDynamicBackground = true
                    collectFrameStats = false
                    enableSensorHighlight = false
                    enableShadow = false
                    enablePressEffect = false
                    isClickable = false
                    isFocusable = false
                    importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
            },
            update = { view ->
                view.backdropSource = host
                view.updateShape = {
                    val outline = shape.createOutline(
                        androidx.compose.ui.geometry.Size(view.width.toFloat(), view.height.toFloat()), direction, density,
                    )
                    // Null primary shape follows future layout sizes; an explicit zero rect never does.
                    view.setPrimaryShape(null)
                    if (outline is Outline.Rounded) {
                        val r = outline.roundRect
                        view.setCornerRadii(r.topLeftCornerRadius.x, r.topRightCornerRadius.x,
                            r.bottomRightCornerRadius.x, r.bottomLeftCornerRadius.x)
                    } else view.setCornerRadii(0f, 0f, 0f, 0f)
                }
                view.updateShape()
                view.material = GlassMaterial.REGULAR
                view.useShaderPipeline = lens && Build.VERSION.SDK_INT >= 33
                view.enableEdgeHighlight = lens
                view.enableChromaticAberration = lens
                view.enableChromaticDispersion = lens
                view.aberrationIntensity = if (lens) 2f else 0f
                view.blurMethod = BlurMethod.SMART
                view.enableBackdropBlur = blur != EffectLevel.OFF
                view.blurAmount = when (blur) {
                    EffectLevel.OFF -> 0f
                    EffectLevel.SOFT -> .06f
                    EffectLevel.STRONG -> .14f
                }
                view.downsampleScale = 2
                view.highQualityBlur = false
                view.refractionHeight = if (lens) 12f else 0f
                view.bevelWidth = if (lens) 18f else 0f
                view.dispersionStrength = if (lens) .06f else 0f
                view.setGlassTint(scheme.background.toArgb(), alpha.coerceIn(0f, 1f))
                view.invalidate()
            },
            modifier = Modifier.matchParentSize(),
        )
        // Content measures the surface and retains BoxScope alignment (mini-player progress).
        content()
    }
}

/** Tinted non-liquid mini-player fallback. Native glass uses GlassSurface, never a no-op modifier. */
@Composable
fun Modifier.glass(shape: Shape): Modifier {
    if (LocalSakugaStyle.current) return sakugaPanel(shape = shape)
    if (LocalNeoStyle.current) return neoPanel(shape = shape)
    val dark = isDark()
    val tint = if (dark) GlassTint.dark else GlassTint.light
    return clip(shape).background(tint).border(1.dp,
        (if (dark) Color.White else Color.Black).copy(alpha = if (dark) .14f else .08f), shape)
}

@Composable
fun Modifier.innerGlass(shape: Shape, fill: Color, alpha: Float = GlassTint.INNER_ALPHA): Modifier =
    if (!LocalLiquidGlass.current) clip(shape).background(fill)
    else clip(shape).background(fill.copy(alpha = fill.alpha * alpha)).border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = .12f), shape)

/** A card face: flat fill in the normal theme, thick-bordered with a hard shadow in Neo Brutalism. */
@Composable
fun Modifier.neoCard(shape: Shape = MaterialTheme.shapes.medium, fill: Color = MaterialTheme.colorScheme.surface): Modifier =
    if (LocalNeoStyle.current) neoPanel(fill, shape) else clip(shape).background(fill)
