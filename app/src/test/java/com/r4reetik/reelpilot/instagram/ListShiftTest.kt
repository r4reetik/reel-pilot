package com.r4reetik.reelpilot.instagram

import com.r4reetik.reelpilot.core.Bounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ListShiftTest {

    private fun row(top: Int, height: Int, hash: Int) = RowSignature(Bounds(0, top, 1440, top + height), hash)

    @Test
    fun `measures how far the rows moved`() {
        val before = listOf(row(500, 120, 1), row(650, 900, 2), row(1600, 120, 3))
        val after = before.map { row(it.bounds.top + 700, it.bounds.height, it.hash) }.drop(1) // the last one left the screen
        assertEquals(700, ListShift.estimate(before, after))
        assertEquals(-700, ListShift.estimate(after, before))
    }

    @Test
    fun `nothing in common means it moved further than a screen`() {
        assertNull(ListShift.estimate(listOf(row(500, 120, 1)), listOf(row(900, 120, 2))))
        assertNull(ListShift.estimate(emptyList(), listOf(row(900, 120, 2))))
    }

    @Test
    fun `identical rows repeated are not mistaken for a move`() {
        // Two identical "ok" messages: moving by their spacing lines up one row either way.
        val before = listOf(row(500, 120, 7), row(700, 120, 7))
        val after = listOf(row(700, 120, 7), row(900, 120, 7))
        // 200 lines up both; 400 only one — 200 wins.
        assertEquals(200, ListShift.estimate(before, after))
        // A single repeated row is ambiguous: 0 and 200 line up one row each.
        assertNull(ListShift.estimate(listOf(row(500, 120, 7), row(700, 120, 7)), listOf(row(700, 120, 7))))
    }

    @Test
    fun `the most rows lined up wins over a coincidence`() {
        val before = listOf(row(100, 120, 1), row(300, 120, 2), row(500, 120, 3), row(700, 120, 1))
        val after = listOf(row(150, 120, 1), row(350, 120, 2), row(550, 120, 3), row(750, 120, 1))
        assertEquals(50, ListShift.estimate(before, after))
    }
}
