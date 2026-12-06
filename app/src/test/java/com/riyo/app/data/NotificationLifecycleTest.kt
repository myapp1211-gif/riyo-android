package com.riyo.app.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.data.repository.toDomain
import com.riyo.app.domain.engine.AttentionLifecycle
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.GlanceSummary
import com.riyo.app.domain.engine.History
import com.riyo.app.domain.engine.HistoryFilter
import com.riyo.app.domain.engine.NotificationProcessor
import com.riyo.app.domain.engine.Reminders
import com.riyo.app.domain.engine.RelayKind
import com.riyo.app.domain.engine.RuleBasedEventExtractor
import com.riyo.app.domain.engine.SourceRemoval
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.ShadeReaction
import com.riyo.app.ui.components.stateLabel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.ZoneId

/**
 * RECEIVED ≠ STILL NEEDS ATTENTION. An ordinary item leaves Attention once its original notification
 * leaves the phone's shade (CLEARED, inferred, never "read"); actionable, safety and code items keep
 * their own lifecycle. Real repository, real Room, synthetic messages only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NotificationLifecycleTest {
    @get:Rule val tmp = TemporaryFolder()
    private val zone = ZoneId.of("Asia/Kolkata")
    private val dbFile by lazy { File(tmp.root, "riyo-lifecycle.db") }
    private lateinit var db: RiyoDatabase
    private lateinit var repo: NotificationRepository
    private val wa = "com.whatsapp"
    private val chatKey = "0|com.whatsapp|1|mom@s.whatsapp.net|10123"
    private val t0 = System.currentTimeMillis() - 20 * 60_000L

    // NotificationListenerService.REASON_* by value.
    private val CLICK = 1; private val CANCEL = 2; private val CANCEL_ALL = 3; private val APP_CANCEL = 8
    private val SNOOZED = 18; private val TIMEOUT = 19

    private fun open() = Room.databaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java, dbFile.path)
        .allowMainThreadQueries().build()
    private var tidyOn = false
    private var riyoOnly = emptySet<String>()
    private val tidied = mutableListOf<String>()
    private fun repoOn(d: RiyoDatabase) = NotificationRepository(d, settings = { RiyoSettings(processingEnabled = true, autoClearNoise = tidyOn, relayOnSince = if (riyoOnly.isEmpty()) null else 0L) },
        processor = NotificationProcessor(extractor = RuleBasedEventExtractor(zone)), shade = { tidied += it })

    @Before fun setUp() { db = open(); repo = repoOn(db) }
    @After fun tearDown() = db.close()

    private fun mom(text: String, minute: Long, key: String = chatKey) =
        RawNotification(key, wa, "WhatsApp", "Mom", text, sender = "Mom", androidCategory = "msg",
            postedAt = t0 + minute * 60_000L, messageAt = t0 + minute * 60_000L)

    private suspend fun ingest(raw: RawNotification) = repo.ingest(raw)!!.id
    private suspend fun all(): List<RiyoNotification> = db.notifications().getSince(0).map { it.toDomain() }
    private suspend fun get(id: Long) = db.notifications().getById(id)!!.toDomain()
    private fun now() = System.currentTimeMillis()
    private suspend fun homeLeads(): List<RiyoNotification> = AttentionPlanner.planWithGuard(all(), now(), zone).buckets.values.flatten()
    private suspend fun removed(key: String, reason: Int) { SourceRemoval.observe(reason)?.let { repo.recordSourceRemoved(key, it) } }

    /** Three messages in one chat: Android updates one notification (same key) as they arrive. */
    private suspend fun momSaysThree(): List<Long> = listOf(
        ingest(mom("Hi, are you free? Call me when you can, it's urgent", 0)),
        ingest(mom("Where are you? Please call me urgently", 2)),
        ingest(mom("Call me now, it's urgent", 4)),
    )

    @Test fun t01_postedMessageBecomesAttention() = runBlocking {
        val id = ingest(mom("Call me now, it's urgent", 0))
        val n = get(id)
        assertTrue("an urgent message from Mom needs attention", n.needsAttention)
        assertEquals(AttentionState.OPEN, AttentionLifecycle.effectiveState(n, now()))
        assertEquals(listOf(id), homeLeads().map { it.id })
    }

    @Test fun t02_t03_updatesAndMessagesInOneChatAreOneAttentionItem() = runBlocking {
        val ids = momSaysThree()
        assertEquals("each message is kept for History", 3, ids.distinct().size)
        assertEquals("but Home shows the chat once", 1, homeLeads().size)
        // An update that repeats the same message (same key, same message) is not a new row.
        assertEquals(ids.last(), ingest(mom("Call me now, it's urgent", 4)))
        assertEquals(3, all().size)
    }

    /** Contract v4 Decision 2: the app clearing its own notification never changes the state; it is noted ("Removed by App").
     *  Since OWNER-P0-ANSWERS-1012 an app clear leaves the Home flow like a tap, but these messages are asks (an obligation), so
     *  they stay on Home. */
    @Test fun t04_t05_t06_sourceClearedByTheAppChangesNothing() = runBlocking {
        val ids = momSaysThree()
        removed(chatKey, APP_CANCEL)                                           // WhatsApp cleared it once the chat was opened
        val rows = all()
        rows.forEach { n ->
            assertEquals("the stored state is untouched", AttentionState.OPEN, n.state)
            assertNotEquals("never handled by a clear", AttentionState.HANDLED, AttentionLifecycle.effectiveState(n, now()))
            assertNotEquals(AttentionLifecycle.Basis.CONFIRMED, AttentionLifecycle.basis(n, now()))
            assertEquals(ShadeReaction.CLEARED_BY_APP, n.reaction)
        }
        assertEquals("still on Home", 1, homeLeads().size)
        assertTrue("not listed with handled things", History.select(rows, HistoryFilter.HANDLED, "", now()).isEmpty())
        // The latest message is the live one (the earlier ones were superseded when it escalated, Decision 4).
        val label = stateLabel(rows.maxBy { it.postedAt }, now())!!
        assertEquals("Removed by App", label)
        listOf("read", "seen", "handled").forEach { assertFalse("never claims ", label.contains(it, ignoreCase = true)) }
    }

    @Test fun t07_repostAfterClearingDoesNotComeBack() = runBlocking {
        // Not an ask (an ask is an obligation and stays on Home after a tap, Contract v4 Decision 2).
        val ids = listOf(ingest(mom("Urgent: the car broke down", 0)), ingest(mom("Urgent: at the garage now", 2)), ingest(mom("Urgent: still at the garage", 4)))
        removed(chatKey, CLICK)
        // Long after, WhatsApp re-posts the same last message (a resync): same item, still cleared.
        val back = db.notifications().getById(ids.last())!!
        db.notifications().update(back.copy(reactedAt = now() - 60_000L))
        assertEquals(ids.last(), ingest(mom("Urgent: still at the garage", 4)))
        assertEquals(3, all().size)
        assertTrue(homeLeads().isEmpty())
        // A genuinely new message is new activity and is shown again.
        val fresh = ingest(mom("Urgent: still at the garage", 15))
        assertFalse(fresh in ids)
        assertEquals("tapped: still OPEN, only out of the Home flow", AttentionState.OPEN, get(ids.first()).state)
        assertEquals(listOf(fresh), homeLeads().map { it.id })
    }

    @Test fun t07b_appThatTakesDownAndRepostsAtOnceStaysOpen() = runBlocking {
        val id = ingest(mom("Call me now, it's urgent", 0))
        removed(chatKey, APP_CANCEL)
        assertEquals(id, ingest(mom("Call me now, it's urgent", 0)))       // re-alert within seconds
        assertEquals(AttentionState.OPEN, AttentionLifecycle.effectiveState(get(id), now()))
        assertEquals(listOf(id), homeLeads().map { it.id })
    }

    @Test fun t08_appOpenedButNotificationStillThereIsNotRead() = runBlocking {
        val id = ingest(mom("Call me now, it's urgent", 0))
        // Nothing left the shade (opening WhatsApp from the launcher doesn't tell Riyo anything by itself).
        val n = get(id)
        assertEquals(ShadeReaction.NONE, n.reaction)
        assertEquals(AttentionState.OPEN, AttentionLifecycle.effectiveState(n, now()))
        assertNotEquals(AttentionState.HANDLED, n.state)
        assertEquals(AttentionLifecycle.Basis.NONE, AttentionLifecycle.basis(n, now()))
        assertEquals(listOf(id), homeLeads().map { it.id })
    }

    @Test fun reasonsThatSayNothingAboutTheUserChangeNothing() = runBlocking {
        val id = ingest(mom("Call me now, it's urgent", 0))
        removed(chatKey, SNOOZED)                                              // Riyo's own hold comes back
        removed(chatKey, TIMEOUT)
        assertEquals(ShadeReaction.NONE, get(id).reaction)
        assertEquals(listOf(id), homeLeads().map { it.id })
        assertNull(SourceRemoval.observe(SNOOZED)); assertNull(SourceRemoval.observe(TIMEOUT))
        assertEquals(ShadeReaction.CLEARED_IN_BULK, SourceRemoval.observe(CANCEL_ALL))
        assertEquals(ShadeReaction.DISMISSED, SourceRemoval.observe(CANCEL))
    }

    @Test fun onlyATapOrSwipeTeaches() = runBlocking {
        ingest(mom("Call me now, it's urgent", 0))
        removed(chatKey, APP_CANCEL)
        val after = db.behavior().getAll().single { it.packageName == wa && it.sender == "Mom" }
        assertEquals("cleared by the app: no learning signal", 0, after.opened + after.dismissed)
        ingest(mom("Call me again", 10, key = "other-key"))
        removed("other-key", CLICK)
        assertEquals(1, db.behavior().getAll().single { it.packageName == wa && it.sender == "Mom" }.opened)
        removed("other-key", CLICK)                                            // already out of the shade: counted once
        assertEquals(1, db.behavior().getAll().single { it.packageName == wa && it.sender == "Mom" }.opened)
    }

    /** Contract v4 Decision 2: a swipe never ends it. An open ask stays on Home; a plain message leaves the Home flow. */
    @Test fun t14_swipedStaysOpen_anAskStaysOnHome() = runBlocking {
        val id = ingest(mom("Call me now, it's urgent", 0))
        removed(chatKey, CANCEL)
        val n = get(id)
        assertEquals(AttentionState.OPEN, AttentionLifecycle.effectiveState(n, now()))
        assertEquals("an open ask is an obligation", listOf(id), homeLeads().map { it.id })
        assertNotNull("you can still ask to be reminded", Reminders.request(n, now() + 3_600_000L, now()))
        val plain = ingest(mom("Dinner was lovely", 1, key = "other"))
        removed("other", CANCEL)
        assertFalse("swiped: out of the Home flow", plain in homeLeads().map { it.id })
    }

    @Test fun t15_t16_clearedStaysClearedAfterRestartAndReload() = runBlocking {
        momSaysThree()
        removed(chatKey, APP_CANCEL)
        db.close()
        db = open(); repo = repoOn(db)                                         // the app process restarted
        assertTrue("the disposition survives a restart", all().all { it.reaction == ShadeReaction.CLEARED_BY_APP })
        assertTrue("and never became handled", all().none { AttentionLifecycle.effectiveState(it, now()) == AttentionState.HANDLED })
    }

    @Test fun completedEventStaysGoneAfterRestart() = runBlocking {
        val amazon = "in.amazon.mShop.android.shopping"
        fun parcel(key: String, title: String, text: String, minAgo: Long) =
            RawNotification(key, amazon, "Amazon", title, text, postedAt = System.currentTimeMillis() - minAgo * 60_000L)
        ingest(parcel("a1", "Out for delivery", "Your package with order #402-3334445 is out for delivery.", 90))
        assertEquals(1, com.riyo.app.domain.engine.LiveEvents.of(all(), now()).size)
        ingest(parcel("a2", "Delivered", "Your package with order #402-3334445 was delivered.", 5))
        db.close(); db = open(); repo = repoOn(db)                                   // restart
        assertTrue(com.riyo.app.domain.engine.LiveEvents.of(all(), now()).isEmpty())
        assertTrue(homeLeads().isEmpty())
        assertEquals("both updates kept in History", 2, History.select(all(), HistoryFilter.ALL, "", now()).size)
    }

    @Test fun tidyingTheShadeIsOffByDefaultAndNeverChangesTheEvent() = runBlocking {
        val shop = "com.synthetic.shop"
        fun parcel(key: String, title: String, text: String, minAgo: Long) =
            RawNotification(key, shop, "ShopKart", title, text, postedAt = System.currentTimeMillis() - minAgo * 60_000L)
        val out = ingest(parcel("p1", "Out for delivery", "Your package with order #OD5550005 is out for delivery.", 60))
        val done = ingest(parcel("p2", "Delivered", "Your package with order #OD5550005 was delivered.", 2))
        assertTrue("off by default: nothing leaves the shade", repo.tidyKeysFor(done, null).isEmpty())
        tidyOn = true
        assertEquals("finished: both updates may go", setOf("p1", "p2"), repo.tidyKeysFor(done, null).toSet())
        // Riyo tidies them: Android reports the removals, recorded as Riyo's.
        repo.recordSourceRemoved("p1", ShadeReaction.CLEARED_BY_RIYO); repo.recordSourceRemoved("p2", ShadeReaction.CLEARED_BY_RIYO)
        assertEquals(ShadeReaction.CLEARED_BY_RIYO, get(out).reaction)
        assertNotEquals("never read as you handling it", AttentionLifecycle.Basis.CONFIRMED, AttentionLifecycle.basis(get(out), now()))
        assertEquals("Contract v4 Decision 4: the delivery settled the event", com.riyo.app.domain.model.InstanceEnd.EVENT_SETTLED, get(out).instanceEnd)
        val t = com.riyo.app.domain.engine.EventThreads.link(all()).getValue(done)
        assertEquals("the event is what it was", com.riyo.app.domain.engine.EventStatus.COMPLETED, com.riyo.app.domain.engine.EventFreshness.status(t, now()))
        // Restart: still finished, still out of Happening now.
        db.close(); db = open(); repo = repoOn(db)
        assertTrue(com.riyo.app.domain.engine.LiveEvents.of(all(), now()).isEmpty())
        // ✓ Handled in Riyo (switch on): that notification may leave the shade; a code never does.
        val chat = ingest(mom("Call me now, it's urgent", 0))
        repo.markHandled(chat)
        assertTrue(chatKey in tidied)
        val code = ingest(RawNotification("otp1", "com.synthetic.bank", "Bank", "OTP", "482913 is your OTP. Valid for 10 mins.", postedAt = now() - 60_000L))
        repo.markHandled(code)
        assertTrue("codes always stay", "otp1" !in tidied)
    }

    /** Device session 9: the catch-up shares one load of stored rows. Every tidy decision must be the same as without it. */
    @Test fun tidyWithASharedWindow_decidesExactlyAsWithout() = runBlocking {
        tidyOn = true
        val shop = "com.synthetic.shop"
        fun raw(key: String, pkg: String, title: String, text: String, minAgo: Long) =
            RawNotification(key, pkg, pkg.substringAfterLast('.'), title, text, postedAt = now() - minAgo * 60_000L)
        val ids = listOf(
            ingest(raw("p1", shop, "Out for delivery", "Your package with order #OD7770007 is out for delivery.", 300)),
            ingest(raw("p2", shop, "Delivered", "Your package with order #OD7770007 was delivered.", 3)),
            ingest(raw("n1", "com.synthetic.news", "Headlines", "Markets close higher today.", 40)),
            ingest(raw("w1", "com.whatsapp", "Asha", "Are we still on for dinner tonight?", 20)),
            ingest(raw("o1", "com.synthetic.bank", "OTP", "482913 is your OTP. Valid for 10 mins.", 1)),
            ingest(raw("old", "com.synthetic.news", "Old", "Last week's digest.", 9 * 24 * 60)),
        )
        val window = repo.tidyWindow(now() - 2 * 24 * 3_600_000L)
        for (id in ids) assertEquals("item $id", repo.tidyKeysFor(id, null).toSet(), repo.tidyKeysFor(id, null, window).toSet())
        // Stored after the window was loaded: not covered, so it reads the database itself and still decides the same.
        val late = ingest(raw("p3", shop, "Delivered", "Your package with order #OD8880008 was delivered.", 1))
        assertEquals(repo.tidyKeysFor(late, null).toSet(), repo.tidyKeysFor(late, null, window).toSet())
    }

    @Test fun openingInRiyoClearsThePhonesCopyOnlyWhenOnAndNeverAProtectedOne() = runBlocking {
        val chat = ingest(RawNotification("c9", "com.whatsapp", "WhatsApp", "Asha", "Are we still on for dinner tonight?", sender = "Asha", postedAt = now() - 60_000L))
        repo.seenInRiyo(listOf(chat))
        assertTrue("off: nothing leaves the shade", tidied.isEmpty())
        tidyOn = true
        repo.seenInRiyo(listOf(chat))
        assertEquals(listOf("c9"), tidied)
        // Android reports the removal as Riyo's: it is not you handling it, so it stays in Attention.
        repo.recordSourceRemoved("c9", ShadeReaction.CLEARED_BY_RIYO)
        val after = repo.get(chat)!!
        assertEquals(ShadeReaction.CLEARED_BY_RIYO, after.reaction)
        assertEquals(com.riyo.app.domain.model.AttentionState.OPEN, AttentionLifecycle.effectiveState(after, now()))
        // Already gone from the shade: not asked again.
        tidied.clear(); repo.seenInRiyo(listOf(chat)); assertTrue(tidied.isEmpty())
        // Codes and money stay on the phone even when opened in Riyo.
        val code = ingest(RawNotification("otp9", "com.synthetic.bank", "Bank", "OTP", "482913 is your OTP. Valid for 10 mins.", postedAt = now() - 30_000L))
        val debit = ingest(RawNotification("db9", "com.synthetic.bank", "Bank", "Debited", "Rs.4,500.00 debited from A/c XX12 for UPI payment.", postedAt = now() - 30_000L))
        repo.seenInRiyo(listOf(code, debit))
        assertTrue(tidied.isEmpty())
    }

    @Test fun aRiyoOnlyAppLivesInRiyoAndOpeningTheAppClearsIt() = runBlocking {
        riyoOnly = setOf("com.whatsapp")
        val t0 = now()
        val chat = ingest(RawNotification("w1", "com.whatsapp", "WhatsApp", "Asha", "Are we still on for dinner tonight?", sender = "Asha", postedAt = t0 - 10 * 60_000L))
        // Tidying never takes it silently any more: the relay does, and only once Riyo can tell you (R2).
        assertTrue(repo.tidyKeysFor(chat, null).isEmpty())
        assertEquals(RelayKind.KEEP_ON_PHONE, repo.relayDecision(chat, null, false, canNotify = false)!!.second.kind)
        assertNotEquals(RelayKind.KEEP_ON_PHONE, repo.relayDecision(chat, null, false, canNotify = true)!!.second.kind)
        assertEquals(listOf(chat), repo.markRelayed("w1"))
        assertEquals("still waiting in Riyo", com.riyo.app.domain.model.AttentionState.OPEN, AttentionLifecycle.effectiveState(repo.get(chat)!!, t0))
        assertEquals(listOf(chat), repo.relayWaiting("com.whatsapp", t0).map { it.id })
        // Codes and calls from the same app stay on the phone.
        val code = ingest(RawNotification("w2", "com.whatsapp", "WhatsApp", "WhatsApp", "Your WhatsApp code is 482-913. Don't share it.", postedAt = t0 - 5 * 60_000L))
        assertEquals(RelayKind.KEEP_ON_PHONE, repo.relayDecision(code, null, false, canNotify = true)!!.second.kind)
        // Signed A14 §2.1: no per-app switch, so other apps move too once relay is switched on.
        val other = ingest(RawNotification("t1", "org.telegram.messenger", "Telegram", "Ravi", "Call me when free", sender = "Ravi", postedAt = t0 - 9 * 60_000L))
        assertEquals(RelayKind.BUNDLE, repo.relayDecision(other, null, false, canNotify = true)!!.second.kind)
        // A visit before the message, or a flicker through the app, says nothing.
        val app = { s: Long, e: Long -> com.riyo.app.domain.behaviour.UsageSession("com.whatsapp", s, e) }
        assertEquals(0, repo.reconcileSeenInApp(listOf(app(t0 - 30 * 60_000L, t0 - 20 * 60_000L), app(t0 - 2 * 60_000L, t0 - 2 * 60_000L + 1_000L)), t0))
        assertEquals(com.riyo.app.domain.model.AttentionState.OPEN, AttentionLifecycle.effectiveState(repo.get(chat)!!, t0))
        // Regression 7 (Contract v4 Decision 2) as amended by fix 3 (OWNER-P0-ANSWERS-1012): you opened WhatsApp after it
        // arrived. APP_VISITED, a fact: still OPEN, now out of the Home flow; its bundled relay entry goes. The WhatsApp code
        // (posted before the visit) is marked too and leaves (a code leaves once you opened its app). Telegram is not affected.
        assertEquals(2, repo.reconcileSeenInApp(listOf(app(t0 - 60_000L, t0 - 20_000L)), t0))
        assertTrue(AttentionLifecycle.leavesHomeFlow(repo.get(code)!!))
        val seen = repo.get(chat)!!
        assertTrue(AttentionLifecycle.leavesHomeFlow(seen))
        assertEquals(ShadeReaction.SEEN_IN_APP, seen.reaction)
        assertEquals(com.riyo.app.domain.model.AttentionState.OPEN, AttentionLifecycle.effectiveState(seen, t0))
        assertEquals(AttentionLifecycle.Basis.NONE, AttentionLifecycle.basis(seen, t0))
        assertEquals("You opened WhatsApp after it arrived", com.riyo.app.domain.engine.SourceRemoval.note(seen))
        assertEquals(com.riyo.app.domain.model.AttentionState.OPEN, AttentionLifecycle.effectiveState(repo.get(other)!!, t0))
        assertTrue("seen: no longer in Riyo's notifications", repo.relayWaiting("com.whatsapp", t0).isEmpty())
        // Turning it on for Telegram: what it already has goes through the relay, bundled (it arrived a while ago, no ping).
        riyoOnly = setOf("com.whatsapp", "org.telegram.messenger")
        assertEquals(RelayKind.BUNDLE, repo.relayDecision(other, null, false, canNotify = true)!!.second.kind)
    }

    @Test fun everyAppThatNotifiedCanGoStraightToRiyoButNeverRiyoItself() = runBlocking {
        val t0 = now()
        repeat(3) { ingest(RawNotification("i$it", "com.instagram.android", "Instagram", "New post", "someone posted", postedAt = t0 - (it + 1) * 60_000L)) }
        ingest(RawNotification("a1", "in.amazon.mShop.android.shopping", "Amazon", "Shipped", "Your package has shipped.", postedAt = t0 - 120_000L))
        val apps = repo.notifyingApps("com.riyo.app")
        assertEquals(listOf("com.instagram.android", "in.amazon.mShop.android.shopping"), apps.map { it.first })
        assertEquals("never the app itself", listOf("com.instagram.android"), repo.notifyingApps("in.amazon.mShop.android.shopping").map { it.first })
        assertEquals(3, apps.first().third)
        // Chosen: Instagram can be enabled like any app; A14 (DRAFT) relays kept-quiet routine posts too, as a quiet line.
        riyoOnly = setOf("com.instagram.android")
        val post = ingest(RawNotification("i9", "com.instagram.android", "Instagram", "New post", "someone posted", postedAt = t0))
        val d = repo.relayDecision(post, null, false, canNotify = true)!!.second
        assertEquals(RelayKind.BUNDLE, d.kind)
        assertEquals("kept quiet: counted in Riyo's summary", d.reason)
    }

    @Test fun t12_worksWithoutUsageAccess() = runBlocking {
        // This repository has no usage source at all: the disposition is recorded from the notification lifecycle alone.
        val id = ingest(mom("Call me now, it's urgent", 0))
        removed(chatKey, APP_CANCEL)
        assertEquals(ShadeReaction.CLEARED_BY_APP, get(id).reaction)
        assertEquals(AttentionState.OPEN, AttentionLifecycle.effectiveState(get(id), now()))
    }

    @Test fun t13_noNewPermission() {
        val manifest = listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml")).first { it.exists() }.readText()
        val declared = Regex("""uses-permission\s+android:name="([^"]+)"""").findAll(manifest).map { it.groupValues[1].substringAfterLast('.') }.toSet()
        // 0.25.0: Health Connect (sleep, steps, exercise) was added at the owner's request, asked only in Riyo access.
        // 0.61.0: USE_BIOMETRIC, the one permission of Core Amendment D (app lock), authorised by the owner's build line of 25 Nov 2026.
        // Contract v2.3 #53 (voice Moments, owner-approved 5 Dec 2026): RECORD_AUDIO, asked only when you first record.
        assertEquals(setOf("PACKAGE_USAGE_STATS", "READ_CONTACTS", "READ_CALENDAR", "POST_NOTIFICATIONS", "ACTIVITY_RECOGNITION", "ACCESS_COARSE_LOCATION",
            "READ_SLEEP", "READ_STEPS", "READ_EXERCISE", "USE_BIOMETRIC", "RECORD_AUDIO"), declared)
    }
}
