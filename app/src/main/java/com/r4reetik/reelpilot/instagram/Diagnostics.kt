package com.r4reetik.reelpilot.instagram

import com.r4reetik.reelpilot.BuildConfig
import com.r4reetik.reelpilot.core.UiNode
import com.r4reetik.reelpilot.core.shortViewId
import com.r4reetik.reelpilot.core.walk

/**
 * Read-only reporting over Instagram's live view tree — the main tool for fixing detection
 * after an Instagram update. [dumpTree] shows what's actually on screen (so you can spot
 * what Instagram renamed), [matcherReport] what [Matcher] makes of it, and [dumpXml] writes
 * the screen in uiautomator's format so it can become a test fixture.
 *
 * Release builds never show on-screen text (message contents, names) unless asked to: only
 * its length. View-ids, classes and bounds are all that fixing detection needs, and the
 * accessibility disclosure doesn't cover displaying or copying chat contents.
 */
object Diagnostics {

    private const val MAX_NODES = 1500
    private const val MAX_DEPTH = 60

    /** A readable, indented dump: class, short view-id, description, text, flags and bounds. */
    fun dumpTree(root: UiNode?, redactText: Boolean = !BuildConfig.DEBUG): String {
        root ?: return NO_WINDOW
        val sb = StringBuilder()
        sb.append("Tree dump — package=").append(root.packageName ?: "?").append('\n')
        if (redactText) sb.append("(text hidden — shown as its length)\n")
        var count = 0
        for ((node, depth) in root.walk(MAX_NODES, MAX_DEPTH)) {
            count++
            repeat(depth) { sb.append("  ") }
            sb.append(simpleClassName(node.className))
            node.viewId?.let { sb.append(" #").append(shortViewId(it)) }
            node.contentDescription?.takeUnless { it.isBlank() }?.let { sb.append(" desc=").append(shown(it, redactText)) }
            node.text?.takeUnless { it.isBlank() }?.let { sb.append(" text=").append(shown(it, redactText)) }
            val flags = buildList {
                if (node.isClickable) add("click")
                if (node.isScrollable) add("scroll")
            }
            if (flags.isNotEmpty()) sb.append(' ').append(flags.joinToString(",", "(", ")"))
            sb.append(' ').append(node.bounds().toShortString()).append('\n')
        }
        if (count >= MAX_NODES) sb.append("… (truncated at ").append(MAX_NODES).append(" nodes)\n")
        sb.append("— ").append(count).append(" nodes —")
        return sb.toString()
    }

    /**
     * What [Matcher] makes of the current screen: screen predicates, the message list, every
     * detected media item (signal, reaction, signature, bounds) and the chosen anchor.
     */
    fun matcherReport(root: UiNode?, detectPosts: Boolean): String {
        root ?: return NO_WINDOW
        val sb = StringBuilder()
        sb.append("Matcher report\n")
        sb.append("package: ").append(root.packageName ?: "?").append('\n')
        sb.append("screen: ").append(Matcher.classify(root)).append('\n')
        sb.append("in DM thread: ").append(Matcher.isInDmThread(root)).append('\n')
        sb.append("DM media viewer: ").append(Matcher.isDmMediaViewer(root)).append('\n')
        sb.append("reel viewer open: ").append(Matcher.isReelViewerOpen(root)).append('\n')
        sb.append("story viewer: ").append(Matcher.isStoryViewer(root)).append('\n')
        Matcher.viewerAuthor(root)?.let { sb.append("viewer author: ").append(shown(it, !BuildConfig.DEBUG)).append('\n') }

        val scrollable = Matcher.findThreadScrollable(root)
        sb.append("message list: ").append(scrollable?.bounds()?.toShortString()?.let { "found $it" } ?: "not found").append('\n')
        if (scrollable != null) {
            sb.append("group chat: ").append(Matcher.looksLikeGroupThread(root)).append('\n')
        }
        sb.append("detect posts: ").append(if (detectPosts) "on" else "off").append('\n')

        Matcher.threadSnapshot(root, detectPosts)?.let { snap ->
            sb.append("viewport: ").append(snap.viewport.toShortString()).append('\n')
            sb.append("list rows: on screen ").append(snap.visibleRows ?: "?")
                .append(" of ").append(snap.rowCount ?: "?")
                .append(" · scroll newer=").append(snap.canScrollNewer)
                .append(" older=").append(snap.canScrollOlder)
                .append(" · load-more=").append(snap.moreToLoad).append('\n')
            val anchor = AnchorMath.chooseAnchorIndex(snap.items.map { it.match.bounds }, snap.viewport)
            sb.append("media found: ").append(snap.items.size).append('\n')
            snap.items.forEachIndexed { i, item ->
                val m = item.match
                sb.append("  [").append(i).append("] ").append(m.type).append(" row ").append(item.row ?: "?")
                if (i == anchor) sb.append(" *ANCHOR*")
                sb.append("\n      signal=").append(Matcher.signalFor(m.node, m.type))
                sb.append("\n      reaction=").append(reactionLabel(item.reaction()))
                sb.append("\n      sig=").append(if (BuildConfig.DEBUG) item.key else "${m.type}|…")
                sb.append("\n      bounds=").append(m.bounds.toShortString()).append('\n')
            }
            sb.append("anchor: ").append(if (anchor >= 0) "#$anchor" else "none")
        } ?: sb.append("media found: 0 (not a chat)")
        return sb.toString()
    }

