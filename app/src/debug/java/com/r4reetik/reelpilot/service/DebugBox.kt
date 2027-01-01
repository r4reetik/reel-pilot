package com.r4reetik.reelpilot.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.r4reetik.reelpilot.core.Bounds
import com.r4reetik.reelpilot.core.bestEffort

/** A translucent box drawn over the screen, in a full-screen window of its own that ignores touches. */
internal class DebugBox(private val context: AccessibilityService) {

    private val windowManager = context.getSystemService(WindowManager::class.java)
    private var view: BoxView? = null

    /** Draw the box at [bounds] (screen coordinates), or remove it. */
    fun show(bounds: Bounds?) {
        if (bounds == null) {
            view?.let { bestEffort { windowManager.removeView(it) } }
            view = null
            return
        }
        val box = view ?: BoxView(context).also {
            val screen = windowManager.currentWindowMetrics.bounds
            val params = WindowManager.LayoutParams(
                screen.width(),
                screen.height(),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ).apply { gravity = Gravity.TOP or Gravity.START }
            windowManager.addView(it, params)
            view = it
        }
        box.bounds = bounds
    }

    private class BoxView(context: Context) : View(context) {
        var bounds: Bounds? = null
            set(value) {
                if (value == field) return // set after every look: skip the redraw
                field = value
                invalidate()
            }

        private val fill = Paint().apply { color = 0x3300E5FF }
        private val stroke = Paint().apply {
            color = 0xFF00E5FF.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }

        override fun onDraw(canvas: Canvas) {
            val b = bounds ?: return
            for (paint in arrayOf(fill, stroke)) {
                canvas.drawRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), paint)
            }
        }
    }
}
