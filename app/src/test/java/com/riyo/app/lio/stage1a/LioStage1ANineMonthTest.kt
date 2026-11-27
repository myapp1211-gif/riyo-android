package com.riyo.app.lio.stage1a

import android.os.Looper
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.AppContainer
import com.riyo.app.InMemoryPreferencesStore
import com.riyo.app.RiyoApplication
import com.riyo.app.StorageOpen
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.LioCentreRepository
import com.riyo.app.domain.lio.BookPeriod
import com.riyo.app.domain.lio.Cadence
import com.riyo.app.domain.lio.ExperienceBook
import com.riyo.app.ui.LioViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * The signed Lio Stage 1A R7 nine-month amendment R2, with a real settings store: N20-A4 (the period choice, the Start month
 * and the anchor year are written in one save, on the injected day) and N20-A5 (opening Lio with 9 months and no year writes
 * no year; the book uses 2026). Synthetic data only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LioStage1ANineMonthTest {
    @get:Rule val tmp = TemporaryFolder()
    private val f by lazy { Stage1AFixture(tmp.root) }
    @After fun close() { runCatching { f.close() } }
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)

    /** A store that counts its saves, to show that one choice is one save. */
    private class CountingStore(private val inner: InMemoryPreferencesStore = InMemoryPreferencesStore()) : androidx.datastore.core.DataStore<Preferences> {
        var saves = 0
        override val data = inner.data
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = inner.updateData(transform).also { saves++ }
    }

    /** N20-A4. */
    @Test fun chooseBookPeriod_writesCadenceStartMonthAndYearInOneSave_withTheInjectedDay() = runBlocking {
        // Choosing 9 months on 27 Nov 2026 with no Start month (January shown) stores 2027, rule (C)'s year.
        f.day = d(2026, 11, 27)
        val keysAtStart = f.settings.keyCount()
        f.centre.setCadence(Cadence.NINE_MONTHS)
        var s = f.settings.current()
        assertEquals("NINE_MONTHS", s.ebCadence); assertNull(s.ebStartMonth)
        assertEquals("9 months on 27 Nov 2026, January: 2027", 2027, s.ebNineMonthAnchorYear)
        assertEquals("the cadence and the year are two new keys", keysAtStart + 2, f.settings.keyCount())
        // Changing the Start month to September on 3 Jan 2027 stores 2026.
        f.day = d(2027, 1, 3)
        f.centre.setStartMonth(9)
        s = f.settings.current()
        assertEquals(9, s.ebStartMonth)
        assertEquals("September on 3 Jan 2027: 2026", 2026, s.ebNineMonthAnchorYear)
        assertEquals("the first period: 1 Sep 2026 to 31 May 2027", BookPeriod(d(2026, 9, 1), d(2027, 6, 1)),
            ExperienceBook.current(f.day, Cadence.of(s.ebCadence), s.ebStartMonth, s.ebNineMonthAnchorYear))
        // Choosing 3 months removes the key.
        val keysOnNine = f.settings.keyCount()
        f.centre.setCadence(Cadence.THREE_MONTHS)
        s = f.settings.current()
        assertEquals("THREE_MONTHS", s.ebCadence); assertEquals("the Start month stays", 9, s.ebStartMonth)
        assertNull("leaving 9 months removes the year", s.ebNineMonthAnchorYear)
        assertEquals("keyCount drops by one", keysOnNine - 1, f.settings.keyCount())
        // A Start month change on 3 months writes no year.
        f.centre.setStartMonth(10); f.centre.setStartMonth(9)
        assertNull(f.settings.current().ebNineMonthAnchorYear)
        // Choosing 9 months again on 3 Jan 2027 stores 2026, the (C) year for the kept Start month September.
        f.centre.setCadence(Cadence.NINE_MONTHS)
        assertEquals("9 months again on 3 Jan 2027, September: 2026", 2026, f.settings.current().ebNineMonthAnchorYear)
        // Tapping 9 months or the Start month already shown changes nothing, even on a later day.
        f.day = d(2027, 11, 20)
        f.centre.setCadence(Cadence.NINE_MONTHS); f.centre.setStartMonth(9)
        assertEquals("nothing changed, so nothing is written", 2026, f.settings.current().ebNineMonthAnchorYear)

        // One save each: the period choice, the Start month and the year go together.
        val store = CountingStore()
        val settings = SettingsRepository(ApplicationProvider.getApplicationContext(), store)
        var day = d(2026, 11, 27)
        val centre = LioCentreRepository(f.db, settings, today = { day })
        centre.setCadence(Cadence.NINE_MONTHS)
        assertEquals("choosing 9 months is one save", 1, store.saves)
        val one = store.data.first()
        assertEquals("NINE_MONTHS", one[stringPreferencesKey("eb_cadence")])
        assertEquals("in that same save, the year", 2027, one[androidx.datastore.preferences.core.intPreferencesKey("eb_nine_month_anchor_year")])
        day = d(2027, 1, 3)
        centre.setStartMonth(9)
        assertEquals("changing the Start month is one save", 2, store.saves)
        val two = store.data.first()
        assertEquals(9, two[androidx.datastore.preferences.core.intPreferencesKey("eb_rolling_start_month")])
        assertEquals(2026, two[androidx.datastore.preferences.core.intPreferencesKey("eb_nine_month_anchor_year")])
        centre.setCadence(Cadence.YEARLY)
        assertEquals("leaving 9 months is one save", 3, store.saves)
        assertNull(store.data.first()[androidx.datastore.preferences.core.intPreferencesKey("eb_nine_month_anchor_year")])
    }

    /** N20-A5: 9 months stored without a year (as 121 left it); opening Lio writes no year, and the book uses 2026. */
    @Test fun openingLioWithNineMonthsAndNoYear_writesNothing() {
        val app = ApplicationProvider.getApplicationContext<RiyoApplication>()
        val store = InMemoryPreferencesStore()
        runBlocking { store.edit { it[stringPreferencesKey("eb_cadence")] = "NINE_MONTHS" } }
        val c = AppContainer(app, StorageOpen(app.container.database, null), store)
        val watcher = CoroutineScope(Dispatchers.Default)
        try {
            fun names() = runBlocking { store.data.first() }.asMap().keys.map { it.name }.toSet()
            val keysBefore = runBlocking { c.settings.keyCount() }
            val namesBefore = names()
            assertNull("no year to start with", runBlocking { c.settings.current() }.ebNineMonthAnchorYear)
            val vm = LioViewModel(c)
            watcher.launch { vm.centre.collect { } }
            // The screen's one write on opening is the fallback zone, captured once (EB-Q6e), as today.
            val until = System.currentTimeMillis() + 10_000
            while ((runBlocking { c.settings.current() }.ebFallbackTz == null || !vm.centre.value.loaded) && System.currentTimeMillis() < until) {
                shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(20)
            }
            assertTrue("the fallback zone was captured", runBlocking { c.settings.current() }.ebFallbackTz != null)
            assertTrue("the book loaded", vm.centre.value.loaded)
            shadowOf(Looper.getMainLooper()).idle()
            assertNull("no year is written", runBlocking { c.settings.current() }.ebNineMonthAnchorYear)
            assertTrue("the key stays absent", "eb_nine_month_anchor_year" !in names())
            assertEquals("keyCount changes only by the fallback zone capture", keysBefore + 1, runBlocking { c.settings.keyCount() })
            assertEquals("the one new key is the fallback zone", setOf("eb_fallback_tz"), names() - namesBefore)
            // The book shows the 2026-anchored period.
            val centre = vm.centre.value
            assertEquals(Cadence.NINE_MONTHS, centre.cadence); assertNull(centre.nineMonthAnchorYear)
            assertEquals("27 Nov 2026 on the 2026 line, January: 1 Oct 2026 to 30 Jun 2027", BookPeriod(d(2026, 10, 1), d(2027, 7, 1)),
                ExperienceBook.current(d(2026, 11, 27), centre.cadence, centre.startMonth, centre.nineMonthAnchorYear))
            val today = LocalDate.now()
            assertEquals("today, on the 2026 line", ExperienceBook.periodOf(today, Cadence.NINE_MONTHS, null, 2026),
                ExperienceBook.current(today, centre.cadence, centre.startMonth, centre.nineMonthAnchorYear))
        } finally {
            watcher.cancel()
            runCatching { c.appScope.cancel() }
        }
    }
}
