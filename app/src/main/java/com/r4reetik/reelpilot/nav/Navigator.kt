package com.r4reetik.reelpilot.nav

import com.r4reetik.reelpilot.core.Bounds
import com.r4reetik.reelpilot.core.Logger
import com.r4reetik.reelpilot.core.UiNode
import com.r4reetik.reelpilot.instagram.AnchorMath
import com.r4reetik.reelpilot.instagram.DmScreen
import com.r4reetik.reelpilot.instagram.ListShift
import com.r4reetik.reelpilot.instagram.Matcher
import com.r4reetik.reelpilot.instagram.Reaction
import com.r4reetik.reelpilot.instagram.RowSignature
import com.r4reetik.reelpilot.instagram.ThreadItem
import com.r4reetik.reelpilot.instagram.ThreadSnapshot
import kotlin.math.abs
import kotlin.math.sign

/**
 * Steps through the reels/posts other people shared in the open DM chat. "Newer" = toward
 * the bottom of the chat, "older" = toward the top.
 *
 *  - [play] — the floating PLAY BUTTON, tapped in the chat: opens the bottom-most fully
 *    visible shared item in Instagram's full-screen viewer.
 *  - [stepForward] / [stepBackward] — Next / Previous (pill or volume keys), pressed in the
 *    viewer: close the viewer, find the neighbour in the chat, open it.
 *
 * Presses that arrive while a step is running are not dropped: before the open tap they add
 * to (or cancel) the current step, so › › skips straight to the second reel; after it they
 * queue a follow-up step. The controls stay touchable throughout, so a fast second tap can
 * never fall through to Instagram's chat underneath.
 *
 * Positions are tracked by the message list's ROW index ([ThreadItem.row]; newest = 0) plus
 * an identity key. Rows are what tell two reels from the same creator apart — their cards
 * are otherwise identical. Where Instagram reports no rows (its Compose chat), an item is
 * tracked by its key and where it is on screen, and the Navigator measures how far each of
 * its own scrolls moved the list ([ListShift]) to keep that position current.
 *
 * It never taps outside the chat's visible message area: a tap there could land on the
 * header's call buttons or in the composer.
 *
 * Every wait is paced by the screen, not a fixed delay: after closing the viewer we proceed
 * as soon as the chat is back; after a scroll, as soon as the list stops moving; after the
 * open tap, as soon as the viewer shows. Everything runs on the [scheduler]'s thread except
 * reading the opened item's reaction for the pill, which runs on the [worker] so the open
 * tap never waits for it. Nodes are re-read every time (they go stale across waits).
 *
 * "Unreacted only" ([NavSettings.unreactedOnly]) skips items that carry a reaction — in
 * one-to-one chats only, since in a group the reaction could be anyone's. There, each
 * candidate's reaction is read before choosing it, so steps take longer.
 */
