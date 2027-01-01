package com.r4reetik.reelpilot.instagram

import com.r4reetik.reelpilot.core.Bounds
import com.r4reetik.reelpilot.testing.Fixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [Matcher] against real Instagram screens (sanitized captures in
 * `src/test/resources/fixtures/`, see docs/INSTAGRAM_UI.md).
 *
 *  - `ig458_*` — Instagram 458 (Compose chat header, posts open in the clips viewer).
 *  - `ig458_compose_*` — the same build on an account in Instagram's test of a rebuilt chat,
 *    whose whole message list is drawn with Compose: no ids, no row numbers.
 *  - `ig460_*` — Instagram 460, same account: the chat's header has its ids back.
 *  - `legacy_*` — an older build (View-based header with `header_title`), kept so the
 *    fallbacks stay covered.
 *
 * When Instagram changes its layout: capture the new screens, add them here with the
 * expectations a person can see on the screenshot, and make them pass.
 */
class MatcherFixtureTest {

    private fun load(name: String) = Fixtures.load(name)

    // ---- Which screen -------------------------------------------------------------------

    @Test
    fun `classifies every captured screen`() {
        val expected = mapOf(
            "ig458_compose_group" to DmScreen.THREAD,
            "ig458_compose_group_scrolled" to DmScreen.THREAD,
            "ig458_compose_thread" to DmScreen.THREAD,
            "ig458_compose_thread_replies" to DmScreen.THREAD,
            "ig458_compose_thread_scrolled" to DmScreen.THREAD,
            "ig458_compose_viewer_reel" to DmScreen.VIEWER,
            "ig458_feed" to DmScreen.NONE,
            "ig458_inbox" to DmScreen.NONE,
            "ig458_reels_tab" to DmScreen.NONE, // the feed's reel viewer is not a DM viewer
            "ig458_thread_1to1_reels" to DmScreen.THREAD,
            "ig458_thread_1to1_scrolled" to DmScreen.THREAD,
            "ig458_thread_group_post" to DmScreen.THREAD,
            "ig458_thread_story_reply" to DmScreen.THREAD,
            "ig458_viewer_post" to DmScreen.VIEWER,
            "ig458_viewer_reel" to DmScreen.VIEWER,
            "ig460_compose_group" to DmScreen.THREAD,
            "ig460_compose_group_scrolled" to DmScreen.THREAD,
            "ig460_inbox" to DmScreen.NONE,
            "ig460_viewer_reel" to DmScreen.VIEWER,
            "legacy_dm_inbox" to DmScreen.NONE,
            "legacy_feed" to DmScreen.NONE,
            "legacy_reel_viewer" to DmScreen.VIEWER,
            "legacy_thread_media" to DmScreen.THREAD,
        )
        assertEquals("every fixture needs an expectation", Fixtures.all().toSet(), expected.keys)
        for ((name, screen) in expected) assertEquals(name, screen, Matcher.classify(load(name)))
    }

    @Test
    fun `null root is no screen`() {
        assertEquals(DmScreen.NONE, Matcher.classify(null))
        assertFalse(Matcher.isInDmThread(null))
        assertNull(Matcher.threadTitle(null))
        assertTrue(Matcher.findMediaNodes(null, detectPosts = true).isEmpty())
    }

    @Test
    fun `the feed's reel viewer is a reel viewer but not a DM one`() {
        val root = load("ig458_reels_tab")
        assertTrue(Matcher.isReelViewerOpen(root))
        assertFalse(Matcher.isDmMediaViewer(root))
        assertFalse(Matcher.isStoryViewer(root))
    }

    @Test
    fun `instagram package check`() {
        assertTrue(Matcher.isInstagramPackage("com.instagram.android"))
        assertFalse(Matcher.isInstagramPackage("com.instagram.barcelona"))
        assertFalse(Matcher.isInstagramPackage(null))
    }

    // ---- The viewer ---------------------------------------------------------------------

    @Test
    fun `reads the author of the open reel or post`() {
        assertEquals("creator2", Matcher.viewerAuthor(load("ig458_viewer_reel")))
        assertEquals("creator2", Matcher.viewerAuthor(load("ig458_viewer_post")))
        assertEquals("creator1", Matcher.viewerAuthor(load("legacy_reel_viewer")))
        assertNull(Matcher.viewerAuthor(load("ig458_thread_1to1_reels")))
    }

