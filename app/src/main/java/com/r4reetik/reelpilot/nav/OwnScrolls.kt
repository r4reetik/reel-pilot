package com.r4reetik.reelpilot.nav

import com.r4reetik.reelpilot.core.UiNode
import com.r4reetik.reelpilot.instagram.ListShift
import com.r4reetik.reelpilot.instagram.Matcher
import com.r4reetik.reelpilot.instagram.RowSignature
import com.r4reetik.reelpilot.instagram.ThreadSnapshot
import kotlin.math.abs

/**
 * Works out how far each of the Navigator's own scrolls moved a list that doesn't number its
 * rows, so the positions items were seen at ([Cursor.at]) can move along with it. Call
 * [before] just before scrolling and [follow] at the next look.
 */
internal class OwnScrolls {

    /**
     * A scroll not yet followed: the rows on screen before it, which way the content went,
     * and for a page scroll how far a page can go (null: it was showing a card).
     */
    private class Scroll(val rows: List<RowSignature>?, val contentDown: Boolean, val page: IntRange?, val listHeight: Int)

    private var last: Scroll? = null

    /**
     * How far a page scroll goes, once measured, and the list height it was measured at. A
     * page is the list's height less its padding (it runs on under the header and the
     * composer), which can't be read — but a page that overlaps shows it.
     */
    private var pageSize: Pair<Int, Int>? = null

    /** About to scroll by a [page], or just enough to show a card. Nothing to do if rows are numbered. */
    fun before(root: UiNode, snap: ThreadSnapshot, contentDown: Boolean, page: Boolean) {
        if (snap.hasRows) return
        val listHeight = snap.listBounds.height
        val pages = if (!page) {
            null
        } else {
            pageSize?.takeIf { it.second == listHeight }?.first?.let { it..it }
                ?: minOf(snap.viewport.height, listHeight)..listHeight
        }
        last = Scroll(Matcher.rowSignatures(root), contentDown, pages, listHeight)
    }

    /** The scroll announced by [before] didn't happen after all. */
    fun forget() {
        last = null
    }

    /**
     * How the last scroll moved the list, or null if there was none. Measured from the rows
     * on screen before and after, where they overlap. Otherwise: a page that could scroll on
     * moved a page (between the visible area's height and the list's, until one is measured);
     * one that reached the end moved up to that; showing a card moved it up to a screen.
     */
    fun follow(root: UiNode, snap: ThreadSnapshot): Move? {
        val scroll = last ?: return null
        last = null
        val after = Matcher.rowSignatures(root)
        val measured = if (scroll.rows != null && after != null) ListShift.estimate(scroll.rows, after) else null
        val sign = if (scroll.contentDown) 1 else -1
        val page = scroll.page
        val most = page?.last ?: scroll.listHeight
        val scrollsOn = if (scroll.contentDown) snap.canScrollOlder else snap.canScrollNewer
        val fullPage = page?.takeIf { scrollsOn }

        val plausible = measured != null && measured * sign >= 0 &&
            abs(measured) <= most + PREDICTED_SLACK_PX &&
            (fullPage == null || abs(measured) >= fullPage.first - PREDICTED_SLACK_PX)
        if (plausible) {
            if (fullPage != null) pageSize = abs(measured) to scroll.listHeight
            return Move(measured, measured, MEASURED_SLACK_PX, 0)
        }
        // Unmeasured, the move was still at least what the rows on screen allow.
        val least = if (scroll.rows != null && after != null) {
            ListShift.leastMove(scroll.rows, after, snap.listBounds, scroll.contentDown)
        } else {
            0
        }
        return when {
            // A full page: from the shortest it can be, on to the longest.
            fullPage != null -> Move(measured, sign * fullPage.first, PREDICTED_SLACK_PX, sign * (fullPage.last - fullPage.first))
            // A page that hit the end: back from a whole one toward the least.
            page != null -> Move(measured, sign * most, PREDICTED_SLACK_PX, -sign * (most - least).coerceAtLeast(0))
            // A card shown: the smallest move is the likeliest, a screen the most.
            else -> Move(measured, sign * least, MEASURED_SLACK_PX, sign * (most - least).coerceAtLeast(0))
        }
    }

    /**
     * The list moved by [shift] px (positive: down), and possibly by up to [range] (signed)
     * more; [slack] is how far off that may be.
     */
    class Move(private val measured: Int?, val shift: Int, val slack: Int, val range: Int) {

        /** [c], moved along with the list. */
        fun applyTo(c: Cursor?): Cursor? {
            val at = c?.at ?: return c
            return c.copy(
                at = at.copy(top = at.top + shift, bottom = at.bottom + shift),
                slack = minOf(c.slack + slack, MAX_SLACK_PX),
                lo = c.lo + minOf(0, range),
                hi = c.hi + maxOf(0, range),
            )
        }

        override fun toString() = "${measured ?: "?"} → following $shift${if (range != 0) " (or up to $range more)" else ""}"
    }

    private companion object {
        /** Added to a cursor's slack by a measured move ([ListShift] lines rows up within 2 px). */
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
    }
}
