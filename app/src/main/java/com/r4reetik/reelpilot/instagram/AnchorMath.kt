package com.r4reetik.reelpilot.instagram

import com.r4reetik.reelpilot.core.Bounds

/**
 * Pure geometry for choosing the anchor (the item the play button opens) and ordering
 * media. Kept separate from [Matcher] (Instagram-specific) so it's trivially testable.
 */
object AnchorMath {

    /**
     * The play button's target is the bottom-most reel/post the user can see in full. ~0.98
     * (not 1.0) absorbs sub-pixel rounding between a card's bounds and the viewport. If
     * nothing clears it, [chooseAnchorIndex] falls back to the most-visible item.
     */
    const val FULLY_VISIBLE = 0.98f

    /** Fraction (0f..1f) of [item]'s height that lies within [viewport]. */
    fun visibleFraction(item: Bounds, viewport: Bounds): Float {
        val height = item.height
        if (height <= 0) return 0f
        val top = maxOf(item.top, viewport.top)
        val bottom = minOf(item.bottom, viewport.bottom)
        return (bottom - top).coerceAtLeast(0).toFloat() / height
    }

    /** Stable ordering used everywhere: top→bottom by top edge, then left edge. */
    fun <T> sortedTopToBottom(items: List<T>, bounds: (T) -> Bounds): List<T> =
        items.sortedWith(compareBy({ bounds(it).top }, { bounds(it).left }))

    /**
     * The anchor = the bottom-most item with ≥ [threshold] of its height inside [viewport]
     * ([itemsTopToBottom] must already be ordered top→bottom). If nothing clears the
     * threshold, falls back to the most-visible item (ties → bottom-most), so a single
     * partly clipped item is still anchorable; -1 only when the list is empty.
     */
    fun chooseAnchorIndex(
        itemsTopToBottom: List<Bounds>,
        viewport: Bounds,
        threshold: Float = FULLY_VISIBLE,
    ): Int {
        if (itemsTopToBottom.isEmpty()) return -1
        for (i in itemsTopToBottom.indices.reversed()) {
            if (visibleFraction(itemsTopToBottom[i], viewport) >= threshold) return i
        }
        var best = -1
        var bestFraction = -1f
        for (i in itemsTopToBottom.indices) {
            val f = visibleFraction(itemsTopToBottom[i], viewport)
            if (f >= bestFraction) {
                bestFraction = f
                best = i
            }
        }
        return best
    }
}
