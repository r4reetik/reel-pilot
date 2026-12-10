package com.r4reetik.reelpilot.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.View

/**
 * Dev-only debug overlay: fills the whole screen (transparent) and draws a single
 * translucent box at given absolute-screen [bounds], to visualize which media node
 * the app currently considers the cursor/anchor. Plain View — never Compose in the
 * overlay window. Hosted in a separate NOT_TOUCHABLE overlay window so it never
 * affects the button/pill window or intercepts touches.
 */
class DebugBoxView(context: Context) : View(context) {

    private var box: Rect? = null

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x3300E5FF // ~20% cyan
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF00E5FF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }

    /** Set the box in absolute screen coordinates, or null to clear. */
    fun setBox(rect: Rect?) {
        if (rect == box) return // unchanged (called on every poll): skip the redraw
        box = rect?.let { Rect(it) }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val b = box ?: return
        canvas.drawRect(b, fillPaint)
        canvas.drawRect(b, strokePaint)
    }
}
