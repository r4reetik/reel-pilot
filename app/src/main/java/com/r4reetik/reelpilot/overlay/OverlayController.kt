package com.r4reetik.reelpilot.overlay

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.core.view.isVisible
import com.r4reetik.reelpilot.core.bestEffort
import com.r4reetik.reelpilot.data.AppState
import com.r4reetik.reelpilot.data.DmContext
import com.r4reetik.reelpilot.data.PrefsRepository
import com.r4reetik.reelpilot.instagram.Reaction
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/**
 * Owns the floating on-screen controls: an accessibility-overlay window drawn by the
 * connected AccessibilityService (no SYSTEM_ALERT_WINDOW permission needed).
 *
 * Shown only when the user has accepted the in-app disclosure AND enabled on-screen
 * controls; with on-screen controls off (volume-key mode) nothing is drawn at all.
 *
 * Plain Android Views only — never Compose inside the overlay window.
 *
 * ── Flicker-free design ────────────────────────────────────────────────────────
 * The window is created ONCE (lazily, the first time we enter a DM context) and both
 * the play button and the control pill are attached to it up front. Everything after
 * that is a cheap [View] visibility toggle plus a single [WindowManager.updateViewLayout]
 * — we NEVER add/remove the window or swap child views. That removes the two flash
 * sources: window teardown/rebuild on hide/show, and child add/remove on mode change.
 * The window is only truly removed on [destroy] (service teardown).
 *
 * The mode is driven directly by [AppState.dmContext] — NOT by tapping:
 *  - [DmContext.THREAD] → the PLAY BUTTON (tap plays the on-screen reel/post).
 *  - [DmContext.VIEWER] → the control PILL (next / prev / close).
 *  - [DmContext.NONE]   → hidden (container GONE; window kept for instant re-show).
 *
 * ── Opacity ────────────────────────────────────────────────────────────────────
 * The user's opacity setting is applied as the WINDOW's alpha
 * ([WindowManager.LayoutParams.alpha], composited by the system) — never View.alpha,
 * which made every spinner frame render through an offscreen layer over playing video.
 *
 * ── Position ───────────────────────────────────────────────────────────────────
 * The resting position is an edge (left/right) plus the top as a fraction of the screen
 * height, re-applied to the current screen size on every render and on configuration
 * changes (rotation, folding, resolution), so the controls can't end up off-screen.
 */
class OverlayController(service: AccessibilityService, private val prefs: PrefsRepository) {

    // Windows are TYPE_ACCESSIBILITY_OVERLAY, which a connected AccessibilityService may
    // add WITHOUT the SYSTEM_ALERT_WINDOW ("draw over other apps") permission — but only
    // through the service's own WindowManager, so this must be the service, not the app
    // context. Side benefit: the controls can never outlive the service.
    private val ctx: Context = service
    private val windowManager = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private val density = ctx.resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(ctx).scaledTouchSlop

    private val edgeInset = (8 * density).toInt()
    private val topInset = (44 * density).toInt()
    private val bottomInset = (56 * density).toInt()
    private val buttonSizePx = (FloatingButtonView.SIZE_DP * density).toInt()

    private enum class Mode { BUTTON, PILL }

    private var container: FrameLayout? = null
    private var buttonView: FloatingButtonView? = null
    private var pillView: PillView? = null
    private var params: WindowManager.LayoutParams? = null
    private var mode = Mode.BUTTON

    // Dev-only bounding-box overlay (separate full-screen, non-touchable window).
    private var debugBoxView: DebugBoxView? = null

    // Resting position (source of truth for both controls): which edge, and the top of the
    // control as a fraction of the screen height. Loaded from prefs when the window is made.
    private var onLeft = false
    private var yFraction = DEFAULT_Y_FRACTION

    // The running edge-snap animation, if any (cancelled by a new drag/snap/render/destroy).
    private var snapAnimator: ValueAnimator? = null

    // Current item state to apply to the pill: its reaction, and whether anything newer /
    // older exists (dims the chevrons at the ends).
    private var reaction: Reaction = Reaction.None
    private var hasNewer = true
    private var hasOlder = true

