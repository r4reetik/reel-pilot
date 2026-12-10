package com.r4reetik.reelpilot.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.LinearLayout
import com.r4reetik.reelpilot.R
import com.r4reetik.reelpilot.instagram.Reaction
import kotlin.math.hypot

/**
 * The media-control "pill" (plain Android View — not Compose): backward / emoji slot /
 * forward / close, left→right. The chevrons and ✕ fire [onBackward] / [onForward] /
 * [onCollapse]; the whole pill is also DRAGGABLE — drag the body to move it and the
 * [OverlayController] snaps it to the nearest edge (same as the play button).
 *
 * Drag is detected in [onInterceptTouchEvent] only once movement exceeds the touch
 * slop, so a stationary tap still reaches a chevron/✕ child (its click fires); only a
 * real drag is intercepted and reported via [onDragDown]/[onDragMove]/[onDragEnd].
 */
class PillView(context: Context) : LinearLayout(context) {

    var onForward: () -> Unit = {}
    var onBackward: () -> Unit = {}
    var onCollapse: () -> Unit = {}

    /** Drag lifecycle, wired by the controller to move/snap the overlay window. */
    var onDragDown: (rawX: Float, rawY: Float) -> Unit = { _, _ -> }
    var onDragMove: (rawX: Float, rawY: Float) -> Unit = { _, _ -> }
    var onDragEnd: () -> Unit = {}

    private val reactionSlot = ReactionSlotView(context)
    private val backward = ChevronView(context, pointsLeft = true)
    private val forward = ChevronView(context, pointsLeft = false)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private var downRawX = 0f
    private var downRawY = 0f
    private var dragging = false

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        // Media controls are not mirrored in RTL locales: ‹ is always "previous" on the
        // left and › "next" on the right, so keep the order left→right everywhere.
        layoutDirection = LAYOUT_DIRECTION_LTR
        val density = resources.displayMetrics.density
        // The chevrons and ✕ are 48dp touch targets with smaller glyphs centred inside
        // (see PillIcons), so the padding is tight and there are no gaps between them —
        // the pill stays no wider than before and 52dp tall (2dp + 48dp + 2dp).
        val padH = (4 * density).toInt()
        val padV = (2 * density).toInt()
        setPadding(padH, padV, padH, padV)

        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 1000f // fully rounded → pill
            setColor(0xFF1A1A1C.toInt())
        }

        backward.setOnClickListener { onBackward() }
        forward.setOnClickListener { onForward() }
        backward.contentDescription = context.getString(R.string.cd_previous)
        forward.contentDescription = context.getString(R.string.cd_next)
        val collapse = CloseView(context).apply {
            setOnClickListener { onCollapse() }
            contentDescription = context.getString(R.string.cd_close)
        }

        // No gaps: each control's touch target already includes its own breathing room.
        addView(backward, wrap())
        addView(reactionSlot, wrap())
        addView(forward, wrap())
        addView(collapse, wrap())
    }

    private fun wrap() = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)

    /** Update the center emoji slot's visual state. */
    fun setReactionState(reaction: Reaction) {
        reactionSlot.setReactionState(reaction)
    }

    /** Dim › / ‹ when nothing newer / older is known to exist (they stay tappable). */
    fun setEnds(hasNewer: Boolean, hasOlder: Boolean) {
        forward.dimmed = !hasNewer
        backward.dimmed = !hasOlder
    }

    /** Show a spinner in the emoji slot while a step runs. */
    fun setBusy(busy: Boolean) {
        reactionSlot.setBusy(busy)
    }

    val isBusy: Boolean get() = reactionSlot.isBusy

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = ev.rawX
                downRawY = ev.rawY
                dragging = false
                onDragDown(ev.rawX, ev.rawY) // record the start (no move yet)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && hypot(ev.rawX - downRawX, ev.rawY - downRawY) > touchSlop) {
                    dragging = true
                    return true // steal the gesture from the children → onTouchEvent
                }
            }
        }
        return dragging
    }

    @SuppressLint("ClickableViewAccessibility") // the body only drags; the buttons inside click
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // Reached us directly (down landed on a non-clickable spot — emoji slot
                // or padding — so no child claimed it). onInterceptTouchEvent already
                // recorded the start + called onDragDown.
                downRawX = ev.rawX
                downRawY = ev.rawY
            }
            MotionEvent.ACTION_MOVE -> {
                // Detect drag here too: when we own the gesture from the start (down on a
                // non-clickable spot), onInterceptTouchEvent's MOVE branch never runs.
                if (!dragging && hypot(ev.rawX - downRawX, ev.rawY - downRawY) > touchSlop) {
                    dragging = true
                }
                if (dragging) onDragMove(ev.rawX, ev.rawY)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    dragging = false
                    onDragEnd()
                }
            }
        }
        return true
    }
}
