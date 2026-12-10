package com.r4reetik.reelpilot.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import android.widget.Button
import com.r4reetik.reelpilot.R
import com.r4reetik.reelpilot.instagram.Reaction

private const val WHITE = 0xFFFFFFFF.toInt()

/**
 * Every tappable control in the pill is at least this big (Android's minimum touch
 * target); its glyph is drawn in a smaller box centred inside it.
 */
private const val TOUCH_TARGET_DP = 48

/** Translucent disc drawn behind a control while it's pressed — instant touch feedback. */
private fun pressedPaint() = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = 0x33FFFFFF
    style = Paint.Style.FILL
}

/**
 * A left/right chevron used for the backward/forward controls. [dimmed] greys it out
 * (nothing further that way) without disabling it.
 */
@SuppressLint("ViewConstructor") // created in code only, never inflated from XML
class ChevronView(context: Context, private val pointsLeft: Boolean) : View(context) {

    var dimmed = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private val sizePx = (TOUCH_TARGET_DP * resources.displayMetrics.density).toInt()
    private val glyphPx = 40 * resources.displayMetrics.density
    private val pressPaint = pressedPaint()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2.4f * resources.displayMetrics.density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    init {
        isClickable = true
        isFocusable = false
    }

    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(sizePx, sizePx)
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        invalidate() // pressed highlight
    }

    override fun onDraw(canvas: Canvas) {
        val g = glyphPx
        val left = (width - g) / 2f
        val top = (height - g) / 2f
        if (isPressed) canvas.drawCircle(width / 2f, height / 2f, g / 2f, pressPaint)
        paint.alpha = if (dimmed) DIMMED_ALPHA else 255
        val tip = left + if (pointsLeft) g * 0.38f else g * 0.62f
        val base = left + if (pointsLeft) g * 0.58f else g * 0.42f
        canvas.drawLine(base, top + g * 0.30f, tip, top + g * 0.50f, paint)
        canvas.drawLine(tip, top + g * 0.50f, base, top + g * 0.70f, paint)
    }
}

/**
 * A small "×": leaves Instagram's fullscreen viewer (a Back press, so the overlay then
 * returns to the play button), or — while a step is still searching — cancels the search.
 */
class CloseView(context: Context) : View(context) {

    private val sizePx = (TOUCH_TARGET_DP * resources.displayMetrics.density).toInt()
    private val glyphPx = 34 * resources.displayMetrics.density
    private val pressPaint = pressedPaint()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFB9B9C0.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * resources.displayMetrics.density
        strokeCap = Paint.Cap.ROUND
    }

    init {
        isClickable = true
        isFocusable = false
    }

    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(sizePx, sizePx)
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        invalidate() // pressed highlight
    }

    override fun onDraw(canvas: Canvas) {
        val g = glyphPx
        val left = (width - g) / 2f
        val top = (height - g) / 2f
        if (isPressed) canvas.drawCircle(width / 2f, height / 2f, g / 2f, pressPaint)
        canvas.drawLine(left + g * 0.34f, top + g * 0.34f, left + g * 0.66f, top + g * 0.66f, paint)
        canvas.drawLine(left + g * 0.66f, top + g * 0.34f, left + g * 0.34f, top + g * 0.66f, paint)
    }
}

/**
 * The center emoji slot. Renders the agreed three states:
 *  - [Reaction.Emoji]      → the emoji string (TextView-style drawText)
 *  - [Reaction.UnknownReaction] → a small filled dot (a reaction exists, emoji unknown)
 *  - [Reaction.None]       → an empty placeholder circle (outline)
 * …or, while a step is running ([setBusy]), a spinner.
 */
class ReactionSlotView(context: Context) : View(context) {

    private val sizePx = (40 * resources.displayMetrics.density).toInt()

    private var state: Reaction = Reaction.None
    var isBusy = false
        private set

    init {
        updateDescription()
    }

    private val emojiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = WHITE
        textAlign = Paint.Align.CENTER
        textSize = 22f * resources.displayMetrics.density
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = WHITE
        style = Paint.Style.FILL
    }
    private val placeholderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x66FFFFFF
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * resources.displayMetrics.density
    }
    private val spinnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2.4f * resources.displayMetrics.density
        strokeCap = Paint.Cap.ROUND
    }
    private val spinnerBounds = RectF()

    fun setBusy(busy: Boolean) {
        if (isBusy != busy) {
            isBusy = busy
            updateDescription()
            invalidate()
        }
    }

    fun setReactionState(reaction: Reaction) {
        if (reaction != state) {
            state = reaction
            updateDescription()
            invalidate()
        }
    }

    /** What TalkBack says: "loading" while the spinner shows, else the reaction. */
    private fun updateDescription() {
        contentDescription = if (isBusy) context.getString(R.string.cd_loading) else describe(state)
    }

    private fun describe(reaction: Reaction): String = when (reaction) {
        is Reaction.Emoji -> context.getString(R.string.cd_reaction, reaction.value)
        Reaction.UnknownReaction -> context.getString(R.string.cd_reacted)
        Reaction.None -> context.getString(R.string.cd_no_reaction)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(sizePx, sizePx)
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        if (isBusy) {
            val r = width * 0.24f
            // Time-based angle, so a ~30 fps redraw is enough and keeps the overlay cheap
            // over playing video.
            val angle = (SystemClock.uptimeMillis() % SPIN_PERIOD_MS) * 360f / SPIN_PERIOD_MS
            spinnerBounds.set(cx - r, cy - r, cx + r, cy + r)
            canvas.drawArc(spinnerBounds, angle, 270f, false, spinnerPaint)
            postInvalidateDelayed(SPINNER_FRAME_MS)
            return
        }
        when (val s = state) {
            is Reaction.Emoji -> {
                val baseline = cy - (emojiPaint.descent() + emojiPaint.ascent()) / 2f
                canvas.drawText(s.value, cx, baseline, emojiPaint)
            }
            Reaction.UnknownReaction -> canvas.drawCircle(cx, cy, width * 0.16f, dotPaint)
            Reaction.None -> canvas.drawCircle(cx, cy, width * 0.22f, placeholderPaint)
        }
    }
}

private const val DIMMED_ALPHA = 80
private const val SPIN_PERIOD_MS = 800L
