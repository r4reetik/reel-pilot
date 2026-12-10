package com.r4reetik.reelpilot.service

import android.annotation.SuppressLint
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import com.r4reetik.reelpilot.core.Bounds
import com.r4reetik.reelpilot.core.UiNode

/**
 * [UiNode] backed by a live [AccessibilityNodeInfo] from Instagram's window — the only
 * place the Instagram logic touches the accessibility API.
 *
 * Children are fetched without prefetching when asked (`child(i, prefetch = false)`): the
 * message list's children are re-read on every look and must come back fresh.
 */
class A11yNode(val info: AccessibilityNodeInfo) : UiNode {

    override val viewId: String? get() = info.viewIdResourceName
    override val className: String? get() = info.className?.toString()
    override val text: String? get() = info.text?.toString()
    override val contentDescription: String? get() = info.contentDescription?.toString()
    override val packageName: String? get() = info.packageName?.toString()
    override val isClickable: Boolean get() = info.isClickable
    override val isScrollable: Boolean get() = info.isScrollable
    override val windowId: Int get() = info.windowId
    override val childCount: Int get() = info.childCount

    // 0 ("no prefetching") is a valid strategy, though not one of the annotated flags.
    @SuppressLint("WrongConstant")
    override fun child(index: Int, prefetch: Boolean): UiNode? {
        val child = if (prefetch) info.getChild(index) else info.getChild(index, NO_PREFETCH)
        return child?.let(::A11yNode)
    }

    override fun parent(): UiNode? = info.parent?.let(::A11yNode)

    override fun bounds(): Bounds {
        val r = Rect()
        info.getBoundsInScreen(r)
        return Bounds(r.left, r.top, r.right, r.bottom)
    }

    override fun findById(fullId: String): List<UiNode> =
        info.findAccessibilityNodeInfosByViewId(fullId).orEmpty().map(::A11yNode)

    override val rowIndex: Int? get() = info.collectionItemInfo?.rowIndex
    override val rowCount: Int? get() = info.collectionInfo?.rowCount

    override val canScrollForward: Boolean get() = AccessibilityAction.ACTION_SCROLL_FORWARD in info.actionList
    override val canScrollBackward: Boolean get() = AccessibilityAction.ACTION_SCROLL_BACKWARD in info.actionList

    override fun refresh(): Boolean = info.refresh()

    override fun scrollForward(): Boolean = info.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)

    override fun scrollBackward(): Boolean = info.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)

    override fun scrollToRow(row: Int): Boolean {
        val args = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_ROW_INT, row)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_COLUMN_INT, 0)
        }
        return info.performAction(AccessibilityAction.ACTION_SCROLL_TO_POSITION.id, args)
    }

    override fun showOnScreen(): Boolean = info.performAction(AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)

    override fun equals(other: Any?): Boolean = other is A11yNode && other.info == info
    override fun hashCode(): Int = info.hashCode()

    private companion object {
        /** `getChild(index, prefetchingStrategy)` with no prefetching: one fresh node. */
        const val NO_PREFETCH = 0
    }
}
