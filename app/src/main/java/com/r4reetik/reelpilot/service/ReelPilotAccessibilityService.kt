package com.r4reetik.reelpilot.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import com.r4reetik.reelpilot.BuildConfig
import com.r4reetik.reelpilot.core.Logger
import com.r4reetik.reelpilot.core.UiNode
import com.r4reetik.reelpilot.core.bestEffort
import com.r4reetik.reelpilot.data.AppState
import com.r4reetik.reelpilot.data.DmContext
import com.r4reetik.reelpilot.data.PrefsRepository
import com.r4reetik.reelpilot.instagram.AnchorMath
import com.r4reetik.reelpilot.instagram.Diagnostics
import com.r4reetik.reelpilot.instagram.DmScreen
import com.r4reetik.reelpilot.instagram.Matcher
import com.r4reetik.reelpilot.instagram.Reaction
import com.r4reetik.reelpilot.instagram.ScanItem
import com.r4reetik.reelpilot.instagram.ScanResult
import com.r4reetik.reelpilot.nav.Navigator
import com.r4reetik.reelpilot.overlay.OverlayController
import java.io.File

/**
 * The "brain" of Reel Pilot.
 *
 * Reads Instagram's on-screen view hierarchy (via [Matcher]) to detect the DM
 * thread, and — on demand only — to find shared reels/posts, pick the anchor, and
 * read reaction state. Scoped to com.instagram.android via
 * accessibility_service_config.xml so it never wakes for other apps.
 *
 * ── Battery / idle contract (audited Phase 6) ──────────────────────────────────
 *  • Package-scoped: accessibility_service_config.xml sets packageNames=
 *    com.instagram.android, so the framework only delivers us Instagram events —
 *    we never wake for other apps.
 *  • [onAccessibilityEvent] is O(1): it early-returns for non-Instagram packages and
 *    NEVER walks the tree. A relevant event only timestamps + (re)starts the poll.
 *    So Instagram's torrent of CONTENT_CHANGED events during autoplay costs nothing
 *    beyond a timestamp write.
 *  • The ONLY periodic read is [threadPoll], and it runs only during an active
 *    burst (≤ ACTIVE_WINDOW_MS after the last event) or while in a DM screen. It polls
 *    fast (FAST_POLL_MS) just after a window change and slow (SLOW_POLL_MS) once the
 *    screen is steady, re-confirming a steady screen with one or two id lookups.
 *    Once out of DMs with no recent events it stops, leaving the service idle.
 *  • Heavy work (finding media, reactions, anchor) happens only on explicit
 *    [scanCurrentThread] / navigation / diagnostics — never on routine events.
 *  • The overlay window is created on first entering a DM screen and hidden (not
 *    redrawn) everywhere else (see OverlayController, driven by AppState.dmContext).
 *  • All settles in the Navigator are posted delays, never busy-waits.
 *
 * ── Consent (Google Play accessibility policy) ─────────────────────────────────
 * Until the user accepts the in-app disclosure ([PrefsRepository.consentGiven]) the
 * service is inert: it ignores events, never reads the tree, draws nothing, and never
 * filters keys. Withdrawing consent makes it inert again immediately.
 *
 * ── Control modes ──────────────────────────────────────────────────────────────
 * On-screen controls (play button + pill) and/or volume keys. Key filtering is only
 * switched on (FLAG_REQUEST_FILTER_KEY_EVENTS) while the volume-key mode is enabled,
 * and even then only Volume Up/Down are acted on, only while a reel opened from a
 * chat is on screen; every other key is passed straight through.
 */
class ReelPilotAccessibilityService : AccessibilityService() {

    private val prefs by lazy { PrefsRepository.getInstance(this) }

    /** The floating overlay UI. Shows itself only inside DM threads (observes AppState). */
    private var overlay: OverlayController? = null

    /** Steps the pill through shared media (wired to the overlay's forward/back hooks). */
    private var navigator: Navigator? = null

    /** Dev-only receiver so a scan can be triggered via adb while Instagram is foreground. */
    private var devScanReceiver: BroadcastReceiver? = null

    /** Main-thread handler driving the active-period thread poll. */
    private val handler = Handler(Looper.getMainLooper())

    private var polling = false
    private var lastEventUptime = 0L

    /** Last window appearing/closing/switching (or our context changing): poll fast for a bit. */
    private var lastTransitionUptime = 0L

