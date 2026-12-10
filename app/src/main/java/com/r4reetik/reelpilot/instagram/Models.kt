package com.r4reetik.reelpilot.instagram

import com.r4reetik.reelpilot.core.Bounds
import com.r4reetik.reelpilot.core.UiNode

/** Kind of shared media in a DM thread. */
enum class MediaType { REEL, POST }

/** Best-effort reaction state of a shared-media message. */
sealed interface Reaction {
    /** A reaction whose emoji could be parsed from the tree. */
    data class Emoji(val value: String) : Reaction

    /** A reaction clearly exists but its emoji couldn't be parsed. */
    data object UnknownReaction : Reaction

    /** No reaction on this item. */
    data object None : Reaction
}

/** Which Instagram surface is on screen, as far as Reel Pilot cares. See [Matcher.classify]. */
enum class DmScreen {
    /** Anything else (feed, inbox, another app…). */
    NONE,

    /** A direct-message chat. */
    THREAD,

    /** The full-screen reel/post viewer opened from a chat. */
    VIEWER,

    /** Instagram's story viewer — carries the same reply bar as [VIEWER] but is never one. */
    STORY,
}

/** A shared-media card found on screen: the live [node], its [type] and on-screen [bounds]. */
data class MediaMatch(
    val node: UiNode,
    val type: MediaType,
    val bounds: Bounds,
)

/**
 * A received shared item in a [ThreadSnapshot]: the card, its identity [key]
 * ([Matcher.signatureFor]) and the message-list [row] it sits in (newest message = row 0;
 * null if Instagram stops reporting rows).
 */
data class ThreadItem(
    val match: MediaMatch,
    val key: String,
    val row: Int?,
) {
    /** The item's reaction, once read ([Matcher.reactionFor] costs a few calls into Instagram). */
    @Volatile
    var knownReaction: Reaction? = null

    /** Read (once) and return the item's reaction. */
    fun reaction(): Reaction = knownReaction ?: Matcher.reactionFor(match.node).also { knownReaction = it }
}

/** One look at a DM thread, as the Navigator uses it. See [Matcher.threadSnapshot]. */
data class ThreadSnapshot(
    /** Received shared items, top → bottom. */
    val items: List<ThreadItem>,
    /** The tappable part of the message list (below the header, above the composer). */
    val viewport: Bounds,
    /** Messages currently loaded in the list, or null if not reported. */
    val rowCount: Int?,
    /** Rows on screen right now (newest = 0), or null if not reported. */
    val visibleRows: IntRange?,
    val canScrollNewer: Boolean,
    val canScrollOlder: Boolean,
    /** Instagram is showing its "load older messages" row. */
    val moreToLoad: Boolean,
    /** The message list's own bounds (they can run on under the header and composer). */
    val listBounds: Bounds = viewport,
) {
    /** True when every item has a row, so rows can be trusted for ordering and identity. */
    val hasRows: Boolean get() = visibleRows != null && rowCount != null && items.all { it.row != null }

    /** The newest message in the chat (row 0) is on screen: nothing newer exists to scroll to. */
    val newestOnScreen: Boolean get() = hasRows && visibleRows?.first == 0
}

/** One item in a [ScanResult], ordered top→bottom within the thread. */
data class ScanItem(
    val type: MediaType,
    val bounds: Bounds,
    val reaction: Reaction,
)

/**
 * The outcome of one on-demand scan of the current DM thread (diagnostics / debug).
 *
 * [items] are ordered top→bottom. [anchorIndex] is the item the play button would open —
 * the bottom-most mostly visible one — or -1 if there is no media. [viewport] is the visible
 * thread area used for the visibility calculation.
 */
data class ScanResult(
    val inThread: Boolean,
    val items: List<ScanItem>,
    val anchorIndex: Int,
    val viewport: Bounds,
) {
    val mediaCount: Int get() = items.size
    val anchor: ScanItem? get() = items.getOrNull(anchorIndex)

    companion object {
        val NOT_IN_THREAD = ScanResult(inThread = false, items = emptyList(), anchorIndex = -1, viewport = Bounds.EMPTY)
    }
}

/** A message row on screen and a hash of its content (see [Matcher.rowSignatures]). */
data class RowSignature(val bounds: Bounds, val hash: Int)

/**
 * How far a chat list moved across a scroll, measured from the rows on screen before and
 * after it: the offset that lines up the most rows with the same content. Used where the
 * list doesn't number its rows (the Compose chat), so the Navigator can keep track of an
 * item by its position.
 */
object ListShift {

    /**
     * Px the content moved down (negative: up), or null if no rows line up (it moved further
     * than a screen) or it can't be told (identical rows repeated). A move only counts if it
     * explains what's on screen now: rows it would leave in view must be there.
     */
    fun estimate(before: List<RowSignature>, after: List<RowSignature>): Int? {
        val scored = possibleMoves(before, after)
        val (best, bestScore) = scored.firstOrNull() ?: return null
        // Equally good offsets far apart (identical rows repeated) can't be told apart.
        val tie = scored.drop(1).any { (d, s) -> s == bestScore && kotlin.math.abs(d - best) > TOLERANCE_PX }
        return if (tie) null else best
    }

    /**
     * The least the content can have moved (≥ 0, down if [contentDown], else up) to show
     * [after]: the smallest move that explains the rows, or — if none does — enough that
     * none of the rows [before] (each whole in [list]) is whole on screen any more.
     */
    fun leastMove(before: List<RowSignature>, after: List<RowSignature>, list: Bounds, contentDown: Boolean): Int {
        val sign = if (contentDown) 1 else -1
        possibleMoves(before, after).map { it.first * sign }.filter { it >= 0 }.minOrNull()?.let { return it }
        if (before.isEmpty()) return 0
        val least = if (contentDown) list.bottom - before.minOf { it.bounds.bottom } else before.maxOf { it.bounds.top } - list.top
        return least.coerceAtLeast(0)
    }

    /** Moves that explain what's on screen now, with how many rows each lines up, best first. */
    private fun possibleMoves(before: List<RowSignature>, after: List<RowSignature>): List<Pair<Int, Int>> {
        if (before.isEmpty() || after.isEmpty()) return emptyList()
        val candidates = HashSet<Int>()
        for (b in before) for (a in after) if (a.hash == b.hash && kotlin.math.abs(a.bounds.height - b.bounds.height) <= TOLERANCE_PX) {
            candidates.add(a.bounds.top - b.bounds.top)
        }
        val inView = after.minOf { it.bounds.top } - TOLERANCE_PX..after.maxOf { it.bounds.bottom } + TOLERANCE_PX
        return candidates
            .map { d -> d to score(d, before, after) }
            .filter { (d, score) -> score > 0 && consistent(d, score, before, inView) }
            .sortedByDescending { it.second }
    }

    /** At least two thirds of the rows that moving by [d] keeps in view were found there. */
    private fun consistent(d: Int, score: Int, before: List<RowSignature>, inView: IntRange): Boolean {
        val expected = before.count { it.bounds.top + d in inView && it.bounds.bottom + d in inView }
        return score * 3 >= expected * 2
    }

    private fun score(d: Int, before: List<RowSignature>, after: List<RowSignature>): Int = before.count { b ->
        after.any { a -> a.hash == b.hash && kotlin.math.abs(a.bounds.top - (b.bounds.top + d)) <= TOLERANCE_PX }
    }

    private const val TOLERANCE_PX = 2
}
