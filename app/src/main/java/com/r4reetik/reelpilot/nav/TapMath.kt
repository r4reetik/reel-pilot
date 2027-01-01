package com.r4reetik.reelpilot.nav

import com.r4reetik.reelpilot.core.Bounds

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
