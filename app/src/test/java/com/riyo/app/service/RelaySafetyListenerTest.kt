package com.riyo.app.service

import android.app.Notification
import android.app.NotificationManager
import android.os.Bundle
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.service.notification.NotificationListenerService.REASON_CANCEL
import android.service.notification.NotificationListenerService.REASON_GROUP_SUMMARY_CANCELED
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.ShadeReaction
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * MC-1 relay safety through the real listener, repository and poster (OWNER-MC-DIRECTIVE-1012, OWNER-CAPTURE-RULINGS-2,
 * Contract V4 Decision 1). The listener's shade is Robolectric's listener shadow; Riyo's own copies are the notification
 * manager's. Synthetic content only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RelaySafetyListenerTest {
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val c get() = app.container
    private val nm get() = app.getSystemService(NotificationManager::class.java)
    private lateinit var listener: RiyoNotificationListener
    private val pkg = "com.synthetic.relay"
    private var nextId = 900
    private var savedLocked = false
    private var savedProcessing = true
    private var savedCovered = false

    @Before fun setUp() = runBlocking {
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        grantAccess(true)
        val s = c.settings.current()
        savedLocked = s.captureLocked; savedProcessing = s.processingEnabled; savedCovered = pkg in s.riyoOnlyApps
        c.settings.setCaptureLocked(false); c.settings.setProcessingEnabled(true); c.settings.setRiyoOnly(pkg, true)
        OwnRemovals.clearForTests(); GroupRemovals.clearForTests()
        RiyoNotificationListener.setReconcilingForTests(false)
        RiyoNotificationListener.markObservedForTests(true)
        listener = Robolectric.buildService(RiyoNotificationListener::class.java).create().get()
    }

    @After fun tearDown() {
        try {
            runCatching { listener.onDestroy() }
            nm.cancelAll()
        } finally {
            runBlocking {
                c.settings.setCaptureLocked(savedLocked); c.settings.setProcessingEnabled(savedProcessing); c.settings.setRiyoOnly(pkg, savedCovered)
            }
            RiyoNotificationListener.setReconcilingForTests(false)
            RiyoNotificationListener.markObservedForTests(null, null)
            OwnRemovals.clearForTests(); GroupRemovals.clearForTests()
            grantAccess(false)
        }
    }

    private fun grantAccess(on: Boolean) = Settings.Secure.putString(app.contentResolver, NotificationAccess.LISTENERS_SETTING,
        if (on) "${app.packageName}/${RiyoNotificationListener::class.java.name}" else "")

    private fun sbn(title: String, text: String, p: String = pkg, id: Int = nextId++, category: String? = Notification.CATEGORY_MESSAGE,
                    group: String? = null, summary: Boolean = false, postTime: Long = System.currentTimeMillis() - 60_000L): StatusBarNotification {
        val b = NotificationCompat.Builder(app, "c").setSmallIcon(android.R.drawable.ic_dialog_info).setAutoCancel(true)
            .setContentTitle(title).setContentText(text)
        category?.let { b.setCategory(it) }
        group?.let { b.setGroup(it).setGroupSummary(summary) }
        @Suppress("DEPRECATION")
        return StatusBarNotification(p, p, id, null, Process.myUid(), 0, 0, b.build(), Process.myUserHandle(), postTime)
    }

    /** In the phone's shade now. */
    private fun inShade(s: StatusBarNotification) = s.also { shadowOf(listener).addActiveNotification(it) }
    private fun shadeKeys(): Set<String> = listener.activeNotifications.orEmpty().map { it.key }.toSet()

    /** One of Riyo's own relay copies, as Android lists it to the listener, carrying [ids]. */
    private fun ownCopyInShade(ids: LongArray) {
        val n = NotificationCompat.Builder(app, RelayPoster.CHANNEL_BUNDLE).setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("WhatsApp").addExtras(Bundle().apply { putString(RelayPoster.EXTRA_PKG, pkg); putLongArray(RelayPoster.EXTRA_IDS, ids) }).build()
        @Suppress("DEPRECATION")
        shadowOf(listener).addActiveNotification(StatusBarNotification(app.packageName, app.packageName, 5501, RelayPoster.BUNDLE_PREFIX + pkg,
            Process.myUid(), 0, 0, n, Process.myUserHandle(), System.currentTimeMillis()))
    }

    private fun rows(): List<RiyoNotification> = runBlocking { c.repository.observeAll().first() }
    private fun row(key: String) = rows().first { it.key == key }
    private fun relayState(id: Long) = runBlocking { c.database.notifications().getById(id)!!.relayState }
    private fun copiesCarrying(id: Long) = nm.activeNotifications.count { it.notification.extras.getLongArray(RelayPoster.EXTRA_IDS)?.contains(id) == true }
    private fun handle(s: StatusBarNotification) = runBlocking { listener.handleForTests(s, live = true) }
    private fun settle() = runBlocking { repeat(20) { shadowOf(Looper.getMainLooper()).idle(); kotlinx.coroutines.delay(25) } }
    private fun reconcile() = runBlocking { withTimeout(20_000) { listener.reconcileNow().join() } }

    private fun assertKeptOnThePhone(s: StatusBarNotification, what: String) {
        assertTrue("$what: the original stays in the shade", s.key in shadeKeys())
        val r = row(s.key)
        assertEquals("$what: not marked relayed", ShadeReaction.NONE, r.reaction)
        assertEquals("$what: no relay state", NotificationRepository.RELAY_NONE, relayState(r.id))
        assertEquals("$what: no copy carries it", 0, copiesCarrying(r.id))
    }

    // ------------------------------------------------------------------ healthy relay (baseline)

    @Test fun healthy_postsACopyCarryingIt_marksIt_thenClearsTheOriginal() {
        val s = inShade(sbn("Asha", "Are we still on for dinner tonight?"))
        handle(s)
        val r = row(s.key)
        assertEquals(1, copiesCarrying(r.id))
        assertEquals(ShadeReaction.RELAYED_BY_RIYO, r.reaction)
        assertFalse("the original is cleared only after confirmation", s.key in shadeKeys())
    }

    // ------------------------------------------------------------------ 3. health gate

    @Test fun healthGate_listenerNotConnected_keepsTheOriginal() {
        RiyoNotificationListener.markObservedForTests(false)
        val s = inShade(sbn("Asha", "Are we still on for dinner tonight?"))
        handle(s)
        assertKeptOnThePhone(s, "disconnected")
    }

    @Test fun healthGate_reconciling_keepsTheOriginal() {
        RiyoNotificationListener.setReconcilingForTests(true)
        val s = inShade(sbn("Asha", "Are we still on for dinner tonight?"))
        handle(s)
        assertKeptOnThePhone(s, "reconciling")
    }

    @Test fun healthGate_noNotificationAccess_keepsTheOriginal() {
        grantAccess(false)
        val s = inShade(sbn("Asha", "Are we still on for dinner tonight?"))
        handle(s)
        assertKeptOnThePhone(s, "no access")
    }

    @Test fun healthGate_noRecentSignOfLife_keepsTheOriginal() {
        RiyoNotificationListener.markObservedForTests(true, at = System.currentTimeMillis() - 60 * 60_000L)
        val s = inShade(sbn("Asha", "Are we still on for dinner tonight?"))
        handle(s)
        assertKeptOnThePhone(s, "liveness unknown")
    }

    @Test fun healthGate_aFailedSaveSinceConnect_keepsTheOriginal() {
        listener.ingestFailedForTests()
        val s = inShade(sbn("Asha", "Are we still on for dinner tonight?"))
        handle(s)
        assertKeptOnThePhone(s, "ingest failed")
        // A new connection starts clean.
        listener.onListenerConnected()
        runBlocking { withTimeout(20_000) { RiyoNotificationListener.runningCatchUpForTests()?.join() } }
        RiyoNotificationListener.markObservedForTests(true)
        val t = inShade(sbn("Ravi", "Can you send the slides before the call?"))
        handle(t)
        assertFalse("relayed once healthy", t.key in shadeKeys())
    }

    /** Recovery may clear an original only while healthy: disconnected, the duplicate (copy + original) stays. */
    @Test fun healthGate_blocksTheRecoveryCancel() {
        val s = inShade(sbn("Asha", "Are we still on for dinner tonight?"))
        RiyoNotificationListener.markObservedForTests(false)
        handle(s)                                                               // stored, kept (gate)
        val id = row(s.key).id
        runBlocking { c.repository.markRelayed(s.key, now = System.currentTimeMillis() - 10_000L) }   // an earlier run's mark
        ownCopyInShade(longArrayOf(id))
        reconcile()
        assertTrue("never cleared while unhealthy", s.key in shadeKeys())
        // Healthy again: the copy carries this item, so the original may go.
        RiyoNotificationListener.markObservedForTests(true)
        reconcile()
        assertFalse(s.key in shadeKeys())
    }

    // ------------------------------------------------------------------ protected stays protected

    @Test fun protected_isNeverRelayedNorCleared_inEveryHealthState() {
        val states: List<Pair<String, () -> Unit>> = listOf(
            "healthy" to { RiyoNotificationListener.markObservedForTests(true); RiyoNotificationListener.setReconcilingForTests(false); grantAccess(true) },
            "disconnected" to { RiyoNotificationListener.markObservedForTests(false) },
            "reconciling" to { RiyoNotificationListener.markObservedForTests(true); RiyoNotificationListener.setReconcilingForTests(true) },
            "no access" to { RiyoNotificationListener.setReconcilingForTests(false); grantAccess(false) },
        )
        states.forEach { (what, apply) ->
            apply()
            val code = inShade(sbn("Bank", "Your one-time code is 482913. Do not share it.", category = null))
            val money = inShade(sbn("Bank", "Rs 5,000 debited from your account ending 1234", category = null))
            handle(code); handle(money)
            listOf(code, money).forEach { s ->
                assertTrue("$what: protected stays in the shade", s.key in shadeKeys())
                val r = row(s.key)
                assertFalse("$what: never relayed", r.reaction == ShadeReaction.RELAYED_BY_RIYO)
                assertEquals("$what: no relay state", NotificationRepository.RELAY_NONE, relayState(r.id))
                assertEquals("$what: no copy", 0, copiesCarrying(r.id))
            }
            reconcile()
            listOf(code, money).forEach { assertTrue("$what: never cleared by the catch-up", it.key in shadeKeys()) }
        }
    }

    // ------------------------------------------------------------------ duplicate and recovery

    /**
     * Death after the post, before the mark: a copy carries an unmarked item and the original is still showing (a
     * duplicate, never a loss). The next catch-up relays it properly: the original goes, one copy carries it.
     */
    @Test fun deathAfterPost_beforeMark_isADuplicate_thenRecovered() {
        val s = inShade(sbn("Asha", "Are we still on for dinner tonight?"))
        RiyoNotificationListener.markObservedForTests(false)
        handle(s)                                                               // stored, kept
        val id = row(s.key).id
        runBlocking { c.relay.deliver(c.repository.get(id)!!, com.riyo.app.domain.engine.RelayKind.BUNDLE) }   // posted, then "died"
        assertTrue("duplicate: the original is still there", s.key in shadeKeys())
        assertEquals(ShadeReaction.NONE, row(s.key).reaction)
        RiyoNotificationListener.markObservedForTests(true)
        reconcile()
        assertFalse(s.key in shadeKeys())
        assertEquals(ShadeReaction.RELAYED_BY_RIYO, row(s.key).reaction)
        assertEquals("exactly one copy carries it", 1, copiesCarrying(id))
    }

    // ------------------------------------------------------------------ 4. start-up reconciliation

    /** Marked relayed by an earlier run, original gone, no copy: RELAY_REMOVED, and nothing is ever re-posted. */
    @Test fun startup_markedWithoutCopy_originalGone_isRelayRemoved_neverReposted() {
        val s = sbn("Asha", "Are we still on for dinner tonight?")            // not in the shade any more
        RiyoNotificationListener.markObservedForTests(false)
        handle(s)
        val id = row(s.key).id
        runBlocking { c.repository.markRelayed(s.key, now = System.currentTimeMillis() - 10_000L) }
        RiyoNotificationListener.markObservedForTests(true)
        reconcile()
        assertEquals(NotificationRepository.RELAY_REMOVED, relayState(id))
        runBlocking { c.relay.represent() }
        assertEquals("never re-posted", 0, copiesCarrying(id))
    }

    /** Before start-up reconciliation has run, a refresh never presents a row whose copy is not showing. */
    @Test fun refreshBeforeReconciliation_neverRepresentsARowWithoutACopy() {
        val s = sbn("Asha", "Are we still on for dinner tonight?")
        RiyoNotificationListener.markObservedForTests(false)
        handle(s)
        val id = row(s.key).id
        runBlocking { c.repository.markRelayed(s.key, now = System.currentTimeMillis() - 10_000L) }
        runBlocking { c.relay.represent() }
        assertEquals(0, copiesCarrying(id))
    }

    /** Marked relayed, original still in the shade, no copy: unmarked and the original untouched. */
    @Test fun startup_markedWithoutCopy_originalInShade_isUnmarked_originalUntouched() {
        val s = inShade(sbn("Asha", "Are we still on for dinner tonight?"))
        RiyoNotificationListener.markObservedForTests(false)
        handle(s)
        runBlocking { c.repository.markRelayed(s.key, now = System.currentTimeMillis() - 10_000L) }
        reconcile()                                                             // still disconnected: no new relay either
        assertKeptOnThePhone(s, "restored")
    }

    // ------------------------------------------------------------------ 5. F-R3

    private fun group(postTime: Long, summaryId: Int): Pair<StatusBarNotification, StatusBarNotification> =
        sbn("Chat", "2 new messages", p = "com.synthetic.chat", id = summaryId, category = null, group = "g1", summary = true, postTime = postTime) to
            sbn("Mina", "Lunch was lovely", p = "com.synthetic.chat", category = null, group = "g1")

    /** Riyo tidied the summary; the app later posts a genuinely new group; 30 s on, you swipe it: that is your swipe. */
    @Test fun fr3_aNewSummaryAfterTheGrace_clearsRiyosMark_soYourSwipeCounts() {
        val markedAt = System.currentTimeMillis()
        val (summary, child) = group(markedAt - 60_000L, 7001)
        handle(child)
        OwnRemovals.mark(summary.key, OwnRemovals.By.TIDY, now = markedAt)    // Riyo's tidy
        val again = group(markedAt + 5_000L, 7001).first                        // a new message group, 5 s later
        listener.onNotificationPosted(again)
        listener.onNotificationRemoved(again, null, REASON_CANCEL)              // you swipe the group 30 s on
        listener.onNotificationRemoved(child, null, REASON_GROUP_SUMMARY_CANCELED)
        runBlocking { kotlinx.coroutines.withTimeoutOrNull(5_000) { while (row(child.key).reaction == ShadeReaction.NONE) { shadowOf(Looper.getMainLooper()).idle(); kotlinx.coroutines.delay(25) } } }
        assertEquals("your swipe of a new group is recorded", ShadeReaction.DISMISSED, row(child.key).reaction)
    }

    /** A repost inside the grace is the racing repost of risk 3: Riyo's cancel stays Riyo's. */
    @Test fun fr3_aRepostInsideTheGrace_staysRiyos() {
        val markedAt = System.currentTimeMillis()
        val (summary, child) = group(markedAt - 60_000L, 7002)
        handle(child)
        OwnRemovals.mark(summary.key, OwnRemovals.By.TIDY, now = markedAt)
        val again = group(markedAt + 500L, 7002).first
        listener.onNotificationPosted(again)
        listener.onNotificationRemoved(again, null, android.service.notification.NotificationListenerService.REASON_LISTENER_CANCEL)
        listener.onNotificationRemoved(child, null, REASON_GROUP_SUMMARY_CANCELED)
        settle()
        assertEquals(ShadeReaction.NONE, row(child.key).reaction)
    }
}
