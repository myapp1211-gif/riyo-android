package com.riyo.app.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.data.repository.AllowedLookup
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.domain.engine.AllowedPerson
import com.riyo.app.domain.engine.ContactsOnlyConfig
import com.riyo.app.domain.engine.NotificationProcessor
import com.riyo.app.domain.engine.RelayKind
import com.riyo.app.domain.engine.RelayPolicy
import com.riyo.app.domain.engine.RuleBasedEventExtractor
import com.riyo.app.domain.model.RawNotification
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId

/** A19 through the real repository and Room: who is allowed is decided in memory; a held message is stored, never deleted. C-2, C-13, C-14, C-28. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ContactsOnlyRelayTest {
    private lateinit var db: RiyoDatabase
    private lateinit var repo: NotificationRepository
    private val wa = "com.whatsapp"
    private val now = System.currentTimeMillis()
    private var config = ContactsOnlyConfig(enabled = true)
    private val people = listOf(AllowedPerson("ka", "Test Person A"))
    private var allowedNames = setOf("test person a")
    private var lookupThrows = false
    private val freshCalls = mutableListOf<List<AllowedPerson>>()
    private val lookup = object : AllowedLookup {
        override fun isAllowed(sender: String?): Boolean { if (lookupThrows) error("boom"); return sender?.trim()?.lowercase() in allowedNames }
        override fun ensureFresh(people: List<AllowedPerson>, includeStarred: Boolean) { freshCalls += people }
    }

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java).allowMainThreadQueries().build()
        repo = NotificationRepository(db, settings = { RiyoSettings(processingEnabled = true, relayOnSince = 0L, contactsOnly = config, allowedContacts = people) },
            processor = NotificationProcessor(extractor = RuleBasedEventExtractor(ZoneId.of("Asia/Kolkata"))), allowed = lookup)
    }
    @After fun tearDown() = db.close()

    private suspend fun msg(key: String, who: String, group: String? = null, ago: Long = 30_000L) = repo.ingest(
        RawNotification(key, wa, "WhatsApp", group ?: who, "Are we still on for dinner?", sender = who, isGroupConversation = group != null, androidCategory = "msg",
            postedAt = now - ago, messageAt = now - ago))!!.id

    private suspend fun decide(id: Long, cat: String? = "msg") = repo.relayDecision(id, cat, false, true, now = now)!!.second

    @Test fun allowedAlerts_everyoneElseIsHeld_andStillInHistory() = runBlocking {
        val a = msg("k1", "Test Person A"); val b = msg("k2", "Test Person B")
        assertEquals(RelayKind.ALERT, decide(a).kind)
        assertEquals(RelayPolicy.CLAUSE_CONTACTS_ALLOWED, decide(a).clause)
        val held = decide(b)
        assertEquals(RelayKind.BUNDLE, held.kind); assertEquals(RelayPolicy.CONTACTS_ONLY_HELD, held.reason)
        assertNotNull("nothing is deleted: History still has it", repo.get(b))
    }

    @Test fun theListIsRefreshedLazily_throughTheResolver_notQueriedHere() = runBlocking {
        decide(msg("k1", "Test Person A"))
        assertTrue(freshCalls.isNotEmpty()); assertEquals(people, freshCalls.last())
    }

    @Test fun c13_unresolved_holdsEvenTheAllowedPerson() = runBlocking {
        allowedNames = emptySet()
        assertEquals(RelayKind.BUNDLE, decide(msg("k1", "Test Person A")).kind)
    }

    @Test fun c14_aLookupThatThrows_holds_andDoesNotCrashTheRelay() = runBlocking {
        lookupThrows = true
        assertEquals(RelayKind.BUNDLE, decide(msg("k1", "Test Person A")).kind)
    }

    @Test fun groupWithOnlyTheGroupTitle_isHeld_evenIfTheTitleIsAContactName() = runBlocking {
        val g = msg("k1", "Test Person A", group = "Test Person A")
        assertEquals(RelayKind.BUNDLE, decide(g).kind)
    }

    @Test fun modeOffOrExpired_behavesAsBefore() = runBlocking {
        val id = msg("k1", "Test Person A")
        config = ContactsOnlyConfig(enabled = false)
        assertNotEquals(RelayPolicy.CONTACTS_ONLY_HELD, decide(id).reason)
        config = ContactsOnlyConfig(enabled = true, untilAt = now - 1)
        assertNotEquals("expired", RelayPolicy.CONTACTS_ONLY_HELD, decide(id).reason)
    }

    @Test fun reminderAndCalendar_stayOnThePhone() = runBlocking {
        val id = msg("k1", "Test Person B")
        assertEquals(RelayKind.KEEP_ON_PHONE, decide(id, cat = "reminder").kind)
        assertEquals(RelayKind.KEEP_ON_PHONE, decide(id, cat = "event").kind)
    }
}
