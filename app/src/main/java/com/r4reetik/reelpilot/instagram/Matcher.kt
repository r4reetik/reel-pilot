package com.r4reetik.reelpilot.instagram

import com.r4reetik.reelpilot.core.Bounds
import com.r4reetik.reelpilot.core.UiNode
import com.r4reetik.reelpilot.core.walk
import kotlin.math.abs

/**
 * Every Instagram-specific reading of the screen. The ids it keys off live in [IgIds];
 * this object turns them into answers ("is this a chat?", "which shared reels are on
 * screen?", "has the user reacted to this one?").
 *
 * Reads go through [UiNode.findById] — one cross-process call that returns fresh results —
 * instead of walking the tree: while a reel plays, Instagram constantly invalidates the
 * accessibility cache and a walk measured 150–700 ms, against a few ms for an id search.
 *
 * If detection breaks after an Instagram update, see docs/INSTAGRAM_UI.md: capture the
 * screen (Settings → long-press the version → Diagnostics), find the renamed id, add it to
 * the role in [IgIds], and add the capture to the test fixtures.
 */
object Matcher {

    // ---------------------------------------------------------------------------------
    // Which screen is this?
    // ---------------------------------------------------------------------------------

    /** Foreground package is Instagram. Cheapest possible check. */
    fun isInstagramPackage(packageName: CharSequence?): Boolean = packageName?.toString() == IgIds.PACKAGE

    /**
     * Inside a DM chat: the message list (classic, or the Compose one Instagram is testing)
     * plus at least one other piece of chat chrome (the composer or the chat header). Two
     * independent signals keep it conservative — no other Instagram screen has the list —
     * while tolerating either one being renamed or missing (e.g. a chat you can't reply to
     * has no composer).
     */
    fun isInDmThread(root: UiNode?): Boolean {
        root ?: return false
        if (!hasChatList(root)) return false
        return has(root, IgIds.COMPOSER_INPUT) || has(root, IgIds.THREAD_HEADER) || has(root, IgIds.COMPOSER_BAR)
    }

    /** Either chat's message list is on screen: the kind seen last is looked for first. */
    private fun hasChatList(root: UiNode): Boolean {
        val first = if (composeSeenLast) IgIds.MESSAGE_LIST_COMPOSE else IgIds.MESSAGE_LIST
        val second = if (composeSeenLast) IgIds.MESSAGE_LIST else IgIds.MESSAGE_LIST_COMPOSE
        if (has(root, first)) return true
        if (!has(root, second)) return false
        composeSeenLast = !composeSeenLast
        return true
    }

    /**
     * Whether the last chat list found was the Compose one. Only decides which of the two
     * lists is looked for first: every id search is a call into Instagram that walks its
     * whole view tree (~2 ms each), and a look makes several.
     */
    @Volatile
    private var composeSeenLast = false

    /** Is any of Instagram's reel viewers open (DM or feed)? Diagnostics only. */
    fun isReelViewerOpen(root: UiNode?): Boolean =
        root != null && (has(root, IgIds.CLIPS_PAGER) || has(root, IgIds.VIEWER_REPLY_BAR))

    /**
     * Is the full-screen viewer opened FROM A CHAT showing? Keyed off its "Reply to <name>"
     * bar / message composer, which the feed's own reel viewer doesn't have (the clips pager
     * alone isn't enough). Since v458 shared posts open in the same viewer as reels.
     */
    fun isDmMediaViewer(root: UiNode?): Boolean =
        root != null && (has(root, IgIds.VIEWER_REPLY_BAR) || has(root, IgIds.VIEWER_COMPOSER))

    /** Is Instagram's story viewer showing? (Never a DM reel/post viewer — see [classify].) */
    fun isStoryViewer(root: UiNode?): Boolean = root != null && has(root, IgIds.STORY_VIEWER)

    /**
     * Classify the current window — the hot path, polled several times a second while
     * Instagram is active and by the Navigator while it waits for a screen change. Viewer
     * first (the more specific surface). A handful of id lookups, one call each.
     */
    fun classify(root: UiNode?): DmScreen = when {
        root == null -> DmScreen.NONE
        isDmMediaViewer(root) -> if (isStoryViewer(root)) DmScreen.STORY else DmScreen.VIEWER
        isInDmThread(root) -> DmScreen.THREAD
        else -> DmScreen.NONE
    }

    // ---------------------------------------------------------------------------------
    // The open viewer
    // ---------------------------------------------------------------------------------

