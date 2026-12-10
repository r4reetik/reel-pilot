package com.r4reetik.reelpilot.nav

import com.r4reetik.reelpilot.testing.FakeInstagram
import com.r4reetik.reelpilot.testing.FakeInstagram.Opens
import com.r4reetik.reelpilot.testing.NavHarness
import com.r4reetik.reelpilot.testing.TraceRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.random.Random

/**
 * The Navigator in chats whose list has no row numbers: mostly Instagram's Compose chat
 * ([FakeInstagram.compose]) — a list that runs on under the header, page scrolls a whole
 * list-height long, no row jumps — and the classic chat of Instagram versions that didn't
 * report rows ([FakeInstagram.reportsRows]).
 */
class ComposeNavigatorTest {

    @get:Rule
    val trace = TraceRule()

    private fun chat(build: FakeInstagram.() -> Unit) = NavHarness {
        compose = true
        build()
    }

    /** Nothing was ever tapped where it mustn't be or on a moving list, and no row jump was tried. */
    private fun NavHarness.assertSafe() {
        assertEquals("hazardous taps", emptyList<String>(), ig.hazards)
        assertEquals("taps on a list still scrolling", 0, ig.swallowedTaps)
        assertEquals("row jumps", 0, ig.jumps)
    }

    @Test
    fun `play and step through every share, over several pages`() {
        val shares = ArrayList<FakeInstagram.Share>()
        val h = chat {
            for (name in listOf("a", "b", "c", "d", "e")) {
                repeat(14) { text() }
                shares += if (name == "c") post("c", "a caption") else reel(name)
                reel("mine", fromMe = true)
            }
            text()
        }
        assertEquals(true, h.play())
        assertSame(shares[4], h.ig.openShare)
        for (i in 3 downTo 0) {
            assertEquals("back to ${shares[i]}", true, h.prev())
            assertSame(shares[i], h.ig.openShare)
        }
        assertEquals(false, h.prev())
        assertSame(shares[0], h.ig.openShare)
        for (i in 1..4) {
            assertEquals("on to ${shares[i]}", true, h.next())
            assertSame(shares[i], h.ig.openShare)
        }
        assertEquals(false, h.next())
        assertSame(shares[4], h.ig.openShare)
        assertTrue(h.ig.pageScrolls > 0)
        assertTrue(h.ig.opened.none { it.fromMe })
        h.assertSafe()
    }

    @Test
    fun `reels by the same creator are told apart by position`() {
        val same = ArrayList<FakeInstagram.Share>()
        val h = chat {
            same += reel("same")
            text()
            same += reel("same")
            repeat(20) { text() }
            same += reel("same")
            same += reel("same")
            text()
        }
        h.play()
        assertSame(same[3], h.ig.openShare)
        for (i in 2 downTo 0) {
            h.prev()
            assertSame("back to #$i", same[i], h.ig.openShare)
        }
        for (i in 1..3) {
            h.next()
            assertSame("on to #$i", same[i], h.ig.openShare)
        }
        h.assertSafe()
    }

    @Test
    fun `unreacted only skips reacted shares`() {
        lateinit var a: FakeInstagram.Share
        lateinit var c: FakeInstagram.Share
        val h = chat {
            a = reel("a")
            text()
            reel("b", reaction = "😂")
            text()
            c = reel("c")
        }
        h.settings.unreactedOnly = true
        h.play()
        assertSame(c, h.ig.openShare)
        h.prev()
        assertSame(a, h.ig.openShare)
        h.assertSafe()
    }

    @Test
    fun `a share that opens a story is backed out of and skipped`() {
        lateinit var a: FakeInstagram.Share
        lateinit var c: FakeInstagram.Share
        val h = chat {
            a = reel("a")
            text()
            reel("story", opens = Opens.STORY)
            text()
            c = reel("c")
        }
        h.play()
        assertSame(c, h.ig.openShare)
        assertEquals(true, h.prev())
        assertSame(a, h.ig.openShare)
        h.next()
        assertSame(c, h.ig.openShare)
        h.assertSafe()
    }

    @Test
    fun `shares that only open stories end the step instead of looping`() {
        val h = chat {
            repeat(6) {
                reel("story$it", opens = Opens.STORY)
                text()
            }
        }
        h.play()
        assertTrue("taps: ${h.ig.taps.size}", h.ig.taps.size <= Navigator.MAX_MISFIRES)
        h.assertSafe()
    }

    @Test
    fun `the tap after a page scroll comes as soon as the spring has surely stopped`() {
        lateinit var a: FakeInstagram.Share
        val h = chat {
            a = reel("a")
            repeat(30) { text() }
            reel("b")
        }
        h.play()
        assertEquals(true, h.prev())
        assertSame(a, h.ig.openShare)
        // A full page, then one that hit the end of the chat (shorter, so it stops sooner),
        // then the tap. Compose swallows taps for ~390 ms after a page scroll starts, though
        // it looks still from ~280: each next move comes right after that, never before.
        val gaps = (h.ig.pageScrollTimes + h.ig.tapTimes.last()).zipWithNext { a, b -> b - a }
        assertEquals(2, h.ig.pageScrollTimes.size)
        assertEquals(Navigator.COMPOSE_SCROLL_END_MS, gaps[0])
        assertTrue("then $gaps", gaps[1] in Navigator.COMPOSE_STEADY_MS + 200..Navigator.COMPOSE_SCROLL_END_MS)
        h.assertSafe()
    }

