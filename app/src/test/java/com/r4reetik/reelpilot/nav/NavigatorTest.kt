package com.r4reetik.reelpilot.nav

import com.r4reetik.reelpilot.core.Bounds
import com.r4reetik.reelpilot.instagram.Reaction
import com.r4reetik.reelpilot.testing.FakeInstagram
import com.r4reetik.reelpilot.testing.FakeInstagram.Opens
import com.r4reetik.reelpilot.testing.NavHarness
import com.r4reetik.reelpilot.testing.TraceRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The Navigator driving a simulated Instagram chat ([FakeInstagram]) on a virtual clock:
 * whole play / next / previous sessions, end to end, in milliseconds.
 */
class NavigatorTest {

    @get:Rule
    val trace = TraceRule()

    /** A one-to-one chat: five received shares and one of mine, text in between. */
    private fun FakeInstagram.basicChat(): Map<String, FakeInstagram.Share> {
        text()
        val a = reel("alpha")
        text()
        val b = reel("bravo")
        text()
        val c = post("charlie", "a post caption")
        text(fromMe = true)
        reel("mine", fromMe = true)
        text()
        val d = reel("delta")
        text()
        val e = reel("echo")
        text()
        return mapOf("a" to a, "b" to b, "c" to c, "d" to d, "e" to e)
    }

    // ---- Play -----------------------------------------------------------------------------

    @Test
    fun `play opens the bottom-most fully visible received share`() {
        lateinit var s: Map<String, FakeInstagram.Share>
        val h = NavHarness { s = basicChat() }
        assertEquals(true, h.play())
        assertSame(s["e"], h.ig.openShare)
        assertEquals(false to true, h.controls.ends) // nothing newer, older exists
        assertEquals(1, h.ig.taps.size)
        assertEquals(1, h.controls.viewerOpened)
        assertEquals(listOf<Reaction>(Reaction.None), h.controls.reactions)
        assertTrue("play should take well under a second, took ${h.lastMs}ms", h.lastMs < 1000)
    }

    @Test
    fun `play with nothing shared fails without tapping`() {
        val h = NavHarness { repeat(5) { text() } }
        assertEquals(false, h.play())
        assertTrue(h.ig.taps.isEmpty())
        assertNull(h.ig.openShare)
    }

    @Test
    fun `play outside a chat does nothing`() {
        val h = NavHarness { basicChat() }
        h.ig.back() // leave the chat
        assertEquals(false, h.play())
        assertTrue(h.ig.taps.isEmpty())
    }

    @Test
    fun `play looks older when only text is on screen`() {
        lateinit var old: FakeInstagram.Share
        val h = NavHarness {
            old = reel("old")
            repeat(40) { text() }
        }
        assertEquals(true, h.play())
        assertSame(old, h.ig.openShare)
    }

    // ---- Stepping -------------------------------------------------------------------------

    @Test
    fun `previous walks back through every received share, skipping mine`() {
        lateinit var s: Map<String, FakeInstagram.Share>
        val h = NavHarness { s = basicChat() }
        h.play()
        for (name in listOf("d", "c", "b", "a")) {
            assertEquals("stepping to $name", true, h.prev())
            assertSame(s[name], h.ig.openShare)
        }
        assertTrue(h.ig.opened.none { it.fromMe })
    }

    @Test
    fun `next walks forward again`() {
        lateinit var s: Map<String, FakeInstagram.Share>
        val h = NavHarness { s = basicChat() }
        h.play()
        repeat(4) { h.prev() }
        assertSame(s["a"], h.ig.openShare)
        for (name in listOf("b", "c", "d", "e")) {
            assertEquals("stepping to $name", true, h.next())
            assertSame(s[name], h.ig.openShare)
        }
    }

    @Test
    fun `at the newest share next re-opens it without scrolling and reports the end`() {
        lateinit var s: Map<String, FakeInstagram.Share>
        val h = NavHarness { s = basicChat() }
        h.play()
        val scrolls = h.ig.pageScrolls
        assertEquals(false, h.next())
        assertSame(s["e"], h.ig.openShare)
        assertEquals(scrolls, h.ig.pageScrolls)
    }

    @Test
    fun `at the oldest share previous re-opens it and reports the end`() {
        lateinit var s: Map<String, FakeInstagram.Share>
        val h = NavHarness { s = basicChat() }
        h.play()
        repeat(4) { h.prev() }
        assertEquals(false, h.prev())
        assertSame(s["a"], h.ig.openShare)
        assertTrue(h.controls.notes.toString(), h.controls.notes.any { "edge reached" in it })
    }