    @Test
    fun `signature author round trip`() {
        assertEquals("creator1", Matcher.authorOfSignature("REEL|creator1|"))
        assertEquals("creator1", Matcher.authorOfSignature("POST|creator1|caption"))
        assertEquals("", Matcher.authorOfSignature("garbage"))
    }

    // ---- The chat -----------------------------------------------------------------------

    @Test
    fun `reads the chat title from the Compose header and the legacy one`() {
        // Text is redacted in fixtures; what matters is that SOMETHING is found in both layouts.
        assertEquals("[redacted]", Matcher.threadTitle(load("ig458_thread_1to1_reels")))
        assertEquals("[redacted]", Matcher.threadTitle(load("legacy_thread_media")))
        assertNull(Matcher.threadTitle(load("ig458_inbox")))
    }

    @Test
    fun `tells group chats from one-to-one chats`() {
        assertTrue(Matcher.looksLikeGroupThread(load("ig458_thread_group_post")))
        assertFalse(Matcher.looksLikeGroupThread(load("ig458_thread_1to1_reels")))
        assertFalse(Matcher.looksLikeGroupThread(load("ig458_thread_1to1_scrolled")))
        assertFalse(Matcher.looksLikeGroupThread(load("ig458_thread_story_reply")))
        assertFalse(Matcher.looksLikeGroupThread(load("legacy_thread_media")))
    }

    @Test
    fun `viewport sits between the header and the composer`() {
        // The list runs under the composer (to 2821); taps below 2722 would hit the composer.
        assertEquals(Bounds(0, 476, 1344, 2722), Matcher.threadContentViewport(load("ig458_thread_1to1_reels")))
        assertEquals(Bounds(0, 324, 1280, 2586), Matcher.threadContentViewport(load("legacy_thread_media")))
    }

    @Test
    fun `load-older row is detected`() {
        assertTrue(Matcher.hasMoreToLoad(load("ig458_thread_1to1_scrolled")))
        assertFalse(Matcher.hasMoreToLoad(load("ig458_thread_1to1_reels")))
    }

    // ---- Shared media -------------------------------------------------------------------

    @Test
    fun `finds received reels at the bottom of a one-to-one chat`() {
        val snap = Matcher.threadSnapshot(load("ig458_thread_1to1_reels"), detectPosts = true)!!
        assertEquals(listOf("REEL|creator1|", "REEL|creator2|"), snap.items.map { it.key })
        assertEquals(listOf(2, 0), snap.items.map { it.row })
        assertEquals(12, snap.rowCount)
        assertEquals(0..3, snap.visibleRows) // row 4 is attached but clipped to nothing
        assertFalse(snap.canScrollNewer)
        assertTrue(snap.canScrollOlder)
        assertFalse(snap.moreToLoad)
        assertTrue(snap.hasRows)
        assertTrue(snap.newestOnScreen)
        // The text card clipped off the top (inverted bounds) is not a candidate.
        assertTrue(snap.items.all { it.match.bounds.height > 0 })
    }

    @Test
    fun `skips what I sent and reads rows at the top of a chat`() {
        val snap = Matcher.threadSnapshot(load("ig458_thread_1to1_scrolled"), detectPosts = true)!!
        // creator2's reel sits on the right: sent by me.
        assertEquals(listOf("REEL|creator1|"), snap.items.map { it.key })
        assertEquals(listOf(9), snap.items.map { it.row })
        assertEquals(7..11, snap.visibleRows)
        assertTrue(snap.canScrollNewer)
        assertFalse(snap.canScrollOlder)
        assertTrue(snap.moreToLoad)
        assertFalse(snap.newestOnScreen)
    }

    @Test
    fun `posts are found only when enabled`() {
        val root = load("ig458_thread_group_post")
        val withPosts = Matcher.findMediaNodes(root, detectPosts = true)
        assertEquals(listOf(MediaType.POST), withPosts.map { it.type })
        assertEquals("POST|creator1|caption1", Matcher.signatureFor(withPosts[0].node, MediaType.POST))
        assertTrue(Matcher.findMediaNodes(root, detectPosts = false).isEmpty())
    }

