package com.riyo.app.data.repository

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * D1 (S6a; owner's S6-1 a and S6-2 a): Lio's own scan cadence. Lio looks for possible moments every 30 minutes, and only
 * while Riyo is on screen: the loop runs while the observed lifecycle (MainActivity's) is STARTED and is cancelled as soon
 * as it stops. It replaces the half-hour loop that LioViewModel ran for as long as Home (or the Lio page) held one.
 *
 * Nothing runs in the background: no WorkManager, no alarm, no service, no new dependency (DefaultLifecycleObserver is part
 * of the lifecycle runtime the app already uses). The scan itself is unchanged ([LioRepository.scan]): while Lio is off it
 * still only expires and prunes, as before.
 *
 * The half-hour is kept across a stop and a start and across the activity being recreated (rotation, dark mode), through
 * [LastScan]: back on screen 10 minutes after a scan, Lio waits the remaining 20; back after 40, it looks at once. The
 * first start in a process looks at once, as Home's loop did when Home first opened.
 */
class LioScanScheduler(
    private val scope: CoroutineScope,
    private val scan: suspend () -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
    private val last: LastScan = LastScan.process,
    private val intervalMs: Long = INTERVAL_MS,
) : DefaultLifecycleObserver {

    /** When a scheduled scan last started in this process (memory only, never stored). */
    class LastScan {
        @Volatile var at: Long? = null
        companion object { val process = LastScan() }
    }

    private var job: Job? = null

    /** True while the half-hour loop is active (the observed lifecycle is STARTED). */
    val running: Boolean get() = job?.isActive == true

    override fun onStart(owner: LifecycleOwner) {
        if (job?.isActive != true) job = scope.launch { loop() }
    }

    override fun onStop(owner: LifecycleOwner) {
        job?.cancel()
        job = null
    }

    private suspend fun loop() {
        while (true) {
            val since = last.at?.let { clock() - it }
            // Never scanned in this process, or the clock went back: look now. Otherwise wait for the rest of the half-hour.
            val wait = if (since == null || since < 0) 0L else (intervalMs - since).coerceAtLeast(0L)
            if (wait > 0) delay(wait)
            last.at = clock()
            try { scan() } catch (e: CancellationException) { throw e } catch (_: Throwable) { /* a failed look waits for the next one */ }
        }
    }

    companion object {
        const val INTERVAL_MS: Long = 30 * 60_000L

        /** Observe [owner] (MainActivity): Lio's look runs only while it is STARTED. [scope] should be the owner's own. */
        fun attach(owner: LifecycleOwner, scope: CoroutineScope, scan: suspend () -> Unit): LioScanScheduler =
            LioScanScheduler(scope, scan).also { owner.lifecycle.addObserver(it) }
    }
}
