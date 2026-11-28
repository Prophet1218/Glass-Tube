package com.example.glasstube

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View

/**
 * The app name drawn as glass letters: clear and bright at the top, fading into a half
 * transparent red at the bottom, with a light rim, a shine along the top and a soft red glow.
 */
class GlassTitleView(context: Context) : View(context) {

    var text: String = ""
        set(v) {
            field = v
            requestLayout()
            invalidate()
        }

    private val d = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shine = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private var night = Glass.isNight(context)

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null) // the blur glow needs it
    }

    fun setFont(typeface: Typeface, sizeSp: Float, spacing: Float) {
        val px = sizeSp * resources.displayMetrics.scaledDensity
        for (p in listOf(fill, rim, shine, glow)) {
            p.typeface = typeface
            p.textSize = px
            p.letterSpacing = spacing
        }
        night = Glass.isNight(context)
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val fm = fill.fontMetrics
        val pad = (6 * d).toInt()
        val w = fill.measureText(text).toInt() + pad * 2
        val h = (fm.descent - fm.ascent).toInt() + pad
        setMeasuredDimension(resolveSize(w, widthMeasureSpec), resolveSize(h, heightMeasureSpec))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        shaders()
    }

    private fun shaders() {
        val fm = fill.fontMetrics
        val base = baseline()
        val top = base + fm.ascent * 0.8f
        val bottom = base + fm.descent
        val clear = if (night) Color.argb(245, 255, 255, 255) else Color.argb(235, 40, 40, 48)
        // top: clear glass, bottom: half transparent red glass
        fill.shader = LinearGradient(0f, top, 0f, bottom,
            intArrayOf(clear, Color.argb(if (night) 215 else 230, 255, 120, 120), Color.argb(150, 235, 40, 52)),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        rim.strokeWidth = 1.1f * d
        rim.shader = LinearGradient(0f, top, 0f, bottom,
            intArrayOf(Color.argb(210, 255, 255, 255), Color.argb(70, 255, 220, 220), Color.argb(120, 255, 140, 140)),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        // the shine: a bright band on the upper part of the letters
        shine.shader = LinearGradient(0f, top, 0f, top + (bottom - top) * 0.42f,
            intArrayOf(Color.argb(170, 255, 255, 255), Color.argb(0, 255, 255, 255)), null, Shader.TileMode.CLAMP)
        glow.color = Color.argb(if (night) 120 else 80, 255, 40, 50)
        glow.maskFilter = BlurMaskFilter(9 * d, BlurMaskFilter.Blur.NORMAL)
    }

    private fun baseline(): Float {
        val fm = fill.fontMetrics
        return (height - (fm.descent - fm.ascent)) / 2f - fm.ascent
    }

    override fun onDraw(canvas: Canvas) {
        if (text.isEmpty()) return
        if (fill.shader == null) shaders()
        val x = 6 * d
        val y = baseline()
        canvas.drawText(text, x, y + 2 * d, glow)
        canvas.drawText(text, x, y, fill)
        canvas.drawText(text, x, y, shine)
        canvas.drawText(text, x, y, rim)
    }
}