    /**
     * Author of the reel/post open in the full-screen DM viewer, or null if it can't be read.
     * The Navigator uses it to re-sync with what the user is ACTUALLY watching — they may
     * have opened it by hand — so Next/Previous step from the visible item. Falls back to
     * the media's description, "Reel by <author>. Double tap…".
     */
    fun viewerAuthor(root: UiNode?): String? {
        root ?: return null
        textOf(root, IgIds.VIEWER_AUTHOR)?.let { return it }
        val desc = first(root, IgIds.VIEWER_MEDIA)?.contentDescription ?: return null
        return MEDIA_BY.find(desc)?.groupValues?.get(1)
    }

    /** "Reel by some.creator. Double tap…" → "some.creator" (usernames have no spaces). */
    private val MEDIA_BY = Regex("""^(?:Reel|Post|Photo|Video|Carousel) by (\S+?)\.(?:\s|$)""")

    /** The author part of a [signatureFor] key ("REEL|author|caption" → "author"). */
    fun authorOfSignature(key: String): String = key.split('|').getOrNull(1).orEmpty()

    // ---------------------------------------------------------------------------------
    // The chat
    // ---------------------------------------------------------------------------------

    /**
     * The chat's name from its header, or null. Where the header is drawn with Compose (v458)
     * the title has no id, so this takes the first text inside the header (the name sits
     * above the username / "Active now" line); elsewhere it's `header_title`.
     */
    fun threadTitle(root: UiNode?): String? {
        root ?: return null
        textOf(root, IgIds.HEADER_TITLE)?.let { return it }
        val header = first(root, IgIds.THREAD_HEADER) ?: return null
        return header.walk(maxNodes = MAX_HEADER_NODES, maxDepth = MAX_HEADER_DEPTH)
            .mapNotNull { (node, _) -> node.text?.trim()?.takeUnless { it.isEmpty() } }
            .firstOrNull()
    }

    /**
     * Does the open chat look like a GROUP? True on any group tell (see [IgIds]): two members'
     * pictures in the header, or something in the messages that only a group has. A group
     * with its own photo can show none of them on a given screen (no reactions, no sender
     * names in view), so callers should remember a positive answer per chat rather than
     * trust a single negative.
     */
    fun looksLikeGroupThread(root: UiNode?): Boolean {
        root ?: return false
        if (hasTwoHeaderPictures(root)) return true
        // The Compose chat: by its structure (it has no ids).
        findThreadScrollable(root)?.takeIf(::isComposeList)?.let { return ComposeChat.looksLikeGroup(it) }
        if (has(root, IgIds.REACTORS) || has(root, IgIds.GROUP_SEEN)) return true
        // A sender-name row sits directly in the message list. Cards can carry their own
        // `username` ids (e.g. a shared profile), so check where it is.
        val listIds = IgIds.MESSAGE_LIST.full
        return all(root, IgIds.SENDER_NAME).any { it.parent()?.viewId in listIds }
    }

    /**
     * Two same-size pictures in the header, one offset from the other: two members of a group.
     * (A one-to-one chat has one, which a frame or a story ring may surround.)
     */
    private fun hasTwoHeaderPictures(root: UiNode): Boolean {
        val pictures = all(root, IgIds.HEADER_AVATAR).filter { it.className?.endsWith("ImageView") == true }.map { it.bounds() }
        return pictures.indices.any { a ->
            (a + 1 until pictures.size).any { b ->
                val (p, q) = pictures[a] to pictures[b]
                !p.isEmpty && abs(p.width - q.width) <= 4 && abs(p.height - q.height) <= 4 &&
                    maxOf(abs(p.centerX - q.centerX), abs(p.centerY - q.centerY)) > p.width / 8
            }
        }
    }

    /**
     * The chat's scrollable message list — the scroll target, and the base of the viewport.
     * In the Compose chat it's the first scrollable node inside its host ([ComposeChat]).
     */
    fun findThreadScrollable(root: UiNode?): UiNode? {
        root ?: return null
        val classic = { first(root, IgIds.MESSAGE_LIST) }
        val compose = { first(root, IgIds.MESSAGE_LIST_COMPOSE)?.let(ComposeChat::listIn) }
        val list = if (composeSeenLast) compose() ?: classic() else classic() ?: compose()
        if (list != null) composeSeenLast = isComposeList(list)
        return list
    }

