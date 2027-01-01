package com.r4reetik.reelpilot.nav

import com.r4reetik.reelpilot.core.Bounds
import com.r4reetik.reelpilot.instagram.ThreadItem
import com.r4reetik.reelpilot.instagram.ThreadSnapshot

/** Step directions: toward newer messages (down the chat) / older messages (up). */
internal const val NEWER = 1
internal const val OLDER = -1

/**
 * An item's identity: its key, its list row with the row count it was read at, and where
 * its card was on screen ([at]) — what tells items apart in a list without rows. An edge
 * cut off by the list ([topCut], [bottomCut]) only bounds where the card's real edge is.
 * After moves that couldn't be measured exactly, the card is likely at [at] but may be
 * anywhere from [lo] to [hi] px off it, give or take [slack].
 */
internal data class Cursor(
    val key: String,
    val row: Int?,
    val rowCount: Int?,
    val at: Bounds? = null,
    val topCut: Boolean = false,
    val bottomCut: Boolean = false,
    val slack: Int = POSITION_TOLERANCE_PX,
    val lo: Int = 0,
    val hi: Int = 0,
) {
    companion object {
        /**
         * How far a card may be from where the cursor saw it and still be the same item, in a
         * list without rows (after Back, Instagram restores the chat's scroll to the pixel).
         */
        const val POSITION_TOLERANCE_PX = 24

        /** A card edge this close to the list's edge is taken as cut off by it. */
        const val EDGE_PX = 2
    }
}

/** Where [this] item is now, to find it again in a later look at the chat. */
internal fun ThreadItem.toCursor(snap: ThreadSnapshot): Cursor {
    val b = match.bounds
    val list = snap.listBounds
    return Cursor(
        key, row, snap.rowCount, b,
        topCut = b.top <= list.top + Cursor.EDGE_PX,
        bottomCut = b.bottom >= list.bottom - Cursor.EDGE_PX,
    )
}
