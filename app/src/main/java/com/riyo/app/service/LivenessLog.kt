package com.riyo.app.service

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Process
import android.os.SystemClock
import com.riyo.app.domain.engine.LivenessModel
import java.io.File

/**
 * 0.57.2 instrumentation: a small, bounded, content-free ring of "when and why Riyo recorded not seeing". The health log
 * rolls over in hours; this one keeps the last [MAX_LINES] lines. Fixed words and numbers only: a reason, minutes, the
 * process age, and for process exits the Android reason code and time. No package, text or content. Erase deletes it
 * (it lives in files/pilot).
 */
object LivenessLog {
    private const val MAX_LINES = 200
    @Volatile private var file: File? = null
    /**
     * O-2 (owner, 26 Nov 2026): set when Erase everything begins. From then on this process writes nothing to the log, so no line
     * (for example the M-1 R2 storage pause of a read that fails after Erase closed the database) re-makes files/pilot after Erase
     * deleted it. Riyo restarts in a fresh process after Erase, where [init] starts the log again.
     */
    @Volatile private var erased = false

    fun init(context: Context) { erased = false; file = File(context.filesDir, "pilot/liveness.log").apply { parentFile?.mkdirs() } }

    /** O-2: Erase everything has begun; nothing more is written in this process. */
    fun stopForErase() { erased = true }

    /** blind_recorded reason=&lt;unexplained|unobserved|death|unbind|revoked&gt; minutes=&lt;n&gt; processAgeMs=&lt;n&gt;. */
    fun blind(reason: String, minutes: Long, processAgeMs: Long) = write("blind_recorded reason=$reason minutes=$minutes processAgeMs=$processAgeMs")

    /** Suspended phone time that was NOT counted as blind (the same process stayed alive and bound). */
    fun suspendNotCounted(minutes: Long, processAgeMs: Long) = write("suspend_not_counted minutes=$minutes processAgeMs=$processAgeMs")

    /** The safety-net shade re-read after a long suspend (no gap recorded). Count only. */
    fun sleepReconcile(minutes: Long, processAgeMs: Long) = write("sleep_reconcile minutes=$minutes processAgeMs=$processAgeMs")

    /** A recent process exit that was too short to record as a gap. */
    fun shortExit(blindSeconds: Long, processAgeMs: Long) = write("short_exit seconds=$blindSeconds processAgeMs=$processAgeMs")

    /** M-1 R2: a storage read failed at [at] (a time only). Read back at the next good start only if the database lost the open period. */
    fun storagePause(at: Long) = write("storage_pause at=$at")

    /** The failure times [storagePause] kept (the ring's last [MAX_LINES] lines). */
    fun storagePauses(): List<Long> = read().mapNotNull { it.substringAfter("\tstorage_pause at=", "").toLongOrNull() }

    /** The previous process's exit (reason code and time only), once per distinct exit. */
    fun previousExit(e: LivenessModel.ExitRecord) {
        val line = "prev_exit reason=${e.reason} at=${e.timestamp}"
        if (read().any { it.endsWith(line) }) return
        write(line)
    }

    fun read(): List<String> = runCatching { file?.takeIf { it.exists() }?.readLines().orEmpty() }.getOrDefault(emptyList())

    @Synchronized private fun write(text: String) {
        runCatching {
            if (erased) return                                                     // O-2: never written back after Erase began
            val f = file ?: return
            f.parentFile?.mkdirs()
            f.appendText("${System.currentTimeMillis()}\t$text\n")
            if (f.length() > 24_000) f.writeText(f.readLines().takeLast(MAX_LINES).joinToString("\n", postfix = "\n"))
        }
    }

    /** Milliseconds since this process started (0 if unknown). */
    fun processAgeMs(): Long = runCatching { SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime() }.getOrDefault(0L).coerceAtLeast(0L)

    /** The phone's cumulative suspended (deep sleep) time since boot: elapsed minus uptime. Monotonic within a boot. */
    fun suspendedMs(): Long = (SystemClock.elapsedRealtime() - SystemClock.uptimeMillis()).coerceAtLeast(0L)
}

/** The app's recent process exits from Android (API 30+); empty where Android does not provide them. */
object ProcessExits {
    fun recent(context: Context, max: Int = 8): List<LivenessModel.ExitRecord> {
        if (Build.VERSION.SDK_INT < 30) return emptyList()
        return runCatching {
            context.getSystemService(ActivityManager::class.java)?.getHistoricalProcessExitReasons(context.packageName, 0, max)
                ?.map { LivenessModel.ExitRecord(it.timestamp, it.reason) }.orEmpty()
        }.getOrDefault(emptyList())
    }
}
