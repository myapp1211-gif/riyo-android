package com.riyo.app.rt1

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.riyo.app.data.repository.LioScanScheduler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * D1 (S6a; owner's S6-1 a, S6-2 a): Lio's own scan scheduler. Every 30 minutes, only while Riyo is on screen (the observed
 * lifecycle STARTED), stopped as soon as it is not; started from MainActivity's lifecycle with no new dependency.
 *
 * Virtual time: the scheduler's waits run on the test scheduler, which is also its clock, so nothing depends on how fast
 * the machine is. The lifecycle is a real LifecycleRegistry (createUnsafe: no main-thread check on the JVM).
 *
 * HOW TO READ: the behaviour tests fail at the base 6402993a by not compiling (LioScanScheduler does not exist there; the
 * half-hour loop was LioViewModel's init, alive for as long as the view model, on screen or not). The source checks
 * `..._failsAtBase` fail there by reading.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class S6aLioScanSchedulerTest {
    private class Screen : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this)
        override val lifecycle: Lifecycle get() = registry
        fun to(s: Lifecycle.State) { registry.currentState = s }
    }

    private val half = LioScanScheduler.INTERVAL_MS
    private val minute = 60_000L

    private fun TestScope.scheduler(runs: MutableList<Long>, last: LioScanScheduler.LastScan = LioScanScheduler.LastScan()) =
        LioScanScheduler(backgroundScope, { runs += testScheduler.currentTime }, { testScheduler.currentTime }, last)

    private fun TestScope.pass(ms: Long) { advanceTimeBy(ms); runCurrent() }

    @Test fun theIntervalIsThirtyMinutes() = assertEquals(30 * 60_000L, LioScanScheduler.INTERVAL_MS)

    @Test fun runsOnlyWhileStarted_everyHalfHour_andStopsWhenTheScreenStops() = runTest {
        val runs = mutableListOf<Long>()
        val screen = Screen()
        val s = scheduler(runs).also { screen.lifecycle.addObserver(it) }
        screen.to(Lifecycle.State.CREATED)
        pass(3 * half)
        assertTrue("created but not on screen: no scan", runs.isEmpty()); assertFalse(s.running)

        val t0 = testScheduler.currentTime
        screen.to(Lifecycle.State.STARTED); runCurrent()
        assertEquals("on screen: Lio looks at once (first look in this process)", listOf(t0), runs); assertTrue(s.running)
        pass(half - minute)
        assertEquals("not before the half-hour", 1, runs.size)
        pass(minute)
        assertEquals(listOf(t0, t0 + half), runs)
        screen.to(Lifecycle.State.RESUMED); pass(half)
        assertEquals("resumed is still on screen", listOf(t0, t0 + half, t0 + 2 * half), runs)

        screen.to(Lifecycle.State.CREATED); runCurrent()              // ON_PAUSE, ON_STOP: Riyo left the screen
        assertFalse("stopped with the screen", s.running)
        pass(10 * half)
        assertEquals("nothing while Riyo is not on screen", 3, runs.size)

        val back = testScheduler.currentTime
        screen.to(Lifecycle.State.STARTED); runCurrent()
        assertEquals("back after more than half an hour: looks at once", back, runs.last()); assertEquals(4, runs.size)

        screen.to(Lifecycle.State.DESTROYED); pass(10 * half)
        assertFalse(s.running); assertEquals("destroyed: nothing more", 4, runs.size)
    }

    @Test fun backWithinTheHalfHour_waitsOnlyTheRest_soItNeverScansMoreOftenThanEveryThirtyMinutes() = runTest {
        val runs = mutableListOf<Long>()
        val screen = Screen()
        scheduler(runs).also { screen.lifecycle.addObserver(it) }
        val t0 = testScheduler.currentTime
        screen.to(Lifecycle.State.STARTED); runCurrent()
        pass(10 * minute); screen.to(Lifecycle.State.CREATED); runCurrent()
        pass(5 * minute); screen.to(Lifecycle.State.STARTED); runCurrent()
        assertEquals("back after 15 minutes: no new look yet", listOf(t0), runs)
        pass(15 * minute - 1)
        assertEquals(1, runs.size)
        pass(1)
        assertEquals("at the half-hour mark of the last look", listOf(t0, t0 + half), runs)
    }

    @Test fun aRecreatedActivityKeepsTheHalfHour() = runTest {
        val runs = mutableListOf<Long>()
        val shared = LioScanScheduler.LastScan()
        val first = Screen(); scheduler(runs, shared).also { first.lifecycle.addObserver(it) }
        val t0 = testScheduler.currentTime
        first.to(Lifecycle.State.RESUMED); runCurrent()
        pass(2 * minute)
        first.to(Lifecycle.State.DESTROYED); runCurrent()                 // rotation: the old activity goes ...
        val second = Screen(); scheduler(runs, shared).also { second.lifecycle.addObserver(it) }
        second.to(Lifecycle.State.RESUMED); runCurrent()                   // ... and the new one starts
        assertEquals("no extra look because the activity was recreated", listOf(t0), runs)
        pass(half - 2 * minute)
        assertEquals(listOf(t0, t0 + half), runs)
    }

    @Test fun aFailedLookDoesNotStopTheCadence() = runTest {
        var calls = 0
        val screen = Screen()
        val s = LioScanScheduler(backgroundScope, { calls++; error("storage busy") }, { testScheduler.currentTime }, LioScanScheduler.LastScan())
        screen.lifecycle.addObserver(s)
        screen.to(Lifecycle.State.STARTED); runCurrent()
        pass(half)
        assertEquals(2, calls); assertTrue(s.running)
    }

    // ------------------------------------------------------------------ wiring (source checks)

    private val root = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }
    private fun code(rel: String) = root.resolve(rel).readText().replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), " ")
        .lines().joinToString("\n") { it.substringBefore("//") }

    @Test fun mainActivityStartsIt_onItsOwnLifecycle_andNotWhenStorageCantOpen_failsAtBase() {
        val main = code("MainActivity.kt")
        assertTrue(main.contains("LioScanScheduler.attach(this, lifecycleScope) { c.lio.scan() }"))
        assertTrue("guarded like Home: no Lio look while storage can't be opened", main.contains("if (c.storageProblem == null) com.riyo.app.data.repository.LioScanScheduler.attach("))
    }

    @Test fun theViewModelLoopIsGone_andTheSchedulerUsesNoBackgroundMachinery_failsAtBase() {
        val vm = code("ui/LioViewModel.kt")
        assertFalse("LioViewModel no longer loops", vm.contains("while (true)"))
        assertFalse("LioViewModel no longer waits half an hour", vm.contains("delay("))
        val s = code("data/repository/LioScanScheduler.kt")
        listOf("WorkManager", "AlarmManager", "JobScheduler", "Service", "Handler(", "Thread(", "GlobalScope", "ProcessLifecycleOwner", "appScope").forEach {
            assertFalse("the scheduler uses $it", s.contains(it))
        }
        assertTrue(s.contains("DefaultLifecycleObserver"))
    }

    /** S6-2 a: no new dependency (no lifecycle-process), no build change. */
    @Test fun control_noLifecycleProcessDependency_passesAtBase() {
        val build = listOf(File("build.gradle.kts"), File("app/build.gradle.kts")).first { it.exists() && it.readText().contains("dependencies {") }.readText()
        assertFalse(build.contains("lifecycle-process"))
        assertTrue(build.contains("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7"))
    }

    /** The scan at app start stays as it was (RiyoApplication), outside the scheduler. */
    @Test fun control_theAppStartScanStays_passesAtBase() {
        assertTrue(code("RiyoApplication.kt").contains("runCatching { container.lio.scan() }"))
    }
}
