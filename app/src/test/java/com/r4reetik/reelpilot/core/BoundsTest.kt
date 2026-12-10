package com.r4reetik.reelpilot.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoundsTest {

    @Test
    fun `parses uiautomator bounds, including negative and inverted ones`() {
        assertEquals(Bounds(0, 476, 1344, 2821), Bounds.parse("[0,476][1344,2821]"))
        assertEquals(Bounds(204, 476, 642, -167), Bounds.parse(" [204,476][642,-167] "))
        assertNull(Bounds.parse("0,0,10,10"))
        assertNull(Bounds.parse(""))
    }

    @Test
    fun `short string round trips`() {
        val b = Bounds(1, 2, 3, 4)
        assertEquals("[1,2][3,4]", b.toShortString())
        assertEquals(b, Bounds.parse(b.toString()))
    }

    @Test
    fun `size and centre`() {
        val b = Bounds(10, 20, 31, 41)
        assertEquals(21, b.width)
        assertEquals(21, b.height)
        assertEquals(20, b.centerX)
        assertEquals(30.5f, b.exactCenterY)
    }

    @Test
    fun `inverted bounds are empty and contain nothing`() {
        val clipped = Bounds(168, 476, 888, 436) // fully clipped above the list
        assertTrue(clipped.isEmpty)
        assertTrue(clipped.height < 0)
        assertFalse(clipped.contains(200, 450))
        assertTrue(Bounds.EMPTY.isEmpty)
    }

    @Test
    fun `contains is half open`() {
        val b = Bounds(0, 0, 10, 10)
        assertTrue(b.contains(0, 0))
        assertFalse(b.contains(10, 5))
        assertTrue(b.contains(Bounds(2, 2, 10, 10)))
        assertFalse(b.contains(Bounds(2, 2, 11, 10)))
        // Like android.graphics.Rect: an empty rect never contains anything.
        assertFalse(Bounds(5, 5, 5, 5).contains(Bounds(5, 5, 5, 5)))
    }

    @Test
    fun `intersection`() {
        val a = Bounds(0, 0, 100, 100)
        assertEquals(Bounds(50, 50, 100, 100), a.intersect(Bounds(50, 50, 150, 150)))
        assertNull(a.intersect(Bounds(100, 0, 200, 100))) // touching edges don't overlap
        assertTrue(a.intersects(Bounds(99, 99, 101, 101)))
        assertFalse(a.intersects(Bounds(0, 100, 100, 200)))
    }

    @Test
    fun `inset and edges`() {
        assertEquals(Bounds(16, 16, 84, 84), Bounds(0, 0, 100, 100).inset(16))
        assertEquals(Bounds(-16, -16, 116, 116), Bounds(0, 0, 100, 100).inset(-16))
        assertEquals(Bounds(0, 40, 100, 100), Bounds(0, 0, 100, 100).withTop(40))
        assertEquals(Bounds(0, 0, 100, 60), Bounds(0, 0, 100, 100).withBottom(60))
    }
}