    // The emoji slot shows a spinner while a step runs (after a short delay) and while the
    // opened item's reaction is still being read (straight away).
    private var navigating = false
    private var reactionPending = false

    /** Control hooks wired by the service to the Navigator / service (default no-op). */
    var onPlayPressed: () -> Unit = {}      // play button (in thread) → open the anchor
    var onForwardPressed: () -> Unit = {}   // pill next (in viewer)
    var onBackwardPressed: () -> Unit = {}  // pill prev (in viewer)
    var onClosePressed: () -> Boolean = { false } // pill ✕ (in viewer) → exit fullscreen; false if ignored

    private val alphaListener: () -> Unit = { applyWindowAlpha() }
    private val controlsListener: () -> Unit = { applyContext(AppState.dmContext.value) }

    // The screen size may have changed (rotation, fold/unfold, resolution): re-place the
    // visible control from its stored edge + fraction. Posted so the new window metrics
    // have settled; a hidden window is re-placed by render() when it's next shown.
    private val configCallbacks = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) {
            container?.post {
                if (container?.isVisible == true) render(mode)
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onLowMemory() = Unit
    }

    /** Begin observing DM context, control-mode/consent changes, alpha and screen-size changes. */
    fun start() {
        scope.launch {
            AppState.dmContext.collect { applyContext(it) }
        }
        prefs.addAlphaChangeListener(alphaListener)
        prefs.addControlsChangeListener(controlsListener)
        ctx.registerComponentCallbacks(configCallbacks)
    }

    /** Show the control that fits [context], unless consent or on-screen controls are off. */
    private fun applyContext(context: DmContext) {
        if (!prefs.consentGivenValue || !prefs.overlayEnabledValue) {
            hide()
            return
        }
        when (context) {
            DmContext.NONE -> hide()
            DmContext.THREAD -> show(Mode.BUTTON)
            DmContext.VIEWER -> show(Mode.PILL)
        }
    }

    /** Remove the window and stop observing. Safe to call repeatedly. */
    fun destroy() {
        prefs.removeAlphaChangeListener(alphaListener)
        prefs.removeControlsChangeListener(controlsListener)
        ctx.unregisterComponentCallbacks(configCallbacks)
        snapAnimator?.cancel()
        snapAnimator = null
        container?.removeCallbacks(showSpinner)
        setDebugBox(null)
        anchorView?.let { bestEffort { windowManager.removeView(it) } }
        anchorView = null
        container?.let { bestEffort { windowManager.removeView(it) } }
        container = null
        buttonView = null
        pillView = null
        params = null
        scope.cancel()
    }

    // ---------------------------------------------------------------------------
    // Show / hide / mode — all via visibility, never add/remove (see class doc)
    // ---------------------------------------------------------------------------

    private fun show(target: Mode) {
        ensureWindow()
        container?.isVisible = true
        render(target) // sets child visibilities + position + one updateViewLayout
    }

    private fun hide() {
        setDebugBox(null)
        val frame = container ?: return
        if (frame.isVisible) {
            frame.isVisible = false
            bestEffort { windowManager.updateViewLayout(frame, params) }
        }
    }

    /**
     * Lazily build the window with BOTH controls attached (button visible, pill gone). The
     * fields are only set once [WindowManager.addView] succeeds, so a failure is retried on
     * the next show instead of leaving a dead, never-attached window behind.
     */
    private fun ensureWindow() {
        if (container != null) return

        val frame = FrameLayout(ctx)
        val button = FloatingButtonView(ctx).apply {
            setOnTouchListener(buttonTouchListener)
            // Play the on-screen reel/post (or, while a play is still searching, cancel
            // it). The pill appears once Instagram's viewer opens.
            setOnClickListener { onPlayPressed() }
        }
        val pill = createPill()

        loadPosition(windowManager.currentWindowMetrics.bounds)

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            // Placed properly by render() on the first show.
            x = edgeInset
            y = topInset
            alpha = prefs.buttonAlphaValue
        }

        // Both children attached once and kept — only their visibility changes.
        frame.addView(button)
        frame.addView(pill)
        button.isVisible = true
        pill.isVisible = false
        frame.isVisible = false // shown by show()

        val added = runCatching { windowManager.addView(frame, lp) }
            .onFailure { Log.w(TAG, "addView failed", it) }
            .isSuccess
        if (!added) return

        mode = Mode.BUTTON
        container = frame
        buttonView = button
        pillView = pill
        params = lp
        Log.d(TAG, "overlay window created")
    }

    /**
     * Read the saved resting position. Versions up to 1.5.0 saved absolute pixels; those
     * are converted (side from the saved X, fraction from the saved Y) and re-saved.
     */
    private fun loadPosition(bounds: Rect) {
        val savedLeft = prefs.buttonOnLeft
        val savedFraction = prefs.buttonYFraction
        if (savedLeft != null && savedFraction != null) {
            onLeft = savedLeft
            yFraction = savedFraction
            return
        }
        val legacyX = prefs.legacyButtonPosX
        val legacyY = prefs.legacyButtonPosY
        if (legacyX != PrefsRepository.POSITION_UNSET && legacyY != PrefsRepository.POSITION_UNSET &&
            bounds.width() > 0 && bounds.height() > 0
        ) {
            onLeft = legacyX + buttonSizePx / 2 < bounds.width() / 2
            yFraction = (legacyY.toFloat() / bounds.height()).coerceIn(0f, 1f)
            prefs.setButtonPosition(onLeft, yFraction)
        }
    }

    /**
     * Apply [target] mode: toggle child visibility, place it at the resting edge/height for
     * the CURRENT screen size (clamped on-screen), set the window alpha, and lay out once.
     */
    private fun render(target: Mode) {
        val frame = container ?: return
        val lp = params ?: return
        val bounds = windowManager.currentWindowMetrics.bounds
        // This places the control authoritatively; a snap still animating would fight it.
        snapAnimator?.cancel()
        snapAnimator = null
        mode = target
        val width: Int
        val height: Int
        if (target == Mode.PILL) {
            val pill = pillView ?: return
            pill.setReactionState(reaction)
            pill.setEnds(hasNewer = hasNewer, hasOlder = hasOlder)
            pill.isVisible = true
            buttonView?.isVisible = false
            // The pill is wider than the button: measure it so it sits flush on the same edge.
            pill.measure(
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
            width = pill.measuredWidth.coerceAtLeast(buttonSizePx)
            height = pill.measuredHeight.orDefault(buttonSizePx)
        } else {
            buttonView?.isVisible = true
            pillView?.isVisible = false
            width = buttonSizePx
            height = buttonSizePx
        }
        lp.x = edgeX(onLeft, width, bounds.width())
        lp.y = clampY((yFraction * bounds.height()).roundToInt(), height, bounds.height())
        lp.alpha = windowAlpha()
        bestEffort { windowManager.updateViewLayout(frame, lp) }
    }

    /**
     * Dev-only: draw (or move) the bounding box at absolute-screen [rect], or remove
     * it when [rect] is null. Hosted in its own full-screen, non-touchable overlay
     * window so it never affects the button/pill window or intercepts touches.
     */
    fun setDebugBox(rect: Rect?) {
        if (rect == null) {
            debugBoxView?.let { bestEffort { windowManager.removeView(it) } }
            debugBoxView = null
            return
        }
        val view = debugBoxView ?: run {
            val box = DebugBoxView(ctx)
            val bounds = windowManager.currentWindowMetrics.bounds
            val lp = WindowManager.LayoutParams(
                bounds.width(),
                bounds.height(),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = 0
                y = 0
            }
            val added = runCatching { windowManager.addView(box, lp) }
                .onFailure { Log.w(TAG, "debug box addView failed", it) }
            if (added.isFailure) return
            box.also { debugBoxView = it }
        }
        view.setBox(rect)
    }

    /** Drive the pill's reaction slot. */
    fun setReactionState(state: Reaction) {
        reaction = state
        reactionPending = false
        pillView?.setReactionState(state)
        updateSpinner()
    }

    /** The reel is open but its reaction is still being read: keep the spinner in the slot. */
    fun setReactionPending() {
        reactionPending = true
        updateSpinner()
    }

    /** Dim the pill's › / ‹ when nothing newer / older is known to exist. Hints only — both stay tappable. */
    fun setEnds(hasNewer: Boolean, hasOlder: Boolean) {
        this.hasNewer = hasNewer
        this.hasOlder = hasOlder
        pillView?.setEnds(hasNewer = hasNewer, hasOlder = hasOlder)
    }

    /** Forget the last item's reaction and ends — for a reel the user opened by hand. */
    fun clearItemState() {
        setReactionState(Reaction.None) // also clears a pending read
        setEnds(hasNewer = true, hasOlder = true)
    }

    private val showSpinner = Runnable {
        pillView?.setBusy(true)
        buttonView?.setBusy(true)
    }

    /**
     * A navigation step is running. The pill's emoji slot (or the play button's ring) starts
     * spinning — but only if the step takes longer than [SPINNER_DELAY_MS], so quick steps
     * don't flash it.
     */
    fun setBusy(busy: Boolean) {
        navigating = busy
        updateSpinner()
    }

    private fun updateSpinner() {
        val frame = container ?: return
        frame.removeCallbacks(showSpinner)
        if (reactionPending) pillView?.setBusy(true)
        if (navigating) {
            if (pillView?.isBusy != true || buttonView?.isBusy != true) frame.postDelayed(showSpinner, SPINNER_DELAY_MS)
        } else {
            buttonView?.setBusy(false)
            pillView?.setBusy(reactionPending)
        }
    }

    /**
     * Screen rect of the visible, touchable control (button or pill), or null. The
     * Navigator keeps its injected taps out of it — they'd hit the control otherwise.
     */
    fun controlBoundsOnScreen(): Rect? {
        val frame = container?.takeIf { it.isVisible && it.isAttachedToWindow && it.width > 0 }
            ?: return null
        val lp = params ?: return null
        if (lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0) return null
        val xy = IntArray(2).also { frame.getLocationOnScreen(it) }
        return Rect(xy[0], xy[1], xy[0] + frame.width, xy[1] + frame.height)
    }

    /** Dev-only: cycle the reaction slot through its three states for testing. */
    fun cycleDemoReaction() {
        val next = when (reaction) {
            Reaction.None -> Reaction.Emoji("😍")
            is Reaction.Emoji -> Reaction.UnknownReaction
            Reaction.UnknownReaction -> Reaction.None
        }
        setReactionState(next)
        Log.d(TAG, "demo reaction -> $next")
    }

    private fun createPill(): PillView = PillView(ctx).apply {
        // Forward/back delegate to the Navigator (wired by the service). The Navigator
        // emits the outcome haptic (tick on a real step, error on a no-op), so we don't
        // haptic those here. ✕ leaves the fullscreen viewer (back to the chat); the
        // overlay then auto-reverts to the play button when context → THREAD.
        onBackward = { onBackwardPressed() }
        onForward = { onForwardPressed() }
        onCollapse = {
            if (onClosePressed()) Haptics.tick(this)
        }
        // The pill is draggable just like the button: move on drag, snap to edge on release.
        onDragDown = { rawX, rawY -> beginDrag(rawX, rawY) }
        onDragMove = { rawX, rawY -> dragTo(rawX, rawY) }
        onDragEnd = { snapToNearestEdge() }
    }

    /**
     * Make the overlay window click-through (or not). The Navigator moves its injected
     * taps clear of the controls; only when a card is almost entirely under them does it
     * turn this on, for that one tap, so the tap reaches Instagram instead of the pill.
     *
     * Re-verify on a device whenever the window's alpha handling changes (opacity is now
     * the window's [WindowManager.LayoutParams.alpha]): an injected tap through this
     * FLAG_NOT_TOUCHABLE window must still reach Instagram. Accessibility overlays are
     * trusted windows, so Android 12+'s untrusted-touch (obscuring opacity) blocking
     * shouldn't apply — but that's only verifiable on a real device.
     */
    fun setClickThrough(clickThrough: Boolean) {
        val frame = container ?: return
        val lp = params ?: return
        val flags = if (clickThrough) {
            lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        } else {
            lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        }
        if (flags == lp.flags) return
        lp.flags = flags
        bestEffort { windowManager.updateViewLayout(frame, lp) }
    }

    /**
     * Outcome haptic for a navigation press (tick = stepped, reject = nothing further
     * that way). Performed on the visible control; with on-screen controls off
     * (volume-key mode) there is no visible view, so it falls back to [hapticAnchor].
     */
    fun haptic(success: Boolean) {
        val visibleControl = container?.takeIf { it.isVisible }
            ?.let { if (mode == Mode.PILL) pillView else buttonView }
        val view = visibleControl ?: hapticAnchor() ?: return
        // post(): performHapticFeedback silently does nothing until the view is attached
        // to its window, which happens a frame after addView — a freshly created anchor
        // would otherwise swallow its very first buzz.
        view.post { if (success) Haptics.tick(view) else Haptics.error(view) }
    }

    // A fully invisible, 1×1, non-touchable accessibility-overlay view that exists only
    // so volume-key mode can give haptic feedback: View.performHapticFeedback needs an
    // attached view, and the alternatives either need a permission (VIBRATE) or are
    // suppressed for background services on Android 13+ (toasts). Nothing is visible
    // and it never receives a touch.
    private var anchorView: View? = null

    private fun hapticAnchor(): View? {
        anchorView?.let { return it }
        val view = View(ctx).apply { isHapticFeedbackEnabled = true }
        val lp = WindowManager.LayoutParams(
            1,
            1,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSPARENT,
        ).apply { gravity = Gravity.TOP or Gravity.START }
        return runCatching { windowManager.addView(view, lp); view }
            .onSuccess { anchorView = it }
            .onFailure { Log.w(TAG, "haptic anchor addView failed", it) }
            .getOrNull()
    }

    /** The user's opacity for the control currently shown (already clamped by prefs). */
    private fun windowAlpha(): Float = if (mode == Mode.PILL) prefs.pillAlphaValue else prefs.buttonAlphaValue

    /**
     * Apply the opacity as the WINDOW's alpha (see class doc). NOTE: after this change,
     * click-through taps ([setClickThrough]) must be re-verified on a device.
     */
    private fun applyWindowAlpha() {
        val frame = container ?: return
        val lp = params ?: return
        val alpha = windowAlpha()
        if (lp.alpha == alpha) return
        lp.alpha = alpha
        bestEffort { windowManager.updateViewLayout(frame, lp) }
    }

    // ---------------------------------------------------------------------------
    // Drag / tap / edge-snap (shared by the button and the pill)
    // ---------------------------------------------------------------------------

    private var downParamX = 0
    private var downParamY = 0
    private var downRawX = 0f
    private var downRawY = 0f
    private var dragging = false

    // The button is a leaf View: detect drag-vs-tap inline. (The pill is a ViewGroup;
    // it does its own drag detection and calls beginDrag/dragTo/snapToNearestEdge.)
    private val buttonTouchListener = View.OnTouchListener { view, event ->
        params ?: return@OnTouchListener false
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                beginDrag(event.rawX, event.rawY)
                dragging = false
                view.animate().scaleX(PRESSED_SCALE).scaleY(PRESSED_SCALE).setDuration(PRESS_ANIM_MS).start()
                true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && hypot(event.rawX - downRawX, event.rawY - downRawY) > touchSlop) {
                    dragging = true
                    view.animate().scaleX(1f).scaleY(1f).setDuration(PRESS_ANIM_MS).start()
                }
                if (dragging) dragTo(event.rawX, event.rawY)
                true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                view.animate().scaleX(1f).scaleY(1f).setDuration(RELEASE_ANIM_MS).start()
                if (event.action == MotionEvent.ACTION_CANCEL) {
                    if (dragging) snapToNearestEdge()
                } else if (!dragging) {
                    view.performClick()
                } else {
                    snapToNearestEdge()
                }
                true
            }
            else -> false
        }
    }

    /** Record the drag anchor (current window position + finger position). */
    private fun beginDrag(rawX: Float, rawY: Float) {
        val lp = params ?: return
        // Grab the control where it is now, even mid-snap.
        snapAnimator?.cancel()
        snapAnimator = null
        downParamX = lp.x
        downParamY = lp.y
        downRawX = rawX
        downRawY = rawY
    }

    /** Move the overlay window to follow the finger, clamped on screen. */
    private fun dragTo(rawX: Float, rawY: Float) {
        val frame = container ?: return
        val lp = params ?: return
        val bounds = windowManager.currentWindowMetrics.bounds
        val w = frame.width.orDefault(buttonSizePx)
        val h = frame.height.orDefault(buttonSizePx)
        lp.x = clampX((downParamX + (rawX - downRawX)).toInt(), w, bounds.width())
        lp.y = clampY((downParamY + (rawY - downRawY)).toInt(), h, bounds.height())
        bestEffort { windowManager.updateViewLayout(frame, lp) }
    }

    /**
     * Snap the dragged view (button or pill) to the nearest horizontal edge, animating its
     * current-width X there, and persist the resting position as that edge plus the top as
     * a fraction of the screen height — shared by the narrower button and the wider pill,
     * which both sit flush on that edge (see [render]).
     */
    private fun snapToNearestEdge() {
        val frame = container ?: return
        val lp = params ?: return
        val bounds = windowManager.currentWindowMetrics.bounds
        val w = frame.width.orDefault(buttonSizePx)
        val h = frame.height.orDefault(buttonSizePx)
        onLeft = lp.x + w / 2 < bounds.width() / 2
        val targetX = edgeX(onLeft, w, bounds.width())
        val targetY = clampY(lp.y, h, bounds.height())
        if (bounds.height() > 0) yFraction = targetY.toFloat() / bounds.height()

        snapAnimator?.cancel()
        snapAnimator = ValueAnimator.ofInt(lp.x, targetX).apply {
            duration = SNAP_ANIM_MS
            addUpdateListener {
                lp.x = it.animatedValue as Int
                lp.y = targetY
                bestEffort { windowManager.updateViewLayout(frame, lp) }
            }
            start()
        }

        // Persist the resting position.
        prefs.setButtonPosition(onLeft, yFraction)
    }

    /** X that puts a control of [width] flush against the chosen edge (with the inset). */
    private fun edgeX(left: Boolean, width: Int, screenWidth: Int): Int =
        clampX(if (left) edgeInset else screenWidth - width - edgeInset, width, screenWidth)

    private fun clampX(x: Int, width: Int, screenWidth: Int): Int =
        x.coerceIn(edgeInset, (screenWidth - width - edgeInset).coerceAtLeast(edgeInset))

    private fun clampY(y: Int, height: Int, screenHeight: Int): Int =
        y.coerceIn(topInset, (screenHeight - height - bottomInset).coerceAtLeast(topInset))

    private fun Int.orDefault(default: Int): Int = if (this > 0) this else default

    companion object {
        private const val TAG = "ReelPilot"

        /** A step must run this long before the pill shows its spinner. */
        private const val SPINNER_DELAY_MS = 180L

        /** Default resting height (top of the control) as a fraction of the screen height. */
        private const val DEFAULT_Y_FRACTION = 0.4f

        /** Edge-snap animation after a drag. */
        private const val SNAP_ANIM_MS = 180L

        /** Play button press feedback. */
        private const val PRESSED_SCALE = 0.88f
        private const val PRESS_ANIM_MS = 70L
        private const val RELEASE_ANIM_MS = 140L
    }
}
