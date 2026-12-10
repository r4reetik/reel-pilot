package com.r4reetik.reelpilot.core

/**
 * Runs [block] and ignores any exception it throws. For window and receiver calls whose
 * failure only means there's nothing left to do: removing an overlay window that is already
 * gone, moving one that was removed in the meantime, unregistering a receiver twice.
 *
 * Catches [Exception], not [Throwable], so real errors still surface.
 */
inline fun bestEffort(block: () -> Unit) {
    try {
        block()
    } catch (ignored: Exception) {
        // Nothing left to undo or update.
    }
}