    @Test
    fun `quoted story replies are not shared reels`() {
        val snap = Matcher.threadSnapshot(load("ig458_thread_story_reply"), detectPosts = true)!!
        assertEquals(listOf("REEL|creator1|", "REEL|creator2|"), snap.items.map { it.key })
        assertEquals(listOf(4, 2), snap.items.map { it.row })
    }

    @Test
    fun `legacy chat without row info still yields items`() {
        val snap = Matcher.threadSnapshot(load("legacy_thread_media"), detectPosts = true)!!
        assertEquals(listOf(MediaType.POST, MediaType.REEL), snap.items.map { it.match.type })
        assertEquals(listOf(null, null), snap.items.map { it.row })
        assertNull(snap.visibleRows)
        assertFalse(snap.hasRows)
        assertFalse(snap.newestOnScreen)
    }

    @Test
    fun `no snapshot outside a chat`() {
        assertNull(Matcher.threadSnapshot(load("ig458_inbox"), detectPosts = true))
        assertNull(Matcher.threadSnapshot(load("ig458_viewer_reel"), detectPosts = true))
    }

    // ---- Reactions ----------------------------------------------------------------------

    @Test
    fun `reads reactions from the pill under a card`() {
        val group = Matcher.findMediaNodes(load("ig458_thread_group_post"), detectPosts = true)
        assertEquals(Reaction.Emoji("😂"), Matcher.reactionFor(group.single().node))

        val oneToOne = Matcher.findMediaNodes(load("ig458_thread_1to1_reels"), detectPosts = true)
        // creator2's card has an (empty) "react" pill but no emoji: not a reaction.
        assertEquals(listOf(Reaction.None, Reaction.None), oneToOne.map { Matcher.reactionFor(it.node) })

        val legacy = Matcher.findMediaNodes(load("legacy_thread_media"), detectPosts = true).associateBy { it.type }
        assertEquals(Reaction.Emoji("😑"), Matcher.reactionFor(legacy.getValue(MediaType.POST).node))
        assertEquals(Reaction.None, Matcher.reactionFor(legacy.getValue(MediaType.REEL).node))
    }

    @Test
    fun `thread item caches its reaction`() {
        val item = Matcher.threadSnapshot(load("ig458_thread_group_post"), detectPosts = true)!!.items.single()
        assertNull(item.knownReaction)
        assertEquals(Reaction.Emoji("😂"), item.reaction())
        assertEquals(Reaction.Emoji("😂"), item.knownReaction)
    }

    // ---- Tap geometry -------------------------------------------------------------------

    @Test
    fun `taps land on the media, below the creator label`() {
        val reels = Matcher.findMediaNodes(load("ig458_thread_1to1_reels"), detectPosts = true)
        assertEquals(Bounds(168, 602, 678, 1520), Matcher.tapTargetBounds(reels[0].node))
        assertEquals(Bounds(204, 638, 642, 710), Matcher.cardLabelBounds(reels[0].node))

        val post = Matcher.findMediaNodes(load("ig458_thread_group_post"), detectPosts = true).single()
        // The post's picture, not the whole card (which includes the author row and caption).
        assertEquals(Bounds(168, 563, 888, 1452), Matcher.tapTargetBounds(post.node))
        assertNull(Matcher.cardLabelBounds(post.node))
    }

    @Test
    fun `diagnostics signal names the ids that matched`() {
        val reel = Matcher.findMediaNodes(load("ig458_thread_1to1_reels"), detectPosts = true)[0]
        assertTrue(Matcher.signalFor(reel.node, MediaType.REEL).contains("reel_share_item_view"))
        val post = Matcher.findMediaNodes(load("ig458_thread_group_post"), detectPosts = true)[0]
        assertTrue(Matcher.signalFor(post.node, MediaType.POST).contains("media_container"))
    }

    // ---- The Compose chat (no ids inside the message list) ---------------------------------

