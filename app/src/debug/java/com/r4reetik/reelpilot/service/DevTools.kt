package com.r4reetik.reelpilot.service

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import com.r4reetik.reelpilot.core.Logger
import com.r4reetik.reelpilot.core.UiNode
import com.r4reetik.reelpilot.core.bestEffort
import com.r4reetik.reelpilot.data.AppState
import com.r4reetik.reelpilot.data.DmContext
import com.r4reetik.reelpilot.instagram.Diagnostics
import com.r4reetik.reelpilot.instagram.Matcher
import com.r4reetik.reelpilot.instagram.Reaction
import com.r4reetik.reelpilot.nav.Navigator
import com.r4reetik.reelpilot.overlay.OverlayController
import java.io.File

/**
 * Developer tools, in debug builds only (src/release has an empty stand-in): commands over
 * adb while Instagram is in front, and the box around the current item that the diagnostics
 * page can switch on.
 *
 * ```
 * adb shell am broadcast -a com.r4reetik.reelpilot.DEV_NAV --es dir play|fwd|back
 * adb shell am broadcast -a com.r4reetik.reelpilot.DEV_SCAN      # shared media on screen
 * adb shell am broadcast -a com.r4reetik.reelpilot.DEV_IDS       # view ids, and what the Matcher sees
 * adb shell am broadcast -a com.r4reetik.reelpilot.DEV_DUMP --es name NAME
 * adb shell am broadcast -a com.r4reetik.reelpilot.DEV_ROW --ei row N
 * adb shell am broadcast -a com.r4reetik.reelpilot.DEV_OVERLAY   # next control: none, button, bar
 * adb shell am broadcast -a com.r4reetik.reelpilot.DEV_REACTION  # next reaction on the bar
 * ```
 * Results are in logcat under "ReelPilot".
 */
internal class DevTools(
    private val service: AccessibilityService,
    private val overlay: OverlayController,
    private val navigator: Navigator,
    private val diagnostics: DiagnosticsCapture,
) {
    private val handler = Handler(Looper.getMainLooper())
    private val debugBox = DebugBox(service)
    private var demoReaction: Reaction = Reaction.None

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action?.removePrefix(PREFIX)) {
                "SCAN" -> diagnostics.scan().let { Logger.d { it } }
                "NAV" -> when (intent.getStringExtra("dir")) {
                    "play" -> navigator.play()
                    "fwd" -> navigator.stepForward()
                    else -> navigator.stepBackward()
                }
                "IDS" -> logIds()
                "DUMP" -> dump(intent.getStringExtra("name"))
                "ROW" -> jumpToRow(intent.getIntExtra("row", 0))
                "OVERLAY" -> AppState.setDmContext(DmContext.entries.let { it[(AppState.dmContext.value.ordinal + 1) % it.size] })
                "REACTION" -> {
                    demoReaction = when (demoReaction) {
                        Reaction.None -> Reaction.Emoji("😍")
                        is Reaction.Emoji -> Reaction.UnknownReaction
                        Reaction.UnknownReaction -> Reaction.None
                    }
                    overlay.setReactionState(demoReaction)
                }
            }
        }
    }

    fun start() {
        val filter = IntentFilter().apply { COMMANDS.forEach { addAction(PREFIX + it) } }
        // Exported so adb's shell can reach it, and limited to senders holding DUMP, which the
        // shell has and ordinary apps can't get: no other app can drive the controls with it.
        service.registerReceiver(receiver, filter, Manifest.permission.DUMP, null, Context.RECEIVER_EXPORTED)
    }

    fun stop() {
        bestEffort { service.unregisterReceiver(receiver) }
        handler.removeCallbacksAndMessages(null)
        debugBox.show(null)
    }

    /** After each look at the screen: outline the item a step would start from, if switched on. */
    fun onLook(root: UiNode?, context: DmContext) {
        val on = AppState.debugBoundingBox.value && context != DmContext.NONE
        debugBox.show(if (on) root?.let(navigator::currentTargetBounds) else null)
    }

    private fun root(wholeTree: Boolean): UiNode? =
        (if (wholeTree) service.rootInActiveWindow else service.getRootInActiveWindow(0))?.let(::A11yNode)

    private fun logIds() {
        val root = root(wholeTree = true)
        Logger.d {
            "DEV_IDS screen=${Matcher.classify(root)} thread=${Matcher.isInDmThread(root)} " +
                "dmViewer=${Matcher.isDmMediaViewer(root)} reelViewer=${Matcher.isReelViewerOpen(root)} " +
                "group=${Matcher.looksLikeGroupThread(root)} title=${Matcher.threadTitle(root)}"
        }
        Diagnostics.distinctShortIds(root).chunked(20).forEachIndexed { i, ids ->
            Logger.d { "DEV_IDS[$i] ${ids.joinToString(",")}" }
        }
    }

    /**
     * Save the screen as uiautomator-style XML, to turn into a sanitized test fixture. It has
     * the full text, so it stays in the app's private storage:
     *   adb shell run-as com.r4reetik.reelpilot cat files/dumps/NAME.xml
     * Unlike `uiautomator dump` it works while a reel plays. Off the main thread: it's slow.
     */
    private fun dump(name: String?) {
        val file = name?.filter { it.isLetterOrDigit() || it in "-_" }?.ifEmpty { null } ?: "screen"
        val root = root(wholeTree = true)
        Thread {
            val xml = Diagnostics.dumpXml(root, redactText = false)
            File(File(service.filesDir, "dumps").apply { mkdirs() }, "$file.xml").writeText(xml)
            Logger.d { "DEV_DUMP wrote $file.xml (${xml.length} chars)" }
        }.start()
    }

    /** Jump the message list to [row] and log the rows on screen around it: how does Instagram align a jump? */
    private fun jumpToRow(row: Int) {
        val root = root(wholeTree = false)
        val before = root?.let { Matcher.threadSnapshot(it, true)?.visibleRows }
        val ok = Matcher.findThreadScrollable(root)?.scrollToRow(row)
        handler.postDelayed({
            val after = root(wholeTree = false)?.let { Matcher.threadSnapshot(it, true) }
            Logger.d { "DEV_ROW $row -> $ok rows $before -> ${after?.visibleRows} of ${after?.rowCount}" }
        }, 400)
    }

    private companion object {
        const val PREFIX = "com.r4reetik.reelpilot.DEV_"
        val COMMANDS = listOf("SCAN", "NAV", "IDS", "DUMP", "ROW", "OVERLAY", "REACTION")
    }
}
