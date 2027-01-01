package com.r4reetik.reelpilot.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Checks every colour pair the app puts together against WCAG 2.2: 4.5:1 for text (1.4.3) and
 * 3:1 for the parts of a control you need to see (1.4.11). Add a pair here when a screen starts
 * using a new one.
 */
class PaletteContrastTest {

    private fun contrast(a: Color, b: Color): Double {
        val (hi, lo) = listOf(a.luminance().toDouble(), b.luminance().toDouble()).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun atLeast(min: Double, what: String, front: Color, back: Color) {
        val ratio = contrast(front, back)
        println("%5.2f:1  %s".format(ratio, what))
        assertTrue("$what is %.2f:1, needs $min:1".format(ratio), ratio >= min)
    }

    private fun text(what: String, front: Color, back: Color) = atLeast(4.5, what, front, back)
    private fun part(what: String, front: Color, back: Color) = atLeast(3.0, what, front, back)

    private fun checkTheme(name: String, c: ColorScheme) {
        text("$name: text on the page", c.onBackground, c.background)
        text("$name: secondary text on the page", c.onSurfaceVariant, c.background)
        text("$name: secondary text on a code block", c.onSurfaceVariant, c.surfaceVariant)
        text("$name: yellow sign lettering", c.onPrimaryContainer, c.primaryContainer)
        text("$name: red sign lettering", c.onError, c.error)
        part("$name: red sign on the page", c.error, c.background)
        part("$name: switch that is on, track", c.primary, c.background)
        part("$name: switch that is on, block", c.onPrimary, c.primary)
        part("$name: switch that is off; rest of a slider", c.outline, c.background)
        part("$name: focus ring", c.primary, c.background)
    }

    @Test
    fun `light theme meets WCAG AA`() = checkTheme("light", LightColors)

    @Test
    fun `dark theme meets WCAG AA`() = checkTheme("dark", DarkColors)

    @Test
    fun `location signs are readable`() = text("yellow lettering on black", SignYellow, SignBlack)

    @Test
    fun `the floating play button stands out on any background`() {
        // Over someone else's screen the background can be anything, so either the yellow panel
        // or its black edge has to reach 3:1 against every shade from black to white.
        for (grey in 0..255) {
            val behind = Color(grey, grey, grey)
            val best = maxOf(contrast(SignYellow, behind), contrast(SignBlack, behind))
            assertTrue("only %.2f:1 over grey $grey".format(best), best >= 3.0)
        }
    }

    @Test
    fun `the control bar's marks are visible on it`() {
        part("bar: arrows", SignYellow, SignBlack)
        part("bar: close", TextSecondaryDark, SignBlack)
        part("bar: arrow at the end", ControlDark, SignBlack)
    }

    @Test
    fun `colors xml has the same values`() {
        val xml = File("src/main/res/values/colors.xml").readText()
        fun resource(name: String): Int {
            val hex = Regex("""<color name="$name">#([0-9A-Fa-f]+)</color>""").find(xml)!!.groupValues[1]
            return (if (hex.length == 6) "FF$hex" else hex).toLong(16).toInt()
        }
        mapOf(
            "sign_yellow" to SignYellow,
            "sign_black" to SignBlack,
            "sign_grey" to TextSecondaryDark,
            "sign_grey_dim" to ControlDark,
            "surface_light" to PageLight,
            "surface_dark" to PageDark,
        ).forEach { (name, color) -> assertEquals(name, color.toArgb(), resource(name)) }
    }
}
