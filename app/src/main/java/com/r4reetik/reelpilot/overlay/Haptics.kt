package com.r4reetik.reelpilot.overlay

import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Tiny haptics helper. Uses [View.performHapticFeedback], which respects the
 * system haptic setting and — importantly — needs NO VIBRATE permission (the app
 * deliberately requests no permissions at all).
 */
object Haptics {

    /** A short, soft "tick" for a successful action (navigation step, swap, collapse). */
    fun tick(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
    }

    /** A soft "error" pattern for a no-op (no media found, already at the newest item). */
    fun error(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.REJECT)
    }
}
