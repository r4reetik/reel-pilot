package com.r4reetik.reelpilot.instagram

import com.r4reetik.reelpilot.testing.Fixtures
import com.r4reetik.reelpilot.testing.TestNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsTest {

    @Test
    fun `xml dump round trips through the fixture parser`() {
        val original = Fixtures.load("ig458_thread_1to1_reels")
        val reparsed = Fixtures.parse(Diagnostics.dumpXml(original, redactText = false))
        val a = original.descendants().map { listOf(it.viewId, it.bounds, it.rowIndex, it.text) }.toList()
        val b = reparsed.descendants().map { listOf(it.viewId, it.bounds, it.rowIndex, it.text) }.toList()
        assertEquals(a, b)
        // The parsed copy drives the matcher exactly like the original.
        assertEquals(
            Matcher.threadSnapshot(original, true)!!.items.map { it.key to it.row },
            Matcher.threadSnapshot(reparsed, true)!!.items.map { it.key to it.row },
        )
    }

    @Test
    fun `redacted dump keeps no text, only lengths`() {
        val root = Fixtures.load("ig458_viewer_reel")
        val xml = Diagnostics.dumpXml(root, redactText = true)
        assertFalse(xml.contains("creator2"))
        assertTrue(xml.contains("text=\"[8]\""))
        assertTrue(xml.contains("clips_author_username"))
    }

    @Test
    fun `dump escapes markup in text`() {
        val node = TestNode(text = "<b>\"tom & jerry\"</b>")
        val parsed = Fixtures.parse(Diagnostics.dumpXml(node, redactText = false))
        assertEquals("<b>\"tom & jerry\"</b>", parsed.text)
    }

    @Test
    fun `matcher report explains a chat`() {
        val report = Diagnostics.matcherReport(Fixtures.load("ig458_thread_1to1_reels"), detectPosts = true)
        assertTrue(report, report.contains("screen: THREAD"))
        assertTrue(report, report.contains("media found: 2"))
        assertTrue(report, report.contains("REEL row 0 *ANCHOR*"))
    }

    @Test
    fun `distinct ids are short and sorted`() {
        val ids = Diagnostics.distinctShortIds(Fixtures.load("ig458_viewer_reel"))
        assertTrue(ids.contains("clips_author_username"))
        assertEquals(ids.sorted(), ids)
        assertEquals(ids.distinct(), ids)
    }

    @Test
    fun `reaction labels`() {
        assertEquals("none", Diagnostics.reactionLabel(Reaction.None))
        assertEquals("emoji 😂", Diagnostics.reactionLabel(Reaction.Emoji("😂")))
        assertEquals("reaction?", Diagnostics.reactionLabel(Reaction.UnknownReaction))
    }
}
