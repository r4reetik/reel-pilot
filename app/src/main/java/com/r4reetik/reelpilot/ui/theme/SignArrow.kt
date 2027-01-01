package com.r4reetik.reelpilot.ui.theme

/**
 * The arrow on taxiway direction signs: a straight shaft and a swept, flat-cut head. One
 * outline, drawn by both the Compose screens and the floating controls (plain Views).
 */
object SignArrow {
    /** Width of the arrow for a height of 1. */
    const val ASPECT = 1.9f

    // Pointing right, in a 1 × 1 box, clockwise from the top left of the shaft.
    private val outline = floatArrayOf(
        0f, 0.35f,
        0.66f, 0.35f,
        0.43f, 0f,
        0.68f, 0f,
        1f, 0.5f,
        0.68f, 1f,
        0.43f, 1f,
        0.66f, 0.65f,
        0f, 0.65f,
    )

    /**
     * Walks the outline inside the given box: [moveTo] for the first point, [lineTo] for the
     * rest. The caller closes the path.
     */
    inline fun trace(
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        pointsLeft: Boolean,
        moveTo: (Float, Float) -> Unit,
        lineTo: (Float, Float) -> Unit,
    ) {
        for (i in 0 until pointCount) {
            val x = left + width * (if (pointsLeft) 1f - x(i) else x(i))
            val y = top + height * y(i)
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
    }

    @PublishedApi internal val pointCount: Int get() = outline.size / 2
    @PublishedApi internal fun x(i: Int): Float = outline[i * 2]
    @PublishedApi internal fun y(i: Int): Float = outline[i * 2 + 1]
}