    @Test
    fun `two reels by the same creator are told apart by row`() {
        lateinit var first: FakeInstagram.Share
        lateinit var second: FakeInstagram.Share
        val h = NavHarness {
            first = reel("same")
            text()
            second = reel("same")
            text()
            reel("other")
        }
        h.play()
        h.prev()
        assertSame(second, h.ig.openShare)
        h.prev()
        assertSame(first, h.ig.openShare)
        h.next()
        assertSame(second, h.ig.openShare)
    }

    @Test
    fun `posts are skipped when post detection is off`() {
        lateinit var s: Map<String, FakeInstagram.Share>
        val h = NavHarness { s = basicChat() }
        h.settings.detectPosts = false
        h.play()
        h.prev()
        h.prev()
        assertSame(s["b"], h.ig.openShare) // e → d → (c is a post) → b
    }

    // ---- Presses while busy -----------------------------------------------------------------

    @Test
    fun `two quick presses skip straight to the second share`() {
        lateinit var s: Map<String, FakeInstagram.Share>
        val h = NavHarness { s = basicChat() }
        h.play()
        val taps = h.ig.taps.size
        h.run {
            h.nav.stepBackward()
            h.nav.stepBackward()
        }
        assertSame(s["c"], h.ig.openShare)
        assertEquals("one open tap for both presses", taps + 1, h.ig.taps.size)
    }

    @Test
    fun `a press after the open tap queues a follow-up step`() {
        lateinit var s: Map<String, FakeInstagram.Share>
        val h = NavHarness { s = basicChat() }
        h.play()
        val taps = h.ig.taps.size
        h.nav.stepBackward()
        while (h.ig.taps.size == taps) h.clock.advanceBy(10)
        h.nav.stepBackward() // the tap for d is out: this one queues
        h.clock.runUntilIdle()
        assertSame(s["c"], h.ig.openShare)
        assertEquals(listOf(s["e"], s["d"], s["c"]), h.ig.opened)
    }

    @Test
    fun `opposite presses cancel out`() {
        lateinit var s: Map<String, FakeInstagram.Share>
        val h = NavHarness { s = basicChat() }
        h.play()
        h.prev()
        h.run {
            h.nav.stepBackward()
            h.nav.stepForward()
        }
        assertSame(s["d"], h.ig.openShare)
    }

    // ---- "Unreacted only" ---------------------------------------------------------------------

    @Test
    fun `unreacted only skips shares with a reaction in a one-to-one chat`() {
        lateinit var a: FakeInstagram.Share
        val h = NavHarness {
            a = reel("a")
            text()
            reel("b", reaction = "😂")
            text()
            reel("c")
        }
        h.settings.unreactedOnly = true
        h.play()
        h.prev()
        assertSame(a, h.ig.openShare)
    }

    @Test
    fun `unreacted only does not apply in a group`() {
        lateinit var b: FakeInstagram.Share
        val h = NavHarness {
            group = true
            senderName("sam")
            reel("a")
            text()
            b = reel("b", reaction = "😂")
            text()
            senderName("kim")
            reel("c")
        }
        h.settings.unreactedOnly = true
        h.play()
        h.prev()
        assertSame(b, h.ig.openShare)
        assertEquals(Reaction.Emoji("😂"), h.controls.reactions.last())
    }

    @Test
    fun `play with unreacted only picks the newest unreacted share`() {
        lateinit var b: FakeInstagram.Share
        val h = NavHarness {
            reel("a")
            b = reel("b")
            reel("c", reaction = "❤")
        }
        h.settings.unreactedOnly = true
        h.play()
        assertSame(b, h.ig.openShare)
    }

    @Test
    fun `cancel stops a long search and re-opens the share we came from`() {
        lateinit var newest: FakeInstagram.Share
        val h = NavHarness {
            repeat(30) {
                reel("r$it", reaction = "👍")
                text()
            }
            newest = reel("newest")
        }
        h.settings.unreactedOnly = true
        h.play()
        assertSame(newest, h.ig.openShare)
        h.nav.stepBackward()
        h.clock.advanceBy(1500)
        assertTrue(h.nav.isBusy)
        assertTrue(h.nav.cancel())
        h.clock.runUntilIdle()
        assertSame(newest, h.ig.openShare)
        assertFalse(h.nav.isBusy)
        assertEquals(false, h.controls.haptics.last())
    }

    @Test
    fun `cancel is refused once the open tap is out`() {
        val h = NavHarness { basicChat() }
        h.play()
        val taps = h.ig.taps.size
        h.nav.stepBackward()
        while (h.ig.taps.size == taps) h.clock.advanceBy(10)
        assertFalse(h.nav.cancel())
        h.clock.runUntilIdle()
    }

    // ---- Things that go wrong -----------------------------------------------------------------

    @Test
    fun `a missed tap is retried`() {
        lateinit var s: Map<String, FakeInstagram.Share>
        val h = NavHarness { s = basicChat() }
        h.ig.missNextTaps = 1
        assertEquals(true, h.play())
        assertSame(s["e"], h.ig.openShare)
        assertEquals(2, h.ig.taps.size)
        assertTrue(h.lastMs >= Navigator.OPEN_RETRY_MS)
    }

