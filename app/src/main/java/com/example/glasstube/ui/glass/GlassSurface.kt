package com.example.glasstube.ui.glass

import android.os.Build
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow

/** What a piece of glass is used for; the look of each comes from [GlassTokens]. */
enum class GlassKind {
    /** Bars, panels, the mini player: blur + refraction + tint. */
    Surface,

    /** Round icon buttons: only a thin bend at the rim, the icon stays crisp. */
    Icon,

    /** A pressed capsule: a clear, magnifying drop of glass (strength = progress). */
    Drop
}

/**
 * Generic liquid glass container on Kyant's Backdrop library. Handles the fallbacks itself:
 * below Android 13 there is no refraction, below Android 12 a plain semi-transparent plate.
 *
 * Everything is read through lambdas, so a moving or fading surface only redraws, it doesn't
 * recompose.
 */
fun Modifier.glassSurface(
    backdrop: Backdrop,
    shape: () -> Shape,
    night: Boolean,
    kind: GlassKind = GlassKind.Surface,
    opacity: () -> Float = { 1f },
    progress: () -> Float = { 1f },
    refraction: () -> Float = { 1f },
    dispersion: () -> Boolean = { false }
): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        val plate = GlassTokens.fallbackTint(night)
        return this.drawBehind {
            drawOutline(shape().createOutline(size, layoutDirection, this), plate, alpha = opacity().coerceIn(0f, 1f))
        }
    }
    val tint = GlassTokens.surfaceTint(night)
    return this.drawBackdrop(
        backdrop = backdrop,
        shape = shape,
        effects = {
            val p = progress().coerceIn(0f, 1f)
            val r = refraction().coerceAtLeast(0f)
            val maxH = size.minDimension / 2f
            when (kind) {
                GlassKind.Surface -> {
                    vibrancy()
                    blur(GlassTokens.blur.toPx())
                    lens(
                        GlassTokens.refractionHeight.toPx().coerceAtMost(maxH),
                        GlassTokens.refractionAmount.toPx() * r,
                        chromaticAberration = dispersion()
                    )
                }

                GlassKind.Icon -> {
                    vibrancy()
                    blur(GlassTokens.buttonBlur.toPx())
                    lens(
                        GlassTokens.iconRefractionHeight.toPx().coerceAtMost(maxH),
                        GlassTokens.iconRefractionAmount.toPx() * r * p,
                        chromaticAberration = dispersion()
                    )
                }

                GlassKind.Drop -> {
                    // fading out the frost comes back, so there is never a bare, unblurred moment
                    blur(GlassTokens.buttonBlur.toPx() * (1f - p))
                    lens(
                        GlassTokens.pressRefractionHeight.toPx().coerceAtMost(maxH) * p,
                        GlassTokens.pressRefractionAmount.toPx() * p * r,
                        depthEffect = true,
                        chromaticAberration = dispersion()
                    )
                }
            }
        },
        highlight = {
            val a = if (kind == GlassKind.Drop) progress().coerceIn(0f, 1f) else 1f
            Highlight.Default.copy(alpha = GlassTokens.highlightAlpha * a)
        },
        shadow = {
            val a = if (kind == GlassKind.Drop) progress().coerceIn(0f, 1f) else 1f
            Shadow(
                radius = GlassTokens.shadowRadius,
                color = Color.Black.copy(alpha = GlassTokens.shadowAlpha),
                alpha = a
            )
        },
        layerBlock = { alpha = opacity().coerceIn(0f, 1f) },
        onDrawSurface = {
            if (kind == GlassKind.Drop) {
                val p = progress().coerceIn(0f, 1f)
                drawRect(tint, alpha = 1f - p)
                drawRect(Color.Black.copy(alpha = 0.03f * p))
            } else {
                drawRect(tint)
            }
        }
    )
}