    /** When the scheduled poll will run (uptime), so a transition can pull it forward. */
    private var nextPollUptime = 0L

    /** The window and screen the previous poll saw — lets a steady screen be re-confirmed cheaply. */
    private var lastWindowId = -1
    private var lastScreen = DmScreen.NONE
    private var pendingCandidate: DmContext? = null
    private var pendingSince = 0L

    override fun onCreate() {
        super.onCreate()
        Logger.sink = LogcatSink
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        AppState.service = this
        Log.d(TAG, "service connected")
        val controller = OverlayController(this, prefs)
        val nav = Navigator(
            device = ServiceDevice(this),
            controls = OverlayNavControls(controller),
            settings = PrefsNavSettings(prefs),
            scheduler = HandlerScheduler(),
            worker = ExecutorWorker("reel-pilot-reactions"),
        )
        // Play button (in the thread) → open the bottom-most fully-visible item. Tapped again
        // while that's still searching → stop.
        controller.onPlayPressed = { if (nav.isBusy) nav.cancel() else nav.play() }
        // Pill (in the fullscreen viewer) → step to the next/previous shared item.
        controller.onForwardPressed = { nav.stepForward() }
        controller.onBackwardPressed = { nav.stepBackward() }
        // Pill ✕ → leave the fullscreen viewer, back to the chat. Mid-step it cancels the
        // search instead (Back then could leave the chat, since the step is in it).
        controller.onClosePressed = { if (nav.isBusy) nav.cancel() else performGlobalAction(GLOBAL_ACTION_BACK) }
        controller.start()
        overlay = controller
        navigator = nav
        prefs.addControlsChangeListener(controlsListener)
        applyKeyFilter()
        registerDevScanReceiver()
        // Look at the screen now: if we (re)connect while a chat is already open and still,
        // no event may arrive to prompt the first look, and the controls wouldn't appear.
        onRelevantEvent()
    }

    /** Re-evaluate after a control-mode or consent change from the app's settings. */
    private val controlsListener: () -> Unit = {
        applyKeyFilter()
        if (!prefs.consentGivenValue) {
            // Consent withdrawn → become inert right away.
            handler.removeCallbacks(threadPoll)
            polling = false
            pendingCandidate = null
            navigator?.reset()
            AppState.setDmContext(DmContext.NONE)
        }
    }

    /**
     * Only ask the system for hardware key events while the volume-key mode is on (and
     * consent is given). With it off, this service never sees a single key press.
     */
    private fun applyKeyFilter() {
        val info = serviceInfo ?: return
        val want = prefs.consentGivenValue && prefs.volumeKeysEnabledValue
        val has = info.flags and AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS != 0
        if (want == has) return
        info.flags = if (want) {
            info.flags or AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        } else {
            info.flags and AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS.inv()
        }
        serviceInfo = info
        Log.d(TAG, "key filter -> $want (flags now ${serviceInfo?.flags})")
    }

