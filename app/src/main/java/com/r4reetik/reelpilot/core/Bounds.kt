package com.r4reetik.reelpilot.core

/**
 * An immutable screen rectangle, in pixels. The pure-Kotlin stand-in for
 * `android.graphics.Rect`, so the Instagram logic (matching, anchor choice, navigation)
 * has no Android dependency and runs in plain JVM unit tests.
 *
 * Like `Rect`, edges are not normalised: Android's accessibility API returns *clipped*
 * bounds, and a node scrolled fully out of its parent comes back inverted (bottom above
 * top, e.g. `[168,476][678,364]`). [height]/[width] then go negative and [isEmpty] is
 * true — callers rely on that to skip off-screen nodes.
 */
data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {

    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val isEmpty: Boolean get() = left >= right || top >= bottom

    val centerX: Int get() = (left + right) shr 1
    val centerY: Int get() = (top + bottom) shr 1
    val exactCenterX: Float get() = (left + right) * 0.5f
    val exactCenterY: Float get() = (top + bottom) * 0.5f

    /** True if [x],[y] lies inside (left/top inclusive, right/bottom exclusive), like `Rect.contains`. */
    fun contains(x: Int, y: Int): Boolean = !isEmpty && x >= left && x < right && y >= top && y < bottom

    /** True if [other] lies entirely inside this (and this is non-empty), like `Rect.contains(Rect)`. */
    fun contains(other: Bounds): Boolean =
        !isEmpty && left <= other.left && top <= other.top && right >= other.right && bottom >= other.bottom

    /** True if the two rectangles overlap, like `Rect.intersects`. */
    fun intersects(other: Bounds): Boolean =
        left < other.right && other.left < right && top < other.bottom && other.top < bottom

    /** The overlap with [other], or null if they don't overlap (`Rect.intersect` returning false). */
    fun intersect(other: Bounds): Bounds? =
        if (!intersects(other)) {
            null
        } else {
            Bounds(maxOf(left, other.left), maxOf(top, other.top), minOf(right, other.right), minOf(bottom, other.bottom))
        }

    /** Grown (negative [d]) or shrunk (positive [d]) by [d] on every side, like `Rect.inset`. */
    fun inset(d: Int): Bounds = Bounds(left + d, top + d, right - d, bottom - d)

    fun withTop(newTop: Int): Bounds = copy(top = newTop)
    fun withBottom(newBottom: Int): Bounds = copy(bottom = newBottom)

    /** `[l,t][r,b]` — the format uiautomator dumps and `Rect.toShortString` use. */
    fun toShortString(): String = "[$left,$top][$right,$bottom]"

    override fun toString(): String = toShortString()

    companion object {
        val EMPTY = Bounds(0, 0, 0, 0)

        private val SHORT = Regex("""\[(-?\d+),(-?\d+)]\[(-?\d+),(-?\d+)]""")

        /** Parse `[l,t][r,b]` (uiautomator's `bounds` attribute); null if malformed. */
        fun parse(s: String): Bounds? {
            val m = SHORT.matchEntire(s.trim()) ?: return null
            val (l, t, r, b) = m.destructured
            return Bounds(l.toInt(), t.toInt(), r.toInt(), b.toInt())
        }
    }
}