    /**
     * The tree as uiautomator-style XML (`<hierarchy><node …/></hierarchy>`), with three extra
     * attributes uiautomator doesn't record but the Navigator needs — `row-index`, `row-count`
     * and `scroll-forward`/`scroll-backward`. Test fixtures are made from this (after
     * scripts/sanitize-dump.py strips personal data). With [redactText] every text and
     * description is replaced by its length.
     */
    fun dumpXml(root: UiNode?, redactText: Boolean = !BuildConfig.DEBUG): String {
        val sb = StringBuilder(64 * 1024)
        sb.append("<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>\n")
        sb.append("<hierarchy rotation=\"0\" source=\"reel-pilot\">\n")
        var budget = MAX_NODES * 2
        fun emit(node: UiNode, index: Int, depth: Int) {
            if (budget-- <= 0) return
            repeat(depth + 1) { sb.append("  ") }
            sb.append("<node index=\"").append(index).append('"')
            attr(sb, "text", node.text.orEmpty().let { if (redactText && it.isNotEmpty()) "[${it.length}]" else it })
            attr(sb, "resource-id", node.viewId.orEmpty())
            attr(sb, "class", node.className.orEmpty())
            attr(sb, "package", node.packageName.orEmpty())
            attr(sb, "content-desc", node.contentDescription.orEmpty().let { if (redactText && it.isNotEmpty()) "[${it.length}]" else it })
            attr(sb, "clickable", node.isClickable.toString())
            attr(sb, "scrollable", node.isScrollable.toString())
            attr(sb, "bounds", node.bounds().toShortString())
            node.rowIndex?.let { attr(sb, "row-index", it.toString()) }
            node.rowCount?.let { attr(sb, "row-count", it.toString()) }
            if (node.isScrollable) {
                attr(sb, "scroll-forward", node.canScrollForward.toString())
                attr(sb, "scroll-backward", node.canScrollBackward.toString())
            }
            val children = if (depth < MAX_DEPTH) (0 until node.childCount).mapNotNull { node.child(it) } else emptyList()
            if (children.isEmpty()) {
                sb.append(" />\n")
            } else {
                sb.append(">\n")
                children.forEachIndexed { i, child -> emit(child, i, depth + 1) }
                repeat(depth + 1) { sb.append("  ") }
                sb.append("</node>\n")
            }
        }
        root?.let { emit(it, 0, 0) }
        sb.append("</hierarchy>\n")
        return sb.toString()
    }

    /** Distinct short view-ids present in [root]'s subtree, sorted (id probing). */
    fun distinctShortIds(root: UiNode?): List<String> {
        root ?: return emptyList()
        return root.walk(MAX_NODES * 2, MAX_DEPTH).mapNotNull { (node, _) -> node.viewId?.let(::shortViewId) }
            .toSortedSet().toList()
    }

    fun reactionLabel(reaction: Reaction): String = when (reaction) {
        is Reaction.Emoji -> "emoji ${reaction.value}"
        Reaction.UnknownReaction -> "reaction?"
        Reaction.None -> "none"
    }

    private const val NO_WINDOW = "No active window (is Instagram in the foreground?)."

    /** "android.widget.FrameLayout" → "FrameLayout"; null → "?". */
    private fun simpleClassName(name: String?): String = name?.substringAfterLast('.')?.ifEmpty { name } ?: "?"

    private fun shown(text: String, redact: Boolean): String =
        if (redact) "[${text.length} chars]" else "\"${text.take(40)}\""

    private fun attr(sb: StringBuilder, name: String, value: String) {
        sb.append(' ').append(name).append("=\"")
        for (c in value) {
            when {
                c == '&' -> sb.append("&amp;")
                c == '<' -> sb.append("&lt;")
                c == '>' -> sb.append("&gt;")
                c == '"' -> sb.append("&quot;")
                c == '\n' -> sb.append("&#10;")
                c == '\r' -> sb.append("&#13;")
                c == '\t' -> sb.append("&#9;")
                c.code < 0x20 -> Unit // not representable in XML 1.0
                else -> sb.append(c)
            }
        }
        sb.append('"')
    }
}
