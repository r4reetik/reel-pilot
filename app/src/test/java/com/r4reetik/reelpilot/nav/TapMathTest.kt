package com.r4reetik.reelpilot.nav

import com.r4reetik.reelpilot.core.Bounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TapMathTest {

    private val card = Bounds(168, 600, 678, 1500) // centre (423, 1050)

    @Test
    fun `taps the centre when nothing is in the way`() {
        assertEquals(423f to 1050f, TapMath.tapPoint(card, null, 120))
        assertEquals(423f to 1050f, TapMath.tapPoint(card, Bounds(1000, 0, 1300, 300), 120))
    }

    @Test
    fun `moves above the controls when there is more room there`() {
        val controls = Bounds(300, 1000, 500, 1200) // room above 400, below 300
        assertEquals(423f to 940f, TapMath.tapPoint(card, controls, 120))
    }

    @Test
    fun `moves below the controls when there is more room there`() {
        val controls = Bounds(300, 900, 500, 1100) // room above 300, below 400
        assertEquals(423f to 1160f, TapMath.tapPoint(card, controls, 120))
    }

    @Test
    fun `gives up when the controls cover nearly all of the card`() {
        val controls = Bounds(100, 650, 700, 1450) // 50 px either side
        assertNull(TapMath.tapPoint(card, controls, 120))
    }
}