    @Test
    fun `a device whose scrolls take longer is learned from one missed tap`() {
        val shares = ArrayList<FakeInstagram.Share>()
        val h = chat {
            springOmega = 30.0 // a page now takes ~500 ms to stop
            repeat(4) {
                shares += reel("r$it")
                repeat(30) { text() }
            }
            text()
        }
        h.play()
        assertSame(shares[3], h.ig.openShare)
        for (i in 2 downTo 0) {
            assertEquals(true, h.prev())
            assertSame(shares[i], h.ig.openShare)
        }
        assertEquals("only the first tap after a scroll may miss", 1, h.ig.swallowedTaps)
        assertEquals(emptyList<String>(), h.ig.hazards)
    }

    @Test
    fun `play looks older when only text is on screen`() {
        lateinit var old: FakeInstagram.Share
        val h = chat {
            old = reel("old")
            repeat(40) { text() }
        }
        assertEquals(true, h.play())
        assertSame(old, h.ig.openShare)
        h.assertSafe()
    }

    @Test
    fun `a message arriving while watching does not throw the cursor off`() {
        lateinit var b: FakeInstagram.Share
        lateinit var c: FakeInstagram.Share
        val h = chat {
            reel("a")
            text()
            b = reel("b")
            text()
            c = reel("c")
            text()
        }
        h.play()
        assertSame(c, h.ig.openShare)
        h.ig.receive(FakeInstagram.Text())
        h.prev()
        assertSame(b, h.ig.openShare)
        h.assertSafe()
    }

    /**
     * Random chats — runs of text, reels and posts (some by the same creator, some mine,
     * some reacted) — walked back to the oldest and forward to the newest. Nothing hazardous
     * may ever be tapped and every step must finish. Each step should land on the next share
     * in order; a few walks may not, where two identical cards (same creator, same reaction)
     * are a page scroll that reached the end of the chat apart, with nothing on screen to
     * tell them apart.
     */
    @Test
    fun `random chats are stepped through in order`() = randomWalks { compose = true }

    @Test
    fun `random chats paging the list's whole height are stepped through in order`() = randomWalks {
        compose = true
        composePage = FakeInstagram.COMPOSE_LIST.height
    }

    @Test
    fun `random classic chats without row numbers are stepped through in order`() = randomWalks { reportsRows = false }

    private fun randomWalks(setup: FakeInstagram.() -> Unit) {
        val wrong = ArrayList<String>()
        for (seed in 1..RANDOM_CHATS) {
            val rnd = Random(seed)
            val received = ArrayList<FakeInstagram.Share>()
            val h = NavHarness {
                setup()
                repeat(rnd.nextInt(3, 14)) {
                    repeat(rnd.nextInt(0, 12)) { text(fromMe = rnd.nextBoolean()) }
                    val author = "c${rnd.nextInt(5)}"
                    val reaction = if (rnd.nextInt(4) == 0) "❤" else null
                    val fromMe = rnd.nextInt(5) == 0
                    val share = if (rnd.nextInt(4) == 0) post(author, "cap${rnd.nextInt(2)}", fromMe, reaction) else reel(author, fromMe, reaction)
                    if (!fromMe) received += share
                }
                repeat(rnd.nextInt(0, 4)) { text() }
            }
            if (received.isEmpty()) continue
            walk(h, received)?.let { wrong += "seed $seed: $it" }
            assertEquals("seed $seed: hazardous taps", emptyList<String>(), h.ig.hazards)
            assertEquals("seed $seed: taps on a list still scrolling", 0, h.ig.swallowedTaps)
            assertTrue("seed $seed: opened something not received", received.containsAll(h.ig.opened))
        }
        assertTrue("${wrong.size} of $RANDOM_CHATS walks went wrong: ${wrong.take(5)}", wrong.size * 100 <= RANDOM_CHATS * MAX_WRONG_PERCENT)
    }

    /** Play, step back to the oldest and on to the newest: the first wrong step, if any. */
    private fun walk(h: NavHarness, received: List<FakeInstagram.Share>): String? {
        if (h.play() != true) return "play failed"
        var i = received.indexOf(h.ig.openShare)
        if (i < 0) return "play opened ${h.ig.openShare}"
        while (i > 0) {
            if (h.prev() != true) return "back from #$i failed"
            if (h.ig.openShare !== received[--i]) return "back to #$i opened ${h.ig.openShare}"
        }
        if (h.prev() != false) return "went past the oldest"
        while (i < received.size - 1) {
            if (h.next() != true) return "on from #$i failed"
            if (h.ig.openShare !== received[++i]) return "on to #$i opened ${h.ig.openShare}"
        }
        if (h.next() != false) return "went past the newest"
        return null
    }

    private companion object {
        const val RANDOM_CHATS = 400
        const val MAX_WRONG_PERCENT = 2
    }
}
