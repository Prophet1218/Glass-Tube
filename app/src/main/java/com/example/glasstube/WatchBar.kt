package com.example.glasstube

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout

/** The red "already watched" bar along the bottom of a thumbnail (like YouTube). */
class WatchBar(context: Context, private val radius: Float) : View(context) {
    private val d = resources.displayMetrics.density
    var fraction = 0f
        set(v) {
            if (field == v) return
            field = v
            invalidate()
        }
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(110, 255, 255, 255) }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF0033.toInt() }
    private val clip = Path()
    private val rect = RectF()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        if (fraction <= 0f) return
        val w = width.toFloat()
        val h = height.toFloat()
        // follows the thumbnail's rounded corners
        clip.reset()
        rect.set(0f, 0f, w, h)
        clip.addRoundRect(rect, radius, radius, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clip)
        val bh = 3.5f * d
        canvas.drawRect(0f, h - bh, w, h, track)
        canvas.drawRect(0f, h - bh, w * fraction, h, fill)
        canvas.restore()
    }

    companion object {
        /** Shows the bar on [box] (the thumbnail's frame) for [video]. */
        fun bind(box: ViewGroup, video: Video, radiusDp: Float) {
            val f = Store.watched(box.context, video.id, video.durationSec)
            var bar = box.findViewWithTag<WatchBar>(TAG)
            if (bar == null) {
                if (f <= 0f) return
                bar = WatchBar(box.context, radiusDp * box.resources.displayMetrics.density)
                bar.tag = TAG
                box.addView(bar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            }
            bar.fraction = f
            bar.visibility = if (f > 0f) VISIBLE else GONE
        }

        private const val TAG = "watchBar"
    }
}
