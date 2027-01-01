package com.r4reetik.reelpilot.service

import com.r4reetik.reelpilot.core.UiNode
import com.r4reetik.reelpilot.data.AppState
import com.r4reetik.reelpilot.data.PrefsRepository
import com.r4reetik.reelpilot.instagram.AnchorMath
import com.r4reetik.reelpilot.instagram.Diagnostics
import com.r4reetik.reelpilot.instagram.Matcher
import com.r4reetik.reelpilot.instagram.Reaction
import com.r4reetik.reelpilot.instagram.ScanItem
import com.r4reetik.reelpilot.instagram.ScanResult

/**
 * Captures the Instagram screen for the diagnostics page, on request only. Results go to
 * [AppState], in memory; the page shows them when the user comes back to it.
 */
internal class DiagnosticsCapture(
    private val prefs: PrefsRepository,
    /** The active window; `true` fetches it with its descendants, for reading the whole tree. */
    private val root: (wholeTree: Boolean) -> UiNode?,
) {

    /** Capture the screen in front: the full tree, what [Matcher] makes of it, and a scan. */
    fun capture() {
        if (!prefs.consentGivenValue) {
            val msg = "Agree to Reel Pilot's disclosure (Settings → Privacy) before capturing."
            AppState.lastTreeDump = msg
            AppState.lastMatcherReport = msg
            return
        }
        val window = root(true)
        AppState.lastTreeDump = Diagnostics.dumpTree(window)
        AppState.lastMatcherReport = Diagnostics.matcherReport(window, prefs.detectPostsEnabled)
        AppState.lastTreeXml = Diagnostics.dumpXml(window, redactText = true)
        scan()
    }

    /** Look for shared media in the open chat and note what was found. Returns the summary. */
    fun scan(): String {
        val summary = summarize(scanThread())
        AppState.addDiagnostic(System.currentTimeMillis(), summary)
        return summary
    }

    private fun scanThread(): ScanResult {
        val window = root(false)
        if (window == null || !Matcher.isInDmThread(window)) return ScanResult.NOT_IN_THREAD
        val viewport = Matcher.threadContentViewport(window) ?: window.bounds()
        val items = AnchorMath.sortedTopToBottom(Matcher.findMediaNodes(window, prefs.detectPostsEnabled)) { it.bounds }
            .map { ScanItem(it.type, it.bounds, Matcher.reactionFor(it.node)) }
        return ScanResult(
            inThread = true,
            items = items,
            anchorIndex = AnchorMath.chooseAnchorIndex(items.map { it.bounds }, viewport),
            viewport = viewport,
        )
    }

    private fun summarize(result: ScanResult): String = buildString {
        append("SCAN in=").append(result.inThread)
        append(" media=").append(result.mediaCount)
        append(" anchor=").append(result.anchorIndex)
        result.anchor?.let { append(" anchorBounds=").append(it.bounds.toShortString()) }
        result.items.forEachIndexed { i, item ->
            append(" [").append(i).append(':').append(item.type)
            append(' ').append(label(item.reaction))
            append('@').append(item.bounds.toShortString()).append(']')
        }
    }

    private fun label(reaction: Reaction): String = when (reaction) {
        is Reaction.Emoji -> reaction.value
        Reaction.UnknownReaction -> "reaction?"
        Reaction.None -> "none"
    }
}