    @Test
    fun `Compose chat - finds the list, the viewport and the received reel`() {
        val root = load("ig458_compose_thread")
        assertTrue(Matcher.isInDmThread(root))
        val list = Matcher.findThreadScrollable(root)!!
        assertEquals(65, list.rowCount)
        // Like the classic list it runs under the header and the composer; taps stay between.
        assertEquals(Bounds(0, 454, 1440, 2877), Matcher.threadContentViewport(root))
        assertEquals("[redacted]", Matcher.threadTitle(root))
        assertFalse(Matcher.looksLikeGroupThread(root))

        val snap = Matcher.threadSnapshot(root, detectPosts = true)!!
        // The reel at the top, on the right, is mine.
        assertEquals(listOf("REEL|creator1|"), snap.items.map { it.key })
        assertEquals(listOf(Bounds(168, 1887, 678, 2805)), snap.items.map { it.match.bounds })
        assertEquals(listOf<Int?>(null), snap.items.map { it.row })
        assertEquals(65, snap.rowCount)
        assertNull(snap.visibleRows)
        assertFalse(snap.hasRows)
        assertFalse(snap.canScrollNewer) // at the newest message
        assertTrue(snap.canScrollOlder)
        assertFalse(snap.moreToLoad)
    }

    @Test
    fun `Compose chat - taps land on the video, below the creator band`() {
        val reel = Matcher.findMediaNodes(load("ig458_compose_thread"), detectPosts = false).single()
        assertEquals(MediaType.REEL, reel.type)
        assertEquals(Bounds(168, 1887, 678, 2805), Matcher.tapTargetBounds(reel.node))
        assertEquals(Bounds(168, 1887, 678, 2079), Matcher.cardLabelBounds(reel.node))
        assertEquals(Reaction.None, Matcher.reactionFor(reel.node)) // an empty pill isn't a reaction
        assertTrue(Matcher.signalFor(reel.node, MediaType.REEL).startsWith("compose card"))
    }

    @Test
    fun `Compose chat - posts have their picture as the tap target and are found only when enabled`() {
        val root = load("ig458_compose_thread_scrolled")
        val posts = Matcher.findMediaNodes(root, detectPosts = true)
        assertEquals(listOf(MediaType.POST, MediaType.POST), posts.map { it.type })
        // The first is cut off under the header; the second is whole.
        assertEquals("POST|creator2|caption2 lorem ipsum dol", Matcher.signatureFor(posts[1].node, MediaType.POST))
        assertEquals(Bounds(168, 641, 888, 1541), Matcher.tapTargetBounds(posts[1].node))
        assertNull(Matcher.cardLabelBounds(posts[1].node))
        // My reel on the right is skipped, and without posts nothing is left.
        assertTrue(Matcher.findMediaNodes(root, detectPosts = false).isEmpty())
        val snap = Matcher.threadSnapshot(root, detectPosts = true)!!
        assertTrue(snap.canScrollNewer)
        assertTrue(snap.canScrollOlder)
    }

    @Test
    fun `Compose chat - quoted replies are not shares, and reactions are read from the pill`() {
        val root = load("ig458_compose_thread_replies")
        val snap = Matcher.threadSnapshot(root, detectPosts = true)!!
        assertEquals(listOf("REEL|creator1|"), snap.items.map { it.key })
        assertEquals(listOf(Bounds(168, 328, 678, 1246)), snap.items.map { it.match.bounds })

        // My own reel (bottom row) carries a 😂 — read it through the card in its row.
        val list = Matcher.findThreadScrollable(root)!!
        val mine = (0 until list.childCount).mapNotNull { list.child(it)?.let(ComposeChat::cardIn) }
            .single { it.bounds().exactCenterX > root.bounds().exactCenterX }
        assertEquals(Reaction.Emoji("😂"), Matcher.reactionFor(mine))
    }

