package com.example.glasstube.ui.glass

import android.graphics.RenderEffect
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.viewinterop.AndroidView
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawPlainBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.effect
import kotlin.math.abs

/**
 * Bridges the View-based screens to Kyant's glass: the [content] view (everything the glass
 * shows through) is moved into a ComposeView and captured as the backdrop; the glass pieces are
 * drawn on top of it at rectangles the activity measures from its views each frame. The views'
 * own skins (icons, labels) stay above, as before.
 *
 * Slot rectangles are in pixels, relative to [content].
 */
class GlassHost(root: FrameLayout, private val content: View, private val night: Boolean, bg: Int) {

    data class Slot(
        val l: Float, val t: Float, val r: Float, val b: Float,
        val radius: Float, val alpha: Float, val kind: GlassKind, val progress: Float
    )

    data class Top(val height: Float, val extent: Float, val blur: Float, val tint: Int)

    private val slots = Array<MutableState<Slot?>>(SLOTS) { mutableStateOf(null) }
    private val pending = arrayOfNulls<Slot>(SLOTS)
    private val top = mutableStateOf<Top?>(null)
    private var pendingTop: Top? = null
    private val tick = mutableIntStateOf(0)
    private var lastDisp = false
    private var lastRefr = 1f
    private var slot0Lens = 0f

    /** Global switches read by every glass piece. */
    var dispersion = false
    var refraction = 1f

    /** The view that now stands in [root] where [content] used to be. */
    val hostView: View

    init {
        val index = root.indexOfChild(content)
        val lp = content.layoutParams
        root.removeView(content)
        content.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        val cv = ComposeView(root.context)
        cv.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        val bgColor = Color(bg)
        cv.setContent { Host(bgColor) }
        root.addView(cv, index, lp)
        hostView = cv
    }

    // ------------------------------------------------------------------ API used by the activity

    fun setSlot0Lens(amount: Float) {
        slot0Lens = amount
    }

    /**
     * [lens] > 0: a pressed capsule (magnifying drop, strength = lens); < 0: an icon button with
     * refraction only at the rim (strength = -lens); 0: an ordinary glass surface.
     */
    fun setSlot(
        index: Int, l: Float, t: Float, r: Float, b: Float, radius: Float, blurPx: Float,
        strength: Float = 1f, lens: Float = 0f
    ) {
        if (r - l < 1f || b - t < 1f || strength < 0.01f) {
            pending[index] = null
            return
        }
        val kind = when {
            lens > 0f -> GlassKind.Drop
            lens < 0f -> GlassKind.Icon
            else -> GlassKind.Surface
        }
        val progress = when (kind) {
            GlassKind.Drop -> lens
            GlassKind.Icon -> -lens
            GlassKind.Surface -> 1f
        }
        pending[index] = Slot(l, t, r, b, radius, strength, kind, progress)
    }

    fun clearSlot(index: Int) {
        pending[index] = null
    }

    /** The soft blur under the status bar: full strength down to [height], fading over [extent]. */
    @Suppress("UNUSED_PARAMETER")
    fun setTop(
        height: Float, extent: Float, blurPx: Float, tint: Int, contentTopPx: Float, flow: Boolean,
        hardEdge: Boolean = false
    ) {
        pendingTop = if (height <= 0f || blurPx <= 0f) null else Top(height, extent, blurPx, tint)
    }

    /** Pushes the pending state to the glass; only changed pieces redraw. */
    fun apply() {
        for (i in 0 until SLOTS) {
            val n = pending[i]
            val o = slots[i].value
            if (!same(o, n)) slots[i].value = n
        }
        val t = pendingTop
        if (top.value != t) top.value = t
        if (lastDisp != dispersion || lastRefr != refraction) {
            lastDisp = dispersion
            lastRefr = refraction
            tick.intValue++
        }
    }

