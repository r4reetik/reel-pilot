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