    // ---- Volume-key mode ----------------------------------------------------------
    // A TAP of Volume Down / Up = Next / Previous shared reel. HOLDING the key still
    // changes the volume (we adjust it ourselves on key-repeat), so sound control isn't
    // lost while watching. Anywhere other than a reel opened from a chat, the keys are
    // never consumed.
    private var volumeKeyHeld = false

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (code != KeyEvent.KEYCODE_VOLUME_DOWN && code != KeyEvent.KEYCODE_VOLUME_UP) return false
        if (!prefs.consentGivenValue || !prefs.volumeKeysEnabledValue) return false
        if (AppState.dmContext.value != DmContext.VIEWER) return false
        val nav = navigator ?: return false
        when (event.action) {
            KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) {
                volumeKeyHeld = false
            } else {
                volumeKeyHeld = true
                adjustVolume(raise = code == KeyEvent.KEYCODE_VOLUME_UP)
            }
            KeyEvent.ACTION_UP -> {
                if (!volumeKeyHeld) {
                    if (code == KeyEvent.KEYCODE_VOLUME_DOWN) nav.stepForward() else nav.stepBackward()
                }
                volumeKeyHeld = false
            }
        }
        return true
    }

    private fun adjustVolume(raise: Boolean) {
        val audio = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        audio.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            if (raise) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
            AudioManager.FLAG_SHOW_UI,
        )
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        // No single event reliably reflects the *settled* UI on this build (transition
        // timing, event starvation when returning to an already-loaded inbox). So any
        // relevant Instagram event just kicks off a short polling burst that re-reads
        // the active window until it settles; while in a thread the poll keeps running
        // so leaving is detected too. Polling stops once we're out of a thread with no
        // recent events, so the service is otherwise idle. WINDOWS_CHANGED isn't
        // package-gated (it carries no useful source package); the poll is self-
        // correcting and only ever resolves "true" for a real Instagram thread.
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> onRelevantEvent(transition = true)
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ->
                if (Matcher.isInstagramPackage(event.packageName)) onRelevantEvent(transition = true)
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ->
                if (Matcher.isInstagramPackage(event.packageName)) onRelevantEvent(transition = false)
        }
    }

    override fun onInterrupt() {
        // No-op.
    }

    override fun onUnbind(intent: Intent?): Boolean {
        teardown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        teardown()
        super.onDestroy()
    }

    private fun teardown() {
        prefs.removeControlsChangeListener(controlsListener)
        handler.removeCallbacks(threadPoll)
        polling = false
        navigator?.destroy()
        overlay?.destroy()
        overlay = null
        navigator = null
        AppState.service = null
        AppState.setDmContext(DmContext.NONE)
        unregisterDevScanReceiver()
    }

    /**
     * Start (or extend) the active polling burst after a relevant Instagram event. A
     * [transition] (a window opened, closed or switched) also pulls a slow-scheduled poll
     * forward, so screen changes are still noticed right away. Content changes alone —
     * constant while a video plays — only keep the poll alive.
     */
    private fun onRelevantEvent(transition: Boolean = true) {
        if (!prefs.consentGivenValue) return // inert until the disclosure is accepted
        val now = SystemClock.uptimeMillis()
        lastEventUptime = now
        if (transition) lastTransitionUptime = now
        when {
            !polling -> {
                polling = true
                schedulePoll(0)
            }
            transition && nextPollUptime - now > FAST_POLL_MS -> {
                handler.removeCallbacks(threadPoll)
                schedulePoll(0)
            }
        }
    }

    private fun schedulePoll(delayMs: Long) {
        nextPollUptime = SystemClock.uptimeMillis() + delayMs
        handler.postDelayed(threadPoll, delayMs)
    }

    /**
     * Classify the current window into a [DmContext] (the hot path). If it's the same window
     * as last time, showing the same DM screen, a single id check re-confirms it; anything
     * else gets the full [Matcher.classify].
     */
    private fun contextOf(root: UiNode?): DmContext {
        val sameWindow = root != null && root.windowId == lastWindowId
        val screen = when {
            sameWindow && lastScreen == DmScreen.VIEWER && Matcher.isDmMediaViewer(root) -> DmScreen.VIEWER
            sameWindow && lastScreen == DmScreen.THREAD && Matcher.isInDmThread(root) -> DmScreen.THREAD
            else -> Matcher.classify(root)
        }
        lastWindowId = root?.windowId ?: -1
        lastScreen = screen
        return when (screen) {
            DmScreen.VIEWER -> DmContext.VIEWER
            DmScreen.THREAD -> DmContext.THREAD
            DmScreen.NONE, DmScreen.STORY -> DmContext.NONE
        }
    }

    /** The active window's root, without prefetching descendants (reads after this are by id). */
    private fun activeRoot(): UiNode? = getRootInActiveWindow(0)?.let(::A11yNode)

    /**
     * Active-period poll. Re-reads the active window ONCE and commits a context change
     * only after the new value has been stable for a debounce (absorbs
     * transient flips during autoplay/transitions). Keeps polling while in a DM context
     * (to catch leaving), while a navigation cycle is mid-flight, or while Instagram
     * events arrived within [ACTIVE_WINDOW_MS]; otherwise stops, leaving the service
     * idle.
     *
     * While the Navigator is busy we skip the read entirely: a next/prev step dips back
     * into the thread to find the neighbour, and the overlay must not flip
     * pill→button→pill for it. Skipping also keeps this poll from competing with the
     * Navigator's own reads (and with Instagram's UI thread) mid-transition.
     */
    private val threadPoll = object : Runnable {
        override fun run() {
            val busy = navigator?.isBusy == true
            if (!busy) {
                // No descendant prefetch: classification reads only by id (see Matcher.classify).
                val root = activeRoot()
                val ctx = contextOf(root)
                commitIfStable(ctx)
                updateDebugBox(root, ctx != DmContext.NONE)
            }
            val now = SystemClock.uptimeMillis()
            val recentEvent = now - lastEventUptime < ACTIVE_WINDOW_MS
            if (AppState.dmContext.value != DmContext.NONE || recentEvent || busy) {
                // Fast while something is changing; slow once the screen has settled.
                val settling = now - lastTransitionUptime < FAST_WINDOW_MS || pendingCandidate != null
                schedulePoll(if (settling) FAST_POLL_MS else SLOW_POLL_MS)
            } else {
                polling = false
            }
        }
    }

    /**
     * Dev-only (debug builds): when the diagnostics bounding-box toggle is on and
     * we're in a DM thread, push the current cursor/anchor bounds to the overlay so
     * they're drawn; otherwise clear it. No-op in release (compiled-out behavior) and
     * whenever the toggle is off, so it costs nothing in normal use.
     */
    private fun updateDebugBox(root: UiNode?, inDm: Boolean) {
        if (!BuildConfig.DEBUG) return
        if (!AppState.debugBoundingBox.value || !inDm || root == null) {
            overlay?.setDebugBox(null)
            return
        }
        overlay?.setDebugBox(navigator?.currentTargetBounds(root)?.let { Rect(it.left, it.top, it.right, it.bottom) })
    }

    private fun commitIfStable(candidate: DmContext) {
        if (candidate == AppState.dmContext.value) {
            pendingCandidate = null
            return
        }
        val now = SystemClock.uptimeMillis()
        if (pendingCandidate != candidate) {
            pendingCandidate = candidate
            pendingSince = now
            return
        }
        // Asymmetric (sticky) debounce: quick to SHOW/switch (feels snappy), but slow to
        // HIDE (candidate == NONE). Instagram's tree transiently mis-reads as "not a
        // thread" during autoplay/transitions; the long hide-debounce keeps the overlay
        // from blinking off on those brief glitches.
        val debounce = if (candidate == DmContext.NONE) HIDE_DEBOUNCE_MS else SHOW_DEBOUNCE_MS
        if (now - pendingSince >= debounce) {
            // The Navigator commits VIEWER itself when it opens a reel, so reaching it here
            // means the user opened one by hand: the pill's last reaction/ends don't apply.
            if (candidate == DmContext.VIEWER) {
                overlay?.clearItemState()
                navigator?.onViewerOpenedByHand()
            }
            AppState.setDmContext(candidate)
            lastTransitionUptime = now
            Log.d(TAG, "dmContext=$candidate")
            AppState.addDiagnostic(System.currentTimeMillis(), "context -> $candidate")
            pendingCandidate = null
            // Leaving the DM context entirely ends the session → re-anchor next time.
            if (candidate == DmContext.NONE) navigator?.reset()
        }
    }

    /**
     * On-demand scan of the current DM thread. Reads the active window tree once,
     * finds shared media (honoring the Detect-posts pref), computes the anchor
     * (bottom-most mostly-visible item) and per-item reaction state, records a
     * summary, and returns the [ScanResult]. Safe to call from any thread.
     */
    fun scanCurrentThread(): ScanResult {
        val root = activeRoot()
        if (root == null || !Matcher.isInDmThread(root)) {
            val result = ScanResult.NOT_IN_THREAD
            record(result)
            return result
        }

        val matches = Matcher.findMediaNodes(root, detectPosts = prefs.detectPostsEnabled)
        val viewport = Matcher.threadContentViewport(root) ?: root.bounds()

        val ordered = AnchorMath.sortedTopToBottom(matches) { it.bounds }
        val items = ordered.map { match ->
            ScanItem(match.type, match.bounds, Matcher.reactionFor(match.node))
        }
        val anchorIndex = AnchorMath.chooseAnchorIndex(items.map { it.bounds }, viewport)

        val result = ScanResult(inThread = true, items = items, anchorIndex = anchorIndex, viewport = viewport)
        record(result)
        return result
    }

    /**
     * Diagnostics capture (Phase 6): read the current foreground window once and
     * store a full tree dump + a Matcher report into [AppState] for the diagnostics
     * screen to display, and record a scan summary so it also shows under "Recent
     * scans". Invoked from the diagnostics screen after the user switches to the
     * Instagram screen they want to inspect. Main-thread; read-only over the tree.
     */
    fun captureDiagnostics() {
        if (!prefs.consentGivenValue) {
            val msg = "Agree to Reel Pilot's disclosure (Settings → Privacy) before capturing."
            AppState.lastTreeDump = msg
            AppState.lastMatcherReport = msg
            return
        }
        // Prefetching root: the dump walks the whole tree, so fetch it in as few calls as possible.
        val root = rootInActiveWindow?.let(::A11yNode)
        AppState.lastTreeDump = Diagnostics.dumpTree(root)
        AppState.lastMatcherReport = Diagnostics.matcherReport(root, prefs.detectPostsEnabled)
        AppState.lastTreeXml = Diagnostics.dumpXml(root, redactText = true)
        scanCurrentThread() // also feeds the Recent-scans ring buffer
    }

    private fun record(result: ScanResult) {
        val summary = buildString {
            append("SCAN in=").append(result.inThread)
            append(" media=").append(result.mediaCount)
            append(" anchor=").append(result.anchorIndex)
            result.anchor?.let { append(" anchorBounds=").append(it.bounds.toShortString()) }
            result.items.forEachIndexed { i, item ->
                append(" [").append(i).append(':').append(item.type)
                append(' ').append(reactionLabel(item.reaction))
                append('@').append(item.bounds.toShortString()).append(']')
            }
        }
        Log.d(TAG, summary)
        AppState.addDiagnostic(System.currentTimeMillis(), summary)
    }

    private fun reactionLabel(reaction: Reaction): String = when (reaction) {
        is Reaction.Emoji -> reaction.value
        Reaction.UnknownReaction -> "reaction?"
        Reaction.None -> "none"
    }

    // ---- Dev-only triggers (debug builds only) ---------------------------------
    private fun registerDevScanReceiver() {
        if (!BuildConfig.DEBUG) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    ACTION_DEV_SCAN -> {
                        Log.d(TAG, "DEV_SCAN broadcast received")
                        scanCurrentThread()
                    }
                    ACTION_DEV_REACTION -> {
                        Log.d(TAG, "DEV_REACTION broadcast received")
                        overlay?.cycleDemoReaction()
                    }
                    ACTION_DEV_OVERLAY -> {
                        // Force-cycle the overlay context (NONE → THREAD → VIEWER → …)
                        // over any screen so its visuals can be captured on the emulator,
                        // where Instagram threads screenshot black.
                        val next = when (AppState.dmContext.value) {
                            DmContext.NONE -> DmContext.THREAD
                            DmContext.THREAD -> DmContext.VIEWER
                            DmContext.VIEWER -> DmContext.NONE
                        }
                        Log.d(TAG, "DEV_OVERLAY broadcast received -> $next")
                        AppState.setDmContext(next)
                    }
                    ACTION_DEV_NAV -> {
                        // Invoke the Navigator directly (so scenarios can be replayed via adb
                        // without tapping the overlay over a black-screencap thread).
                        val dir = intent.getStringExtra("dir")
                        Log.d(TAG, "DEV_NAV broadcast received dir=$dir")
                        when (dir) {
                            "play" -> navigator?.play()
                            "fwd" -> navigator?.stepForward()
                            else -> navigator?.stepBackward()
                        }
                    }
                    ACTION_DEV_IDS -> {
                        // Probe what the live (active-window) tree exposes — used to fix
                        // detection without uiautomator (which perturbs the window).
                        val root = rootInActiveWindow?.let(::A11yNode)
                        Log.d(
                            TAG,
                            "DEV_IDS screen=${Matcher.classify(root)} thread=${Matcher.isInDmThread(root)} " +
                                "dmViewer=${Matcher.isDmMediaViewer(root)} " +
                                "reelViewer=${Matcher.isReelViewerOpen(root)} " +
                                "group=${Matcher.looksLikeGroupThread(root)} title=${Matcher.threadTitle(root)}",
                        )
                        Diagnostics.distinctShortIds(root)
                            .chunked(20)
                            .forEachIndexed { i, chunk -> Log.d(TAG, "DEV_IDS[$i] ${chunk.joinToString(",")}") }
                    }
                    ACTION_DEV_DUMP -> {
                        // Save the live screen as uiautomator-style XML (full text — it stays in
                        // the app's private storage) for turning into a sanitized test fixture:
                        //   adb shell run-as com.r4reetik.reelpilot cat files/dumps/<name>.xml
                        // Works while a reel plays and doesn't disturb Instagram, unlike
                        // `uiautomator dump`. Off the main thread: a full walk takes a while.
                        val name = intent.getStringExtra("name")?.filter { it.isLetterOrDigit() || it in "-_" }
                            ?.ifEmpty { null } ?: "screen"
                        val root = rootInActiveWindow?.let(::A11yNode)
                        Thread {
                            val xml = Diagnostics.dumpXml(root, redactText = false)
                            val file = File(File(filesDir, "dumps").apply { mkdirs() }, "$name.xml")
                            file.writeText(xml)
                            Log.d(TAG, "DEV_DUMP wrote ${file.absolutePath} (${xml.length} chars)")
                        }.start()
                    }
                    ACTION_DEV_ROW -> {
                        // Jump the message list to a row, logging the rows on screen before and
                        // after — for checking how Instagram's list aligns a jump.
                        val row = intent.getIntExtra("row", 0)
                        val root = activeRoot()
                        val list = Matcher.findThreadScrollable(root)
                        val before = root?.let { Matcher.threadSnapshot(it, true)?.visibleRows }
                        val ok = list?.scrollToRow(row)
                        handler.postDelayed({
                            val after = activeRoot()?.let { Matcher.threadSnapshot(it, true) }
                            Log.d(TAG, "DEV_ROW $row -> $ok rows $before -> ${after?.visibleRows} of ${after?.rowCount}")
                        }, 400)
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(ACTION_DEV_SCAN)
            addAction(ACTION_DEV_NAV)
            addAction(ACTION_DEV_REACTION)
            addAction(ACTION_DEV_OVERLAY)
            addAction(ACTION_DEV_IDS)
            addAction(ACTION_DEV_DUMP)
            addAction(ACTION_DEV_ROW)
        }
        // Exported so `adb shell am broadcast` (shell uid) can reach it — debug builds only —
        // and limited to senders holding DUMP (adb's shell has it; ordinary apps can't get it),
        // so other apps on a test device can't drive the controls or dump the screen.
        registerReceiver(receiver, filter, android.Manifest.permission.DUMP, null, Context.RECEIVER_EXPORTED)
        devScanReceiver = receiver
    }

    private fun unregisterDevScanReceiver() {
        devScanReceiver?.let {
            bestEffort { unregisterReceiver(it) }
            devScanReceiver = null
        }
    }

    companion object {
        const val TAG = "ReelPilot"
        const val ACTION_DEV_SCAN = "com.r4reetik.reelpilot.DEV_SCAN"
        const val ACTION_DEV_REACTION = "com.r4reetik.reelpilot.DEV_REACTION"
        const val ACTION_DEV_OVERLAY = "com.r4reetik.reelpilot.DEV_OVERLAY"
        const val ACTION_DEV_NAV = "com.r4reetik.reelpilot.DEV_NAV"
        const val ACTION_DEV_IDS = "com.r4reetik.reelpilot.DEV_IDS"
        const val ACTION_DEV_DUMP = "com.r4reetik.reelpilot.DEV_DUMP"
        const val ACTION_DEV_ROW = "com.r4reetik.reelpilot.DEV_ROW"

        /**
         * Poll interval while the screen is changing (just after a window event or a context
         * change, or while one is being confirmed). Each poll is a few id lookups, one
         * cross-process call each.
         */
        private const val FAST_POLL_MS = 150L

        /**
         * Poll interval once the screen has been steady for [FAST_WINDOW_MS] — e.g. while
         * a reel plays. Window events still pull the next poll forward immediately.
         */
        private const val SLOW_POLL_MS = 450L

        /** How long after a transition to keep polling fast. */
        private const val FAST_WINDOW_MS = 2000L

        /** Keep polling this long after the last Instagram event (catches slow settle). */
        private const val ACTIVE_WINDOW_MS = 2500L

        /**
         * Debounce before SHOWING/switching the overlay (candidate != NONE) — kept just
         * above one poll interval so it snaps in fast while absorbing a single transient
         * flip. Confirmed transitions (a reel opened) bypass this via a direct dmContext
         * set in the Navigator, so the pill appears instantly.
         */
        private const val SHOW_DEBOUNCE_MS = 140L

        /**
         * Debounce before HIDING the overlay (candidate == NONE). Longer/"sticky" so a
         * brief mis-read during autoplay (Instagram momentarily returning a non-thread
         * surface) can't blink the overlay off and back on.
         */
        private const val HIDE_DEBOUNCE_MS = 700L
    }
}
