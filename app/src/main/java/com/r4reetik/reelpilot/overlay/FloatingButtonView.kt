package com.r4reetik.reelpilot.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.CornerPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import android.widget.Button
import androidx.core.content.ContextCompat
import com.r4reetik.reelpilot.R

/**
 * The draggable floating play button (plain Android View — not Compose): a circular
 * brand-gradient disc with a white "play" triangle, and a spinning ring while a play is
 * still searching ([setBusy]). Drag/tap handling lives in [OverlayController] (which owns
 * the window position); this view just draws itself.
 */
class FloatingButtonView(context: Context) : View(context) {

    private val density = resources.displayMetrics.density
    private val sizePx = (SIZE_DP * density).toInt()

    init {
        contentDescription = context.getString(R.string.cd_play)
    }

    private val gradientColors = intArrayOf(
        ContextCompat.getColor(context, R.color.brand_purple),
        ContextCompat.getColor(context, R.color.brand_pink),
        ContextCompat.getColor(context, R.color.brand_orange),
    )

    private val discPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x33000000
        style = Paint.Style.FILL
    }

    // The rounded triangle is baked into [trianglePath] once per size (see onSizeChanged),
    // so drawing it is a plain fill — no CornerPathEffect evaluated every frame.
    private val trianglePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        style = Paint.Style.FILL
    }
    private val trianglePath = Path()
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
        strokeCap = Paint.Cap.ROUND
    }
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
        discPaint.shader = LinearGradient(
            0f, 0f, w.toFloat(), h.toFloat(),
            gradientColors, null, Shader.TileMode.CLAMP,
        )
        // Right-pointing play triangle, slightly right of center for optical balance.
        val sharp = Path().apply {
            moveTo(w * 0.40f, h * 0.32f)
            lineTo(w * 0.40f, h * 0.68f)
            lineTo(w * 0.70f, h * 0.50f)
            close()
        }
        // Round its corners once: getFillPath applies the path effect to produce the final
        // outline, which onDraw then fills as-is.
        val rounder = Paint().apply {
            style = Paint.Style.FILL
            pathEffect = CornerPathEffect(TRIANGLE_CORNER_DP * density)
        }
        trianglePath.reset()
        rounder.getFillPath(sharp, trianglePath)
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val radius = minOf(width, height) / 2f - 2f
        canvas.drawCircle(cx, cy + 2f, radius, shadowPaint)
        canvas.drawCircle(cx, cy, radius, discPaint)
        canvas.drawPath(trianglePath, trianglePaint)
        if (isBusy) {
            val r = radius - ringPaint.strokeWidth * 1.5f
            // Time-based angle, so a ~30 fps redraw is enough and keeps the overlay cheap
            // over playing video.
            val angle = (SystemClock.uptimeMillis() % RING_PERIOD_MS) * 360f / RING_PERIOD_MS
            ringBounds.set(cx - r, cy - r, cx + r, cy + r)
            canvas.drawArc(ringBounds, angle, 100f, false, ringPaint)
            postInvalidateDelayed(SPINNER_FRAME_MS)
        }
    }

    companion object {
        /** The play button's diameter; [OverlayController] sizes and clamps the window with it. */
        const val SIZE_DP = 56

        private const val RING_PERIOD_MS = 900L
        private const val TRIANGLE_CORNER_DP = 2f
    }
}

/** Spinner redraw interval (~30 fps); the spinners' angles are time-based. */
internal const val SPINNER_FRAME_MS = 33L
