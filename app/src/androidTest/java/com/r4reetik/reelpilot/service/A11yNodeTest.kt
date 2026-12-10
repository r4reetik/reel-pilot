package com.r4reetik.reelpilot.service

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.view.accessibility.AccessibilityNodeInfo.CollectionInfo
import android.view.accessibility.AccessibilityNodeInfo.CollectionItemInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.r4reetik.reelpilot.core.Bounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * [A11yNode] is the only code that turns Android's AccessibilityNodeInfo into the
 * [com.r4reetik.reelpilot.core.UiNode] the Instagram logic (and its JVM tests) work with.
 * These checks run on a device, against real node objects.
 */
@RunWith(AndroidJUnit4::class)
class A11yNodeTest {

    @Test
    fun mapsProperties() {
        val info = AccessibilityNodeInfo().apply {
            viewIdResourceName = "com.instagram.android:id/title_text"
            className = "android.widget.TextView"
            text = "creator1"
            contentDescription = "Reel by creator1."
            packageName = "com.instagram.android"
            isClickable = true
            setBoundsInScreen(Rect(168, 602, 678, 1520))
        }
        val node = A11yNode(info)
        assertEquals("com.instagram.android:id/title_text", node.viewId)
        assertEquals("android.widget.TextView", node.className)
        assertEquals("creator1", node.text)
        assertEquals("Reel by creator1.", node.contentDescription)
        assertEquals("com.instagram.android", node.packageName)
        assertTrue(node.isClickable)
        assertFalse(node.isScrollable)
        assertEquals(Bounds(168, 602, 678, 1520), node.bounds())
        assertEquals(0, node.childCount)
        assertNull(node.rowIndex)
        assertNull(node.rowCount)
    }

    @Test
    fun readsListRowsAndScrollability() {
        val list = AccessibilityNodeInfo().apply {
            isScrollable = true
            collectionInfo = CollectionInfo(12, 1, false)
            addAction(AccessibilityAction.ACTION_SCROLL_BACKWARD)
        }
        val node = A11yNode(list)
        assertEquals(12, node.rowCount)
        assertTrue(node.isScrollable)
        assertTrue(node.canScrollBackward)
        assertFalse(node.canScrollForward)

        val row = AccessibilityNodeInfo().apply {
            collectionItemInfo = CollectionItemInfo(7, 1, 0, 1, false)
        }
        assertEquals(7, A11yNode(row).rowIndex)
    }

    @Test
    fun keepsInvertedBoundsOfClippedNodes() {
        // Accessibility reports a fully clipped node with top > bottom; the matcher relies on
        // seeing that (negative height) to ignore it, so it must survive the conversion.
        val info = AccessibilityNodeInfo().apply { setBoundsInScreen(Rect(0, 476, 1344, 436)) }
        val bounds = A11yNode(info).bounds()
        assertTrue(bounds.height <= 0)
    }

    @Test
    fun equalityFollowsTheWrappedNode() {
        val info = AccessibilityNodeInfo()
        assertEquals(A11yNode(info), A11yNode(info))
        assertEquals(A11yNode(info).hashCode(), A11yNode(info).hashCode())
    }
}
