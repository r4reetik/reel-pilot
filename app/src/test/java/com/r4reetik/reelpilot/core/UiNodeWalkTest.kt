package com.r4reetik.reelpilot.core

import com.r4reetik.reelpilot.testing.TestNode
import org.junit.Assert.assertEquals
import org.junit.Test

class UiNodeWalkTest {

    private fun tree(): TestNode {
        val root = TestNode(text = "root")
        val a = root.add(TestNode(text = "a"))
        a.add(TestNode(text = "a1"))
        a.add(TestNode(text = "a2"))
        root.add(TestNode(text = "b"))
        return root
    }

    @Test
    fun `walks depth first in natural order with depths`() {
        val walked = tree().walk().map { (n, d) -> "${n.text}@$d" }.toList()
        assertEquals(listOf("root@0", "a@1", "a1@2", "a2@2", "b@1"), walked)
    }

    @Test
    fun `walk is bounded by node count and depth`() {
        assertEquals(listOf("root", "a"), tree().walk(maxNodes = 2).map { it.first.text }.toList())
        assertEquals(listOf("root", "a", "b"), tree().walk(maxDepth = 1).map { it.first.text }.toList())
    }

    @Test
    fun `short view id`() {
        assertEquals("message_list", shortViewId("com.instagram.android:id/message_list"))
        assertEquals("plain", shortViewId("plain"))
    }
}
