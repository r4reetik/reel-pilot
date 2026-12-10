package com.r4reetik.reelpilot.testing

import com.r4reetik.reelpilot.core.Logger
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.io.File

/**
 * Collects the app's debug trace (the Navigator logs every look, scroll and tap) during a
 * test. It's printed if the test fails and always written to
 * `app/build/nav-traces/<Class>/<test>.log`, so a run can be read step by step.
 */
class TraceRule : TestWatcher() {
    private val lines = ArrayList<String>()

    override fun starting(description: Description) {
        lines.clear()
        Logger.sink = Logger.Sink { level, message, error ->
            lines.add("$level $message" + (error?.let { " — $it" } ?: ""))
        }
    }

    override fun failed(e: Throwable, description: Description) {
        System.err.println("---- trace of ${description.methodName} ----")
        lines.forEach(System.err::println)
    }

    override fun finished(description: Description) {
        val dir = File("build/nav-traces/${description.testClass.simpleName}").apply { mkdirs() }
        File(dir, description.methodName.replace(Regex("[^A-Za-z0-9 _-]"), "_") + ".log").writeText(lines.joinToString("\n"))
        Logger.sink = Logger.Sink { _, _, _ -> }
    }
}