    private fun same(a: Slot?, b: Slot?): Boolean {
        if (a === b) return true
        if (a == null || b == null) return false
        return a.kind == b.kind &&
            abs(a.l - b.l) < 0.25f && abs(a.t - b.t) < 0.25f && abs(a.r - b.r) < 0.25f && abs(a.b - b.b) < 0.25f &&
            abs(a.radius - b.radius) < 0.25f && abs(a.alpha - b.alpha) < 0.004f && abs(a.progress - b.progress) < 0.004f
    }

    // ------------------------------------------------------------------ compose side

    @Composable
    private fun Host(bg: Color) {
        val backdrop = rememberLayerBackdrop()
        Box(Modifier.fillMaxSize()) {
            AndroidView(
                factory = { content },
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(backdrop)
                    // an opaque floor inside the captured layer, so the glass never shows holes
                    .background(bg)
            )
            TopBand(backdrop)
            // surfaces first, the pressed capsules (slots 0 and 1) on top of their bars
            for (i in DRAW_ORDER) SlotGlass(backdrop, slots[i])
        }
    }

    @Composable
    private fun SlotGlass(backdrop: Backdrop, state: MutableState<Slot?>) {
        val shown by remember(state) { derivedStateOf { state.value != null } }
        val kind by remember(state) { derivedStateOf { state.value?.kind } }
        if (!shown) return
        val k = kind ?: return
        Box(
            Modifier
                .layout { measurable, _ ->
                    val s = state.value
                    val w = if (s == null) 0 else (s.r - s.l).toInt().coerceAtLeast(1)
                    val h = if (s == null) 0 else (s.b - s.t).toInt().coerceAtLeast(1)
                    val p = measurable.measure(Constraints.fixed(w, h))
                    layout(w, h) {
                        p.place(IntOffset(s?.l?.toInt() ?: 0, s?.t?.toInt() ?: 0))
                    }
                }
                .glassSurface(
                    backdrop = backdrop,
                    shape = { RoundedCornerShape(state.value?.radius ?: 0f) },
                    night = night,
                    kind = k,
                    opacity = { state.value?.alpha ?: 0f },
                    progress = { state.value?.progress ?: 0f },
                    refraction = { tick.intValue; refraction },
                    dispersion = { tick.intValue; dispersion }
                )
        )
    }

    @Composable
    private fun TopBand(backdrop: Backdrop) {
        val shown by remember { derivedStateOf { top.value != null } }
        if (!shown || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        Box(
            Modifier
                .layout { measurable, constraints ->
                    val t = top.value
                    val h = if (t == null) 0 else (t.height + t.extent).toInt().coerceAtLeast(1)
                    val w = constraints.maxWidth
                    val p = measurable.measure(Constraints.fixed(w, h))
                    layout(w, h) { p.place(0, 0) }
                }
                .drawPlainBackdrop(
                    backdrop = backdrop,
                    shape = { RectangleShape },
                    effects = {
                        val t = top.value ?: return@drawPlainBackdrop
                        blur(t.blur)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            val shader = obtainRuntimeShader("LucentTopMask", TOP_MASK).apply {
                                setFloatUniform("size", size.width, size.height)
                                setFloatUniform("solid", t.height)
                                setColorUniform("tint", t.tint)
                            }
                            effect(RenderEffect.createRuntimeShaderEffect(shader, "content"))
                        }
                    }
                )
        )
    }

    companion object {
        const val SLOTS = 8
        private val DRAW_ORDER = intArrayOf(2, 3, 4, 5, 6, 7, 0, 1)

        // full blur down to [solid], then the blur and the tint fade out to the bottom edge
        private const val TOP_MASK = """
uniform shader content;
uniform float2 size;
uniform float solid;
layout(color) uniform half4 tint;

half4 main(float2 coord) {
    float a = 1.0 - smoothstep(solid, size.y, coord.y);
    half4 c = content.eval(coord);
    half4 tinted = mix(c, half4(tint.rgb, 1.0) * c.a, tint.a);
    return tinted * a;
}"""
    }
}