    /** Is [list] (from [findThreadScrollable]) the Compose chat's list? */
    private fun isComposeList(list: UiNode): Boolean = list.viewId !in IgIds.MESSAGE_LIST.full

    /**
     * The message rows on screen as (bounds, content hash), for measuring how far the list
     * moved across one of Reel Pilot's own scrolls in a chat that doesn't number its rows
     * (see [ListShift]). Rows cut off by the list's edges are left out: their visible part
     * changes as they move. Reads every row's subtree, so it's only called around scrolls.
     */
    fun rowSignatures(root: UiNode?): List<RowSignature>? {
        val list = findThreadScrollable(root) ?: return null
        val edges = list.bounds()
        val out = ArrayList<RowSignature>(list.childCount)
        for (i in 0 until list.childCount) {
            val row = list.child(i, prefetch = false) ?: continue
            row.refresh()
            val b = row.bounds()
            if (b.isEmpty || b.top <= edges.top || b.bottom >= edges.bottom) continue
            var hash = 17
            for ((node, depth) in row.walk(maxNodes = MAX_ROW_NODES, maxDepth = MAX_ROW_DEPTH)) {
                hash = 31 * hash + depth
                hash = 31 * hash + (node.className?.hashCode() ?: 0)
                hash = 31 * hash + (node.text?.hashCode() ?: 0)
                hash = 31 * hash + (node.contentDescription?.hashCode() ?: 0)
            }
            out.add(RowSignature(b, hash))
        }
        return out
    }

    /**
     * A cheap "where is the list scrolled to" reading — the row and top edge of each message
     * on screen — compared across polls to tell when a scroll has settled. Children are
     * refreshed so a stale cached position can't look settled.
     */
    fun listFingerprint(root: UiNode?): String? {
        val list = findThreadScrollable(root) ?: return null
        return buildString {
            for (i in 0 until list.childCount) {
                val child = list.child(i, prefetch = false) ?: continue
                child.refresh()
                append(child.rowIndex).append(':').append(child.bounds().top).append(',')
            }
        }
    }

    /**
     * Is Instagram showing its "load older messages" row? Present only near the top while
     * OLDER history remains to fetch (it auto-loads and vanishes). Distinguishes "still
     * loading — keep waiting" from "true start of the conversation — stop".
     */
    fun hasMoreToLoad(root: UiNode?): Boolean = root != null && has(root, IgIds.LOAD_MORE)

    /**
     * The TAPPABLE content area of the chat: the message list clamped to sit below the header
     * and above the composer bar. The composer overlaps the bottom of the list, so a card
     * scrolled into that band is on screen but NOT tappable — a tap there lands on the
     * composer. Navigation uses this to pick the tap point and to judge visibility.
     */
    fun threadContentViewport(root: UiNode?): Bounds? {
        root ?: return null
        return contentViewport(root, findThreadScrollable(root) ?: return null)
    }

    /** [threadContentViewport] for a [list] already found. */
    private fun contentViewport(root: UiNode, list: UiNode): Bounds {
        var vp = list.bounds()
        first(root, IgIds.THREAD_HEADER)?.bounds()?.let { r ->
            if (r.bottom in (vp.top + 1) until vp.bottom) vp = vp.withTop(r.bottom)
        }
        first(root, IgIds.COMPOSER_BAR)?.bounds()?.let { r ->
            if (r.top in (vp.top + 1) until vp.bottom) vp = vp.withBottom(r.top)
        }
        return vp
    }

    /**
     * Shared reel/post cards on screen. Honors [detectPosts]: when false, only reels.
     *
     *  - A card is a REEL if it contains `reel_share_item_view`; otherwise a wide card with a
     *    media frame/picture is a POST. Other cards (links, profiles, "Message unavailable")
     *    are ignored.
     *  - Story-reaction cards look like reel cards but open a story: skipped.
     *  - Quoted reply previews are skipped (a quote of an earlier share, not a new one).
     *  - Only RECEIVED shares: Instagram puts what YOU sent on the right and what you
     *    received on the left, so cards centred right of the window's centre are skipped.
     */
    fun findMediaNodes(root: UiNode?, detectPosts: Boolean): List<MediaMatch> {
        if (root == null) return emptyList()
        if (!has(root, IgIds.MESSAGE_LIST)) {
            findThreadScrollable(root)?.let { list -> return mediaIn(root, list, detectPosts) }
        }
        return classicMediaNodes(root, detectPosts)
    }

