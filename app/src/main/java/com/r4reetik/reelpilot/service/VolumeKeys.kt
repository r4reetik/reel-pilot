package com.r4reetik.reelpilot.service

import com.r4reetik.reelpilot.nav.Scheduler
import java.util.EnumSet

/**
 * The volume-key mode: while a reel opened from a chat is on screen ([isActive]), a short
 * press of Volume Down / Up steps to the next / previous shared reel, and holding the key
 * changes the volume as usual.
 *
 * Android doesn't send key repeats to accessibility services: a held key is one "down" and,
 * much later, one "up". So a hold is timed here ([HOLD_MS]), and the volume is then changed
 * every [REPEAT_MS] until the key is released.
 *
 * Plain Kotlin on a [Scheduler] of its own, so it's unit-tested on a virtual clock.
 */
internal class VolumeKeys(
    private val scheduler: Scheduler,
    private val isActive: () -> Boolean,
    private val onNext: () -> Unit,
    private val onPrevious: () -> Unit,
    private val adjustVolume: (raise: Boolean) -> Unit,
) {
    enum class Key { UP, DOWN }

    /** Keys whose "down" we kept from the system: their "up" is ours too, and only theirs. */
    private val taken = EnumSet.noneOf(Key::class.java)

    /** The press being timed: the latest key down, until it's released. */
    private var pressed: Key? = null
    private var holding = false

    /** A key went down. True if it's ours (the system then never sees it). */
    fun onDown(key: Key): Boolean {
        if (key in taken) return true // a repeat, should a device ever send one
        if (!isActive()) return false
        taken.add(key)
        // With both keys down at once, neither is a step or a hold.
        scheduler.cancelAll()
        pressed = key.takeIf { taken.size == 1 }
        holding = false
        if (pressed != null) scheduler.post(HOLD_MS) { holdStep(key) }
        return true
    }

    /** A key was released. True if its "down" was ours. */
    fun onUp(key: Key): Boolean {
        if (!taken.remove(key)) return false
        if (pressed != key) return true
        scheduler.cancelAll()
        pressed = null
        if (!holding && isActive()) if (key == Key.DOWN) onNext() else onPrevious()
        holding = false
        return true
    }

    /** Forget any press in progress (the mode was switched off, or the service is stopping). */
    fun reset() {
        scheduler.cancelAll()
        taken.clear()
        pressed = null
        holding = false
    }

    private fun holdStep(key: Key) {
        if (pressed != key) return
        holding = true // even if the reel is gone by now: releasing a held key never steps
        if (!isActive()) return
        adjustVolume(key == Key.UP)
        scheduler.post(REPEAT_MS) { holdStep(key) }
    }

    companion object {
        /** A press this long is a hold (Android's own long-press time is 400–500 ms). */
        const val HOLD_MS = 400L

        /** While held, change the volume one notch this often, about as fast as Android does. */
        const val REPEAT_MS = 100L
    }
}
