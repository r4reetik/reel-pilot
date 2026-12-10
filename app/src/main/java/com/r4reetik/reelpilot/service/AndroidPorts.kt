package com.r4reetik.reelpilot.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.r4reetik.reelpilot.core.Bounds
import com.r4reetik.reelpilot.core.Logger
import com.r4reetik.reelpilot.core.UiNode
import com.r4reetik.reelpilot.data.AppState
import com.r4reetik.reelpilot.data.DmContext
import com.r4reetik.reelpilot.data.PrefsRepository
import com.r4reetik.reelpilot.instagram.Reaction
import com.r4reetik.reelpilot.nav.Device
import com.r4reetik.reelpilot.nav.NavControls
import com.r4reetik.reelpilot.nav.NavSettings
import com.r4reetik.reelpilot.nav.Scheduler
import com.r4reetik.reelpilot.nav.Worker
import com.r4reetik.reelpilot.overlay.OverlayController
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

// Android implementations of the Navigator's ports (nav/NavPorts.kt).

/** Instagram, as seen and driven through the accessibility service. */
internal class ServiceDevice(private val service: AccessibilityService) : Device {

    /** Active window root WITHOUT prefetching descendants: every read after this is by id. */
    override fun root(): UiNode? = service.getRootInActiveWindow(0)?.let(::A11yNode)

    override fun back(): Boolean = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)

    override fun tap(x: Float, y: Float, durationMs: Long): Boolean {
        val path = Path().apply {
            moveTo(x, y)
            lineTo(x, y)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs))
            .build()
        return service.dispatchGesture(gesture, null, null)
    }
}

/** The floating controls plus the app-wide state the Navigator updates. */
internal class OverlayNavControls(private val overlay: OverlayController) : NavControls {
    override fun setBusy(busy: Boolean) = overlay.setBusy(busy)
    override fun setClickThrough(clickThrough: Boolean) = overlay.setClickThrough(clickThrough)
    override fun haptic(success: Boolean) = overlay.haptic(success)
    override fun showReaction(reaction: Reaction) = overlay.setReactionState(reaction)
    override fun showReactionPending() = overlay.setReactionPending()
    override fun showEnds(hasNewer: Boolean, hasOlder: Boolean) = overlay.setEnds(hasNewer = hasNewer, hasOlder = hasOlder)
    override fun controlBounds(): Bounds? = overlay.controlBoundsOnScreen()?.let { Bounds(it.left, it.top, it.right, it.bottom) }
    override fun viewerOpened() = AppState.setDmContext(DmContext.VIEWER)
    override fun note(message: String) = AppState.addDiagnostic(System.currentTimeMillis(), message)
}

internal class PrefsNavSettings(private val prefs: PrefsRepository) : NavSettings {
    override val detectPosts: Boolean get() = prefs.detectPostsEnabled
    override val unreactedOnly: Boolean get() = prefs.unreactedOnlyEnabled
}

/** Main-thread scheduling on a Handler of its own, so [cancelAll] only drops the Navigator's work. */
internal class HandlerScheduler : Scheduler {
    private val handler = Handler(Looper.getMainLooper())
    override fun now(): Long = SystemClock.uptimeMillis()
    override fun post(delayMs: Long, task: () -> Unit) {
        handler.postDelayed(task, delayMs)
    }

    override fun cancelAll() = handler.removeCallbacksAndMessages(null)
}

/** One daemon thread for reaction reads (accessibility queries are fine off the main thread). */
internal class ExecutorWorker(name: String) : Worker {
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, name).apply { isDaemon = true }
    }

    override fun run(task: () -> Unit) {
        if (!executor.isShutdown) executor.execute(task)
    }

    override fun shutdown() {
        executor.shutdownNow()
    }
}

/** Routes the pure core's [Logger] to Logcat. */
internal object LogcatSink : Logger.Sink {
    override fun log(level: Char, message: String, error: Throwable?) {
        when (level) {
            'W' -> Log.w(Logger.TAG, message, error)
            else -> Log.d(Logger.TAG, message, error)
        }
    }
}
