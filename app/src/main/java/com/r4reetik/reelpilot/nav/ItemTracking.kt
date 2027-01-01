package com.r4reetik.reelpilot.nav

import com.r4reetik.reelpilot.core.Logger
import com.r4reetik.reelpilot.instagram.Matcher
import com.r4reetik.reelpilot.instagram.ThreadItem
import com.r4reetik.reelpilot.instagram.ThreadSnapshot

/**
 * Finds the item a [Cursor] stands for in a fresh look at the chat, and what lies on either
 * side of it: by list row where Instagram numbers its rows, otherwise by key and position.
 * Pure functions of what they're given.
 */
internal object ItemTracking {

    /**
     * [c] in this look, after a reel was open in between: carried over to the chat as it is
     * now, and moved to the reel the user was actually watching if that's another one
     * ([viewerAuthor], read in the viewer; null if it's known to be [c]).
     */
    fun refind(c: Cursor, viewerAuthor: String?, snap: ThreadSnapshot): Cursor =
        sync(relocate(rebase(c, snap), snap), viewerAuthor, snap)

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
     * On-screen items beyond [from] in direction [dir], nearest first.
     * With rows this is exact even when [from] has scrolled off screen behind us (a page
     * scroll never skips a row). Without rows: by key and position ([itemAt]).
     */
    fun itemsBeyond(from: Cursor, dir: Int, snap: ThreadSnapshot): List<ThreadItem> {
        val items = snap.items // top → bottom = older → newer
        val fromRow = from.row
        return if (snap.hasRows && fromRow != null) {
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
    }

    /**
     * The on-screen item [c] refers to, if visible: by row; in a list without rows, the item
     * with its key whose card is where the cursor's was.
     */
    fun itemAt(c: Cursor, snap: ThreadSnapshot): ThreadItem? {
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

    /** Which way to scroll to reach an off-screen [c]: by row, or by where it is; 0 if unknown. */
    fun directionToward(c: Cursor?, snap: ThreadSnapshot): Int {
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

    /** Two readings of a whole card edge agree within this. */
    private const val EDGE_NOISE_PX = 4
}
