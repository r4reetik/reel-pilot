package com.r4reetik.reelpilot.testing

import com.r4reetik.reelpilot.core.Bounds
import com.r4reetik.reelpilot.instagram.Reaction
import com.r4reetik.reelpilot.nav.NavControls
import com.r4reetik.reelpilot.nav.NavSettings
import com.r4reetik.reelpilot.nav.Navigator

/** Records everything the Navigator asks of the floating controls. */
class RecordingControls : NavControls {
    var busy = false
        private set
    val haptics = ArrayList<Boolean>()
    val reactions = ArrayList<Reaction>()
    var pendingShown = 0
        private set
    var ends: Pair<Boolean, Boolean>? = null
        private set
    val clickThrough = ArrayList<Boolean>()
    var viewerOpened = 0
        private set
    val notes = ArrayList<String>()

    /** Where the controls sit on screen (null = hidden). */
    var bounds: Bounds? = null

    override fun setBusy(busy: Boolean) {
        this.busy = busy
    }

    override fun setClickThrough(clickThrough: Boolean) {
        if (this.clickThrough.lastOrNull() != clickThrough) this.clickThrough.add(clickThrough)
    }

    override fun haptic(success: Boolean) {
        haptics.add(success)
    }

    override fun showReaction(reaction: Reaction) {
        reactions.add(reaction)
    }

    override fun showReactionPending() {
        pendingShown++
    }

    override fun showEnds(hasNewer: Boolean, hasOlder: Boolean) {
        ends = hasNewer to hasOlder
    }

    override fun controlBounds(): Bounds? = bounds

    override fun viewerOpened() {
        viewerOpened++
    }

    override fun note(message: String) {
        notes.add(message)
    }
}

class TestSettings(
    override var detectPosts: Boolean = true,
    override var unreactedOnly: Boolean = false,
) : NavSettings

/** A Navigator wired to a [FakeInstagram] on a virtual clock. */
class NavHarness(build: FakeInstagram.() -> Unit) {
    val clock = VirtualScheduler()
    val ig = FakeInstagram(clock).apply(build)
    val controls = RecordingControls()
    val settings = TestSettings()
    val worker = ImmediateWorker()
    val nav = Navigator(ig, controls, settings, clock, worker)

    /** Virtual time the last action took. */
    var lastMs = 0L
        private set

    fun play() = run { nav.play() }
    fun next() = run { nav.stepForward() }
    fun prev() = run { nav.stepBackward() }

    /** Do [action], let everything it set off finish, and return the haptic it ended with. */
    fun run(action: () -> Unit): Boolean? {
        val before = controls.haptics.size
        val start = clock.now()
        action()
        clock.runUntilIdle()
        lastMs = clock.now() - start
        check(!nav.isBusy) { "navigator still busy after going idle" }
        return controls.haptics.drop(before).lastOrNull()
    }
}
