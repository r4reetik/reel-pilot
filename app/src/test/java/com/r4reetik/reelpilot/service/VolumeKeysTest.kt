package com.r4reetik.reelpilot.service

import com.r4reetik.reelpilot.service.VolumeKeys.Key
import com.r4reetik.reelpilot.testing.VirtualScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** [VolumeKeys]: a short press steps, a hold changes the volume, and nothing is taken elsewhere. */
class VolumeKeysTest {

    private val clock = VirtualScheduler()
    private var inReel = true
    private val done = ArrayList<String>()
    private val keys = VolumeKeys(
        scheduler = clock,
        isActive = { inReel },
        onNext = { done += "next" },
        onPrevious = { done += "previous" },
        adjustVolume = { raise -> done += if (raise) "louder" else "quieter" },
    )

    private fun press(key: Key, holdMs: Long) {
        assertTrue(keys.onDown(key))
        clock.advanceBy(holdMs)
        assertTrue(keys.onUp(key))
    }

    @Test
    fun `a short press steps - down is next, up is previous`() {
        press(Key.DOWN, 80)
        press(Key.UP, 80)
        press(Key.DOWN, VolumeKeys.HOLD_MS - 1)
        assertEquals(listOf("next", "previous", "next"), done)
        assertEquals("nothing left running", 0, clock.pending)
    }

    @Test
    fun `holding changes the volume until the key is released, and doesn't step`() {
        // Android sends accessibility services one "down" for a held key, and no repeats.
        press(Key.UP, VolumeKeys.HOLD_MS + 3 * VolumeKeys.REPEAT_MS)
        assertEquals(List(4) { "louder" }, done)
        clock.advanceBy(5_000)
        assertEquals("stops with the release", 4, done.size)

        done.clear()
        press(Key.DOWN, VolumeKeys.HOLD_MS)
        assertEquals(listOf("quieter"), done)
    }

    @Test
    fun `outside a reel the keys are left to the system, both down and up`() {
        inReel = false
        assertFalse(keys.onDown(Key.DOWN))
        // The reel opens while the key is down: its release still belongs to the system.
        inReel = true
        assertFalse(keys.onUp(Key.DOWN))
        assertTrue(done.isEmpty())
    }

    @Test
    fun `a release after the reel closed is still ours, but does nothing`() {
        assertTrue(keys.onDown(Key.DOWN))
        inReel = false
        assertTrue("or the system would see a release without a press", keys.onUp(Key.DOWN))
        assertTrue(done.isEmpty())
    }

    @Test
    fun `a hold stops when the reel closes`() {
        assertTrue(keys.onDown(Key.UP))
        clock.advanceBy(VolumeKeys.HOLD_MS)
        inReel = false
        clock.advanceBy(5_000)
        assertEquals(listOf("louder"), done)
        assertEquals(0, clock.pending)
        inReel = true
        assertTrue(keys.onUp(Key.UP))
        assertEquals("a held key never steps", listOf("louder"), done)
    }

    @Test
    fun `both keys at once do nothing`() {
        assertTrue(keys.onDown(Key.UP))
        clock.advanceBy(50)
        assertTrue(keys.onDown(Key.DOWN))
        clock.advanceBy(2_000)
        assertTrue(keys.onUp(Key.UP))
        assertTrue(keys.onUp(Key.DOWN))
        assertTrue(done.isEmpty())
        press(Key.DOWN, 80)
        assertEquals("and the next press works again", listOf("next"), done)
    }

    @Test
    fun `reset drops a press in progress`() {
        assertTrue(keys.onDown(Key.UP))
        keys.reset()
        clock.advanceBy(5_000)
        assertFalse(keys.onUp(Key.UP))
        assertTrue(done.isEmpty())
    }
}