    @Test
    fun `gives up when every tap misses`() {
        val h = NavHarness { basicChat() }
        h.ig.missNextTaps = 99
        assertEquals(false, h.play())
        assertEquals(Navigator.MAX_OPEN_ATTEMPTS, h.ig.taps.size)
        assertNull(h.ig.openShare)
    }

    @Test
    fun `a share that opens a story is backed out of and skipped`() {
        lateinit var a: FakeInstagram.Share
        val h = NavHarness {
            a = reel("a")
            text()
            reel("story", opens = Opens.STORY)
            text()
            reel("c")
        }
        h.play()
        assertEquals(true, h.prev())
        assertSame(a, h.ig.openShare)
        // Stepping forward again passes over it without trying it a second time.
        val backs = h.ig.backs
        h.next()
        assertEquals("only the viewer was closed", backs + 1, h.ig.backs)
        assertEquals("c", h.ig.openShare?.author)
    }

    @Test
    fun `stops without pressing Back when another app comes to the front`() {
        val h = NavHarness {
            reel("a")
            text()
            reel("leaves", opens = Opens.OTHER_APP)
            text()
            reel("c")
        }
        h.play()
        val backs = h.ig.backs
        assertEquals(false, h.prev())
        assertEquals(FakeInstagram.OtherApp, h.ig.screen)
        assertEquals("only the viewer was closed", backs + 1, h.ig.backs)
        assertEquals(0, h.ig.backsElsewhere)
        assertTrue("stopped after ${h.lastMs} ms", h.lastMs < 2_500)
    }

    @Test
    fun `taps never land on the creator label or under the composer`() {
        val h = NavHarness { basicChat() }
        h.play()
        repeat(4) { h.prev() }
        repeat(4) { h.next() }
        assertTrue(h.ig.opened.size == 9)
        for ((_, y) in h.ig.taps) {
            assertTrue("tap at y=$y under the composer", y < FakeInstagram.CONTENT_BOTTOM)
            assertTrue("tap at y=$y on the header", y > FakeInstagram.LIST_TOP)
        }
    }

    // ---- Re-syncing with what the user is watching --------------------------------------------

    @Test
    fun `steps from a share the user opened by hand`() {
        lateinit var s: Map<String, FakeInstagram.Share>
        val h = NavHarness { s = basicChat() }
        h.play() // cursor on e
        h.ig.back()
        h.clock.runUntilIdle()
        h.ig.openByHand(s.getValue("d"))
        h.nav.onViewerOpenedByHand()
        h.prev()
        assertSame(s["c"], h.ig.openShare)
    }

    @Test
    fun `steps from a hand-opened share with no cursor at all`() {
        lateinit var s: Map<String, FakeInstagram.Share>
        val h = NavHarness { s = basicChat() }
        h.ig.openByHand(s.getValue("e"))
        h.nav.onViewerOpenedByHand()
        assertEquals(true, h.prev())
        assertSame(s["d"], h.ig.openShare)
    }

    @Test
    fun `a message arriving while watching does not throw the cursor off`() {
        lateinit var s: Map<String, FakeInstagram.Share>
        val h = NavHarness { s = basicChat() }
        h.play()
        h.prev() // on d
        h.ig.receive(FakeInstagram.Text())
        h.ig.receive(FakeInstagram.Text())
        h.prev()
        assertSame(s["c"], h.ig.openShare)
    }

    @Test
    fun `a reel arriving while watching the newest becomes the next one`() {
        val h = NavHarness { basicChat() }
        h.play()
        val fresh = h.ig.receive(FakeInstagram.Share(com.r4reetik.reelpilot.instagram.MediaType.REEL, "fresh"))
        assertEquals(true, h.next())
        assertSame(fresh, h.ig.openShare)
    }

    // ---- Long chats -----------------------------------------------------------------------------

    @Test
    fun `walks back through older history as it loads`() {
        lateinit var old: FakeInstagram.Share
        lateinit var mid: FakeInstagram.Share
        lateinit var new: FakeInstagram.Share
        val h = NavHarness {
            old = reel("old")
            repeat(40) { text() }
            mid = reel("mid")
            repeat(40) { text() }
            new = reel("new")
            holdBackOlder(count = 41, batch = 20)
        }
        h.play()
        assertSame(new, h.ig.openShare)
        h.prev()
        assertSame(mid, h.ig.openShare)
        assertEquals(true, h.prev())
        assertSame(old, h.ig.openShare)
        assertEquals(true, h.next())
        assertSame(mid, h.ig.openShare)
    }

