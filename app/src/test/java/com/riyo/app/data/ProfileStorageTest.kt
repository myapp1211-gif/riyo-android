package com.riyo.app.data

import android.app.NotificationManager
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.RiyoApplication
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.repository.ProfileRepository
import com.riyo.app.domain.profile.BirthdayReminders
import com.riyo.app.service.BirthdayAlerts
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

/** Contract v1.9: the profile lives in the encrypted database, migrates additively, and drives the birthday reminders. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProfileStorageTest {
    @get:Rule val tmp = org.junit.rules.TemporaryFolder()
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Test fun migration20to21_addsAnEmptyProfileTable_andKeepsEverything() {
        val name = "profile-migration"
        helper.createDatabase(name, 20).use {
            it.execSQL("INSERT INTO people (id, name, relationship, label, important, note, contactKey, senderLabel, source, confidence, privacy, createdAt, updatedAt) " +
                "VALUES (1, 'Amma', 'FAMILY', NULL, 1, NULL, NULL, NULL, 'USER', 'HIGH', 'NORMAL', 1, 1)")
        }
        helper.runMigrationsAndValidate(name, 21, true, RiyoDatabase.MIGRATION_20_21).use { db ->
            db.query("SELECT name FROM people WHERE id = 1").use { c -> assertTrue(c.moveToFirst()); assertEquals("Amma", c.getString(0)) }
            db.query("SELECT COUNT(*) FROM user_profile").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
        }
    }

    @Test fun saveOnlyAValidProfile_oneRow_editable() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, RiyoDatabase::class.java).allowMainThreadQueries().build()
        val repo = ProfileRepository(db)
        assertNull(repo.observe().first())
        assertFalse("a date in the future: nothing stored", repo.save("Riyaz", LocalDate.now().plusDays(1)))
        assertNull(db.profile().get())
        assertTrue(repo.save(" Riyaz ", LocalDate.of(1990, 3, 12)))
        assertEquals("Riyaz", repo.current()!!.name)
        assertTrue(repo.save("Riyaz K", LocalDate.of(1990, 3, 12)))
        assertEquals("Riyaz K", repo.observe().first()!!.name)
        db.close()
    }

    @Test fun everythingIsOptional_nameOnly_dobOnly_andNothingClearsIt() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, RiyoDatabase::class.java).allowMainThreadQueries().build()
        val repo = ProfileRepository(db)
        assertTrue("name only", repo.save("Riyaz", null))
        assertEquals("Riyaz", repo.current()!!.name); assertNull(repo.current()!!.birth)
        assertTrue("date only", repo.save("", LocalDate.of(1990, 3, 12)))
        assertEquals("", repo.current()!!.name); assertEquals(LocalDate.of(1990, 3, 12), repo.current()!!.birth)
        assertTrue("neither: nothing is kept", repo.save("  ", null))
        assertNull(repo.current()); assertNull(db.profile().get())
        // The first-run flow stores nothing at all: no profile row is needed to use Riyo.
        assertNull(repo.observe().first())
        db.close()
    }

    @Test fun noMinimumAge_aRecentButPastDateIsAccepted_aFutureOneIsNot() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, RiyoDatabase::class.java).allowMainThreadQueries().build()
        val repo = ProfileRepository(db)
        assertTrue("D-3: the old under-13 refusal is gone", repo.save("A", LocalDate.now().minusYears(5)))
        assertFalse(repo.save("A", LocalDate.now()))
        db.close()
    }

    @Test fun startupBlanksAnOldEmail_once_andLeavesTheRestAlone() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, RiyoDatabase::class.java).allowMainThreadQueries().build()
        db.profile().put(com.riyo.app.data.local.UserProfileEntity(name = "Riyaz", birthYear = 1990, birthMonth = 3, birthDay = 12,
            email = "riyaz@example.com", createdAt = 5, updatedAt = 6))
        val settings = com.riyo.app.data.prefs.SettingsRepository(context, androidx.datastore.preferences.core.PreferenceDataStoreFactory.create { java.io.File(tmp.root, "p.preferences_pb") })
        val retention = com.riyo.app.data.repository.Retention(db, settings, com.riyo.app.data.repository.NotificationRepository(db, settings = { settings.current() }))
        retention.run()
        val after = db.profile().get()!!
        assertEquals("", after.email)
        assertEquals("name kept", "Riyaz", after.name)
        assertEquals("date kept", LocalDate.of(1990, 3, 12), ProfileRepository(db).current()!!.birth)
        assertEquals("not rewritten otherwise", 6L, after.updatedAt)
        retention.run()                                    // idempotent: a second start changes nothing
        assertEquals(after, db.profile().get())
        assertEquals("no email can be written any more", 0, db.profile().blankEmail())
        db.close()
    }

    @Test fun birthdayAlerts_withoutADateOfBirth_doNothingAndDoNotCrash() = runBlocking {
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val c = (context as RiyoApplication).container
        assertTrue(c.profile.save("Riyaz", null))
        BirthdayAlerts.schedule(context)
        BirthdayAlerts.fire(context, System.currentTimeMillis())
        val nm = context.getSystemService(NotificationManager::class.java)
        assertEquals(0, nm.activeNotifications.count { it.notification.channelId == com.riyo.app.service.MomentAlerts.CHANNEL })
        assertEquals("Happy birthday.", BirthdayReminders.words(BirthdayReminders.Kind.DAY, " ").title)
        c.profile.save("", null)
        BirthdayAlerts.schedule(context); BirthdayAlerts.fire(context, System.currentTimeMillis())
    }

    @Test fun birthdayReminder_postsOnce_privateOnTheLockScreen() = runBlocking {
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val c = (context as RiyoApplication).container
        // A birthday whose night-before reminder was due a minute ago.
        val zone = ZoneId.systemDefault()
        val tomorrow = LocalDate.now(zone).plusDays(1)
        val birth = LocalDate.of(1990, tomorrow.monthValue, tomorrow.dayOfMonth.coerceAtMost(28))
        assertTrue(c.profile.save("Riyaz", birth))
        val eve = BirthdayReminders.next(birth, System.currentTimeMillis() - 3 * 86_400_000L, zone, emptySet())!!
        assertEquals(BirthdayReminders.Kind.EVE, eve.kind)
        val nm = context.getSystemService(NotificationManager::class.java)
        BirthdayAlerts.fire(context, eve.at + 60_000L)
        val posted = nm.activeNotifications.filter { it.notification.channelId == com.riyo.app.service.MomentAlerts.CHANNEL }
        assertEquals(1, posted.size)
        val n = posted.single().notification
        assertEquals("Your birthday is tomorrow.", n.extras.getCharSequence(android.app.Notification.EXTRA_TITLE).toString())
        val pub = n.publicVersion!!.extras.getCharSequence(android.app.Notification.EXTRA_TITLE).toString()
        assertEquals("A day to remember tomorrow", pub)
        assertFalse("lock screen has no name", pub.contains("Riyaz"))
        nm.cancelAll()
        BirthdayAlerts.fire(context, eve.at + 120_000L)
        assertEquals("never twice", 0, nm.activeNotifications.count { it.notification.channelId == com.riyo.app.service.MomentAlerts.CHANNEL })
        // On the day at 09:00: the greeting with the name, still nameless on the lock screen.
        val day = BirthdayReminders.next(birth, eve.at + 1, zone, setOf(eve.key))!!
        BirthdayAlerts.fire(context, day.at + 60_000L)
        val greet = nm.activeNotifications.single { it.notification.channelId == com.riyo.app.service.MomentAlerts.CHANNEL }.notification
        assertEquals("Happy birthday, Riyaz.", greet.extras.getCharSequence(android.app.Notification.EXTRA_TITLE).toString())
        assertEquals("A day to remember", greet.publicVersion!!.extras.getCharSequence(android.app.Notification.EXTRA_TITLE).toString())
    }
}
