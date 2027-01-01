package com.r4reetik.reelpilot.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import android.widget.Button
import androidx.core.content.ContextCompat
import com.r4reetik.reelpilot.R

/**
 * The draggable floating play button (plain Android View — not Compose): a yellow sign panel
 * with a black "play" triangle, and a spinning ring while a play is still searching
 * ([setBusy]). Drag/tap handling lives in [OverlayController] (which owns the window
 * position); this view just draws itself.
 */
class FloatingButtonView(context: Context) : View(context) {

    private val density = resources.displayMetrics.density
    private val sizePx = (SIZE_DP * density).toInt()

    init {
        contentDescription = context.getString(R.string.cd_play)
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.sign_yellow)
        style = Paint.Style.FILL
    }
    private val markPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.sign_black)
        style = Paint.Style.FILL
    }

    // The black edge is what makes the panel stand out on a light chat; on a dark one the
    // yellow does. Between them the button shows on any background.
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.sign_black)
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.sign_black)
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
    }
    private val panel = RectF()
    private val trianglePath = Path()
    private val ringBounds = RectF()

    var isBusy = false
        private set

    /** Spin the ring while a play is searching; a tap then cancels it (said for TalkBack too). */
    fun setBusy(busy: Boolean) {
        if (isBusy != busy) {
            isBusy = busy
            contentDescription = context.getString(if (busy) R.string.cd_cancel_search else R.string.cd_play)
            invalidate()
        }
    }

    override fun performClick(): Boolean = super.performClick()

    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(sizePx, sizePx)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val inset = edgePaint.strokeWidth / 2f
        panel.set(inset, inset, w - inset, h - inset)
    }

    /** The play triangle; smaller while the ring runs around it. */
    private fun setTriangle(scale: Float) {
        val cx = width / 2f
        val cy = height / 2f
        trianglePath.rewind()
        trianglePath.moveTo(cx - width * 0.14f * scale, cy - height * 0.22f * scale)
        trianglePath.lineTo(cx - width * 0.14f * scale, cy + height * 0.22f * scale)
        trianglePath.lineTo(cx + width * 0.23f * scale, cy)
        trianglePath.close()
    }

    override fun onDraw(canvas: Canvas) {
        val corner = CORNER_DP * density
        canvas.drawRoundRect(panel, corner, corner, fillPaint)
        canvas.drawRoundRect(panel, corner, corner, edgePaint)
        setTriangle(if (isBusy) 0.6f else 1f)
        canvas.drawPath(trianglePath, markPaint)
        if (isBusy) {
            val cx = width / 2f
            val cy = height / 2f
            val r = width * 0.34f
            // Time-based angle, so a ~30 fps redraw is enough and keeps the overlay cheap
            // over playing video.
            val angle = (SystemClock.uptimeMillis() % RING_PERIOD_MS) * 360f / RING_PERIOD_MS
            ringBounds.set(cx - r, cy - r, cx + r, cy + r)
            canvas.drawArc(ringBounds, angle, 100f, false, ringPaint)
            postInvalidateDelayed(SPINNER_FRAME_MS)
        }
    }

    companion object {
        /** The play button's width and height; [OverlayController] sizes and clamps the window with it. */
        const val SIZE_DP = 56

        private const val RING_PERIOD_MS = 900L
        private const val CORNER_DP = 8f
    }
}

/** Spinner redraw interval (~30 fps); the spinners' angles are time-based. */
internal const val SPINNER_FRAME_MS = 33L