    @Test
    fun `Compose chat - tells a group by its reaction pills and seen avatars`() {
        // Pills that show who reacted (an avatar beside the emoji), "seen by" stacked avatars.
        val group = load("ig458_compose_group")
        assertTrue(Matcher.looksLikeGroupThread(group))
        // One-to-one pills hold only the emoji.
        assertFalse(Matcher.looksLikeGroupThread(load("ig458_compose_thread")))
        assertFalse(Matcher.looksLikeGroupThread(load("ig458_compose_thread_scrolled")))
        assertFalse(Matcher.looksLikeGroupThread(load("ig458_compose_thread_replies")))

        // Captured with uiautomator: no scroll state, but the shares read the same.
        val snap = Matcher.threadSnapshot(group, detectPosts = true)!!
        assertEquals(listOf("REEL|creator1|"), snap.items.map { it.key }) // creator2's is mine
        assertEquals(Reaction.None, snap.items.single().reaction())
        val reel = snap.items.single().match.node
        assertEquals(Bounds(168, 1593, 678, 2511), Matcher.tapTargetBounds(reel))
        assertEquals(Bounds(168, 1593, 678, 1785), Matcher.cardLabelBounds(reel))

        // Mid-chat in the same group, captured by the service: only a reacted pill tells.
        val scrolled = load("ig458_compose_group_scrolled")
        assertTrue(Matcher.looksLikeGroupThread(scrolled))
        val mid = Matcher.threadSnapshot(scrolled, detectPosts = true)!!
        assertEquals(83, mid.rowCount)
        assertTrue(mid.canScrollNewer && mid.canScrollOlder)
        assertEquals(listOf(MediaType.REEL, MediaType.REEL), mid.items.map { it.match.type })
        assertEquals(listOf(Reaction.Emoji("😂"), Reaction.None), mid.items.map { it.reaction() })
    }

    @Test
    fun `Compose chat - the viewer is the same as in the classic chat`() {
        assertEquals("creator1", Matcher.viewerAuthor(load("ig458_compose_viewer_reel")))
        assertNull(Matcher.threadSnapshot(load("ig458_compose_viewer_reel"), detectPosts = true))
    }

    @Test
    fun `Compose chat - row signatures leave out rows cut off by the list's edges`() {
        val rows = Matcher.rowSignatures(load("ig458_compose_thread"))!!
        // 7 rows, the first cut off at the top of the list.
        assertEquals(6, rows.size)
        assertEquals(Bounds(0, 788, 1440, 1107), rows.first().bounds)
        assertEquals(rows, Matcher.rowSignatures(load("ig458_compose_thread")))
        assertNull(Matcher.rowSignatures(load("ig458_feed")))
    }

    // ---- Instagram 460 (Compose chat, View-based header with ids) ----------------------------

    @Test
    fun `460 - reads the chat below its header`() {
        val root = load("ig460_compose_group")
        assertEquals("[redacted]", Matcher.threadTitle(root))
        assertEquals(Bounds(0, 327, 1344, 2722), Matcher.threadContentViewport(root))
        val snap = Matcher.threadSnapshot(root, detectPosts = true)!!
        assertEquals(listOf("REEL|creator1|"), snap.items.map { it.key })
        assertEquals(Bounds(168, 585, 678, 1503), Matcher.tapTargetBounds(snap.items.single().match.node))
        assertEquals(Bounds(168, 585, 678, 777), Matcher.cardLabelBounds(snap.items.single().match.node))
        assertFalse(snap.canScrollNewer)
        assertTrue(snap.canScrollOlder)
    }

    @Test
    fun `460 - a card cut off by the header keeps its type but not its creator`() {
        val snap = Matcher.threadSnapshot(load("ig460_compose_group_scrolled"), detectPosts = true)!!
        assertEquals(listOf("REEL||", "REEL|creator1|"), snap.items.map { it.key })
        assertEquals(listOf(Bounds(168, 327, 678, 661), Bounds(168, 1903, 678, 2821)), snap.items.map { it.match.bounds })
        assertTrue(snap.canScrollNewer && snap.canScrollOlder)
    }

    @Test
    fun `460 - a group is told by the two members' pictures in its header`() {
        // No reactions or seen-by avatars among these messages: only the header tells.
        val root = load("ig460_compose_group_scrolled")
        assertFalse(ComposeChat.looksLikeGroup(Matcher.findThreadScrollable(root)!!))
        assertTrue(Matcher.looksLikeGroupThread(root))
        assertTrue(Matcher.looksLikeGroupThread(load("ig460_compose_group")))
    }

    @Test
    fun `460 - the viewer reads as before`() {
        assertEquals("creator1", Matcher.viewerAuthor(load("ig460_viewer_reel")))
    }

    @Test
    fun `list fingerprint changes with scroll position`() {
        val bottom = Matcher.listFingerprint(load("ig458_thread_1to1_reels"))
        val top = Matcher.listFingerprint(load("ig458_thread_1to1_scrolled"))
        assertNotNull(bottom)
        assertTrue(bottom != top)
        assertNull(Matcher.listFingerprint(load("ig458_feed")))
    }
}
