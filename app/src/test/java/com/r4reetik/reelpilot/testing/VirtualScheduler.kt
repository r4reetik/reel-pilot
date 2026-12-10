package com.r4reetik.reelpilot.testing

import com.r4reetik.reelpilot.nav.Scheduler
import com.r4reetik.reelpilot.nav.Worker
import java.util.PriorityQueue

/**
 * A [Scheduler] on a virtual clock: nothing runs until the test advances time, and then
 * tasks run in time order (ties in posting order). Lets a navigation that takes seconds on a
 * phone run in microseconds, deterministically, with its timing still measurable.
 */
class VirtualScheduler : Scheduler {

    private class Task(val at: Long, val seq: Long, val run: () -> Unit)

    private val queue = PriorityQueue<Task>(compareBy<Task>({ it.at }, { it.seq }))
    private var seq = 0L
    private var time = 0L

    override fun now(): Long = time

    override fun post(delayMs: Long, task: () -> Unit) {
        queue.add(Task(time + delayMs.coerceAtLeast(0), seq++, task))
    }

    override fun cancelAll() = queue.clear()

    val pending: Int get() = queue.size

    /** Run tasks until none are left; fails if that takes more than [limitMs] of virtual time. */
    fun runUntilIdle(limitMs: Long = 120_000) {
        val deadline = time + limitMs
        while (true) {
            val next = queue.peek() ?: return
            check(next.at <= deadline) { "still busy after ${limitMs}ms of virtual time (${queue.size} tasks pending)" }
            queue.poll()
            time = maxOf(time, next.at)
            next.run()
        }
    }

    /** Run every task due within the next [ms], then leave the clock at now + [ms]. */
    fun advanceBy(ms: Long) {
        val end = time + ms
        while (true) {
            val next = queue.peek() ?: break
            if (next.at > end) break
            queue.poll()
            time = maxOf(time, next.at)
            next.run()
        }
        time = end
    }
}

/** A [Worker] that runs its task on the spot (the result still comes back through the scheduler). */
class ImmediateWorker : Worker {
    var shutDown = false
        private set

    override fun run(task: () -> Unit) {
        check(!shutDown) { "worker used after shutdown" }
        task()
    }

    override fun shutdown() {
        shutDown = true
    }
}
