package com.riyo.app.rt1

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.RepoFixture
import com.riyo.app.data.local.LifeDayEntity
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.BehaviourRepository
import com.riyo.app.data.repository.ChangeRepository
import com.riyo.app.data.repository.LifeRepository
import com.riyo.app.data.repository.UsageSource
import com.riyo.app.domain.behaviour.AttentionCategory
import com.riyo.app.domain.behaviour.RawUsageEvent
import com.riyo.app.domain.model.RawNotification
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * S6c (S6-9, Q-B a): when Tio rebuilds a recent day it keeps the notification counts already stored for it, never null in
 * their place, and it counts nothing from Dio's notification rows, even when notifications exist on that day. A day that had
 * no stored counts stays without them (never a zero), and a final (older) day is untouched. The life_days columns are as
 * they were. Real Room (in memory) under Robolectric, a usage source with no access, synthetic notifications only.
 *
 * HOW TO READ: fails at the base aeb593b1, where LifeRepository counted each rebuilt day's notifications (1 surfaced or held
 * here) in place of the stored 7 and 3.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class S6cLifeCountsCarryForwardTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    // The real clock: NotificationRepository's stream reads the last 30 days from the system time, so the base's count would
    // see these notifications. Days are taken relative to it, away from midnight.
    private val now = System.currentTimeMillis()
    private val today: LocalDate = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    private fun noon(d: LocalDate) = d.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    @get:Rule val tmp = TemporaryFolder()
    private val fx = RepoFixture()
    @After fun tearDown() = fx.close()

    private val settings by lazy { SettingsRepository(ApplicationProvider.getApplicationContext(), PreferenceDataStoreFactory.create { tmp.newFile("p.preferences_pb") }) }
    private object NoUsage : UsageSource {
        override fun hasAccess() = false
        override fun events(from: Long, to: Long): List<RawUsageEvent> = emptyList()
    }
    private val life by lazy {
        LifeRepository(fx.db, settings, BehaviourRepository(fx.db, settings, NoUsage, zone = { zone }, clock = { now }), fx.repo,
            ChangeRepository(fx.db, settings, zone = { zone }, clock = { now }))
    }

    private fun stored(d: LocalDate, surfaced: Int?, held: Int?) = LifeDayEntity(
        day = d.toString(), coverage = 0.5f, screenMs = null, unlocks = null, checks = null, switches = null, repeatedRuns = null,
        longestFocusMs = null, focusStretches = null, lateNightMs = null, firstUseMin = null, lastUseMin = null,
        restStart = null, restEnd = null, restMs = null, awayMs = null, longestAwayMs = null, domainMinutes = "",
        notifSurfaced = surfaced, notifHeld = held, steps = null, activeMin = null, hourScreenMin = null, focusModeMs = null, updatedAt = 0L,
    )

    @Test fun rebuiltDaysKeepTheirStoredCounts_andNothingIsCountedFromNotifications_failsAtBase() = runBlocking {
        val recent = today.minusDays(2)          // inside the 14 kept days: rebuilt on every refresh
        val recentEmpty = today.minusDays(3)     // rebuilt, never had counts
        val older = today.minusDays(20)          // older: final once stored, not rebuilt
        fx.db.life().upsertDays(listOf(stored(recent, 7, 3), stored(recentEmpty, null, null), stored(older, 5, 2)))
        // Notifications on the recent days and today: Tio must not count them.
        listOf(recent, recentEmpty, today).forEachIndexed { i, d ->
            fx.repo.ingest(RawNotification("s6c-$i", "synthetic.app.chat", "Synthetic Chat", "Synthetic title", "Synthetic text",
                postedAt = noon(d).coerceAtMost(now - 60_000L)))
        }
        assertTrue("precondition: a notification is stored on the recent day",
            fx.all().any { Instant.ofEpochMilli(it.postedAt).atZone(zone).toLocalDate() == recent })

        life.refresh({ AttentionCategory.WORK }, usageAccess = false, now = now, zone = zone)

        val days = fx.db.life().days().associateBy { it.day }
        val r = days.getValue(recent.toString())
        assertEquals("S6-9: the stored surfaced count carries forward", 7, r.notifSurfaced)
        assertEquals("S6-9: the stored held count carries forward", 3, r.notifHeld)
        val e = days.getValue(recentEmpty.toString())
        assertNull("no stored count: none is invented (never a zero)", e.notifSurfaced)
        assertNull(e.notifHeld)
        val f = days.getValue(older.toString())
        assertEquals(5, f.notifSurfaced); assertEquals(2, f.notifHeld)
        // Days Riyo builds now (today and the days in between) carry no notification count at all.
        days.values.filter { LocalDate.parse(it.day) > recent }.forEach {
            assertNull("${it.day}: surfaced", it.notifSurfaced); assertNull("${it.day}: held", it.notifHeld)
        }
    }

    @Test fun aSecondRefreshStillKeepsThem() = runBlocking {
        val recent = today.minusDays(1)
        fx.db.life().upsertDays(listOf(stored(recent, 4, 9)))
        life.refresh({ AttentionCategory.WORK }, usageAccess = false, now = now, zone = zone)
        life.refresh({ AttentionCategory.WORK }, usageAccess = false, now = now, zone = zone)
        val r = fx.db.life().days().first { it.day == recent.toString() }
        assertEquals(4, r.notifSurfaced); assertEquals(9, r.notifHeld)
    }
}
