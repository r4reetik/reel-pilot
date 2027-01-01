package com.r4reetik.reelpilot.overlay

import android.annotation.SuppressLint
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
import com.r4reetik.reelpilot.instagram.Reaction
import com.r4reetik.reelpilot.ui.theme.SignArrow

private const val WHITE = 0xFFFFFFFF.toInt()

/**
 * Every tappable control in the bar is at least this big (Android's minimum touch
 * target); its glyph is drawn in a smaller box centred inside it.
 */
private const val TOUCH_TARGET_DP = 48

/** Lighter panel drawn behind a control while it's pressed — instant touch feedback. */
private class PressedPanel(context: Context) {
    private val corner = 4f * context.resources.displayMetrics.density
    private val inset = 4f * context.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x33FFFFFF
        style = Paint.Style.FILL
    }

    fun draw(canvas: Canvas, view: View) {
        if (!view.isPressed) return
        canvas.drawRoundRect(inset, inset, view.width - inset, view.height - inset, corner, corner, paint)
    }
}

/**
 * The previous / next arrow, as on a direction sign. [atEnd] says nothing further is known that
 * way: the arrow turns grey and runs into a bar, so it doesn't take colour vision to notice.
 * It stays tappable.
 */
@SuppressLint("ViewConstructor") // created in code only, never inflated from XML
class ArrowView(context: Context, private val pointsLeft: Boolean) : View(context) {

    var atEnd = false
        set(value) {
            if (field != value) {
                field = value
                stateDescription = if (value) {
                    context.getString(if (pointsLeft) R.string.state_oldest else R.string.state_newest)
                } else {
                    null
                }
                invalidate()
            }
        }

    private val density = resources.displayMetrics.density
    private val sizePx = (TOUCH_TARGET_DP * density).toInt()
    private val pressed = PressedPanel(context)
    private val color = ContextCompat.getColor(context, R.color.sign_yellow)
    private val endColor = ContextCompat.getColor(context, R.color.sign_grey_dim)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()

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
        pressed.draw(canvas, this)
        paint.color = if (atEnd) endColor else color
        val h = ARROW_HEIGHT_DP * density
        // At the end the arrow gives up some length to the bar, so the two stay centred together.
        val full = h * SignArrow.ASPECT
        val bar = if (atEnd) END_BAR_DP * density else 0f
        val w = full - bar * 1.6f
        val start = (width - full) / 2f
        val top = (height - h) / 2f
        val left = if (pointsLeft) start + full - w else start
        path.rewind()
        SignArrow.trace(left, top, w, h, pointsLeft, path::moveTo, path::lineTo)
        path.close()
        canvas.drawPath(path, paint)
        if (atEnd) {
            val x = if (pointsLeft) start else start + full - bar
            canvas.drawRect(x, top, x + bar, top + h, paint)
        }
    }

    private companion object {
        const val ARROW_HEIGHT_DP = 14f
        const val END_BAR_DP = 3f
    }
}

/**
 * A small "×": leaves Instagram's fullscreen viewer (a Back press, so the overlay then
 * returns to the play button), or — while a step is still searching — cancels the search.
 */
class CloseView(context: Context) : View(context) {

    private val sizePx = (TOUCH_TARGET_DP * resources.displayMetrics.density).toInt()
    private val glyphPx = 34 * resources.displayMetrics.density
    private val pressed = PressedPanel(context)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.sign_grey)
        style = Paint.Style.STROKE
        strokeWidth = 2.4f * resources.displayMetrics.density
        strokeCap = Paint.Cap.SQUARE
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
        pressed.draw(canvas, this)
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

private const val SPIN_PERIOD_MS = 800L
