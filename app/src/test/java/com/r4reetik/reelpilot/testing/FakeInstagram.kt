package com.r4reetik.reelpilot.testing

import com.r4reetik.reelpilot.core.Bounds
import com.r4reetik.reelpilot.instagram.MediaType
import com.r4reetik.reelpilot.nav.Device
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * A simulated Instagram DM chat, good enough to drive the Navigator through whole sessions
 * on the JVM. It produces view trees shaped like Instagram 458's (same ids, nesting and
 * geometry as the `ig458_*` fixtures) and reacts to what the Navigator does:
 *
 *  - The message list scrolls by pages (animated over [SCROLL_ANIM_MS]; a Compose list on a
 *    spring, see [SPRING_OMEGA]), jumps to a row
 *    (instant; the row lands at the bottom, like Instagram's list), and shows a card on
 *    request (instant, minimal scroll). Off-screen neighbours stay attached with inverted,
 *    fully clipped bounds, as on a real device.
 *  - Taps hit-test the cards: the media opens the viewer after [OPEN_DELAY_MS], the creator
 *    label at the top of a reel card opens the creator's profile instead, and taps on the
 *    header, the composer or mid-scroll do nothing (a tap stops a moving list).
 *  - Back closes the viewer after [BACK_DELAY_MS]; Instagram restores the chat's scroll.
 *  - Older history arrives in batches behind a "load more" row, [LOAD_DELAY_MS] after that
 *    row comes into view.
 *
 * Messages are listed oldest first; list rows count from the newest (row 0), like Instagram.
 *
 * With [compose] on, the chat is shaped like the Compose chat Instagram is testing (the
 * `ig458_compose_*` fixtures): no ids or row numbers inside the list, a list that runs on
 * under the header, page scrolls of [composePage] (a little more than the visible area, as
 * measured on the emulator; up to the list's height), no jumping to a row, show-on-screen
 * relative to the list (not the visible area), and Forward/Riff buttons beside every card.
 * Taps anywhere they must never land (header, composer, those buttons, a reaction pill) are
 * recorded in [hazards].
 */
class FakeInstagram(private val clock: VirtualScheduler) : Device {

    // -------------------------------------------------------------------------------------
    // The chat
    // -------------------------------------------------------------------------------------

    sealed class Msg {
        abstract val height: Int

        /** A stable number, so every text message reads differently (as real ones do). */
        val serial: Int = nextSerial++
    }

    class Text(val fromMe: Boolean = false) : Msg() {
        override val height get() = TEXT_H
    }

    class Share(
        val type: MediaType,
        val author: String,
        val caption: String = "",
        val fromMe: Boolean = false,
        var reaction: String? = null,
        /** What a tap on the media opens: normally the viewer. */
        val opens: Opens = Opens.VIEWER,
    ) : Msg() {
        override val height get() = (if (type == MediaType.REEL) REEL_CARD_H else POST_CARD_H) + (if (reaction != null) PILL_H else 0)
        override fun toString() = "$type by $author${if (caption.isNotEmpty()) " ($caption)" else ""}"
    }

    /** A group chat's "sender name" line above someone's messages. */
    class SenderName(val name: String) : Msg() {
        override val height get() = SENDER_H
    }

    /** Instagram's "load older messages" row; replaced by the next batch once it loads. */
    object LoadMore : Msg() {
        override val height get() = LOAD_MORE_H
    }

    /** OTHER_APP: a link that leaves Instagram, or the user switching apps just then. */
    enum class Opens { VIEWER, STORY, PROFILE, OTHER_APP }

    sealed interface Screen
    data object Thread : Screen
    data class Viewer(val share: Share) : Screen
    data object Story : Screen
    data object Profile : Screen
    data object Inbox : Screen
    data object OtherApp : Screen

    var title = "Pat"
    var group = false

    /** Draw the chat like Instagram's Compose chat (see the class comment). */
    var compose = false

    /** How far a page scroll moves the Compose chat. */
    var composePage = PAGE + 18

    /** The classic list reports row numbers (older Instagram versions didn't). */
    var reportsRows = true

    private fun rowOf(row: Int): Int? = row.takeIf { reportsRows }

    /** Taps that landed where they never should: "header", "composer", "side button", "reaction pill". */
    val hazards = ArrayList<String>()

    /** Every loaded message, oldest first. */
    val messages = ArrayList<Msg>()

    /** Older history not loaded yet, nearest batch first. */
    private val olderBatches = ArrayDeque<List<Msg>>()
    private var loading = false

    var screen: Screen = Thread
        private set

    // ---- Scroll position: how far the list is scrolled up from the newest end (px) ------
    private var sFrom = 0
    private var sTo = 0
    private var animStart = 0L
    private var animEnd = 0L

    /** The running animation is Compose's spring rather than a linear scroll. */
    private var springing = false

    // ---- What the Navigator did --------------------------------------------------------
    val taps = ArrayList<Pair<Float, Float>>()
    var pageScrolls = 0
        private set
    var jumps = 0
        private set
    var showCalls = 0
        private set
    var backs = 0
        private set

    /** Back presses that went to an app other than Instagram. */
    var backsElsewhere = 0
        private set

    /** Taps that landed on a list still scrolling, which only stopped it. */
    var swallowedTaps = 0
        private set

    /** When each tap and each page scroll happened (virtual ms). */
    val tapTimes = ArrayList<Long>()
    val pageScrollTimes = ArrayList<Long>()

    /** How stiff the Compose spring is (rad/s); lower is a slower scroll. */
    var springOmega = SPRING_OMEGA

    /** Shares opened in the viewer, in order. */
    val opened = ArrayList<Share>()

    /** The next [missNextTaps] taps on a card do nothing (a tap Instagram swallowed). */
    var missNextTaps = 0

    /** Is jump-to-row (ACTION_SCROLL_TO_POSITION) supported? */
    var supportsJump = true

    /**
     * Where a jumped-to row lands. Instagram 458 puts it at the bottom; TOP simulates a
     * build that behaves like a plain RecyclerView (row at the top).
     */
    var jumpLandsAt = JumpLanding.BOTTOM

    enum class JumpLanding { BOTTOM, TOP }

    // ---- Building ----------------------------------------------------------------------

    fun text(fromMe: Boolean = false) = add(Text(fromMe))

    fun reel(author: String, fromMe: Boolean = false, reaction: String? = null, opens: Opens = Opens.VIEWER) =
        add(Share(MediaType.REEL, author, fromMe = fromMe, reaction = reaction, opens = opens))

    fun post(author: String, caption: String, fromMe: Boolean = false, reaction: String? = null) =
        add(Share(MediaType.POST, author, caption, fromMe = fromMe, reaction = reaction))

    fun senderName(name: String) = add(SenderName(name))

    private fun <T : Msg> add(msg: T): T {
        messages.add(msg)
        return msg
    }

    /**
     * Move [count] of the oldest messages into not-yet-loaded history, in batches of
     * [batch] (Instagram loads ~20 at a time), behind a "load more" row.
     */
    fun holdBackOlder(count: Int, batch: Int) {
        val held = messages.subList(0, count).toList()
        repeat(count) { messages.removeAt(0) }
        // Nearest (newest) batch first, each batch oldest-first.
        held.reversed().chunked(batch).forEach { olderBatches.addLast(it.reversed()) }
        messages.add(0, LoadMore)
    }

    /** A new message arrives (row 0). Like Instagram: at the bottom the list follows it, else it stays put. */
    fun <T : Msg> receive(msg: T): T {
        val s = currentS()
        messages.add(msg)
        if (s > 0) setS(s + msg.height + GAP)
        return msg
    }

    /** Scroll so [msg] sits at the bottom of the screen (test setup). */
    fun scrollTo(msg: Msg) = setS(offsetOf(messages.indexOf(msg)))

    fun scrollToNewest() = setS(0)

    fun scrollToOldest() = setS(maxS())

    /** Open [share] by hand, as the user would. */
    fun openByHand(share: Share) {
        screen = Viewer(share)
        opened.add(share)
    }

    fun rowOf(msg: Msg): Int = messages.size - 1 - messages.indexOf(msg)

    val shares: List<Share> get() = messages.filterIsInstance<Share>()

    val openShare: Share? get() = (screen as? Viewer)?.share

    // -------------------------------------------------------------------------------------
    // Device
    // -------------------------------------------------------------------------------------

    override fun root(): TestNode? = when (val s = screen) {
        Thread -> threadTree()
        is Viewer -> viewerTree(s.share)
        Story -> storyTree()
        Profile, Inbox -> plainTree()
        OtherApp -> TestNode(packageName = "com.example.other", bounds = SCREEN, windowId = 2)
    }

    override fun back(): Boolean {
        backs++
        when (screen) {
            is Viewer, Story, Profile -> {
                val from = screen
                clock.post(BACK_DELAY_MS) { if (screen == from) screen = Thread }
            }
            Thread -> screen = Inbox
            Inbox -> Unit
            OtherApp -> backsElsewhere++
        }
        return true
    }

    override fun tap(x: Float, y: Float, durationMs: Long): Boolean {
        taps.add(x to y)
        tapTimes.add(clock.now())
        if (screen != Thread) return true
        if (clock.now() < animEnd) {
            // A finger on a moving list stops it; nothing opens.
            swallowedTaps++
            val s = currentS()
            setS(s)
            return true
        }
        if (y < LIST_TOP || y >= CONTENT_BOTTOM) {
            hazards.add(if (y < LIST_TOP) "header" else "composer")
            return true
        }
        if (compose) {
            for ((msg, rect) in layout()) {
                if (msg !is Share) continue
                val card = cardRect(msg, rect)
                if (sideButtons(msg, card).any { it.second.contains(x.toInt(), y.toInt()) }) return true.also { hazards.add("side button") }
                if (pillRect(card).contains(x.toInt(), y.toInt())) return true.also { hazards.add("reaction pill") }
            }
        }
        val hit = layout().firstOrNull { (msg, rect) -> msg is Share && rect.cardContains(msg, x, y) } ?: return true
        val share = hit.first as Share
        if (missNextTaps > 0) {
            missNextTaps--
            return true
        }
        val opens = when {
            labelOf(share, hit.second)?.contains(x.toInt(), y.toInt()) == true -> Opens.PROFILE
            else -> share.opens
        }
        clock.post(OPEN_DELAY_MS) {
            if (screen != Thread) return@post
            screen = when (opens) {
                Opens.VIEWER -> Viewer(share).also { opened.add(share) }
                Opens.STORY -> Story
                Opens.PROFILE -> Profile
                Opens.OTHER_APP -> OtherApp
            }
        }
        return true
    }

    // -------------------------------------------------------------------------------------
    // Layout
    // -------------------------------------------------------------------------------------

    private fun currentS(): Int {
        val now = clock.now()
        if (now >= animEnd) return sTo
        if (springing) {
            // Critically damped: what's left of the move after t seconds.
            val t = (now - animStart) / 1000.0
            val left = (sTo - sFrom) * (1 + springOmega * t) * exp(-springOmega * t)
            return (sTo - left).roundToInt()
        }
        val f = (now - animStart).toFloat() / (animEnd - animStart)
        return (sFrom + (sTo - sFrom) * f).roundToInt()
    }

    private fun setS(s: Int) {
        sFrom = s.coerceIn(0, maxS())
        sTo = sFrom
        animEnd = 0
    }

    private fun animateTo(target: Int, spring: Boolean = false) {
        sFrom = currentS()
        sTo = target.coerceIn(0, maxS())
        animStart = clock.now()
        springing = spring
        animEnd = animStart + if (spring) springMs(abs(sTo - sFrom)) else SCROLL_ANIM_MS
    }

    /**
     * How long Compose's spring runs for a move of [distance] px: until less than
     * [SPRING_THRESHOLD_PX] is left. It looks still ~100 ms before that (under half a pixel).
     */
    private fun springMs(distance: Int): Long {
        if (distance == 0) return 0
        var u = 0.0
        while ((1 + u) * exp(-u) * distance > SPRING_THRESHOLD_PX) u += 0.01
        return (u / springOmega * 1000).toLong() + 1
    }

    private fun totalHeight(): Int = messages.sumOf { it.height } + GAP * (messages.size - 1).coerceAtLeast(0)

    private fun maxS(): Int = (totalHeight() - (CONTENT_BOTTOM - LIST_TOP - TOP_PAD)).coerceAtLeast(0)

    /** Distance from the newest end to the bottom of messages[index]. */
    private fun offsetOf(index: Int): Int {
        var off = 0
        for (i in messages.size - 1 downTo index + 1) off += messages[i].height + GAP
        return off
    }

    /** Each message with its full (unclipped) row rect at the current scroll position. */
    private fun layout(): List<Pair<Msg, Bounds>> {
        val s = currentS()
        val out = ArrayList<Pair<Msg, Bounds>>(messages.size)
        var bottom = CONTENT_BOTTOM + s
        for (i in messages.indices.reversed()) {
            val m = messages[i]
            out.add(m to Bounds(0, bottom - m.height, SCREEN.right, bottom))
            bottom -= m.height + GAP
        }
        out.reverse()
        return out
    }

    private fun cardRect(share: Share, row: Bounds): Bounds {
        val reel = share.type == MediaType.REEL
        val width = if (reel) REEL_W else POST_W
        val left = if (share.fromMe) SCREEN.right - 24 - width else 168
        return Bounds(left, row.top, left + width, row.top + if (reel) REEL_CARD_H else POST_CARD_H)
    }

    /** The part of a card a tap opens the share from: the reel, or the post's picture. */
    private fun mediaRect(share: Share, row: Bounds): Bounds {
        val card = cardRect(share, row)
        return if (share.type == MediaType.REEL) card else Bounds(card.left, card.top + 87, card.right, card.top + 976)
    }

    private fun labelOf(share: Share, row: Bounds): Bounds? {
        if (share.type != MediaType.REEL) return null
        val card = cardRect(share, row)
        if (compose) return Bounds(card.left, card.top, card.right, card.top + BAND_H)
        return Bounds(card.left + 36, card.top + 36, card.right - 36, card.top + 108)
    }

    /** The Compose chat's Forward and Riff buttons, beside the card a third of the way down. */
    private fun sideButtons(share: Share, card: Bounds): List<Pair<String, Bounds>> {
        val left = if (share.fromMe) card.left - SIDE_W else card.right
        val top = card.top + card.height * 36 / 100
        return listOf(
            "Forward message" to Bounds(left, top, left + SIDE_W, top + 114),
            "Riff cutout icon" to Bounds(left, top + 114, left + SIDE_W, top + 258),
        )
    }

    /** The Compose chat's reaction pill (or empty "react" button), over the card's lower-left corner. */
    private fun pillRect(card: Bounds) = Bounds(card.left - 9, card.bottom - 42, card.left + 135, card.bottom + 102)

    /** Clip to the Compose list; Compose leaves out nodes that are entirely outside it. */
    private fun clipCompose(b: Bounds): Bounds? =
        Bounds(b.left, maxOf(b.top, COMPOSE_LIST.top), b.right, minOf(b.bottom, COMPOSE_LIST.bottom)).takeUnless { it.isEmpty }

    private fun Bounds.cardContains(share: Share, x: Float, y: Float) = mediaRect(share, this).contains(x.toInt(), y.toInt())

    /** Clip to the list like accessibility does — NOT normalised, so off-screen rects come out inverted. */
    private fun clip(b: Bounds) = Bounds(b.left, maxOf(b.top, LIST_TOP), b.right, minOf(b.bottom, LIST_BOTTOM))

    // -------------------------------------------------------------------------------------
    // Actions
    // -------------------------------------------------------------------------------------

    private fun onListAction(action: NodeAction): Boolean {
        val s = currentS()
        // Compose scrolls by the list's whole height, which runs on under the header and composer.
        val page = if (compose) composePage else PAGE
        return when (action) {
            NodeAction.ScrollForward -> if (s <= 0) false else true.also { pageScroll(); animateTo(s - page, spring = compose) }
            NodeAction.ScrollBackward -> if (s >= maxS()) false else true.also { pageScroll(); animateTo(s + page, spring = compose) }
            is NodeAction.ScrollToRow -> {
                val index = messages.size - 1 - action.row
                if (compose || !reportsRows || !supportsJump || index !in messages.indices) return false
                jumps++
                val bottomAligned = offsetOf(index)
                setS(
                    when (jumpLandsAt) {
                        JumpLanding.BOTTOM -> bottomAligned
                        JumpLanding.TOP -> bottomAligned - (CONTENT_BOTTOM - LIST_TOP - TOP_PAD - messages[index].height)
                    },
                )
                true
            }
            NodeAction.ShowOnScreen -> false
        }
    }

    private fun pageScroll() {
        pageScrolls++
        pageScrollTimes.add(clock.now())
    }

    private fun showOnScreen(msg: Msg): Boolean {
        showCalls++
        val row = layout().first { it.first === msg }.second
        val s = currentS()
        when {
            row.top < LIST_TOP + TOP_PAD -> setS(s + (LIST_TOP + TOP_PAD - row.top))
            row.bottom > CONTENT_BOTTOM -> setS(s - (row.bottom - CONTENT_BOTTOM))
        }
        return true
    }

    /** Compose brings a card fully inside the LIST's bounds — which run on under the header. */
    private fun composeShowOnScreen(share: Share): Boolean {
        showCalls++
        val card = cardRect(share, layout().first { it.first === share }.second)
        val s = currentS()
        when {
            card.top < COMPOSE_LIST.top -> animateTo(s + (COMPOSE_LIST.top - card.top), spring = true)
            card.bottom > COMPOSE_LIST.bottom -> animateTo(s - (card.bottom - COMPOSE_LIST.bottom), spring = true)
        }
        return true
    }

    private fun maybeLoadOlder(visible: Boolean) {
        if (!visible || loading || olderBatches.isEmpty()) return
        loading = true
        clock.post(LOAD_DELAY_MS) {
            loading = false
            val batch = olderBatches.removeFirst()
            val at = messages.indexOf(LoadMore)
            messages.removeAt(at)
            messages.addAll(at, batch)
            if (olderBatches.isNotEmpty()) messages.add(0, LoadMore)
        }
    }

    // -------------------------------------------------------------------------------------
    // Trees
    // -------------------------------------------------------------------------------------

    private fun header(fragment: TestNode) {
        val header = fragment.add(TestNode(viewId = ig("direct_thread_header"), bounds = HEADER))
        val compose = header.add(TestNode(className = "androidx.compose.ui.platform.ComposeView", bounds = HEADER))
        compose.add(TestNode(className = "android.view.View", contentDescription = "Back", isClickable = true, bounds = Bounds(0, 250, 140, 390)))
        compose.add(TestNode(className = "android.widget.TextView", text = title, bounds = Bounds(300, 230, 900, 300)))
        compose.add(TestNode(className = "android.widget.TextView", text = "Active now", bounds = Bounds(300, 310, 700, 360)))
    }

    private fun composer(fragment: TestNode) {
        val below = fragment.add(TestNode(viewId = ig("direct_thread_content_below_action_bar"), bounds = COMPOSER))
        val bar = below.add(TestNode(viewId = ig("message_composer_bar"), bounds = COMPOSER))
        val container = bar.add(TestNode(viewId = ig("row_thread_composer_container"), bounds = COMPOSER))
        container.add(TestNode(viewId = ig("row_thread_composer_edittext"), className = "android.widget.EditText", text = "Message…", bounds = Bounds(180, 2746, 819, 2896)))
    }

    private fun threadTree(): TestNode {
        if (compose) return composeThreadTree()
        val s = currentS()
        val root = TestNode(className = "android.widget.FrameLayout", bounds = SCREEN)
        val fragment = root.add(TestNode(viewId = ig("thread_fragment_container"), bounds = SCREEN))
        header(fragment)

        val list = fragment.add(
            TestNode(
                viewId = ig("message_list"),
                className = "androidx.recyclerview.widget.RecyclerView",
                isScrollable = true,
                bounds = LIST,
                rowCount = messages.size,
                canScrollForward = s > 0,
                canScrollBackward = s < maxS(),
                onAction = { _, a -> onListAction(a) },
            ),
        )
        var loadMoreVisible = false
        for ((msg, rect) in layout()) {
            // RecyclerView keeps a little off-screen margin attached.
            if (rect.bottom <= LIST_TOP - ATTACH_MARGIN || rect.top >= LIST_BOTTOM + ATTACH_MARGIN) continue
            val row = messages.size - 1 - messages.indexOf(msg)
            val rowBounds = clip(rect)
            when (msg) {
                is Text -> list.add(TestNode(rowIndex = rowOf(row), bounds = rowBounds)).add(
                    TestNode(viewId = ig("direct_text_message_text_view"), className = "android.widget.TextView", text = "hi ${msg.serial}", bounds = rowBounds),
                )
                is SenderName -> list.add(TestNode(viewId = ig("username"), className = "android.widget.TextView", text = msg.name, rowIndex = rowOf(row), bounds = rowBounds))
                LoadMore -> {
                    list.add(TestNode(viewId = ig("row_load_more_button"), rowIndex = rowOf(row), bounds = rowBounds))
                    loadMoreVisible = loadMoreVisible || rowBounds.height > 0
                }
                is Share -> list.add(shareRow(msg, row, rect))
            }
        }
        maybeLoadOlder(loadMoreVisible)
        composer(fragment)
        return root
    }

    private fun composeThreadTree(): TestNode {
        val s = currentS()
        val root = TestNode(className = "android.widget.FrameLayout", bounds = SCREEN)
        val fragment = root.add(TestNode(viewId = ig("thread_fragment_container"), bounds = SCREEN))
        header(fragment)
        val host = fragment.add(
            TestNode(viewId = ig("direct_thread_lazy_column_host"), className = "androidx.compose.ui.platform.ComposeView", bounds = COMPOSE_LIST),
        )
        val list = host.add(TestNode(className = "android.view.View", bounds = COMPOSE_LIST)).add(
            TestNode(
                className = "android.view.View",
                isScrollable = true,
                bounds = COMPOSE_LIST,
                rowCount = messages.size,
                canScrollForward = s > 0,
                canScrollBackward = s < maxS(),
                onAction = { _, a -> onListAction(a) },
            ),
        )
        var loadMoreVisible = false
        for ((msg, rect) in layout()) {
            val rowBounds = clipCompose(rect) ?: continue
            val row = list.add(TestNode(className = "android.view.View", bounds = rowBounds))
            when (msg) {
                is Text -> row.add(TestNode(className = "android.widget.TextView", text = "hi ${msg.serial}", bounds = rowBounds))
                is SenderName -> row.add(TestNode(className = "android.widget.TextView", text = msg.name, bounds = rowBounds))
                LoadMore -> loadMoreVisible = true
                is Share -> composeShareRow(row, msg, rect)
            }
        }
        maybeLoadOlder(loadMoreVisible)
        composer(fragment)
        return root
    }

    private fun composeShareRow(row: TestNode, share: Share, rect: Bounds) {
        val card = cardRect(share, rect)
        val view = "android.view.View"
        if (!share.fromMe) {
            clipCompose(Bounds(54, card.bottom - 84, 138, card.bottom))?.let { b ->
                row.add(TestNode(className = view, bounds = b)).add(TestNode(className = view, isClickable = true, bounds = b))
            }
        }
        clipCompose(card)?.let { cardBounds ->
            val cardNode = row.add(
                TestNode(className = view, bounds = cardBounds, onAction = { _, a -> a == NodeAction.ShowOnScreen && composeShowOnScreen(share) }),
            )
            if (share.type == MediaType.REEL) {
                val inner = cardNode.add(TestNode(className = view, bounds = cardBounds))
                inner.add(TestNode(className = view, bounds = cardBounds)) // the video
                clipCompose(labelOf(share, rect)!!)?.let { inner.add(TestNode(className = view, bounds = it)) }
                clipCompose(Bounds(card.left, card.top, card.left + 144, card.top + 144))?.let { inner.add(TestNode(className = view, bounds = it)) }
                clipCompose(Bounds(card.left + 138, card.top + 44, card.right - 72, card.top + 94))?.let {
                    inner.add(TestNode(className = "android.widget.TextView", text = share.author, bounds = it))
                }
            } else {
                clipCompose(Bounds(card.left + 6, card.top + 6, card.left + 81, card.top + 81))?.let { cardNode.add(TestNode(className = view, bounds = it)) }
                clipCompose(Bounds(card.left + 100, card.top + 20, card.left + 400, card.top + 70))?.let {
                    cardNode.add(TestNode(className = "android.widget.TextView", text = share.author, bounds = it))
                }
                clipCompose(mediaRect(share, rect))?.let { cardNode.add(TestNode(className = view, bounds = it)) }
                clipCompose(Bounds(card.left + 39, card.top + 1000, card.right - 39, card.bottom - 30))?.let {
                    cardNode.add(TestNode(className = "android.widget.TextView", text = share.caption, bounds = it))
                }
            }
        }
        for ((desc, b) in sideButtons(share, card)) {
            clipCompose(b)?.let { row.add(TestNode(className = "android.widget.ImageView", contentDescription = desc, isClickable = true, bounds = it)) }
        }
        val pill = clipCompose(pillRect(card)) ?: return
        val reaction = share.reaction
        if (reaction != null) {
            row.add(TestNode(className = view, isClickable = true, bounds = pill)).add(TestNode(className = "android.widget.TextView", text = reaction, bounds = pill))
        } else if (!share.fromMe) {
            row.add(TestNode(className = "android.widget.Button", isClickable = true, bounds = pill)) // the empty "react" button
        }
    }

    private fun shareRow(share: Share, row: Int, rect: Bounds): TestNode {
        val rowNode = TestNode(viewId = ig("message_content"), rowIndex = rowOf(row), bounds = clip(rect))
        val horizontal = rowNode.add(TestNode(viewId = ig("message_content_horizontal_linear_layout"), bounds = clip(rect)))
        val vertical = horizontal.add(TestNode(viewId = ig("message_content_vertical_linear_layout"), bounds = clip(rect)))
        val placeholder = vertical.add(TestNode(viewId = ig("message_placeholder_container"), bounds = clip(rect)))
        val holder = placeholder.add(TestNode(viewId = ig("message_content_horizontal_placeholder_container"), bounds = clip(rect)))
        val card = cardRect(share, rect)
        val showOnScreen: (TestNode, NodeAction) -> Boolean = { _, a -> a == NodeAction.ShowOnScreen && showOnScreen(share) }
        if (share.type == MediaType.REEL) {
            val cardNode = holder.add(TestNode(viewId = ig("message_content_portrait_xma_container"), bounds = clip(card), isClickable = true, onAction = showOnScreen))
            val item = cardNode.add(TestNode(viewId = ig("reel_share_item_view"), bounds = clip(card)))
            item.add(TestNode(viewId = ig("image"), className = "android.widget.ImageView", bounds = clip(card)))
            val label = item.add(TestNode(viewId = ig("profile_attribution_container"), bounds = clip(labelOf(share, rect)!!)))
            label.add(TestNode(viewId = ig("title_text"), className = "android.widget.TextView", text = share.author, bounds = clip(labelOf(share, rect)!!)))
        } else {
            val cardNode = holder.add(TestNode(viewId = ig("message_content_generic_xma_container"), bounds = clip(card), isClickable = true, onAction = showOnScreen))
            cardNode.add(TestNode(viewId = ig("title"), className = "android.widget.TextView", text = share.author, bounds = clip(Bounds(card.left, card.top, card.right, card.top + 87))))
            val media = cardNode.add(TestNode(viewId = ig("media_container"), bounds = clip(mediaRect(share, rect))))
            media.add(TestNode(viewId = ig("image"), className = "android.widget.ImageView", bounds = clip(mediaRect(share, rect))))
            cardNode.add(TestNode(viewId = ig("caption_title"), className = "android.widget.TextView", text = share.caption, bounds = clip(Bounds(card.left, card.top + 976, card.right, card.bottom))))
        }
        share.reaction?.let { emoji ->
            val pill = Bounds(192, card.bottom, if (group) 342 else 276, card.bottom + PILL_H)
            val pills = placeholder.add(TestNode(viewId = ig("message_pills_container"), bounds = clip(pill)))
            val pillNode = pills.add(TestNode(viewId = ig("message_reactions_pill_container"), bounds = clip(pill)))
            val reactions = pillNode.add(TestNode(viewId = ig("reactions"), bounds = clip(pill)))
            val emojiBox = reactions.add(TestNode(contentDescription = emoji, bounds = clip(pill)))
            emojiBox.add(TestNode(viewId = ig("emoji_image"), className = "android.widget.ImageView", bounds = clip(pill)))
            if (group) pillNode.add(TestNode(viewId = ig("reactors"), bounds = clip(pill))).add(TestNode(viewId = ig("reactor_avatar"), bounds = clip(pill)))
        }
        return rowNode
    }

    private fun viewerTree(share: Share): TestNode {
        val root = TestNode(className = "android.widget.FrameLayout", bounds = SCREEN)
        val pager = root.add(TestNode(viewId = ig("clips_viewer_view_pager"), bounds = Bounds(0, 159, 1344, 2740)))
        val kind = if (share.type == MediaType.REEL) "Reel" else "Post"
        pager.add(TestNode(viewId = ig("clips_media_component"), contentDescription = "$kind by ${share.author}. Double tap to like.", bounds = Bounds(0, 159, 1344, 2740)))
        pager.add(TestNode(viewId = ig("clips_author_username"), className = "android.widget.TextView", text = share.author, bounds = Bounds(180, 2467, 542, 2521)))
        val composer = root.add(TestNode(viewId = ig("reel_viewer_message_composer"), bounds = Bounds(24, 2764, 1320, 2896)))
        composer.add(TestNode(viewId = ig("reply_bar_edittext"), className = "android.widget.EditText", text = "Reply to $title…", bounds = Bounds(90, 2764, 852, 2896)))
        return root
    }

    private fun storyTree(): TestNode {
        val root = TestNode(className = "android.widget.FrameLayout", bounds = SCREEN)
        val viewer = root.add(TestNode(viewId = ig("reel_viewer_root"), bounds = SCREEN))
        viewer.add(TestNode(viewId = ig("reel_viewer_progress_bar"), bounds = Bounds(24, 170, 1320, 176)))
        viewer.add(TestNode(viewId = ig("reply_bar_edittext"), className = "android.widget.EditText", text = "Send message", bounds = Bounds(90, 2764, 852, 2896)))
        return root
    }

    private fun plainTree(): TestNode {
        val root = TestNode(className = "android.widget.FrameLayout", bounds = SCREEN)
        root.add(TestNode(viewId = ig("action_bar_root"), bounds = SCREEN))
        return root
    }

    companion object {
        // Geometry of the emulator the ig458 fixtures were captured on (1344 × 2992).
        val SCREEN = Bounds(0, 0, 1344, 2992)
        val HEADER = Bounds(0, 159, 1344, 476)
        const val LIST_TOP = 476
        const val LIST_BOTTOM = 2821 // the list runs on under the composer…
        const val CONTENT_BOTTOM = 2722 // …whose top edge is where messages end
        val LIST = Bounds(0, LIST_TOP, 1344, LIST_BOTTOM)
        val COMPOSER = Bounds(0, CONTENT_BOTTOM, 1344, 2920)
        val VIEWPORT = Bounds(0, LIST_TOP, 1344, CONTENT_BOTTOM)

        const val GAP = 36
        const val TOP_PAD = 18
        const val TEXT_H = 94
        const val SENDER_H = 48
        const val LOAD_MORE_H = 240
        const val REEL_W = 510
        const val REEL_CARD_H = 918
        const val POST_W = 720
        const val POST_CARD_H = 1154
        const val PILL_H = 72

        /** One page scroll: the visible height of the list. */
        const val PAGE = CONTENT_BOTTOM - LIST_TOP

        /** The Compose list: from the top of the header to under the composer. */
        val COMPOSE_LIST = Bounds(0, 159, 1344, LIST_BOTTOM)
        const val BAND_H = 192
        const val SIDE_W = 144

        private var nextSerial = 0
        const val ATTACH_MARGIN = 300

        const val SCROLL_ANIM_MS = 250L

        /**
         * Compose's default scroll spring (stiffness 1500, no bounce), which it runs until
         * [SPRING_THRESHOLD_PX] is left: a page takes ~390 ms. Measured on the emulator, taps
         * up to 400 ms after a page scroll began were swallowed, from 429 ms on they opened.
         */
        const val SPRING_OMEGA = 38.73
        const val SPRING_THRESHOLD_PX = 0.01
        const val OPEN_DELAY_MS = 320L
        const val BACK_DELAY_MS = 180L
        const val LOAD_DELAY_MS = 900L
    }
}
