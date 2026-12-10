package com.r4reetik.reelpilot.core

import com.r4reetik.reelpilot.BuildConfig

/**
 * Logging for the pure-Kotlin core, which can't call `android.util.Log` (it isn't available
 * in JVM unit tests). The app installs an Android sink at startup; tests can install their
 * own to capture output.
 *
 * [d] takes a lambda and checks `BuildConfig.DEBUG` (a compile-time constant): in release
 * builds R8 removes the call *and* the string building, so the navigation trace costs
 * nothing there.
 */
object Logger {

    fun interface Sink {
        fun log(level: Char, message: String, error: Throwable?)
    }

    @Volatile
    @JvmStatic
    var sink: Sink = Sink { _, _, _ -> }

    inline fun d(message: () -> String) {
        if (BuildConfig.DEBUG) sink.log('D', message(), null)
    }

    fun w(message: String, error: Throwable? = null) {
        sink.log('W', message, error)
    }

    const val TAG = "ReelPilot"
}