    /** [findMediaNodes] for a [list] already found. */
    private fun mediaIn(root: UiNode, list: UiNode, detectPosts: Boolean): List<MediaMatch> =
        if (isComposeList(list)) {
            ComposeChat.mediaNodes(list, root.bounds().exactCenterX, detectPosts)
        } else {
            classicMediaNodes(root, detectPosts)
        }

    private fun classicMediaNodes(root: UiNode, detectPosts: Boolean): List<MediaMatch> {
        val windowCenterX = root.bounds().exactCenterX
        val quotes = all(root, IgIds.REPLY_CONTEXT).map { it.bounds() }
        val matches = ArrayList<MediaMatch>()
        for (node in all(root, IgIds.CARD_PORTRAIT) + all(root, IgIds.CARD_GENERIC)) {
            val bounds = node.bounds()
            if (bounds.width <= 0 || bounds.height <= 0) continue
            if (bounds.exactCenterX > windowCenterX) continue // sent by me
            if (quotes.any { it.contains(bounds) }) continue // quoted in a reply
            val type = when {
                has(node, IgIds.REEL_ITEM) -> {
                    if (has(node, IgIds.STORY_REACTION)) continue // a story reaction, not a reel
                    MediaType.REEL
                }
                has(node, IgIds.MEDIA_CONTAINER) || has(node, IgIds.MEDIA_IMAGE) -> MediaType.POST
                else -> continue // not a media share
            }
            if (type == MediaType.POST && !detectPosts) continue
            matches.add(MediaMatch(node, type, bounds))
        }
        return matches
    }

    /**
     * Everything the Navigator needs from one look at the chat: the received shared items
     * (top → bottom) with identity key and list ROW, the tappable viewport, and whether the
     * list can scroll further either way.
     *
     * Rows come from the list's collection info (RecyclerView adapter positions; newest =
     * 0). Two reels from the same creator have identical keys — a reel card carries nothing
     * but the creator — so the row is what tells them apart. The list's children are
     * refreshed because the cache can hold pre-scroll bounds for a moment after a scroll.
     * [ThreadSnapshot.visibleRows] counts only rows with some height on screen. The Compose
     * chat reports no rows at all: its items have a null row, and the Navigator tells them
     * apart by position instead.
     */
    fun threadSnapshot(root: UiNode, detectPosts: Boolean): ThreadSnapshot? {
        val list = findThreadScrollable(root) ?: return null
        val rows = ArrayList<Pair<Bounds, Int>>(list.childCount)
        for (i in 0 until list.childCount) {
            val child = list.child(i, prefetch = false) ?: continue
            child.refresh()
            val row = child.rowIndex ?: continue
            val bounds = child.bounds()
            // The list keeps a row or two attached just off screen; their bounds come back
            // clipped to nothing (inverted). They aren't on screen, so they don't count.
            if (bounds.height <= 0) continue
            rows.add(bounds to row)
        }
        val items = AnchorMath.sortedTopToBottom(mediaIn(root, list, detectPosts)) { it.bounds }.map { match ->
            val centerY = match.bounds.exactCenterY
            val row = rows.firstOrNull { (b, _) -> centerY >= b.top && centerY < b.bottom }?.second
            ThreadItem(match, signatureFor(match.node, match.type), row)
        }
        return ThreadSnapshot(
            items = items,
            viewport = contentViewport(root, list),
            rowCount = list.rowCount,
            visibleRows = if (rows.isEmpty()) null else rows.minOf { it.second }..rows.maxOf { it.second },
            canScrollNewer = list.canScrollForward,
            canScrollOlder = list.canScrollBackward,
            // The load-more row is a row of the classic list; nothing in the Compose one has an id.
            moreToLoad = !isComposeList(list) && hasMoreToLoad(root),
            listBounds = list.bounds(),
        )
    }

    /**
     * Best-effort reaction for a media card: climb to its message row and look at the
     * reaction pill. An emoji image means a reaction exists; the emoji itself is that image's
     * (or its parent's) content description.
     */
    fun reactionFor(mediaNode: UiNode): Reaction {
        if (ComposeChat.isCard(mediaNode)) return ComposeChat.reaction(mediaNode)
        val row = ancestor(mediaNode, IgIds.MESSAGE_ROW, maxClimb = 6) ?: mediaNode
        if (!has(row, IgIds.REACTIONS_PILL)) return Reaction.None
        val emojiImage = first(row, IgIds.REACTION_EMOJI) ?: return Reaction.None
        val desc = emojiImage.contentDescription?.trim().takeUnless { it.isNullOrBlank() }
            ?: emojiImage.parent()?.contentDescription?.trim()
        return when {
            desc.isNullOrBlank() -> Reaction.UnknownReaction
            looksLikeEmoji(desc) -> Reaction.Emoji(desc)
            else -> Reaction.UnknownReaction
        }
    }

