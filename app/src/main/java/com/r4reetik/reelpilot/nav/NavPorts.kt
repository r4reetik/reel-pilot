package com.r4reetik.reelpilot.nav

import com.r4reetik.reelpilot.core.Bounds
import com.r4reetik.reelpilot.core.UiNode
import com.r4reetik.reelpilot.instagram.Reaction

// The Navigator's view of the outside world. In the app these are backed by the
// accessibility service, the overlay and a main-thread Handler (see service/AndroidPorts.kt);
// in unit tests by a simulated Instagram and a virtual clock. Nothing here is Android-specific.

/** What the Navigator reads from, and does to, Instagram. */
interface Device {
    /** Root of the active window (no prefetching — every read is by id), or null. */
    fun root(): UiNode?

    /** The system Back action. */
    fun back(): Boolean

    /** Inject a tap gesture at screen coordinates. */
    fun tap(x: Float, y: Float, durationMs: Long): Boolean
}

/** The floating controls (and app state) the Navigator drives. */
interface NavControls {
    /** A step is running: the play button / pill shows a spinner after a short delay. */
    fun setBusy(busy: Boolean)

    /** Let touches fall through the controls (for one tap on a card they cover). */
    fun setClickThrough(clickThrough: Boolean)

    /** Feedback for a finished step: a tick when it stepped, an error buzz when it couldn't. */
    fun haptic(success: Boolean)

    fun showReaction(reaction: Reaction)

    /** The item is open but its reaction is still being read. */
    fun showReactionPending()

    /** Dim ‹ / › when nothing older / newer is known to exist. */
    fun showEnds(hasNewer: Boolean, hasOlder: Boolean)

    /** Screen rect of the visible, touchable control, or null. Injected taps must avoid it. */
    fun controlBounds(): Bounds?

    /** A reel/post just opened: switch to the pill now instead of waiting for the next poll. */
    fun viewerOpened()

    /** One line for the diagnostics screen's recent-events list. */
    fun note(message: String)
}

/** The user's navigation settings, read at the start of each step. */
interface NavSettings {
    /** Also step through shared posts (reels are always included). */
    val detectPosts: Boolean

    /** In one-to-one chats, skip items that already have a reaction. */
    val unreactedOnly: Boolean
}

/** Main-thread scheduling: a Handler in the app, a virtual clock in tests. */
interface Scheduler {
    /** Monotonic milliseconds. */
    fun now(): Long

    /** Run [task] on the main thread after [delayMs]. */
    fun post(delayMs: Long, task: () -> Unit)

    /** Drop every pending task. */
    fun cancelAll()
}

/** Runs work off the main thread; results come back through [Scheduler.post]. */
interface Worker {
    fun run(task: () -> Unit)

    fun shutdown()
}
