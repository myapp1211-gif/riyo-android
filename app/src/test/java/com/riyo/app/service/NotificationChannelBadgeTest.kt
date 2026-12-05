package com.riyo.app.service

import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.data.local.ReminderEntity
import com.riyo.app.domain.engine.BlindPeriod
import com.riyo.app.domain.engine.GlanceSummary
import com.riyo.app.domain.people.LifeMoment
import com.riyo.app.domain.people.MomentKind
import com.riyo.app.domain.profile.BirthdayReminders
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.TimeZone

/**
 * Contract V4, Engineering MUST: "Turn off all launcher badges and remove setNumber"; Final Invariant 9: no badges, no
 * counts on the launcher. Every Riyo notification channel is created here through its real production path and must
 * have badges off; the set of channels and creation sites is pinned so a new channel cannot arrive untested.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NotificationChannelBadgeTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val nm get() = context.getSystemService(NotificationManager::class.java)
    private val app get() = context as RiyoApplication
    private val originalZone: TimeZone = TimeZone.getDefault()
    /** Process-wide settings touched by a test, put back in @After (the settings DataStore outlives each test). */
    private val cleanup = mutableListOf<suspend () -> Unit>()

    /** Every channel Riyo creates (Contract v4 ids, badges off). */
    private val expected = setOf(
        Digest.CHANNEL, ReminderAlerts.CHANNEL, MomentAlerts.CHANNEL, TrustNotice.CHANNEL,
        RelayPoster.CHANNEL_ALERT, RelayPoster.CHANNEL_BUNDLE, RelayPoster.CHANNEL_DASHBOARD,
        // Contract v2.3 #51 (a): the Sunday Reset's own silent channel.
        SundayResetAlerts.CHANNEL,
        // Contract v2.3 #51 (b): sealed letters' opening-day channel.
        SealedLetterAlerts.CHANNEL,
    )

    @Before fun setUp() {
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    }

    @After fun tearDown() {
        runBlocking { cleanup.forEach { runCatching { it() } } }
        TimeZone.setDefault(originalZone)
        runCatching { nm.cancelAll() }
        runCatching { app.container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
    }

    private fun channels(): List<NotificationChannel> = nm.notificationChannels

    private fun assertNoBadges() {
        val all = channels()
        assertTrue("at least one channel was created", all.isNotEmpty())
        all.forEach { assertFalse("${it.id} must not show a launcher badge", it.canShowBadge()) }
    }

    private fun assertCreatedWithoutBadge(id: String) {
        val ch = nm.getNotificationChannel(id)
        assertNotNull("$id created by its production path", ch)
        assertFalse("$id must not show a launcher badge", ch!!.canShowBadge())
        assertNoBadges()
    }

    private val summary = GlanceSummary(needYou = 1, waiting = 0, dueToday = 0, held = 0, live = 0)
    private val blind = BlindPeriod(id = 1, start = System.currentTimeMillis() - 3_600_000L, end = null, reason = "test")

    // ---------------------------------------------------------------- each creation site, on its own

    @Test fun relayPoster_ensureChannels_alertBundleDashboard_badgesOff() {
        RelayPoster(context, app.container.repository, app.container.appScope).ensureChannels()
        listOf(RelayPoster.CHANNEL_ALERT, RelayPoster.CHANNEL_BUNDLE, RelayPoster.CHANNEL_DASHBOARD).forEach(::assertCreatedWithoutBadge)
    }

    @Test fun digest_calmSummary_badgeOff() {
        Digest.post(context, summary)
        assertCreatedWithoutBadge(Digest.CHANNEL)
    }

    @Test fun focusNudge_reminderChannel_badgeOff() {
        FocusNudge.post(context)
        assertCreatedWithoutBadge(ReminderAlerts.CHANNEL)
    }

    @Test fun reminderAlerts_fire_reminderChannel_badgeOff() = runBlocking {
        val now = System.currentTimeMillis()
        // The reminder belongs to a real stored notification: the app-start retention (running on appScope while this test
        // runs) deletes reminders whose notification does not exist, which made this test depend on that timing.
        val item = app.container.repository.ingest(
            com.riyo.app.domain.model.RawNotification("badge-rem", "com.synthetic.shop", "Synthetic Shop", "Order update", "Synthetic text", postedAt = now - 120_000L))
        assertNotNull("the reminder's notification is stored", item)
        val id = app.container.database.reminders().insert(
            ReminderEntity(notificationId = item!!.id, threadKey = null, remindAt = now - 60_000L, createdAt = now - 120_000L, kind = "REMIND"))
        app.container.settings.clearNoticed("rem:$id")       // the settings store outlives each test: start without an old mark
        cleanup += { app.container.settings.clearNoticed("rem:$id") }
        ReminderAlerts.fire(context)
        assertCreatedWithoutBadge(ReminderAlerts.CHANNEL)
    }

    @Test fun momentAlerts_fire_momentChannel_badgeOff() = runBlocking {
        // A zone where it is about noon, so "today, between 9:00 and 21:00" holds whatever the machine's clock says.
        val now = System.currentTimeMillis()
        var offset = 12 - Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC).hour
        if (offset > 14) offset -= 24
        if (offset < -12) offset += 24
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneOffset.ofHours(offset)))
        val today = LocalDate.now(ZoneId.systemDefault())
        val c = app.container
        c.settings.setMomentAlerts(true)
        cleanup += { c.settings.setMomentAlerts(false) }
        val mid = c.people.addMoment(LifeMoment(kind = MomentKind.ANNIVERSARY, title = "Synthetic day", month = today.monthValue, day = today.dayOfMonth, remind = true))
        cleanup += { c.settings.clearNoticed("malert:$mid:") }
        MomentAlerts.fire(context)
        assertCreatedWithoutBadge(MomentAlerts.CHANNEL)
    }

    @Test fun birthdayAlerts_fire_momentChannel_badgeOff() = runBlocking {
        val zone = ZoneId.systemDefault()
        val d = LocalDate.now(zone).plusDays(100)
        val birth = LocalDate.of(1985, d.monthValue, d.dayOfMonth.coerceAtMost(28))
        assertTrue(app.container.profile.save("Synthetic", birth))
        val eve = BirthdayReminders.next(birth, System.currentTimeMillis(), zone, emptySet())!!
        cleanup += { app.container.settings.clearNoticed(eve.key) }
        BirthdayAlerts.fire(context, eve.at + 60_000L)
        assertCreatedWithoutBadge(MomentAlerts.CHANNEL)
    }

    @Test fun sundayReset_badgeOff_silent() {
        SundayResetAlerts.post(context)
        assertCreatedWithoutBadge(SundayResetAlerts.CHANNEL)
        assertEquals("silent (#51 a)", NotificationManager.IMPORTANCE_LOW, nm.getNotificationChannel(SundayResetAlerts.CHANNEL)!!.importance)
    }

    @Test fun sealedLetters_badgeOff() {
        SealedLetterAlerts.post(context)
        assertCreatedWithoutBadge(SealedLetterAlerts.CHANNEL)
    }

    @Test fun trustNotice_badgeOff() {
        TrustNotice.post(context, blind)
        assertCreatedWithoutBadge(TrustNotice.CHANNEL)
    }

    // ---------------------------------------------------------------- retired channels (badges on, pre-v4) are removed

    @Test fun retiredChannels_areDeleted() {
        val retired = listOf("riyo_calm_summary", "riyo_reminders", "riyo_moments") + RelayPoster.RETIRED
        retired.forEach { nm.createNotificationChannel(NotificationChannel(it, it, NotificationManager.IMPORTANCE_DEFAULT)) }
        RiyoChannels.retireOld(context)
        retired.forEach { assertNull("$it removed at start", nm.getNotificationChannel(it)) }
        // The relay path removes its own retired ones too.
        RelayPoster.RETIRED.forEach { nm.createNotificationChannel(NotificationChannel(it, it, NotificationManager.IMPORTANCE_DEFAULT)) }
        RelayPoster(context, app.container.repository, app.container.appScope).ensureChannels()
        RelayPoster.RETIRED.forEach { assertNull("$it removed by ensureChannels", nm.getNotificationChannel(it)) }
        assertNoBadges()
    }

    // ---------------------------------------------------------------- everything together: the exact set, all badge-off

    @Test fun allChannels_exactSet_noneShowsABadge() = runBlocking {
        RiyoChannels.retireOld(context)
        RelayPoster(context, app.container.repository, app.container.appScope).ensureChannels()
        Digest.post(context, summary)
        FocusNudge.post(context)
        TrustNotice.post(context, blind)
        SundayResetAlerts.post(context)
        SealedLetterAlerts.post(context)
        val zone = ZoneId.systemDefault()
        val d = LocalDate.now(zone).plusDays(200)
        val birth = LocalDate.of(1984, d.monthValue, d.dayOfMonth.coerceAtMost(28))
        assertTrue(app.container.profile.save("Synthetic", birth))
        val eve = BirthdayReminders.next(birth, System.currentTimeMillis(), zone, emptySet())!!
        cleanup += { app.container.settings.clearNoticed(eve.key) }
        BirthdayAlerts.fire(context, eve.at + 60_000L)
        assertEquals(expected, channels().map { it.id }.toSet())
        assertNoBadges()
        // Nothing posted carries a launcher count.
        nm.activeNotifications.forEach { assertEquals("${it.notification.channelId}: no setNumber", 0, it.notification.number) }
    }

    // ---------------------------------------------------------------- source guards

    private fun mainSources(): List<File> {
        val root = listOf(File("src/main/java"), File("app/src/main/java")).firstOrNull { it.isDirectory }
        assertNotNull("main sources found from ${File(".").absolutePath}", root)
        val files = root!!.walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "java") }.toList()
        assertTrue("scanned real sources (${files.size})", files.size > 50)
        return files
    }

    @Test fun noSourceCallsSetNumber() {
        val hits = mainSources().flatMap { f ->
            f.readLines().mapIndexedNotNull { i, line -> if (Regex("""\.setNumber\s*\(""").containsMatchIn(line)) "${f.path}:${i + 1}" else null }
        }
        assertTrue("setNumber is forbidden (Contract V4 invariant 9): $hits", hits.isEmpty())
    }

    /** Every place that constructs a channel is one this class exercises; a new one fails here until it is covered above. */
    @Test fun channelCreationSites_arePinned() {
        val sites = mainSources().associate { f -> f.name to Regex("""\bNotificationChannel(Compat\.Builder)?\s*\(""").findAll(f.readText()).count() }
            .filterValues { it > 0 }
        assertEquals(
            mapOf("RelayPoster.kt" to 3, "Outside.kt" to 4, "BirthdayAlerts.kt" to 1, "TrustNotice.kt" to 1, "SundayResetAlerts.kt" to 1, "SealedLetterAlerts.kt" to 1),
            sites,
        )
        // And every one of them turns badges off explicitly.
        val badgeOff = mainSources().sumOf { Regex("""setShowBadge\(\s*false\s*\)""").findAll(it.readText()).count() }
        val badgeOn = mainSources().sumOf { Regex("""setShowBadge\(\s*true\s*\)""").findAll(it.readText()).count() }
        assertEquals("one setShowBadge(false) per creation site", sites.values.sum(), badgeOff)
        assertEquals("no channel turns badges on", 0, badgeOn)
    }
}
