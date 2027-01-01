package com.r4reetik.reelpilot.overlay

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.r4reetik.reelpilot.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** How the control bar's arrows show, and say, that there's nothing further that way. */
@RunWith(AndroidJUnit4::class)
class ControlBarTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun draw(view: View): Bitmap {
        val unspecified = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        view.measure(unspecified, unspecified)
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        return createBitmap(view.width, view.height).also { view.draw(Canvas(it)) }
    }

    private fun Bitmap.hasColumnTallerThanShaft(x: Int): Boolean =
        (0 until height).count { get(x, it) ushr 24 > 128 } > height / 5

    @Test
    fun anArrowWithNothingFurtherIsDifferentInShapeAndSaysSo() = onMain {
        for (left in listOf(true, false)) {
            val arrow = ArrowView(context, pointsLeft = left)
            val normal = draw(arrow)
            assertNull(arrow.stateDescription)

            arrow.atEnd = true
            val atEnd = draw(arrow)
            val expected = if (left) R.string.state_oldest else R.string.state_newest
            assertEquals(context.getString(expected), arrow.stateDescription)

            // Shape, not just colour: the tip ends in a full-height bar instead of a point.
            val columns = 0 until normal.width
            val drawn = columns.filter { x -> (0 until normal.height).any { normal[x, it] ushr 24 > 128 } }
            val tip = if (left) drawn.first() + 1 else drawn.last() - 1
            assertFalse("the normal tip is a point", normal.hasColumnTallerThanShaft(tip))
            assertTrue("the tip at the end is a bar", atEnd.hasColumnTallerThanShaft(tip))

            arrow.atEnd = false
            assertNull(arrow.stateDescription)
        }
    }

    @Test
    fun arrowsKeepTheirTouchTargetAndColour() = onMain {
        val arrow = ArrowView(context, pointsLeft = true)
        val drawn = draw(arrow)
        val density = context.resources.displayMetrics.density
        assertEquals((48 * density).toInt(), arrow.width)
        assertEquals((48 * density).toInt(), arrow.height)
        assertEquals(ContextCompat.getColor(context, R.color.sign_yellow), drawn[arrow.width / 2, arrow.height / 2])
    }

    private fun onMain(block: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(block)
}
