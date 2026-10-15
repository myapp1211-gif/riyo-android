package com.riyo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.MigrationTest.Companion.count
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.local.UsageDayEntity
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.ChangeRepository
import com.riyo.app.data.repository.StartProblem
import com.riyo.app.data.repository.toEntity
import com.riyo.app.domain.behaviour.DayRollup
import com.riyo.app.domain.behaviour.ExperimentStatus
import com.riyo.app.domain.behaviour.ExperimentType
import com.riyo.app.domain.behaviour.Feedback
import com.riyo.app.domain.behaviour.GoalStatus
import com.riyo.app.domain.behaviour.Intervention
import com.riyo.app.domain.behaviour.MetricKind
import com.riyo.app.domain.behaviour.MetricSpec
import com.riyo.app.domain.behaviour.Suggestion
import com.riyo.app.domain.behaviour.Confidence
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Phase 3C storage and lifecycle: approval required, results frozen, learning from explicit answers only, v9 → v10. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChangeRepositoryTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private var today = LocalDate.of(2026, 9, 30)
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java).allowMainThreadQueries().build()
    @After fun tearDown() = db.close()
    @get:Rule val tmp = TemporaryFolder()
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)

    private val settings by lazy { SettingsRepository(ApplicationProvider.getApplicationContext(), PreferenceDataStoreFactory.create { tmp.newFile("p.preferences_pb") }) }
    private val repo by lazy { ChangeRepository(db, settings, zone = { zone }, clock = { ZonedDateTime.of(today.atTime(12, 0), zone).toInstant().toEpochMilli() }) }
    private val evening = MetricSpec(MetricKind.CHECKS_IN_WINDOW, 21, 22)

    private suspend fun measured(d: LocalDate, checks21: Int, screenMin: Long = 300) {
        db.usage().upsertDay(UsageDayEntity(d.toString(), screenMin * 60_000, 100, 50, 0, true, 0))
        val v = MutableList(24) { 0 }.also { it[21] = checks21 }
        db.usage().upsertBehaviourDay(DayRollup(d, 50, 60, 20, 10, 30, 5, 1, 0, null, 2, 6, emptyMap(), null, null, null, null, 0,
            null, null, null, null, List(24) { 0 }, v, v, List(24) { 0 }, List(24) { 0 }, null, null).toEntity(0))
    }

    private suspend fun startEvening(intervention: Intervention = Intervention.SELF_DIRECTED, approved: Boolean = true) =
        repo.start(ExperimentType.EVENING_CHECKS, "Fewer checks, 9–10 PM", "h", evening, intervention, 7, 8.0, approved)

    @Test fun nothingStartsWithoutApproval() = runBlocking {
        val (id, problem) = startEvening(approved = false)
        assertNull(id); assertEquals(StartProblem.NOT_APPROVED, problem)
        assertTrue(repo.observeExperiments().first().isEmpty())
    }

    @Test fun holdingNeedsThePreferenceFirst() = runBlocking {
        assertEquals(StartProblem.HOLD_NOT_ALLOWED, startEvening(Intervention.HOLD_LOW_PRIORITY).second)
        settings.setAllowHold(true)
        assertNull(startEvening(Intervention.HOLD_LOW_PRIORITY).second)
        assertEquals(1, repo.holding.size)
        assertEquals(StartProblem.NO_WINDOW, repo.start(ExperimentType.SLEEP, "t", "h", MetricSpec(MetricKind.LATE_NIGHT),
            Intervention.HOLD_LOW_PRIORITY, 7, null, true).second)
        settings.setAllowHold(false); repo.refreshHolding()
        assertTrue(repo.holding.isEmpty())                                                      // turning it off stops holding at once
    }

    @Test fun experimentLifecycleWithBaselineAndFrozenResult() = runBlocking {
        listOf(14, 12, 16, 14, 13, 15, 14).forEachIndexed { i, v -> measured(today.minusDays(i + 1L), v) }
        val id = startEvening().first!!
        val e = repo.observeExperiments().first().single()
        assertEquals(ExperimentStatus.ACTIVE, e.status); assertEquals(14.0, e.baseline!!.median, 0.0); assertEquals(7, e.baseline!!.days)
        (0 until 7).forEach { measured(today.plusDays(it.toLong()), 8, 260) }
        today = today.plusDays(7)
        repo.refresh()
        val done = repo.observeExperiments().first().single()
        assertEquals(ExperimentStatus.COMPLETED, done.status)
        assertEquals(8.0, done.result!!.value, 0.0); assertEquals(7, done.result!!.days)
        assertEquals(Confidence.MEDIUM, done.result!!.confidence)
        assertEquals(40L, done.result!!.lessScreenMin)
        repo.feedback(id, Feedback.USEFUL)
        repo.reflect(id, com.riyo.app.domain.behaviour.Ease.OK, true, listOf(com.riyo.app.domain.behaviour.TimeUse.FAMILY))
        val fb = repo.observeExperiments().first().single()
        assertEquals(Feedback.USEFUL, fb.feedback); assertEquals(true, fb.keep); assertEquals(listOf(com.riyo.app.domain.behaviour.TimeUse.FAMILY), fb.timeUse)
    }

    @Test fun stopAndCancel() = runBlocking {
        val id = startEvening().first!!
        repo.stop(id)
        assertEquals(ExperimentStatus.STOPPED, repo.observeExperiments().first().single().status)
        val g = repo.createGoal("Fewer evening checks", evening, 8.0)
        repo.setGoalStatus(g, GoalStatus.CANCELLED)
        assertEquals(GoalStatus.CANCELLED, repo.observeGoals().first().single().status)
    }

    @Test fun goalsExpireOrCompleteAtTheirEnd() = runBlocking {
        listOf(14, 14, 14, 14, 14).forEachIndexed { i, v -> measured(today.minusDays(i + 1L), v) }
        repo.createGoal("Fewer evening checks", evening, 8.0, endDay = today.plusDays(2))
        (0 until 3).forEach { measured(today.plusDays(it.toLong()), 6) }
        today = today.plusDays(3)
        repo.refresh()
        assertEquals(GoalStatus.COMPLETED, repo.observeGoals().first().single().status)
        assertEquals(14.0, repo.observeGoals().first().single().baseline!!.median, 0.0)
    }

    @Test fun learningComesOnlyFromExplicitAnswers() = runBlocking {
        // The 14-day "Not now" hide is stamped with the repository's injected clock, but SettingsRepository keeps only
        // entries still in the future by the real clock. Pin this test's day to the real current day (noon) so the
        // hide is always ~13.5–14 days ahead of real time, not ahead of a fixed past date.
        today = LocalDate.now(zone)
        val s = Suggestion("s:k", ExperimentType.EVENING_CHECKS, "t", "n", "h", evening, Intervention.entries, Confidence.HIGH)
        repo.decline(s); repo.decline(s)
        var m = settings.current().behaviour.memory
        assertEquals(2, m.declined[ExperimentType.EVENING_CHECKS]); assertFalse(m.allows(ExperimentType.EVENING_CHECKS))
        assertTrue((m.hidden["s:k"] ?: 0) > 0)
        val id = startEvening().first!!
        repo.feedback(id, Feedback.NOT_USEFUL); repo.feedback(id, Feedback.USEFUL)             // changing an answer replaces it
        m = settings.current().behaviour.memory
        assertEquals(1, m.accepted[ExperimentType.EVENING_CHECKS]); assertEquals(1, m.useful[ExperimentType.EVENING_CHECKS])
        assertEquals(0, m.notUseful[ExperimentType.EVENING_CHECKS] ?: 0)
        settings.resetMemory()
        assertTrue(settings.current().behaviour.memory.allows(ExperimentType.EVENING_CHECKS))
    }

    @Test fun clearingBehaviourHistoryClearsExperimentsAndGoals() = runBlocking {
        startEvening(); repo.createGoal("g", evening, 8.0)
        repo.clearAll()
        assertTrue(repo.observeExperiments().first().isEmpty()); assertTrue(repo.observeGoals().first().isEmpty())
    }

    @Test fun v9ToV10AddsTablesAndKeepsEverything() {
        val name = "v10-migration.db"
        helper.createDatabase(name, 9).use { d ->
            d.execSQL("INSERT INTO usage_days (day, screenTimeMs, sessions, unlocks, measuredFrom, complete, updatedAt) VALUES ('2026-09-29', 1000, 2, 3, 0, 1, 5)")
            d.execSQL("""INSERT INTO behaviour_days (day, unlocks, switches, backAndForth, highSwitchHours, longestMs, repeatedRuns, repeatedSessions,
                repeatedApps, lateNightMs, hourScreenMin, hourUnlocks, hourChecks, hourShort, hourSwitches, updatedAt)
                VALUES ('2026-09-29', 3, 1, 0, 0, 0, 0, 0, '', 0, '', '', '', '', '', 5)""")
        }
        helper.runMigrationsAndValidate(name, 10, true, RiyoDatabase.MIGRATION_9_10).use { d ->
            assertEquals(1, d.count("usage_days")); assertEquals(1, d.count("behaviour_days"))
            assertEquals(0, d.count("behaviour_goals")); assertEquals(0, d.count("behaviour_experiments"))
        }
    }
}
