package com.r4reetik.reelpilot.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.media.AudioManager
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import com.r4reetik.reelpilot.core.Logger
import com.r4reetik.reelpilot.core.UiNode
import com.r4reetik.reelpilot.core.bestEffort
import com.r4reetik.reelpilot.data.AppState
import com.r4reetik.reelpilot.data.DmContext
import com.r4reetik.reelpilot.data.PrefsRepository
import com.r4reetik.reelpilot.instagram.Matcher
import com.r4reetik.reelpilot.nav.Navigator
import com.r4reetik.reelpilot.overlay.OverlayController

/**
 * The accessibility service: connects Instagram's screen to the parts that do the work.
 *
 *  - [ScreenWatcher] notices a chat, or a reel opened from one, and [OverlayController] shows
 *    the play button or the bar for it.
 *  - [Navigator] steps through the chat's shared reels and posts when a control is pressed.
 *  - [VolumeKeys] turns volume key presses into steps, if the user switched that on.
 *  - [DiagnosticsCapture] reads the screen for the diagnostics page, on request.
 *
 * Idle by design. accessibility_service_config.xml limits events to com.instagram.android;
 * [onAccessibilityEvent] only notes that something happened and never reads the screen
 * itself; the watcher stops shortly after the last event outside a chat; and media and
 * reactions are only looked for when the user presses a control.
 *
 * Inert without consent. Until the user accepts the in-app disclosure
 * ([PrefsRepository.consentGiven], required by Google Play's accessibility policy) events are
 * ignored, nothing is read or drawn, and no keys are filtered. Withdrawing it takes effect at once.
 */
class ReelPilotAccessibilityService : AccessibilityService() {

    private val prefs by lazy { PrefsRepository.getInstance(this) }
    private val diagnostics by lazy { DiagnosticsCapture(prefs, ::activeRoot) }

    /** What runs while the service is connected; null before and after. */
    private var session: Session? = null

    private class Session(
        val overlay: OverlayController,
        val navigator: Navigator,
        val watcher: ScreenWatcher,
        val volumeKeys: VolumeKeys,
        val devTools: DevTools,
    )

    override fun onCreate() {
        super.onCreate()
        Logger.sink = LogcatSink
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Logger.d { "service connected" }
        session?.let(::close) // the system may reconnect without unbinding first
        val started = open()
        session = started
        AppState.service = this
        prefs.addControlsChangeListener(controlsListener)
        applyKeyFilter()
        // Look at the screen now: if we (re)connect while a chat is already open and still,
        // no event may arrive to prompt the first look, and the controls wouldn't appear.
        if (prefs.consentGivenValue) started.watcher.onEvent(transition = true)
    }

    private fun open(): Session {
        val overlay = OverlayController(this, prefs)
        val navigator = Navigator(
            device = ServiceDevice(this),
            controls = OverlayNavControls(overlay),
            settings = PrefsNavSettings(prefs),
            scheduler = HandlerScheduler(),
            worker = ExecutorWorker("reel-pilot-reactions"),
        )
        // While a step is searching, the play button and ✕ cancel it instead (Back could then
        // leave the chat, since the step is in it).
        overlay.onPlayPressed = { if (navigator.isBusy) navigator.cancel() else navigator.play() }
        overlay.onForwardPressed = navigator::stepForward
        overlay.onBackwardPressed = navigator::stepBackward
        overlay.onClosePressed = { if (navigator.isBusy) navigator.cancel() else performGlobalAction(GLOBAL_ACTION_BACK) }

        val devTools = DevTools(this, overlay, navigator, diagnostics)
        val watcher = ScreenWatcher(
            scheduler = HandlerScheduler(),
            root = { activeRoot() },
            isPaused = { navigator.isBusy },
            current = { AppState.dmContext.value },
            onContext = ::onContextChanged,
            onLook = devTools::onLook,
        )
        val volumeKeys = VolumeKeys(
            scheduler = HandlerScheduler(),
            isActive = { AppState.dmContext.value == DmContext.VIEWER },
            onNext = navigator::stepForward,
            onPrevious = navigator::stepBackward,
            adjustVolume = ::adjustVolume,
        )
        overlay.start()
        devTools.start()
        return Session(overlay, navigator, watcher, volumeKeys, devTools)
    }

