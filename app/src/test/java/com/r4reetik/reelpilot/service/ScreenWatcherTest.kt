package com.r4reetik.reelpilot.service

import com.r4reetik.reelpilot.core.UiNode
import com.r4reetik.reelpilot.data.DmContext
import com.r4reetik.reelpilot.testing.Fixtures
import com.r4reetik.reelpilot.testing.VirtualScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** [ScreenWatcher]: when the controls show and hide, and how often Instagram is read for it. */
class ScreenWatcherTest {

    private val chat = Fixtures.load("ig458_thread_1to1_reels")
    private val reel = Fixtures.load("ig458_viewer_reel")
    private val inbox = Fixtures.load("ig458_inbox")

    private val clock = VirtualScheduler()
    private var screen: UiNode? = inbox
    private var stepping = false
    private var context = DmContext.NONE
    private val changes = ArrayList<Pair<Long, DmContext>>()
    private val looks = ArrayList<Long>()

    private val watcher = ScreenWatcher(
        scheduler = clock,
        root = { looks += clock.now(); screen },
        isPaused = { stepping },
        current = { context },
        onContext = { context = it; changes += clock.now() to it },
    )

    private fun enter(node: UiNode, then: DmContext) {
        screen = node
        watcher.onEvent(transition = true)
        clock.advanceBy(3_000)
        assertEquals(then, context)
        changes.clear()
        looks.clear()
    }

    @Test
    fun `a chat shows the controls after two looks`() {
        screen = chat
        watcher.onEvent(transition = true)
        clock.advanceBy(1_000)
        assertEquals(listOf(ScreenWatcher.FAST_POLL_MS to DmContext.THREAD), changes)
    }

    @Test
    fun `opening a reel by hand switches to the viewer`() {
        enter(chat, DmContext.THREAD)
        screen = reel
        watcher.onEvent(transition = true)
        clock.advanceBy(300)
        assertEquals(listOf(DmContext.VIEWER), changes.map { it.second })
    }

    @Test
    fun `a brief misread doesn't hide the controls, leaving does`() {
        enter(reel, DmContext.VIEWER)
        screen = null
        clock.advanceBy(500)
        screen = reel
        clock.advanceBy(3_000)
        assertTrue("$changes", changes.isEmpty())

        val left = clock.now()
        screen = inbox
        clock.advanceBy(3_000)
        assertEquals(listOf(DmContext.NONE), changes.map { it.second })
        val took = changes.single().first - left
        assertTrue("hid after $took ms", took in ScreenWatcher.HIDE_DEBOUNCE_MS..ScreenWatcher.HIDE_DEBOUNCE_MS + 2 * ScreenWatcher.SLOW_POLL_MS)
    }

    @Test
    fun `goes idle outside a chat, and wakes with the next event`() {
        watcher.onEvent(transition = true)
        clock.runUntilIdle()
        assertTrue("stopped after ${clock.now()} ms", clock.now() <= ScreenWatcher.ACTIVE_WINDOW_MS + ScreenWatcher.SLOW_POLL_MS)
        assertTrue(changes.isEmpty())

        screen = chat
        watcher.onEvent(transition = false)
        clock.advanceBy(1_000)
        assertEquals(DmContext.THREAD, context)
    }

    @Test
    fun `a steady reel is looked at slowly, however many events its video fires`() {
        enter(reel, DmContext.VIEWER)
        repeat(300) {
            watcher.onEvent(transition = false)
            clock.advanceBy(33)
        }
        val expected = 300 * 33 / ScreenWatcher.SLOW_POLL_MS
        assertTrue("${looks.size} looks in ${300 * 33} ms", looks.size <= expected + 1)
    }

    @Test
    fun `a window change is looked at right away`() {
        enter(reel, DmContext.VIEWER)
        while (looks.isEmpty()) clock.advanceBy(1) // just looked: the next is a slow wait away
        looks.clear()
        val at = clock.now()
        watcher.onEvent(transition = true)
        clock.advanceBy(0)
        assertEquals(listOf(at), looks)
    }

    @Test
    fun `a step is never read or reported, and what was seen before it doesn't count after`() {
        enter(reel, DmContext.VIEWER)
        // Gone for a moment just as a step begins…
        screen = null
        watcher.onEvent(transition = true)
        clock.advanceBy(ScreenWatcher.FAST_POLL_MS)
        stepping = true
        looks.clear()
        screen = chat
        clock.advanceBy(5_000)
        assertTrue("no reads during a step", looks.isEmpty())
        // …and for a moment as it ends: two glimpses 5 s apart aren't 5 s of being gone.
        screen = null
        stepping = false
        clock.advanceBy(ScreenWatcher.SLOW_POLL_MS)
        screen = reel
        clock.advanceBy(3_000)
        assertTrue("$changes", changes.isEmpty())
    }

    @Test
    fun `stop ends it, even from inside a report`() {
        enter(chat, DmContext.THREAD)
        watcher.stop()
        assertEquals(0, clock.pending)
        clock.advanceBy(5_000)
        assertTrue(looks.isEmpty())

        lateinit var stopping: ScreenWatcher
        stopping = ScreenWatcher(clock, { chat }, { false }, { DmContext.NONE }, onContext = { stopping.stop() })
        stopping.onEvent(transition = true)
        clock.runUntilIdle(limitMs = 1_000)
    }
}
