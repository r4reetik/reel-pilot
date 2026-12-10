package com.r4reetik.reelpilot.data

import com.r4reetik.reelpilot.service.ReelPilotAccessibilityService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Where the user currently is, with respect to Instagram DMs. Drives the overlay's
 * mode directly (not a tap):
 *  - [NONE]   — not in a DM context → no overlay.
 *  - [THREAD] — inside a DM thread (the message list) → show the PLAY BUTTON. Tapping
 *               it plays the bottom-most fully-visible shared reel/post in fullscreen.
 *  - [VIEWER] — inside the fullscreen media viewer opened from a DM → show the PILL,
 *               whose next/previous step through the thread's shared media.
 */
enum class DmContext { NONE, THREAD, VIEWER }

/**
 * Process-wide shared state between the two pillars — the AccessibilityService
 * ("brain") and the WindowManager overlay (UI). Both live in the same process,
 * so this plain singleton replaces any IPC.
 */
object AppState {

    /**
     * The user's current DM context. The overlay observes this to choose button vs.
     * pill vs. hidden; set (debounced) by [ReelPilotAccessibilityService].
     */
    private val _dmContext = MutableStateFlow(DmContext.NONE)
    val dmContext: StateFlow<DmContext> = _dmContext.asStateFlow()

    fun setDmContext(value: DmContext) {
        _dmContext.value = value
    }

    /**
     * Live reference to the running accessibility service, so the overlay /
     * navigator can call into it (e.g. scanCurrentThread()). Set in
     * onServiceConnected and cleared in onUnbind/onDestroy.
     */
    @Volatile
    var service: ReelPilotAccessibilityService? = null

    // ---- Diagnostics screen (Phase 6) ------------------------------------------
    /**
     * Whether the dev-only bounding-box overlay is enabled. Off by default and NOT
     * persisted — it always resets to off on process start, so it can never linger
     * across runs. The service (debug builds only) reads this each poll while in a
     * thread and pushes the current cursor/anchor bounds to the overlay.
     */
    private val _debugBoundingBox = MutableStateFlow(false)
    val debugBoundingBox: StateFlow<Boolean> = _debugBoundingBox.asStateFlow()

    fun setDebugBoundingBox(value: Boolean) {
        _debugBoundingBox.value = value
    }

    /**
     * Most recent captures from the diagnostics screen. Written on the main thread
     * after the user switches to Instagram (see the service's captureDiagnostics);
     * read back by the screen on resume. Plain volatile strings — no persistence.
     */
    @Volatile
    var lastTreeDump: String? = null

    @Volatile
    var lastMatcherReport: String? = null

    /**
     * The same capture as uiautomator-style XML with every text and description replaced by
     * its length — safe to attach to a bug report ("Instagram changed its layout").
     */
    @Volatile
    var lastTreeXml: String? = null

    // ---- Diagnostics ring buffer (read by Phase 6's diagnostics screen) --------
    /** One recorded diagnostic line (a thread-flag change or a scan summary). */
    data class DiagnosticEntry(val timeMillis: Long, val message: String)

    private const val MAX_DIAGNOSTICS = 30
    private val diagnostics = ArrayDeque<DiagnosticEntry>()

    fun addDiagnostic(timeMillis: Long, message: String) {
        synchronized(diagnostics) {
            if (diagnostics.size >= MAX_DIAGNOSTICS) diagnostics.removeFirst()
            diagnostics.addLast(DiagnosticEntry(timeMillis, message))
        }
    }

    fun diagnosticsSnapshot(): List<DiagnosticEntry> = synchronized(diagnostics) {
        diagnostics.toList()
    }
}