class Navigator(
    private val device: Device,
    private val controls: NavControls,
    private val settings: NavSettings,
    private val scheduler: Scheduler,
    private val worker: Worker,
) {

    /**
     * An item's identity: its key, its list row with the row count it was read at, and where
     * its card was on screen ([at]) — what tells items apart in a list without rows. An edge
     * cut off by the list ([topCut], [bottomCut]) only bounds where the card's real edge is.
     * After moves that couldn't be measured exactly, the card is likely at [at] but may be
     * anywhere from [lo] to [hi] px off it, give or take [slack].
     */
    private data class Cursor(
        val key: String,
        val row: Int?,
        val rowCount: Int?,
        val at: Bounds? = null,
        val topCut: Boolean = false,
        val bottomCut: Boolean = false,
        val slack: Int = POSITION_TOLERANCE_PX,
        val lo: Int = 0,
        val hi: Int = 0,
    )

    /**
     * One of our own scrolls of a list without rows, to follow at the next look
     * ([followOwnScroll]): the rows on screen before it, which way the content went, and for
     * a page scroll how far a page can go (null: it was showing a card).
     */
    private class OwnScroll(val rows: List<RowSignature>?, val contentDown: Boolean, val page: IntRange?, val listHeight: Int)

    /** What lies beyond the opened item, for dimming the pill's chevrons. */
    private data class Ends(val newer: Boolean, val older: Boolean)

    /** The item last opened by a step; null until the first open (or after [reset]). */
    private var cursor: Cursor? = null

    /**
     * The reel on screen is the one we opened ([cursor]), so there's no need to read which
     * reel is open before stepping. Cleared when the user opens one by hand.
     */
    private var openedByUs = false

    private var busy = false

    /**
     * True while a cycle is running. The service freezes the overlay's mode meanwhile — a
     * step dips through the chat, and the pill must not flip to the play button for it.
     */
    val isBusy: Boolean get() = busy

    // ---- Per-cycle state ----------------------------------------------------------------
    /** Net steps requested this cycle: + newer, − older. Presses before the tap adjust it. */
    private var offset = 0

    /** Steps already walked past (items counted without being opened). */
    private var walked = 0

    /** The item the walk has reached; starts at [cursor]. */
    private var walk: Cursor? = null

    /** The open tap is out; presses from now on queue a follow-up cycle instead. */
    private var opening = false

    /** Net presses that arrived after the open tap. */
    private var queued = 0

    /** No more items existed in the requested direction (or the search was cancelled). */
    private var hitEnd = false

    /** This cycle came from the play button (no reel to return to). */
    private var playing = false

    /** Where this cycle's walk started — what ✕ returns to. */
    private var walkStart: Cursor? = null

    /** ✕ was pressed while searching: go back to [walkStart] at the next look. */
    private var cancelled = false

    /** Page scrolls this cycle (bounded by [MAX_PAGES_PER_STEP]). */
    private var pages = 0

    /** Scrolls spent bringing the chosen item into view (bounded by [MAX_VIEW_TRIES]). */
    private var viewTries = 0

    /** Looks at the chat this cycle (for the debug trace). */
    private var looks = 0

    /** Our last scroll of a list without row numbers, not yet followed. */
    private var ownScroll: OwnScroll? = null

    /**
     * How far a page scroll of a list without rows goes, once measured, and the list height
     * it was measured at. A page is the list's height less its padding (it runs on under the
     * header and the composer), which can't be read — but a page that overlaps shows it.
     */
    private var pageSize: Pair<Int, Int>? = null

    /** The item a show-on-screen was last asked for, and where it was: to notice it didn't move. */
    private var lastShown: Pair<String, Bounds>? = null

    /** Taps this cycle that opened something other than the viewer ([misfire]). */
    private var misfires = 0

    /** When a scroll last settled, and whether the last open tap came right after one. */
    private var settledAt = Long.MIN_VALUE / 2
    private var tapAfterScroll = false

    /**
     * Extra settle time for lists without rows, learned when a tap right after one of our
     * scrolls missed ([retryOpen]); kept for the service's life.
     */
    private var composeSettleExtraMs = 0L

    /**
     * Page older by jumping the list to a row ([pageOlder]) rather than by an animated
     * scroll. Switched off for good if a jump ever lands somewhere unexpected.
     */
    private var jumpPaging = true

    /** Rows on screen before the last jump, to check where it landed at the next look. */
    private var jumpedFrom: IntRange? = null

    /**
     * Items whose tap opened something other than the reel/post viewer (a story, a profile,
     * a link…). Never picked again until we leave the chat. Keyed "key#row".
     */
    private val unopenable = HashSet<String>()

    /** Chats (by header title) seen to be groups this session: "Unreacted only" never applies. */
    private val groupChats = HashSet<String>()

    /** This cycle skips items with a reaction ("Unreacted only" in a one-to-one chat). */
    private var unreactedOnly = false

    /** Reactions read this cycle, by "key#row". */
    private val reactionsSeen = HashMap<String, Reaction>()

    private var cycleStart = 0L

    // ---- The open in flight, and the reaction the pill shows for it ----------------------
    /** Bumped for every open tap; a reaction read for an older one is dropped. */
    private var openSeq = 0

    /** Reaction of the item being opened, once read; null while still reading. */
    private var openReaction: Reaction? = null

    /** Instagram's viewer has appeared for the current open. */
    private var openConfirmed = false

    /** The play button: open the bottom-most fully visible item. */
    fun play() {
        if (busy) return
        cursor = null
        begin(0, play = true)
    }

    /**
     * ✕ while a step is still searching (a long walk with "Unreacted only", say): stop and
     * re-open the reel we came from. False once the open tap is out — too late to cancel.
     */
    fun cancel(): Boolean {
        if (!busy || opening) return false
        cancelled = true
        trace("cancel requested")
        return true
    }

    fun stepForward() = press(NEWER)

    fun stepBackward() = press(OLDER)

    /** Drop the cursor so the next press re-anchors. Called when leaving the DM context. */
    fun reset() {
        cursor = null
        openedByUs = false
        unopenable.clear()
    }

    /** The viewer appeared without us — the user opened a reel by hand. */
    fun onViewerOpenedByHand() {
        openedByUs = false
    }

    /** Stop all pending work (service teardown). */
    fun destroy() {
        scheduler.cancelAll()
        worker.shutdown()
    }

    private fun press(delta: Int) {
        if (!busy) {
            begin(delta)
            return
        }
        if (opening) queued += delta else offset += delta
        trace("press $delta while busy (offset=$offset queued=$queued)")
    }

    /**
     * Screen bounds of the item the app currently considers "current" — the cursor if it's
     * on screen, otherwise the play-button anchor. Read-only; for the debug bounding box.
     */
    fun currentTargetBounds(root: UiNode): Bounds? {
        val snap = Matcher.threadSnapshot(root, settings.detectPosts) ?: return null
        cursor?.let { c -> itemAt(c, snap)?.let { return it.match.bounds } }
        return snap.items.getOrNull(anchorIndex(snap, snap.items))?.match?.bounds
    }

    // -------------------------------------------------------------------------------------
    // The cycle
    // -------------------------------------------------------------------------------------

    private fun begin(delta: Int, play: Boolean = false) {
        busy = true
        playing = play
        walkStart = null
        cancelled = false
        pages = 0
        viewTries = 0
        looks = 0
        jumpedFrom = null
        ownScroll = null
        lastShown = null
        misfires = 0
        offset = delta
        walked = 0
        walk = null
        opening = false
        queued = 0
        hitEnd = false
        unreactedOnly = false
        reactionsSeen.clear()
        cycleStart = scheduler.now()
        trace("begin $delta")
        controls.setBusy(true)
        runSafely {
            val root = device.root()
            when (Matcher.classify(root)) {
                DmScreen.THREAD -> resolve()
                DmScreen.VIEWER -> {
                    // Note WHICH reel is open before leaving it, so we step from the reel the
                    // user is actually watching (see sync) — unless we opened it ourselves.
                    val openAuthor = if (openedByUs) null else Matcher.viewerAuthor(root)
                    device.back()
                    awaitThread { resolve(viewerAuthor = openAuthor) }
                }
                DmScreen.NONE, DmScreen.STORY -> finish(success = false) // not in a chat or a reel
            }
        }
    }

    /**
     * One look at the chat: place the walk, advance it over whatever neighbours are on
     * screen, then open the target, scroll for more, or handle the edge.
     */
    private fun resolve(loadWaits: Int = 0, viewerAuthor: String? = null) {
        runSafely {
            val root = device.root()
            val snap = root?.let { Matcher.threadSnapshot(it, settings.detectPosts) }
            if (root == null || snap == null) {
                finish(success = false)
                return@runSafely
            }
            checkJumpLanding(snap)
            followOwnScroll(root, snap)
            if (walk == null) unreactedOnly = settings.unreactedOnly
            if (unreactedOnly && isGroupChat(root)) unreactedOnly = false
            trace(
                "look ${++looks}: ${snap.items.size} items, rows ${snap.visibleRows}" +
                    if (unreactedOnly) ", unreacted only" else "",
            )
            // Without rows, where each item and the walk are: what position matching works from.
            if (!snap.hasRows) {
                traceLazily {
                    "  at " + snap.items.joinToString { "${it.key}@${it.match.bounds.top}-${it.match.bounds.bottom}" } +
                        ", walk " + walk?.at?.let { "${it.top}-${it.bottom} ±${walk?.slack} ${walk?.lo}..${walk?.hi}" }
                }
            }

            val start = walk ?: startingPoint(snap, viewerAuthor)
            if (start == null) {
                finish(success = false) // play in a chat with no shared media
                return@runSafely
            }
            if (walkStart == null) walkStart = start
            walk = start

            if (cancelled) {
                cancelled = false
                if (playing) {
                    finish(success = false) // nothing to go back to — stay in the chat
                    return@runSafely
                }
                walk = walkStart
                walked = 0
                offset = 0
                hitEnd = true
                viewTries = 0
            }

            var remaining = offset - walked
            if (remaining != 0) {
                val dir = remaining.sign
                val ahead = itemsAhead(walk!!, dir, snap)
                val take = minOf(abs(remaining), ahead.size)
                if (take > 0) {
                    walk = ahead[take - 1].toCursor(snap)
                    walked += dir * take
                    remaining = offset - walked
                    viewTries = 0
                }
            }

            if (remaining == 0) {
                openWalkItem(root, snap)
                return@runSafely
            }
            // More items wanted beyond what's on screen: page that way (older: one instant jump).
            val dir = remaining.sign
            when {
                pages >= MAX_PAGES_PER_STEP -> atEdge(dir, loadWaits, snap, gaveUp = true)
                // The newest message is on screen: nothing newer exists, so don't scroll at all.
                // (Scrolling at the very bottom of a chat only nudges Instagram's vanish-mode
                // hint into view, and a tap during that nudge can miss.)
                dir == NEWER && snap.newestOnScreen -> atEdge(dir, loadWaits, snap, gaveUp = false)
                // Without rows, the list not offering a scroll is the same news.
                dir == NEWER && !snap.hasRows && !snap.canScrollNewer -> atEdge(dir, loadWaits, snap, gaveUp = false)
                dir == OLDER && pageOlder(root, snap) -> {
                    pages++
                    awaitScrollSettled(SHOW_FIRST_CHECK_MS) { resolve() }
                }
                scroll(root, dir, snap) -> {
                    pages++
                    awaitScrollSettled(settle = settleFor(snap)) { resolve() }
                }
                else -> atEdge(dir, loadWaits, snap, gaveUp = false)
            }
        }
    }

    /**
     * Where this cycle's walk starts: the cursor (re-based, synced with the open reel).
     * Without a cursor — the play button, or a step from a reel we didn't open (e.g. the
     * service restarted while it played) — the open reel if we know it, else the play anchor.
     */
    private fun startingPoint(snap: ThreadSnapshot, viewerAuthor: String?): Cursor? {
        cursor?.let { return sync(relocate(rebase(it, snap), snap), viewerAuthor, snap) }
        val watching = viewerAuthor?.let { a -> snap.items.lastOrNull { Matcher.authorOfSignature(it.key) == a } }
        if (watching != null) return watching.toCursor(snap)
        // The play button: the bottom-most fully visible item we'd step to. If none on screen
        // qualifies (only text showing, or all reacted), look older from the top of the
        // screen — i.e. play the most recent shared reel above.
        val eligible = snap.items.filter(::eligible)
        eligible.getOrNull(anchorIndex(snap, eligible))?.let { return it.toCursor(snap) }
        val top = snap.items.firstOrNull()?.toCursor(snap)
            ?: snap.visibleRows?.let { Cursor(key = NO_ITEM, row = it.last, rowCount = snap.rowCount) }
            ?: Cursor(key = NO_ITEM, row = null, rowCount = snap.rowCount).takeIf { !snap.hasRows && snap.canScrollOlder }
            ?: return null
        offset = OLDER
        return top
    }

    /**
     * Carry the cursor's row over to this snapshot. Messages that arrived while the reel was
     * open are inserted at row 0 and shift every row up by the change in row count; older
     * history (loaded only by scrolling) doesn't shift rows. Prefer whichever reading puts
     * the cursor's own key on screen.
     */
    private fun rebase(c: Cursor, snap: ThreadSnapshot): Cursor {
        val count = snap.rowCount
        if (!snap.hasRows || count == null || c.row == null || c.rowCount == null) return c
        val shift = count - c.rowCount
        val candidates = if (shift != 0) listOf(c.row + shift, c.row) else listOf(c.row)
        val row = candidates.firstOrNull { r -> snap.items.any { it.row == r && it.key == c.key } } ?: (c.row + shift)
        return c.copy(row = row, rowCount = count)
    }

    /**
     * In a list without rows, find the item we opened again after the viewer closed. Instagram
     * restores the chat's scroll, but a message that arrived meanwhile moves everything: if
     * nothing is where the cursor was, a single item with its key on screen is still it.
     */
    private fun relocate(c: Cursor, snap: ThreadSnapshot): Cursor {
        if (snap.hasRows || c.at == null || itemAt(c, snap) != null) return c
        val sameKey = snap.items.filter { sameItem(it.key, c.key) }
        return sameKey.singleOrNull()?.toCursor(snap) ?: c
    }

    /**
     * Re-align with the reel the user was watching ([viewerAuthor], read in the viewer). A
     * reel opened BY HAND, or a stale cursor, would otherwise make Next/Previous step from
     * the wrong place. Instagram restores the chat's scroll when the viewer closes, so the
     * reel that was open is on screen: keep the cursor if it's that author and on screen,
     * otherwise adopt the on-screen item by that author.
     */
    private fun sync(c: Cursor, viewerAuthor: String?, snap: ThreadSnapshot): Cursor {
        viewerAuthor ?: return c
        val byAuthor = snap.items.filter { Matcher.authorOfSignature(it.key) == viewerAuthor }
        if (byAuthor.isEmpty()) return c
        if (Matcher.authorOfSignature(c.key) == viewerAuthor && itemAt(c, snap)?.key == c.key) return c
        val adopted = byAuthor.last().toCursor(snap)
        Logger.d { "cursor re-synced to the open reel [${adopted.key}#${adopted.row}] (was [${c.key}#${c.row}])" }
        return adopted
    }

    /**
     * On-screen items beyond [from] in direction [dir] that we may step to, nearest first.
     * With rows this is exact even when [from] has scrolled off screen behind us (a page
     * scroll never skips a row). Without rows: by key and position ([itemAt]).
     */
    private fun itemsAhead(from: Cursor, dir: Int, snap: ThreadSnapshot): List<ThreadItem> {
        val items = snap.items // top → bottom = older → newer
        val fromRow = from.row
        val ahead = if (snap.hasRows && fromRow != null) {
            if (dir == NEWER) {
                items.filter { it.row!! < fromRow }.sortedByDescending { it.row }
            } else {
                items.filter { it.row!! > fromRow }.sortedBy { it.row }
            }
        } else {
            val at = itemAt(from, snap)
            val i = if (at == null) -1 else items.indexOfFirst { it === at }
            // Off screen: everything on screen the right side of where it is (all of it if unknown).
            val beyond = from.at?.let { at ->
                items.filter { if (dir == NEWER) it.match.bounds.centerY > at.centerY else it.match.bounds.centerY < at.centerY }
            } ?: items
            when {
                i < 0 -> if (dir == NEWER) beyond else beyond.reversed()
                dir == NEWER -> items.subList(i + 1, items.size)
                else -> items.subList(0, i).reversed()
            }
        }
        return ahead.filter(::eligible)
    }

    /**
     * May we step to [item]? Not one whose tap opened something else, and — with
     * "Unreacted only" — not one that has a reaction (reading it if not yet known).
     */
    private fun eligible(item: ThreadItem): Boolean =
        unopenableId(item.key, item.row) !in unopenable && (!unreactedOnly || reactionOf(item) == Reaction.None)

    /** [item]'s reaction, read once per cycle (the walk sees the same item in several looks). */
    private fun reactionOf(item: ThreadItem): Reaction {
        val reaction = reactionsSeen.getOrPut(idOf(item)) { item.reaction() }
        item.knownReaction = reaction
        return reaction
    }

    /**
     * Is the open chat a group? Remembered per chat for the session: a group with its own
     * photo can look one-to-one on a screen that happens to show no group tells.
     */
    private fun isGroupChat(root: UiNode): Boolean {
        val title = Matcher.threadTitle(root)
        if (title != null && title in groupChats) return true
        if (!Matcher.looksLikeGroupThread(root)) return false
        title?.let(groupChats::add)
        Logger.d { "group chat [$title]: \"Unreacted only\" doesn't apply" }
        return true
    }

    /**
     * The on-screen item [c] refers to, if visible: by row; in a list without rows, the item
     * with its key whose card is where the cursor's was.
     */
    private fun itemAt(c: Cursor, snap: ThreadSnapshot): ThreadItem? {
        if (snap.hasRows && c.row != null) return snap.items.firstOrNull { it.row == c.row }
        if (snap.hasRows || c.at == null) return snap.items.firstOrNull { it.key == c.key }
        return snap.items
            .filter { sameItem(it.key, c.key) }
            .mapNotNull { item -> positionError(item.toCursor(snap), c, snap.listBounds.height)?.let { item to it } }
            .minByOrNull { it.second }
            ?.first
    }

    /**
     * How far a reading of a card ([item]) is from where cursor [c] expects it, or null if it
     * can't be the same card. Each reading bounds how far the card really is from the
     * cursor's position: exactly where both saw an edge whole, on one side where the list cut
     * one off; the card can be no taller than the list; and the cursor's own range, give or
     * take its slack. Better matches have an offset they all allow inside the range itself,
     * then nearer the likeliest one. (A card cut off at the top before a page scroll can
     * show again cut off at the bottom.)
     */
    private fun positionError(item: Cursor, c: Cursor, maxHeight: Int): Long? {
        val a = item.at ?: return null
        val b = c.at ?: return null
        var from = c.lo - c.slack
        var to = c.hi + c.slack
        fun atLeast(v: Int) { from = maxOf(from, v) }
        fun atMost(v: Int) { to = minOf(to, v) }
        val top = a.top - b.top
        val bottom = a.bottom - b.bottom
        when {
            !c.topCut && !item.topCut -> { atLeast(top - EDGE_NOISE_PX); atMost(top + EDGE_NOISE_PX) }
            !c.topCut -> atMost(top) // the item's real top is above what it shows
            !item.topCut -> atLeast(top) // the cursor's was
        }
        when {
            !c.bottomCut && !item.bottomCut -> { atLeast(bottom - EDGE_NOISE_PX); atMost(bottom + EDGE_NOISE_PX) }
            !c.bottomCut -> atLeast(bottom)
            !item.bottomCut -> atMost(bottom)
        }
        atLeast(a.bottom - b.top - maxHeight)
        atMost(maxHeight + a.top - b.bottom)
        if (from > to) return null
        fun distance(lo: Int, hi: Int): Int = when {
            from > hi -> from - hi
            to < lo -> lo - to
            else -> 0
        }
        return distance(c.lo, c.hi).toLong() * 1_000_000 + distance(0, 0)
    }

    /**
     * Same item, as far as keys can tell: the same type, and author and caption equal where
     * both readings could see them (a card partly scrolled out of view loses one or both).
     */
    private fun sameItem(a: String, b: String): Boolean {
        if (a == b) return true
        val x = a.split('|')
        val y = b.split('|')
        if (x.size != y.size || x[0] != y[0]) return false
        return (1 until x.size).all { i -> x[i].isEmpty() || y[i].isEmpty() || x[i] == y[i] }
    }

    /**
     * After one of our own scrolls in a list without rows: move the walk's remembered
     * position by how far the list moved. Measured from the rows on screen before and after,
     * where they overlap. Otherwise: a page that could scroll on moved a page (between the
     * visible area's height and the list's, until one is measured); one that reached the end
     * moved up to that; showing a card moved it up to a screen.
     */
    private fun followOwnScroll(root: UiNode, snap: ThreadSnapshot) {
        val own = ownScroll ?: return
        ownScroll = null
        val after = Matcher.rowSignatures(root)
        val measured = if (own.rows != null && after != null) ListShift.estimate(own.rows, after) else null
        val sign = if (own.contentDown) 1 else -1
        val page = own.page
        val scrollsOn = if (own.contentDown) snap.canScrollOlder else snap.canScrollNewer
        val fullPage = page != null && scrollsOn
        val plausible = measured != null && measured * sign >= 0 &&
            abs(measured) <= (page?.last ?: own.listHeight) + PREDICTED_SLACK_PX &&
            (!fullPage || abs(measured) >= page!!.first - PREDICTED_SLACK_PX)
        if (plausible && fullPage) pageSize = abs(measured!!) to own.listHeight
        // Unmeasured, the move was still at least what the rows on screen allow.
        val least = if (own.rows != null && after != null) ListShift.leastMove(own.rows, after, snap.listBounds, own.contentDown) else 0
        val most = page?.last ?: own.listHeight
        // The likely move, the slack it adds, and how much further (signed) the real one may
        // be off it: on to the longest page; back toward the least for a page that hit the
        // end; on to a screen for a card shown (where the smallest move is the likeliest).
        val (shift, slack, range) = when {
            plausible -> Triple(measured, MEASURED_SLACK_PX, 0)
            fullPage -> Triple(sign * page!!.first, PREDICTED_SLACK_PX, sign * (page.last - page.first))
            page != null -> Triple(sign * most, PREDICTED_SLACK_PX, -sign * (most - least).coerceAtLeast(0))
            else -> Triple(sign * least, MEASURED_SLACK_PX, sign * (most - least).coerceAtLeast(0))
        }
        trace("list moved ${measured ?: "?"} → following $shift${if (range != 0) " (or up to $range more)" else ""}")
        fun move(c: Cursor?): Cursor? {
            val at = c?.at ?: return c
            return c.copy(
                at = Bounds(at.left, at.top + shift, at.right, at.bottom + shift),
                slack = minOf(c.slack + slack, MAX_SLACK_PX),
                lo = c.lo + minOf(0, range),
                hi = c.hi + maxOf(0, range),
            )
        }
        walk = move(walk)
        walkStart = move(walkStart)
        cursor = move(cursor)
    }

    /**
     * About to scroll a list without rows by a [page] or (not) just to show a card: note the
     * rows on screen, to measure the move after.
     */
    private fun beforeOwnScroll(root: UiNode, snap: ThreadSnapshot, contentDown: Boolean, page: Boolean) {
        if (snap.hasRows) return
        val listHeight = snap.listBounds.height
        val pages = if (!page) {
            null
        } else {
            pageSize?.takeIf { it.second == listHeight }?.first?.let { it..it }
                ?: minOf(snap.viewport.height, listHeight)..listHeight
        }
        ownScroll = OwnScroll(Matcher.rowSignatures(root), contentDown, pages, listHeight)
    }

    /** Open the walk's item — scrolling it into comfortable view first if needed. */
    private fun openWalkItem(root: UiNode, snap: ThreadSnapshot) {
        val start = walk
        if (start?.key == NO_ITEM) {
            // Play found no shared item older than the screen: put the chat back and stop.
            start.row?.let { scrollToRow(root, it) }
            finish(success = false)
            return
        }
        val target = walk?.let { itemAt(it, snap) }
        if (target != null && comfortablyVisible(target, snap.viewport)) {
            open(target, snap)
            return
        }
        if (viewTries >= MAX_VIEW_TRIES) {
            if (target != null) open(target, snap) else finish(success = false)
            return
        }
        viewTries++
        // Partly on screen: ask Instagram's list to show the card — it scrolls just enough,
        // instantly, instead of a whole animated page that overshoots. If the last such
        // request didn't move it (a list that thinks the card is already showing, e.g. one
        // running on under the header), tap what's visible rather than ask again.
        if (target != null) {
            val shown = idOf(target) to target.match.bounds
            if (lastShown == shown) {
                trace("show on screen didn't move [${target.key}] — tapping what's visible")
                open(target, snap)
                return
            }
            beforeOwnScroll(root, snap, contentDown = target.match.bounds.centerY < snap.viewport.centerY, page = false)
            if (showOnScreen(target)) {
                lastShown = shown
                awaitScrollSettled(SHOW_FIRST_CHECK_MS, settleFor(snap)) { resolve() }
                return
            }
            ownScroll = null
        }
        // Off screen with a known row: jump straight back to it (instant) — e.g. re-opening
        // the reel we came from after a long search found nothing.
        val row = walk?.row
        if (target == null && row != null && snap.hasRows && scrollToRow(root, row)) {
            awaitScrollSettled(SHOW_FIRST_CHECK_MS) { resolve() }
            return
        }
        // Otherwise page toward it.
        val dir = if (target != null) {
            if (target.match.bounds.centerY > snap.viewport.centerY) NEWER else OLDER
        } else {
            directionToward(walk, snap)
        }
        when {
            dir != 0 && scroll(root, dir, snap) -> awaitScrollSettled(settle = settleFor(snap)) { resolve() }
            target != null -> open(target, snap) // can't scroll any closer — tap what's visible
            else -> finish(success = false)
        }
    }

    /** Which way to scroll to reach an off-screen [c]: by row, or by where it is; 0 if unknown. */
    private fun directionToward(c: Cursor?, snap: ThreadSnapshot): Int {
        val at = c?.at
        if (c?.row == null && at != null) {
            return when {
                at.bottom <= snap.viewport.top -> OLDER
                at.top >= snap.viewport.bottom -> NEWER
                else -> 0
            }
        }
        val row = c?.row ?: return 0
        val rows = snap.visibleRows ?: return 0
        return when {
            row < rows.first -> NEWER
            row > rows.last -> OLDER
            else -> 0
        }
    }

    /**
     * No more items this way on screen and we can't (or may no longer) scroll. Going older,
     * Instagram may still be fetching history — keep the cycle (and the pill) alive and look
     * again. Otherwise trim the request to what exists: open the furthest item reached, or —
     * if there was nothing at all that way — re-open the item we came from (we closed the
     * viewer to look) and report the end. [gaveUp]: the page budget ran out, not the chat.
     */
    private fun atEdge(dir: Int, loadWaits: Int, snap: ThreadSnapshot, gaveUp: Boolean) {
        val canWait = !gaveUp && dir == OLDER &&
            (snap.moreToLoad || loadWaits < GRACE_LOAD_WAITS) &&
            loadWaits < MAX_LOAD_WAITS
        if (canWait) {
            trace("waiting for older messages (wait ${loadWaits + 1}, more=${snap.moreToLoad})")
            scheduler.post(LOAD_WAIT_MS) { resolve(loadWaits = loadWaits + 1) }
            return
        }
        val why = if (gaveUp) "gave up after $pages pages" else "edge reached"
        trace("$why going ${if (dir == NEWER) "newer" else "older"} (walked $walked of $offset)")
        controls.note("$why (walked $walked of $offset)")
        hitEnd = true
        offset = walked
        viewTries = 0
        resolve(loadWaits = loadWaits) // remaining is now 0 → opens the walk item
    }

    // -------------------------------------------------------------------------------------
    // Opening
    // -------------------------------------------------------------------------------------

    private fun open(item: ThreadItem, snap: ThreadSnapshot, attempt: Int = 0) {
        val target = item.toCursor(snap)
        // Only ever tap inside the chat's visible message area: outside it are the header
        // (with its call buttons) and the composer.
        val area = tapArea(item, snap.viewport)
        if (area == null || area.height < MIN_TAP_SLIVER_PX) {
            trace("[${target.key}#${target.row}] has nothing visible to tap — not tapping")
            controls.note("nothing visible to tap")
            finish(success = false)
            return
        }
        val ends = Ends(
            newer = itemsAhead(target, NEWER, snap).isNotEmpty() || (snap.canScrollNewer && !snap.newestOnScreen),
            older = itemsAhead(target, OLDER, snap).isNotEmpty() || snap.canScrollOlder || snap.moreToLoad,
        )
        opening = true
        tapAfterScroll = scheduler.now() - settledAt <= TAP_AFTER_SETTLE_MS
        val seq = ++openSeq
        openConfirmed = false
        openReaction = item.knownReaction // already read when "Unreacted only" chose it
        if (openReaction == null) readReactionInBackground(item, seq)
        tap(area) {
            trace("tapped [${target.key}#${target.row}] (attempt $attempt)")
            awaitOpen(target, ends, attempt)
        }
    }

    /**
     * Read [item]'s reaction for the pill without delaying the open: it's a few calls into
     * Instagram, which can take hundreds of ms while Instagram is busy. The pill shows a
     * spinner until it arrives. A result for a superseded open is dropped.
     */
    private fun readReactionInBackground(item: ThreadItem, seq: Int) {
        worker.run {
            val reaction = runCatching { item.reaction() }.getOrDefault(Reaction.None)
            scheduler.post(0) {
                if (seq != openSeq) return@post
                trace("reaction read: $reaction${if (openConfirmed) " (after the open)" else ""}")
                openReaction = reaction
                if (openConfirmed) controls.showReaction(reaction)
            }
        }
    }

    /**
     * Wait for Instagram's viewer to appear after the open tap. A tap can miss, so if we're
     * STILL in the chat after [OPEN_RETRY_MS] we re-find the item and tap once more. If a
     * story or anything else opened instead, back out and skip the item ([misfire]).
     */
    private fun awaitOpen(target: Cursor, ends: Ends, attempt: Int) {
        val tappedAt = scheduler.now()
        lateinit var check: () -> Unit
        check = {
            runSafely {
                val elapsed = scheduler.now() - tappedAt
                val root = device.root()
                val screen = Matcher.classify(root)
                when {
                    screen == DmScreen.VIEWER -> opened(target, ends)
                    // The tap opened a story instead of a reel/post viewer.
                    screen == DmScreen.STORY || (screen == DmScreen.NONE && Matcher.isStoryViewer(root)) ->
                        misfire(target)
                    screen == DmScreen.THREAD && elapsed >= OPEN_RETRY_MS && root != null ->
                        retryOpen(root, target, attempt)
                    elapsed >= OPEN_TIMEOUT_MS ->
                        // Still in the chat: the taps did nothing. Anywhere else: it opened
                        // something we don't know — back out rather than leave the user there.
                        if (screen == DmScreen.THREAD) finish(success = false) else misfire(target)
                    else -> scheduler.post(POLL_MS, check)
                }
            }
        }
        // Instagram needs a few hundred ms to open its viewer; reading its screen any sooner
        // only competes with that work.
        scheduler.post(OPEN_FIRST_CHECK_MS, check)
    }

    private fun retryOpen(root: UiNode, target: Cursor, attempt: Int) {
        val snap = Matcher.threadSnapshot(root, settings.detectPosts)
        // A Compose list swallows a tap while its scroll still eases out: if the tap that
        // missed came right after one of ours, this device needs longer.
        if (tapAfterScroll && snap != null && !snap.hasRows && composeSettleExtraMs < COMPOSE_SETTLE_EXTRA_MAX_MS) {
            composeSettleExtraMs += COMPOSE_SETTLE_STEP_MS
            trace("a tap after a scroll missed — waiting ${composeSettleExtraMs}ms longer after scrolls")
        }
        val item = snap?.let { itemAt(target, it) }
        if (attempt + 1 < MAX_OPEN_ATTEMPTS && snap != null && item != null) {
            trace("open retry ${attempt + 1} [${target.key}#${target.row}]")
            open(item, snap, attempt + 1)
        } else {
            trace("open FAILED [${target.key}#${target.row}]")
            finish(success = false)
        }
    }

    private fun opened(target: Cursor, ends: Ends) {
        cursor = target
        openedByUs = true
        openConfirmed = true
        val reaction = openReaction
        if (reaction != null) controls.showReaction(reaction) else controls.showReactionPending()
        controls.showEnds(hasNewer = ends.newer, hasOlder = ends.older)
        // We KNOW we're in the viewer — switch to the pill without waiting for the service's
        // poll + debounce.
        controls.viewerOpened()
        trace("opened [${target.key}#${target.row}] reaction=$reaction")
        controls.note("opened ${target.key.substringBefore('|')} reaction=${reaction?.let(::reactionNote) ?: "…"}")
        finish(success = !(hitEnd && walked == 0))
    }

    /**
     * The tap on [target] opened something other than Instagram's reel/post viewer — a
     * story, a profile, a link. Go back to the chat, never pick that item again here, and
     * carry on to the next item in the same direction, as if it were plain text.
     */
    private fun misfire(target: Cursor) {
        trace("[${target.key}#${target.row}] didn't open a reel/post — going back and skipping it")
        controls.note("skipped an item that didn't open a reel/post")
        unopenable += unopenableId(target.key, target.row)
        misfires++
        device.back()
        awaitThread {
            opening = false
            val dir = offset.sign
            if (dir == 0 || walked == 0 || misfires >= MAX_MISFIRES) {
                finish(success = false) // the play button / a re-open: nothing to step on to
            } else {
                walked -= dir // that item doesn't count as a step
                resolve()
            }
        }
    }

    private fun finish(success: Boolean) {
        trace("finish success=$success")
        busy = false
        opening = false
        controls.setClickThrough(false)
        controls.setBusy(false)
        controls.haptic(success)
        val next = queued
        queued = 0
        if (success && next != 0) scheduler.post(0) { if (!busy) begin(next) }
    }

    // -------------------------------------------------------------------------------------
    // Waiting (paced by the screen, not fixed delays)
    // -------------------------------------------------------------------------------------

    /** After closing the viewer: run [then] once the chat is back; give up after [EXIT_TIMEOUT_MS]. */
    private fun awaitThread(then: () -> Unit) {
        val started = scheduler.now()
        lateinit var check: () -> Unit
        check = {
            runSafely {
                when {
                    Matcher.isInDmThread(device.root()) -> then()
                    scheduler.now() - started < EXIT_TIMEOUT_MS -> scheduler.post(POLL_MS, check)
                    else -> finish(success = false)
                }
            }
        }
        scheduler.post(EXIT_FIRST_CHECK_MS, check)
    }

    /**
     * When a scroll has settled: the list reads the same twice in a row, and then has either
     * held still for [steady] ms or is [endsBy] ms past the scroll's start.
     */
    private class Settle(val steady: Long, val endsBy: Long)

    /**
     * After a scroll, wait until the list stops moving ([settle]) so we never measure or tap
     * a card mid-animation (a tap on a moving list only stops it). Checks run every
     * [POLL_MS], and exactly when a rule can next be met. Capped at [SCROLL_SETTLE_MAX_MS]
     * plus the steady time.
     */
    private fun awaitScrollSettled(firstCheckMs: Long = SCROLL_FIRST_CHECK_MS, settle: Settle = ROWS_SETTLE, then: () -> Unit) {
        val started = scheduler.now()
        var last: String? = null
        var steadySince = started
        lateinit var check: () -> Unit
        check = {
            runSafely {
                val now = Matcher.listFingerprint(device.root())
                val t = scheduler.now()
                val same = now != null && now == last
                if (!same) {
                    last = now
                    steadySince = t
                }
                val held = t - steadySince
                val elapsed = t - started
                when {
                    (same && (held >= settle.steady || elapsed >= settle.endsBy)) || elapsed >= SCROLL_SETTLE_MAX_MS + settle.steady -> {
                        settledAt = t
                        then()
                    }
                    same -> scheduler.post(minOf(POLL_MS, settle.steady - held, settle.endsBy - elapsed).coerceAtLeast(1L), check)
                    else -> scheduler.post(POLL_MS, check)
                }
            }
        }
        scheduler.post(firstCheckMs, check)
    }

    /**
     * When a scroll of this chat's list has settled. A RecyclerView (rows) stops dead: two
     * equal reads. Compose (no rows) eases out on a spring whose last ~100 ms move less than
     * a pixel and still swallow taps: it must hold still a while, or be past the time any
     * of our scrolls takes ([COMPOSE_SCROLL_END_MS]), plus what this device has shown it needs.
     */
    private fun settleFor(snap: ThreadSnapshot): Settle =
        if (snap.hasRows) ROWS_SETTLE else Settle(COMPOSE_STEADY_MS + composeSettleExtraMs, COMPOSE_SCROLL_END_MS + composeSettleExtraMs)

    // -------------------------------------------------------------------------------------
    // Input
    // -------------------------------------------------------------------------------------

    /**
     * The part of [item] that's safe to tap: its media clipped to the viewport, minus the
     * creator label across the top of a reel card (a tap there could open the creator's
     * profile instead of the reel). Null if none of it is in the viewport.
     */
    private fun tapArea(item: ThreadItem, viewport: Bounds): Bounds? {
        var area = Matcher.tapTargetBounds(item.match.node).intersect(viewport) ?: return null
        Matcher.cardLabelBounds(item.match.node)?.let { label ->
            if (label.intersects(area)) area = area.withTop(minOf(maxOf(area.top, label.bottom), area.bottom))
        }
        return area
    }

    /**
     * Tap [area] to open the item. A real gesture at the media is what opens Instagram's
     * viewer (ACTION_CLICK on the card's clickable ancestor doesn't). The point is the area's
     * centre — moved out from under our own controls if they cover it, since an injected tap
     * there would hit them. If the controls cover too much of the card, they're made
     * click-through just for this tap.
     */
    private fun tap(area: Bounds, then: () -> Unit) {
        val point = TapMath.tapPoint(area, controls.controlBounds()?.inset(-TAP_CLEARANCE_PX), MIN_TAP_ROOM_PX)
        if (point != null) {
            if (point.second != area.exactCenterY) trace("tap moved clear of the controls to ${point.second.toInt()}")
            device.tap(point.first, point.second, TAP_DURATION_MS)
            then()
            return
        }
        trace("controls cover the card — click-through tap")
        controls.setClickThrough(true)
        scheduler.post(CLICK_THROUGH_SETTLE_MS) {
            device.tap(area.exactCenterX, area.exactCenterY, TAP_DURATION_MS)
            scheduler.post(TAP_DURATION_MS + CLICK_THROUGH_SETTLE_MS) { controls.setClickThrough(false) }
            then()
        }
    }

    /**
     * One page of scrolling via the message list's scroll action. False at the edge.
     * In a list without rows, notes the rows first so the move can be measured.
     *
     * Deliberately NO gesture-swipe fallback: a swipe at the bottom of an Instagram chat
     * turns on vanish mode ("disappearing messages"), and at the top pull-to-refresh. The
     * scroll action is precise and returns false at the edge, so it can't overscroll.
     */
    private fun scroll(root: UiNode, dir: Int, snap: ThreadSnapshot): Boolean {
        val list = Matcher.findThreadScrollable(root) ?: return false
        beforeOwnScroll(root, snap, contentDown = dir == OLDER, page = true)
        val scrolled = if (dir == NEWER) list.scrollForward() else list.scrollBackward()
        if (!scrolled) ownScroll = null
        return scrolled
    }

    /**
     * One page OLDER in a single instant jump: move the topmost row on screen to the bottom
     * of the list (where Instagram's list puts a row it jumps to). Measured several times
     * faster than an animated page — no animation to wait out — and since that row stays on
     * screen, no message is ever skipped. Newer isn't paged this way: the row to land at the
     * bottom one page down isn't knowable without measuring every row.
     *
     * False when jumping doesn't apply (no rows, a single row filling the screen, already at
     * the top) or isn't supported; the caller then scrolls.
     */
    private fun pageOlder(root: UiNode, snap: ThreadSnapshot): Boolean {
        if (!jumpPaging || !snap.canScrollOlder || !snap.hasRows) return false
        val rows = snap.visibleRows ?: return false
        if (rows.last <= rows.first) return false
        if (!scrollToRow(root, rows.last)) return false
        jumpedFrom = rows
        return true
    }

    /**
     * After a [pageOlder] jump, the row that was on top should now be at (or, with a sliver
     * of the next row showing under the composer, next to) the bottom — unless the list hit
     * the top of the chat. Anything else means this Instagram jumps differently: stop
     * jumping (scrolling still works) rather than risk crawling through the chat.
     */
    private fun checkJumpLanding(snap: ThreadSnapshot) {
        val from = jumpedFrom ?: return
        jumpedFrom = null
        val rows = snap.visibleRows
        val landed = rows != null && (rows.first >= from.last - 1 || !snap.canScrollOlder)
        if (!landed) {
            jumpPaging = false
            trace("jump paging off: rows $from -> $rows")
            controls.note("row jumps landed unexpectedly; paging by scrolling")
        }
    }

    /** Jump the list straight to message [row] (instant). False if Instagram's list doesn't support it. */
    private fun scrollToRow(root: UiNode, row: Int): Boolean {
        val list = Matcher.findThreadScrollable(root) ?: return false
        return list.scrollToRow(row).also { trace("scroll to row $row -> $it") }
    }

    /** Scroll [item]'s card fully into view with the minimum (instant) scroll. False if unsupported. */
    private fun showOnScreen(item: ThreadItem): Boolean =
        item.match.node.showOnScreen().also { trace("show on screen [${item.key}#${item.row}] -> $it") }

    // -------------------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------------------

    /** Identity of an on-screen item for this cycle's caches: by row, or by position without rows. */
    private fun idOf(item: ThreadItem) =
        if (item.row != null) "${item.key}#${item.row}" else "${item.key}@${item.match.bounds.top}"

    /**
     * Identity of an item whose tap opened something else ([unopenable]): by row, or by key
     * alone without rows — a position would change with the next scroll.
     */
    private fun unopenableId(key: String, row: Int?) = if (row != null) "$key#$row" else key

    /** Index in [items] (a subset of [snap]'s, top → bottom) of the bottom-most fully visible one. */
    private fun anchorIndex(snap: ThreadSnapshot, items: List<ThreadItem>): Int =
        AnchorMath.chooseAnchorIndex(items.map { it.match.bounds }, snap.viewport, AnchorMath.FULLY_VISIBLE)

    private fun ThreadItem.toCursor(snap: ThreadSnapshot): Cursor {
        val b = match.bounds
        val list = snap.listBounds
        return Cursor(
            key, row, snap.rowCount, b,
            topCut = b.top <= list.top + EDGE_PX,
            bottomCut = b.bottom >= list.bottom - EDGE_PX,
        )
    }

    /** Enough of [item]'s tap area is on screen to land a reliable tap on it. */
    private fun comfortablyVisible(item: ThreadItem, viewport: Bounds): Boolean =
        (tapArea(item, viewport)?.height ?: 0) >= MIN_TAP_VISIBLE_PX

    private fun reactionNote(r: Reaction): String = when (r) {
        is Reaction.Emoji -> r.value
        Reaction.UnknownReaction -> "?"
        Reaction.None -> "none"
    }

    private fun trace(msg: String) {
        Logger.d { "+${scheduler.now() - cycleStart}ms $msg" }
    }

    /** A trace line that costs nothing to build in release builds (debug logging is compiled out). */
    private inline fun traceLazily(msg: () -> String) {
        Logger.d { "+${scheduler.now() - cycleStart}ms ${msg()}" }
    }

    private inline fun runSafely(block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            Logger.w("navigation cycle error", t)
            finish(success = false)
        }
    }

    companion object {
        /** Key of a walk position that's a message row rather than a shared item. */
        private const val NO_ITEM = ""

        /** A list with rows has settled when two reads agree. */
        private val ROWS_SETTLE = Settle(steady = 0L, endsBy = Long.MAX_VALUE)

        /** Step directions: toward newer messages (down) / older messages (up). */
        const val NEWER = 1
        const val OLDER = -1

        /** Re-check interval while waiting for Instagram to switch screens or settle. */
        const val POLL_MS = 40L

        /**
         * First look after closing the viewer. On Instagram 458 (emulator) the chat is the
         * active window again 62–81 ms after Back, and a tap from then on opens the next item
         * as fast as one made later; the old 120 ms only waited.
         */
        const val EXIT_FIRST_CHECK_MS = 60L

        /**
         * First look after a page scroll / the open tap. Instagram can't be done sooner, and
         * every read competes with its own UI thread.
         */
        const val SCROLL_FIRST_CHECK_MS = 120L
        const val OPEN_FIRST_CHECK_MS = 250L

        /** First look after a show-on-screen / jump scroll (instant; just needs a layout pass). */
        const val SHOW_FIRST_CHECK_MS = 60L

        /** Give up if the chat doesn't reappear this long after closing the viewer. */
        const val EXIT_TIMEOUT_MS = 1500L

        /** Upper bound on waiting for a scroll to settle. */
        const val SCROLL_SETTLE_MAX_MS = 700L

        /** How long a list without rows must hold still after a scroll ([settleFor]). */
        const val COMPOSE_STEADY_MS = 160L

        /**
         * A list without rows (Compose) has surely stopped this long after one of our scrolls
         * started, once it also looks still. Its scroll is a spring that keeps easing below a
         * pixel for ~100 ms after it looks still, and swallows taps until it ends: measured on
         * the emulator, taps up to 400 ms after a page scroll began all missed, from 429 ms on
         * all opened. A shorter scroll (show-on-screen) ends sooner.
         */
        const val COMPOSE_SCROLL_END_MS = 460L

        /**
         * Added to both Compose settle rules after a tap right after one of our scrolls had to
         * be retried (a slower device), up to [COMPOSE_SETTLE_EXTRA_MAX_MS].
         */
        const val COMPOSE_SETTLE_STEP_MS = 80L
        const val COMPOSE_SETTLE_EXTRA_MAX_MS = 240L

        /** A tap this soon after a scroll settled counts as right after it ([retryOpen]). */
        const val TAP_AFTER_SETTLE_MS = 100L

        /**
         * Still in the chat this long after the open tap → it missed; tap once more. Generous:
         * Instagram stays on the chat while it loads a post (~0.8 s measured, more on a slow
         * network), and a second tap during that would be a mistake.
         */
        const val OPEN_RETRY_MS = 2000L

        /** Give up if the viewer hasn't appeared this long after a tap. */
        const val OPEN_TIMEOUT_MS = 5000L

        const val MAX_OPEN_ATTEMPTS = 2

        /** Taps that open something else before a step gives up (each is backed out of). */
        const val MAX_MISFIRES = 3

        /**
         * How far a card may be from where the cursor saw it and still be the same item, in a
         * list without rows (after Back, Instagram restores the chat's scroll to the pixel).
         */
        const val POSITION_TOLERANCE_PX = 24

        /** Added to that slack by a measured move ([ListShift] lines rows up within 2 px). */
        const val MEASURED_SLACK_PX = 4

        /**
         * Added by a page scroll assumed, not measured, beyond the range a page can have (on
         * Instagram 458 on the emulator the visible area was 2295 px, the list 2662, a page 2313).
         */
        const val PREDICTED_SLACK_PX = 150

        /**
         * Slack never grows past this: under half a reel card, so two cards by the same
         * creator one after another (a card's height apart, or more) can't be mistaken.
         */
        const val MAX_SLACK_PX = 450

        /** A card edge this close to the list's edge is taken as cut off by it. */
        const val EDGE_PX = 2

        /** Two readings of a whole card edge agree within this. */
        const val EDGE_NOISE_PX = 4

        /** Min height of a card's on-screen tap area to tap it rather than scroll it into view. */
        const val MIN_TAP_VISIBLE_PX = 160

        /** Less of a card than this inside the chat's visible area isn't tapped at all. */
        const val MIN_TAP_SLIVER_PX = 32

        /** Keep injected taps this far from the controls' edges. */
        const val TAP_CLEARANCE_PX = 16

        /** Min clear band beside the controls to move a tap into; less → click-through. */
        const val MIN_TAP_ROOM_PX = 120

        /** Lets the window manager apply click-through before/after the injected tap. */
        const val CLICK_THROUGH_SETTLE_MS = 64L

        /**
         * Max page scrolls in one step before giving up (≈25 s). Normally a step needs a few;
         * "Unreacted only" may pass many reacted items. ✕ cancels a long search sooner.
         */
        const val MAX_PAGES_PER_STEP = 40

        /** Max scrolls to bring the chosen item into comfortable view. */
        const val MAX_VIEW_TRIES = 6

        // ---- Waiting out Instagram's "load older messages" fetch going older -------------
        const val LOAD_WAIT_MS = 400L

        /** Blind retries when the transient load-older row wasn't caught. */
        const val GRACE_LOAD_WAITS = 3

        /** Hard cap so a stalled/offline fetch can't hang the pill forever. */
        const val MAX_LOAD_WAITS = 18

        /**
         * How long an injected tap holds. Instagram opens a share on release, so the hold is
         * pure delay: 1 ms taps opened every time on the emulator, ~60 ms sooner than 60 ms
         * ones. 10 ms keeps it a plausible touch.
         */
        const val TAP_DURATION_MS = 10L
    }
}

/** Pure tap-placement geometry (unit-tested on its own). */
internal object TapMath {
    /**
     * Centre of [area], moved vertically clear of [block] (the on-screen controls, already
     * padded) if it falls inside it; null if there isn't [minRoom] px of the area above or
     * below the controls to move into.
     */
    fun tapPoint(area: Bounds, block: Bounds?, minRoom: Int): Pair<Float, Float>? {
        val x = area.exactCenterX
        val y = area.exactCenterY
        if (block == null || !block.contains(x.toInt(), y.toInt())) return x to y
        val roomAbove = block.top - area.top
        val roomBelow = area.bottom - block.bottom
        return when {
            maxOf(roomAbove, roomBelow) < minRoom -> null
            roomAbove >= roomBelow -> x to block.top - minRoom / 2f
            else -> x to block.bottom + minRoom / 2f
        }
    }
}