    /** A long one-to-one chat: a reel, [gap] text messages, and a newer reel. */
    private fun longChat(gap: Int): NavHarness {
        return NavHarness {
            reel("old")
            repeat(gap) { text() }
            reel("new")
        }
    }

    @Test
    fun `pages older by instant row jumps`() {
        val h = longChat(gap = 120)
        h.play()
        assertEquals(true, h.prev())
        assertEquals("old", h.ig.openShare?.author)
        assertTrue("expected jumps, got ${h.ig.jumps}", h.ig.jumps >= 5)
        assertEquals("no animated paging going older", 0, h.ig.pageScrolls)
    }

    @Test
    fun `jumping is faster than scrolling and finds the same share`() {
        val jumping = longChat(gap = 120)
        jumping.play()
        jumping.prev()

        val scrolling = longChat(gap = 120)
        scrolling.ig.supportsJump = false
        scrolling.play()
        scrolling.prev()

        assertEquals("old", scrolling.ig.openShare?.author)
        assertEquals(0, scrolling.ig.jumps)
        assertTrue(scrolling.ig.pageScrolls >= 5)
        assertTrue(
            "jumping took ${jumping.lastMs}ms, scrolling ${scrolling.lastMs}ms",
            jumping.lastMs * 2 < scrolling.lastMs,
        )
    }

    @Test
    fun `a jump that lands the wrong way switches jumping off`() {
        val h = longChat(gap = 120)
        h.ig.jumpLandsAt = FakeInstagram.JumpLanding.TOP
        h.play()
        assertEquals(true, h.prev())
        assertEquals("old", h.ig.openShare?.author)
        assertEquals("one jump, then scrolling", 1, h.ig.jumps)
        assertTrue(h.ig.pageScrolls > 0)
        assertTrue(h.controls.notes.any { "row jumps" in it })
        // …and stays off for the next step.
        h.next()
        h.prev()
        assertEquals(1, h.ig.jumps)
    }

    @Test
    fun `jumping never skips a share`() {
        // Shares packed densely between texts: every one must be visited in order.
        val authors = (0 until 25).map { "r$it" }
        val h = NavHarness {
            for (a in authors) {
                reel(a)
                repeat(textsAfter(a)) { text() }
            }
        }
        h.play()
        val visited = mutableListOf(h.ig.openShare!!.author)
        while (h.prev() == true) visited.add(h.ig.openShare!!.author)
        assertEquals(authors.reversed(), visited)
        assertTrue(h.ig.jumps > 0)
    }

    /** A varying number of texts after each reel. */
    private fun textsAfter(author: String) = author.drop(1).toInt() % 4

    // ---- The controls -------------------------------------------------------------------------

    @Test
    fun `a tap under the controls moves clear of them`() {
        val h = NavHarness { basicChat() }
        // The play button sits over the middle of the bottom reel (e).
        h.controls.bounds = Bounds(300, 1900, 560, 2160)
        h.play()
        val (_, y) = h.ig.taps.single()
        assertFalse(Bounds(300, 1900, 560, 2160).inset(-Navigator.TAP_CLEARANCE_PX).contains(400, y.toInt()))
        assertEquals("e opened", "echo", h.ig.openShare?.author)
    }

    @Test
    fun `controls covering the whole card make the tap click through, then restore`() {
        val h = NavHarness { basicChat() }
        h.controls.bounds = Bounds(0, 400, 1344, 2800)
        assertEquals(true, h.play())
        assertEquals(listOf(true, false), h.controls.clickThrough)
    }

    @Test
    fun `busy is shown while stepping and cleared after`() {
        val h = NavHarness { basicChat() }
        h.nav.play()
        assertTrue(h.controls.busy)
        assertTrue(h.nav.isBusy)
        h.clock.runUntilIdle()
        assertFalse(h.controls.busy)
    }

    @Test
    fun `reaction of the opened share is shown`() {
        val h = NavHarness {
            reel("a")
            text()
            reel("b", reaction = "🔥")
        }
        h.play()
        assertEquals(Reaction.Emoji("🔥"), h.controls.reactions.last())
    }

    @Test
    fun `destroy stops pending work`() {
        val h = NavHarness { basicChat() }
        h.nav.play()
        h.nav.destroy()
        assertEquals(0, h.clock.pending)
        assertTrue(h.worker.shutDown)
    }

    @Test
    fun `debug box follows the cursor`() {
        lateinit var s: Map<String, FakeInstagram.Share>
        val h = NavHarness { s = basicChat() }
        val before = h.nav.currentTargetBounds(h.ig.root()!!)
        h.play()
        h.ig.back()
        h.clock.runUntilIdle()
        val after = h.nav.currentTargetBounds(h.ig.root()!!)
        assertEquals(before, after) // the play anchor is the item that was opened
        assertTrue(before!!.height > 0)
        assertSame(s["e"], h.ig.opened.last())
    }
}
