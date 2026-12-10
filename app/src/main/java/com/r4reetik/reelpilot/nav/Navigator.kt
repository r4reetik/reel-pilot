package com.r4reetik.reelpilot.nav

import com.r4reetik.reelpilot.core.Bounds
import com.r4reetik.reelpilot.core.Logger
import com.r4reetik.reelpilot.core.UiNode
import com.r4reetik.reelpilot.instagram.AnchorMath
import com.r4reetik.reelpilot.instagram.DmScreen
import com.r4reetik.reelpilot.instagram.Matcher
import com.r4reetik.reelpilot.instagram.Reaction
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
 * are otherwise identical. If Instagram ever stops reporting rows, matching falls back to
 * keys alone.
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

    /** An item's identity: its key, and its list row with the row count it was read at. */
    private data class Cursor(val key: String, val row: Int?, val rowCount: Int?)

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
            if (walk == null) unreactedOnly = settings.unreactedOnly
            if (unreactedOnly && isGroupChat(root)) unreactedOnly = false
            trace(
                "look ${++looks}: ${snap.items.size} items, rows ${snap.visibleRows}" +
                    if (unreactedOnly) ", unreacted only" else "",
            )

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
                dir == OLDER && pageOlder(root, snap) -> {
                    pages++
                    awaitScrollSettled(SHOW_FIRST_CHECK_MS) { resolve() }
                }
                scroll(root, dir) -> {
                    pages++
                    awaitScrollSettled { resolve() }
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
        cursor?.let { return sync(rebase(it, snap), viewerAuthor, snap) }
        val watching = viewerAuthor?.let { a -> snap.items.lastOrNull { Matcher.authorOfSignature(it.key) == a } }
        if (watching != null) return watching.toCursor(snap)
        // The play button: the bottom-most fully visible item we'd step to. If none on screen
        // qualifies (only text showing, or all reacted), look older from the top of the
        // screen — i.e. play the most recent shared reel above.
        val eligible = snap.items.filter(::eligible)
        eligible.getOrNull(anchorIndex(snap, eligible))?.let { return it.toCursor(snap) }
        val top = snap.items.firstOrNull()?.toCursor(snap)
            ?: snap.visibleRows?.let { Cursor(key = NO_ITEM, row = it.last, rowCount = snap.rowCount) }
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
        return Cursor(c.key, row, count)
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
     * scroll never skips a row). Without rows: by key, and if the key isn't visible,
     * everything on screen.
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
            val i = items.indexOfFirst { it.key == from.key }
            when {
                i < 0 -> if (dir == NEWER) items else items.reversed()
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
        idOf(item.key, item.row) !in unopenable && (!unreactedOnly || reactionOf(item) == Reaction.None)

    /** [item]'s reaction, read once per cycle (the walk sees the same item in several looks). */
    private fun reactionOf(item: ThreadItem): Reaction {
        val reaction = reactionsSeen.getOrPut(idOf(item.key, item.row)) { item.reaction() }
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

    /** The on-screen item [c] refers to, if visible. */
    private fun itemAt(c: Cursor, snap: ThreadSnapshot): ThreadItem? =
        if (snap.hasRows && c.row != null) {
            snap.items.firstOrNull { it.row == c.row }
        } else {
            snap.items.firstOrNull { it.key == c.key }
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
        // instantly, instead of a whole animated page that overshoots.
        if (target != null && showOnScreen(target)) {
            awaitScrollSettled(SHOW_FIRST_CHECK_MS) { resolve() }
            return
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
            dir != 0 && scroll(root, dir) -> awaitScrollSettled { resolve() }
            target != null -> open(target, snap) // can't scroll any closer — tap what's visible
            else -> finish(success = false)
        }
    }

    /** Which way to scroll to reach an off-screen [c]: 0 if unknown (no rows). */
    private fun directionToward(c: Cursor?, snap: ThreadSnapshot): Int {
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
        val ends = Ends(
            newer = itemsAhead(target, NEWER, snap).isNotEmpty() || (snap.canScrollNewer && !snap.newestOnScreen),
            older = itemsAhead(target, OLDER, snap).isNotEmpty() || snap.canScrollOlder || snap.moreToLoad,
        )
        opening = true
        val seq = ++openSeq
        openConfirmed = false
        openReaction = item.knownReaction // already read when "Unreacted only" chose it
        if (openReaction == null) readReactionInBackground(item, seq)
        val area = tapArea(item, snap.viewport) ?: Matcher.tapTargetBounds(item.match.node)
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
        unopenable += idOf(target.key, target.row)
        device.back()
        awaitThread {
            opening = false
            val dir = offset.sign
            if (dir == 0 || walked == 0) {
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
     * After a scroll, wait until the list stops moving (two identical reads in a row), so we
     * never measure or tap a card mid-animation. Capped at [SCROLL_SETTLE_MAX_MS].
     */
    private fun awaitScrollSettled(firstCheckMs: Long = SCROLL_FIRST_CHECK_MS, then: () -> Unit) {
        val started = scheduler.now()
        var last: String? = null
        lateinit var check: () -> Unit
        check = {
            runSafely {
                val now = Matcher.listFingerprint(device.root())
                if ((now != null && now == last) || scheduler.now() - started >= SCROLL_SETTLE_MAX_MS) {
                    then()
                } else {
                    last = now
                    scheduler.post(POLL_MS, check)
                }
            }
        }
        scheduler.post(firstCheckMs, check)
    }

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
     *
     * Deliberately NO gesture-swipe fallback: a swipe at the bottom of an Instagram chat
     * turns on vanish mode ("disappearing messages"), and at the top pull-to-refresh. The
     * scroll action is precise and returns false at the edge, so it can't overscroll.
     */
    private fun scroll(root: UiNode, dir: Int): Boolean {
        val list = Matcher.findThreadScrollable(root) ?: return false
        return if (dir == NEWER) list.scrollForward() else list.scrollBackward()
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

    private fun idOf(key: String, row: Int?) = "$key#$row"

    /** Index in [items] (a subset of [snap]'s, top → bottom) of the bottom-most fully visible one. */
    private fun anchorIndex(snap: ThreadSnapshot, items: List<ThreadItem>): Int =
        AnchorMath.chooseAnchorIndex(items.map { it.match.bounds }, snap.viewport, AnchorMath.FULLY_VISIBLE)

    private fun ThreadItem.toCursor(snap: ThreadSnapshot) = Cursor(key, row, snap.rowCount)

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

        /** Step directions: toward newer messages (down) / older messages (up). */
        const val NEWER = 1
        const val OLDER = -1

        /** Re-check interval while waiting for Instagram to switch screens or settle. */
        const val POLL_MS = 40L

        /**
         * First look after closing the viewer / scrolling / tapping to open. Instagram can't
         * be done sooner, and every read competes with its own UI thread.
         */
        const val EXIT_FIRST_CHECK_MS = 120L
        const val SCROLL_FIRST_CHECK_MS = 120L
        const val OPEN_FIRST_CHECK_MS = 250L

        /** First look after a show-on-screen / jump scroll (instant; just needs a layout pass). */
        const val SHOW_FIRST_CHECK_MS = 60L

        /** Give up if the chat doesn't reappear this long after closing the viewer. */
        const val EXIT_TIMEOUT_MS = 1500L

        /** Upper bound on waiting for a scroll to settle. */
        const val SCROLL_SETTLE_MAX_MS = 700L

        /**
         * Still in the chat this long after the open tap → it missed; tap once more. Generous:
         * Instagram stays on the chat while it loads a post (~0.8 s measured, more on a slow
         * network), and a second tap during that would be a mistake.
         */
        const val OPEN_RETRY_MS = 2000L

        /** Give up if the viewer hasn't appeared this long after a tap. */
        const val OPEN_TIMEOUT_MS = 5000L

        const val MAX_OPEN_ATTEMPTS = 2

        /** Min height of a card's on-screen tap area to tap it rather than scroll it into view. */
        const val MIN_TAP_VISIBLE_PX = 160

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

        const val TAP_DURATION_MS = 60L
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
