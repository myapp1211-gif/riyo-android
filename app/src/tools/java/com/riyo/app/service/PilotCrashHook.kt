package com.riyo.app.service

import com.riyo.app.domain.pilot.PilotReport

/**
 * DEBUG builds only (src/tools). Records where Riyo crashed (exception type and Riyo's own code location, never the
 * message) as a "crash" line in the health log, then lets the previous handler run. The release build has an inert stub
 * with this name: it installs no handler, so a release crash is the Android default and writes nothing.
 */
object PilotCrashHook {
    fun install() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching { PilotLog.event("crash", PilotReport.crashWhere(e)) }
            previous?.uncaughtException(thread, e)
        }
    }
}