    /**
     * Identity key for a media item: type + author + a caption snippet (posts only; reel
     * cards have no caption). Two items can collide (two reels by one creator) — the
     * Navigator tells those apart by row.
     */
    fun signatureFor(mediaNode: UiNode, type: MediaType): String {
        if (ComposeChat.isCard(mediaNode)) return ComposeChat.signature(mediaNode, type)
        val author = textOf(mediaNode, if (type == MediaType.REEL) IgIds.REEL_AUTHOR else IgIds.POST_AUTHOR).orEmpty()
        val caption = if (type == MediaType.POST) textOf(mediaNode, IgIds.POST_CAPTION)?.take(24).orEmpty() else ""
        return "$type|$author|$caption"
    }

    /** Which signal classified [node] as [type] (diagnostics only). Mirrors [findMediaNodes]. */
    fun signalFor(node: UiNode, type: MediaType): String = when {
        ComposeChat.isCard(node) -> "compose card + side buttons, " + if (type == MediaType.REEL) "video fills the card" else "picture inside the card"
        else -> classicSignal(node, type)
    }

    private fun classicSignal(node: UiNode, type: MediaType): String = when (type) {
        MediaType.REEL -> "${IgIds.CARD_PORTRAIT.primary}/${IgIds.CARD_GENERIC.primary} + ${IgIds.REEL_ITEM.primary}"
        MediaType.POST -> {
            val media = if (has(node, IgIds.MEDIA_CONTAINER)) IgIds.MEDIA_CONTAINER else IgIds.MEDIA_IMAGE
            "${IgIds.CARD_GENERIC.primary} + ${media.primary}"
        }
    }

    /**
     * Screen bounds of the element to tap to OPEN the share: the inner media frame / picture
     * / reel item (what a finger lands on), else the card itself. A real tap gesture there
     * opens the viewer; ACTION_CLICK on the card's clickable ancestor does not.
     */
    fun tapTargetBounds(mediaNode: UiNode): Bounds {
        if (ComposeChat.isCard(mediaNode)) return ComposeChat.read(mediaNode).media
        val inner = first(mediaNode, IgIds.MEDIA_CONTAINER)
            ?: first(mediaNode, IgIds.MEDIA_IMAGE)
            ?: first(mediaNode, IgIds.REEL_ITEM)
        return (inner ?: mediaNode).bounds()
    }

    /** Bounds of the creator label drawn over the top of a reel card, if any. */
    fun cardLabelBounds(mediaNode: UiNode): Bounds? =
        if (ComposeChat.isCard(mediaNode)) ComposeChat.read(mediaNode).label else first(mediaNode, IgIds.REEL_LABEL)?.bounds()

    // ---------------------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------------------

    private fun all(root: UiNode, role: IgIds.Role): List<UiNode> {
        for (id in role.full) {
            val found = root.findById(id)
            if (found.isNotEmpty()) return found
        }
        return emptyList()
    }

    private fun has(root: UiNode, role: IgIds.Role): Boolean = role.full.any { root.findById(it).isNotEmpty() }

    private fun first(root: UiNode, role: IgIds.Role): UiNode? = all(root, role).firstOrNull()

    private fun textOf(root: UiNode, role: IgIds.Role): String? =
        first(root, role)?.text?.trim()?.takeUnless { it.isEmpty() }

    /** Walk up at most [maxClimb] parents looking for one in [role]. */
    private fun ancestor(node: UiNode, role: IgIds.Role, maxClimb: Int): UiNode? {
        var current = node.parent()
        var climbed = 0
        while (current != null && climbed < maxClimb) {
            if (current.viewId in role.full) return current
            current = current.parent()
            climbed++
        }
        return null
    }

    /** A description "looks like" an emoji if it contains a symbol codepoint (arrows and up). */
    internal fun looksLikeEmoji(text: String): Boolean = text.codePoints().anyMatch { it >= 0x2190 }

    private const val MAX_ROW_NODES = 40
    private const val MAX_ROW_DEPTH = 8
    private const val MAX_HEADER_NODES = 40
    private const val MAX_HEADER_DEPTH = 8
}
