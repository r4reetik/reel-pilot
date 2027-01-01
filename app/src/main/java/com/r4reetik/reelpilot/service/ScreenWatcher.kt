package com.r4reetik.reelpilot.service

import com.r4reetik.reelpilot.core.UiNode
import com.r4reetik.reelpilot.data.DmContext
import com.r4reetik.reelpilot.instagram.DmScreen
import com.r4reetik.reelpilot.instagram.Matcher
import com.r4reetik.reelpilot.nav.Scheduler

/**
 * Notices when the user enters or leaves a chat, or a reel opened from one, and reports it
 * once it's certain ([onContext]).
 *
 * No single accessibility event reliably says what Instagram shows once it has settled, so
 * an event only starts a short burst of looks at the active window ([onEvent]). Looking goes
 * on while a chat or reel is on screen (leaving one may fire no event at all) and stops by
 * itself [ACTIVE_WINDOW_MS] after the last event anywhere else, leaving the service idle.
 *
 *  - Looks come every [FAST_POLL_MS] just after a window change, and every [SLOW_POLL_MS]
 *    once the screen is steady; a steady screen is re-confirmed with one or two id lookups.
 *  - A change counts once it has lasted a moment: briefly for showing the controls, longer
 *    for hiding them, because Instagram's tree reads as "not a chat" for an instant now and
 *    then while a video starts.
 *  - While the Navigator is stepping ([isPaused]) nothing is read: a step dips through the
 *    chat, which must not flip the controls, and reads would compete with the step's own.
 *
 * Plain Kotlin on a [Scheduler] of its own, so it's unit-tested on a virtual clock.
 */
internal class ScreenWatcher(
    private val scheduler: Scheduler,
    private val root: () -> UiNode?,
    private val isPaused: () -> Boolean,
    private val current: () -> DmContext,
    private val onContext: (DmContext) -> Unit,
    /** Called with every look (debug builds draw the current item's box from it). */
    private val onLook: (UiNode?, DmContext) -> Unit = { _, _ -> },
) {
    private var polling = false
    private var nextPollAt = 0L
    private var lastEventAt = 0L

    /** Last window appearing, closing or switching, or our context changing: look fast for a bit. */
    private var lastTransitionAt = 0L

    /** What the previous look saw, so a steady screen can be re-confirmed cheaply. */
    private var lastWindowId = -1
    private var lastScreen = DmScreen.NONE

    /** A change not yet reported, and since when it has been seen. */
    private var candidate: DmContext? = null
    private var candidateSince = 0L

    /**
     * Something happened in Instagram. A [transition] (a window opened, closed or switched)
     * is looked at right away; content changes, constant while a video plays, only keep the
     * looking going.
     */
    fun onEvent(transition: Boolean) {
        val now = scheduler.now()
        lastEventAt = now
        if (transition) lastTransitionAt = now
        when {
            !polling -> {
                polling = true
                schedule(0)
            }
            transition && nextPollAt - now > FAST_POLL_MS -> schedule(0)
        }
    }

    /** Stop looking until the next event. */
    fun stop() {
        scheduler.cancelAll()
        polling = false
        candidate = null
    }

    /** Look again in [delayMs], instead of whenever that was going to be. */
    private fun schedule(delayMs: Long) {
        scheduler.cancelAll()
        nextPollAt = scheduler.now() + delayMs
        scheduler.post(delayMs, ::poll)
    }

    private fun poll() {
        val paused = isPaused()
        if (paused) {
            candidate = null // what was seen before the step says nothing about after it
        } else {
            val window = root()
            val seen = contextOf(window)
            settle(seen)
            onLook(window, seen)
        }
        // Reporting a change can have stopped us (the service going away).
        if (!polling) return
        val now = scheduler.now()
        if (current() != DmContext.NONE || paused || now - lastEventAt < ACTIVE_WINDOW_MS) {
            val settling = candidate != null || now - lastTransitionAt < FAST_WINDOW_MS
            schedule(if (settling) FAST_POLL_MS else SLOW_POLL_MS)
        } else {
            polling = false
        }
    }

    /**
     * What's on screen. In the same window as last time, one check re-confirms the same
     * screen; anything else gets the full [Matcher.classify].
     */
    private fun contextOf(root: UiNode?): DmContext {
        val sameWindow = root != null && root.windowId == lastWindowId
        val screen = when {
            sameWindow && lastScreen == DmScreen.VIEWER && Matcher.isDmMediaViewer(root) -> DmScreen.VIEWER
            sameWindow && lastScreen == DmScreen.THREAD && Matcher.isInDmThread(root) -> DmScreen.THREAD
            else -> Matcher.classify(root)
        }
        lastWindowId = root?.windowId ?: -1
        lastScreen = screen
        return when (screen) {
            DmScreen.VIEWER -> DmContext.VIEWER
            DmScreen.THREAD -> DmContext.THREAD
            DmScreen.NONE, DmScreen.STORY -> DmContext.NONE
        }
    }

    /** Report [seen] once it has lasted long enough. */
    private fun settle(seen: DmContext) {
        if (seen == current()) {
            candidate = null
            return
        }
        val now = scheduler.now()
        if (candidate != seen) {
            candidate = seen
            candidateSince = now
            return
        }
        if (now - candidateSince < if (seen == DmContext.NONE) HIDE_DEBOUNCE_MS else SHOW_DEBOUNCE_MS) return
        candidate = null
        lastTransitionAt = now
        onContext(seen)
    }

    companion object {
        /** Between looks while the screen is changing. Each is a few calls into Instagram. */
        const val FAST_POLL_MS = 150L

        /** Between looks at a steady screen, e.g. while a reel plays. */
        const val SLOW_POLL_MS = 450L

        /** How long after a transition to keep looking fast. */
        const val FAST_WINDOW_MS = 2000L

        /** Keep looking this long after the last Instagram event. */
        const val ACTIVE_WINDOW_MS = 2500L

        /**
         * How long a chat or reel must be seen before the controls show: just under one fast
         * look, so the second one confirms it. (The Navigator reports reels it opens itself.)
         */
        const val SHOW_DEBOUNCE_MS = 140L

        /** How long it must be gone before they hide: longer than Instagram's brief misreads. */
        const val HIDE_DEBOUNCE_MS = 700L
    }
}
