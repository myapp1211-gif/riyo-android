package com.riyo.app.rt1

import androidx.test.core.app.ApplicationProvider
import com.riyo.app.InMemoryPreferencesStore
import com.riyo.app.data.RepoFixture
import com.riyo.app.data.local.UsageSessionEntity
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.BehaviourRepository
import com.riyo.app.data.repository.LioRepository
import com.riyo.app.domain.lio.CandidateState
import com.riyo.app.domain.lio.ConfirmationSource
import com.riyo.app.domain.lio.ExperienceType
import com.riyo.app.domain.lio.MomentCandidate
import com.riyo.app.domain.model.RawNotification
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

/**
 * RT-1 confirmation tests, rows X-A, X-B and X-C (cheap extras from the V1 comparison, plan section 3).
 *
 * HOW TO READ (owner's O2 a): every test asserts the SAFE property. A FAILING test means the audited behaviour is CONFIRMED at
 * V1; a PASSING test means it is REFUTED. The tests change nothing and decide nothing. `control_...` tests check the harness
 * and are expected to pass at V1.
 *
 * X-A (LIO-03, SA16): `LioRepository.confirm` / `reject` / `reopen` (LioRepository.kt:135, :150, :161) with Lio switched off
 * must refuse. A candidate is made the way LioRepositoryTest makes one (a synthetic payment notification, screen periods, a
 * scan), then Lio is switched off, then the answer is tried. The scan takes its time as a parameter; the day is "yesterday"
 * relative to the machine date exactly as in LioRepositoryTest, but every instant used is derived from that one day.
 * X-B (LIO-02 / DIO-04): `Places.category` (LioEngine.kt:52) for four ordinary first names: a person is not a place.
 * X-C (LIO-10): the default of `lioIdle` while `lioEnabled` is off (SettingsRepository.kt:110-112, :355-357).
 * Synthetic merchant and bank names only; the four first names are the plan's inputs (generic names, not any real record).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class S10LioRulesTest {
    private val f = RepoFixture()
    @After fun tearDown() = f.close()

    private val zone = ZoneId.systemDefault()
    private val day = LocalDate.now(zone).minusDays(1)
    private fun at(h: Int, m: Int = 0) = day.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private val settings = SettingsRepository(ApplicationProvider.getApplicationContext(), InMemoryPreferencesStore())
    private val lio = LioRepository(f.db, settings, { f.all() }, { _, _ -> emptyList() })

    private suspend fun pay(text: String, h: Int, m: Int) =
        f.repo.ingest(RawNotification("pay$h$m", "com.synthetic.bank", "Synthetic Bank", "Transaction alert", text, postedAt = at(h, m)))

    private suspend fun evening() {
        val screen = BehaviourRepository.KIND_SCREEN
        f.db.usage().insertSessions(listOf(
            UsageSessionEntity(packageName = "", start = at(18, 20), end = at(18, 40), kind = screen),
            UsageSessionEntity(packageName = "", start = at(19, 38), end = at(19, 41), kind = screen),
            UsageSessionEntity(packageName = "", start = at(21, 5), end = at(21, 30), kind = screen),
        ))
    }

    /** One open candidate, made with Lio on. Lio is still on when this returns. */
    private suspend fun oneOpenCandidate(): MomentCandidate {
        settings.setLio(enabled = true)
        pay("Rs.350.00 paid to LANTERN COFFEE HOUSE via UPI. Ref 000000000000", 19, 40)
        evening()
        assertEquals("precondition: one candidate was found", 1, lio.scan(now = at(23, 0)))
        return lio.observeOpen().first().single()
    }

    private suspend fun stateOf(id: Long): String? = f.db.lio().candidate(id)?.state

    // ------------------------------------------------------------------ X-A: SA16 with Lio off

    @Test fun control_withLioOn_confirmCreatesAMemory_passesAtV() = runBlocking {
        val c = oneOpenCandidate()
        val memoryId = lio.confirm(c.id, ExperienceType.COFFEE, ConfirmationSource.PROMPT_YES, now = at(23, 5))
        assertNotNull("control: with Lio on, confirm works", memoryId)
    }

    @Test fun confirmIsRefusedWhenLioIsOff_failsIfLio03Confirmed() = runBlocking {
        val c = oneOpenCandidate()
        settings.setLio(enabled = false)
        assertFalse("precondition: Lio is off", settings.current().lioEnabled)
        val memoryId = lio.confirm(c.id, ExperienceType.COFFEE, ConfirmationSource.PROMPT_YES, now = at(23, 5))
        assertNull("confirm must refuse while Lio is off", memoryId)
        assertTrue("and no memory is made", lio.memories().isEmpty())
    }

    @Test fun rejectIsRefusedWhenLioIsOff_failsIfLio03Confirmed() = runBlocking {
        val c = oneOpenCandidate()
        settings.setLio(enabled = false)
        val result = lio.reject(c.id, now = at(23, 5))
        assertNull("reject must refuse while Lio is off", result)
        assertEquals("and the candidate is unchanged", CandidateState.CANDIDATE.name, stateOf(c.id))
    }

    @Test fun reopenIsRefusedWhenLioIsOff_failsIfLio03Confirmed() = runBlocking {
        val c = oneOpenCandidate()
        lio.reject(c.id, now = at(23, 5))                                              // closed while Lio was on
        assertEquals("precondition: the candidate is closed", CandidateState.REJECTED.name, stateOf(c.id))
        settings.setLio(enabled = false)
        lio.reopen(c.id)
        assertEquals("reopen must refuse while Lio is off: the candidate stays closed", CandidateState.REJECTED.name, stateOf(c.id))
    }
}
