package com.r4reetik.reelpilot.instagram

import com.r4reetik.reelpilot.core.Bounds
import org.junit.Assert.assertEquals
import org.junit.Test

class AnchorMathTest {

    private val viewport = Bounds(0, 400, 1000, 2400)

    private fun item(top: Int, bottom: Int) = Bounds(100, top, 600, bottom)

    @Test
    fun `visible fraction`() {
        assertEquals(1f, AnchorMath.visibleFraction(item(500, 1500), viewport), 0f)
        assertEquals(0.5f, AnchorMath.visibleFraction(item(2000, 2800), viewport), 0f)
        assertEquals(0f, AnchorMath.visibleFraction(item(2500, 2900), viewport), 0f)
        assertEquals(0f, AnchorMath.visibleFraction(item(500, 500), viewport), 0f) // no height
        assertEquals(0f, AnchorMath.visibleFraction(item(500, 300), viewport), 0f) // inverted
    }

    @Test
    fun `anchor is the bottom-most item over the threshold`() {
        val items = listOf(item(450, 1350), item(1400, 2300), item(2350, 3250))
        // The third is mostly cut off; the second is the bottom-most fully visible one.
        assertEquals(1, AnchorMath.chooseAnchorIndex(items, viewport, AnchorMath.FULLY_VISIBLE))
    }

    @Test
    fun `falls back to the most visible item, preferring the lower on a tie`() {
        val items = listOf(item(0, 800), item(2000, 2800)) // both half visible
        assertEquals(1, AnchorMath.chooseAnchorIndex(items, viewport, AnchorMath.FULLY_VISIBLE))
        val skewed = listOf(item(0, 1000), item(2200, 2800)) // 60% vs 33%
        assertEquals(0, AnchorMath.chooseAnchorIndex(skewed, viewport, AnchorMath.FULLY_VISIBLE))
    }

    @Test
    fun `no items, no anchor`() {
        assertEquals(-1, AnchorMath.chooseAnchorIndex(emptyList(), viewport))
    }

    @Test
    fun `sorts top to bottom then left to right`() {
        val a = Bounds(500, 100, 600, 200)
        val b = Bounds(0, 100, 100, 200)
        val c = Bounds(0, 50, 100, 90)
        assertEquals(listOf(c, b, a), AnchorMath.sortedTopToBottom(listOf(a, b, c)) { it })
    }
}