    private fun close(s: Session) {
        prefs.removeControlsChangeListener(controlsListener)
        s.devTools.stop()
        s.watcher.stop()
        s.volumeKeys.reset()
        s.navigator.destroy()
        s.overlay.destroy()
        session = null
        AppState.service = null
        AppState.setDmContext(DmContext.NONE)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val watcher = session?.watcher ?: return
        if (event == null || !prefs.consentGivenValue) return
        when (event.eventType) {
            // Says nothing about whose window it was; the watcher only ever recognizes Instagram's.
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> watcher.onEvent(transition = true)
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ->
                if (Matcher.isInstagramPackage(event.packageName)) watcher.onEvent(transition = true)
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ->
                if (Matcher.isInstagramPackage(event.packageName)) watcher.onEvent(transition = false)
            else -> Unit
        }
    }

    /** The user entered or left a chat, or a reel opened from one. */
    private fun onContextChanged(context: DmContext) {
        val s = session ?: return
        if (context == DmContext.VIEWER) {
            // The Navigator reports the reels it opens itself, so this one was opened by hand:
            // the last item's reaction and ends don't apply to it.
            s.overlay.clearItemState()
            s.navigator.onViewerOpenedByHand()
        }
        AppState.setDmContext(context)
        Logger.d { "dmContext=$context" }
        AppState.addDiagnostic(System.currentTimeMillis(), "context -> $context")
        // Out of the chat: the next step starts afresh.
        if (context == DmContext.NONE) s.navigator.reset()
    }

    /** The control mode or the consent changed in the app's settings. */
    private val controlsListener: () -> Unit = {
        applyKeyFilter()
        session?.let { s ->
            if (!prefs.consentGivenValue) {
                s.watcher.stop()
                s.navigator.reset()
                AppState.setDmContext(DmContext.NONE)
            }
            if (!volumeKeysOn) s.volumeKeys.reset()
        }
    }

    // ---- Volume keys ------------------------------------------------------------------------

    private val volumeKeysOn: Boolean get() = prefs.consentGivenValue && prefs.volumeKeysEnabledValue

    /**
     * Ask the system for hardware key events only while the volume-key mode is on. With it
     * off, this service never sees a single key press.
     */
    private fun applyKeyFilter() {
        val info = serviceInfo ?: return
        val filter = AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        val flags = if (volumeKeysOn) info.flags or filter else info.flags and filter.inv()
        if (flags == info.flags) return
        info.flags = flags
        serviceInfo = info
        Logger.d { "key filter -> $volumeKeysOn" }
    }

    /** Only the volume keys are ever acted on; every other key goes straight through. */
    override fun onKeyEvent(event: KeyEvent): Boolean {
        val key = when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> VolumeKeys.Key.UP
            KeyEvent.KEYCODE_VOLUME_DOWN -> VolumeKeys.Key.DOWN
            else -> return false
        }
        val keys = session?.volumeKeys ?: return false
        return when (event.action) {
            KeyEvent.ACTION_DOWN -> volumeKeysOn && keys.onDown(key)
            KeyEvent.ACTION_UP -> keys.onUp(key)
            else -> false
        }
    }

    private fun adjustVolume(raise: Boolean) {
        val audio = getSystemService(AudioManager::class.java) ?: return
        val direction = if (raise) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        // Refused (SecurityException) where a device policy or Do Not Disturb forbids it.
        bestEffort { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI) }
    }

    // ---- Reading the screen -----------------------------------------------------------------

    /**
     * The active window. Without [wholeTree] its descendants aren't fetched along with it:
     * everything but diagnostics then looks nodes up by id.
     */
    private fun activeRoot(wholeTree: Boolean = false): UiNode? =
        (if (wholeTree) rootInActiveWindow else getRootInActiveWindow(0))?.let(::A11yNode)

    /** Capture the screen in front for the diagnostics page (which asks the user to open Instagram first). */
    fun captureDiagnostics() = diagnostics.capture()

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        session?.let(::close)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        session?.let(::close)
        super.onDestroy()
    }
}
