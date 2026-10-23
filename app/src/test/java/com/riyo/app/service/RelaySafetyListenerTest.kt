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
    private var savedRelayOn: Long? = null
    private val relayOnAt = System.currentTimeMillis() - 3_600_000L

    @Before fun setUp() = runBlocking {
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        grantAccess(true)
        val s = c.settings.current()
        savedLocked = s.captureLocked; savedProcessing = s.processingEnabled; savedCovered = s.relayCovers(pkg); savedRelayOn = s.relayOnSince
        c.settings.setCaptureLocked(false); c.settings.setProcessingEnabled(true)
        // A14 rev 4 §2.9 / §2.3: relay switched on an hour ago (every app is covered), so this class's posts (a minute old) are new.
        c.settings.setRelayOnSinceForTests(relayOnAt)
        ensureSettings("after setUp's writes")
        OwnRemovals.clearForTests(); GroupRemovals.clearForTests()
        RiyoNotificationListener.setReconcilingForTests(false)
        RiyoNotificationListener.markObservedForTests(true)
        listener = Robolectric.buildService(RiyoNotificationListener::class.java).create().get()
    }

    companion object {
        /** Harness evidence: every time a setting this class relies on was found lost (see [ensureSettings]). */
        val SETTINGS_LOST: MutableList<String> = java.util.Collections.synchronizedList(ArrayList())
    }

    @After fun tearDown() {
        try {
            runCatching { listener.onDestroy() }
            c.relay.cancelPendingShade()
            c.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel()      // 0.57.2: a finished test's background work (the shade recount) must not touch the next test's shade
            nm.cancelAll()
        } finally {
            runBlocking {
                c.settings.setCaptureLocked(savedLocked); c.settings.setProcessingEnabled(savedProcessing)
                c.settings.setRelayOnSinceForTests(savedRelayOn)
            }
            RiyoNotificationListener.setReconcilingForTests(false)
            RiyoNotificationListener.markObservedForTests(null, null)
            OwnRemovals.clearForTests(); GroupRemovals.clearForTests()
            grantAccess(false)
        }
    }

    /** Riyo's own warnings since this test's app started (e.g. "settings write failed"), content-free. */
    private fun riyoLogs() = org.robolectric.shadows.ShadowLog.getLogs().filter { it.tag?.startsWith("Riyo") == true }
        .map { "${it.tag}:${it.msg}:${it.throwable?.javaClass?.simpleName}" }

    /**
     * HARNESS (Phase 2 condition 2, 15 Oct): every test in this JVM shares ONE settings DataStore (the app's
     * `preferencesDataStore` delegate is a process-wide singleton; Robolectric makes a new Application per test, and each
     * new app's start-up coroutines read and write that store while setUp writes it). Observed: DataStore's READ side
     * (`data`, hence `current()`) held a stale snapshot without this class's value, while the file and the WRITE side had
     * it: setRiyoOnly(pkg, true) returned preferences containing pkg, the file contained pkg, yet `current()` returned []
     * (no "settings write failed" log). A write that changes nothing does not refresh that read cache; a real change does
     * (false then true read back correctly). So: read back before each use; if stale, record it (printed, content-free),
     * make one real change to refresh the read side, re-apply, and assert by name. No production behaviour is involved.
     */
    private fun ensureSettings(at: String) = runBlocking {
        val st = c.settings.current()
        if (!st.relayCovers(pkg) || st.captureLocked || !st.processingEnabled) {
            val line = "HARNESS settings lost ($at): relayOnSince=${st.relayOnSince} captureLocked=${st.captureLocked} processing=${st.processingEnabled} riyoLogs=${riyoLogs()}"
            println(line); SETTINGS_LOST += line
            c.settings.setRelayOnSinceForTests(null); c.settings.setRelayOnSinceForTests(relayOnAt)      // a real change refreshes the read side
            c.settings.setCaptureLocked(false); c.settings.setProcessingEnabled(true)
        }
        assertPreconditions(at)
    }

    /** The settings this class's tests rely on, read back: a lost write fails here, by name, not later as "no copy". */
    private fun assertPreconditions(at: String) = runBlocking {
        val st = c.settings.current()
        assertTrue("precondition lost ($at): $pkg not covered, relayOnSince=${st.relayOnSince}; riyoLogs=${riyoLogs()}", st.relayCovers(pkg))
        assertFalse("precondition lost ($at): captureLocked; riyoLogs=${riyoLogs()}", st.captureLocked)
        assertTrue("precondition lost ($at): processingEnabled off; riyoLogs=${riyoLogs()}", st.processingEnabled)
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
    private fun row2(id: Long) = rows().first { it.id == id }
    private fun relayState(id: Long) = runBlocking { c.database.notifications().getById(id)!!.relayState }
    private fun copiesCarrying(id: Long) = nm.activeNotifications.count { it.notification.extras.getLongArray(RelayPoster.EXTRA_IDS)?.contains(id) == true }
    private fun handle(s: StatusBarNotification) { ensureSettings("before handle"); runBlocking { listener.handleForTests(s, live = true) } }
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
        val pilotBefore = PilotLog.read().size
        val logsBefore = org.robolectric.shadows.ShadowLog.getLogs().size
        handle(s)                                                               // reads the settings back first (ensureSettings)
        val r = row(s.key)
        // Flake follow-up (Phase 2, 15 Oct): if this ever fails again, the message names the step that kept the original.
        val why = diagnosis(r, pilotBefore, logsBefore)
        assertHealthySteps(s, r, pilotBefore, why)
        assertEquals(why, 1, copiesCarrying(r.id))
        assertEquals(why, ShadeReaction.RELAYED_BY_RIYO, r.reaction)
        assertFalse("the original is cleared only after confirmation; $why", s.key in shadeKeys())
    }

    /**
     * Phase 2's bar (15 Oct): each step of the healthy relay asserted on its own, through seams that exist (the relay's own
     * pilot lines, the stored row, Riyo's copies, the listener's shade). (1) decision, (2) health gate, (3) a copy posted,
     * (4) the copy carries this id (confirmation), (5) commit (marked), (6) the original taken away.
     */
    private fun assertHealthySteps(s: StatusBarNotification, r: RiyoNotification, pilotBefore: Int, why: String) {
        val lines = PilotLog.read().drop(pilotBefore).filter { it.kind.startsWith("relay") }
        val decision = lines.firstOrNull { it.kind == "relay" }?.detail
        assertTrue("step 1 decision: expected ALERT or BUNDLE, was ${decision ?: "no decision (not covered, row gone or failed before deciding)"}; $why",
            decision == "ALERT" || decision == "BUNDLE")
        val held = lines.filter { it.kind == "relay_held" }.map { it.detail }
        assertTrue("step 2 health gate: held by $held, gate inputs now ${gateNow(r, s.key)}; $why", held.isEmpty())
        val copies = nm.activeNotifications.filter { it.tag?.startsWith(RelayPoster.ALERT_PREFIX + pkg) == true || it.tag == RelayPoster.BUNDLE_PREFIX + pkg || it.tag == RelayPoster.DASHBOARD_TAG }
        assertTrue("step 3 copy posted: no relay copy for this app is showing; $why", copies.isNotEmpty())
        assertTrue("step 4 confirmation: the copies ${copies.map { it.tag to it.notification.extras.getLongArray(RelayPoster.EXTRA_IDS)?.toList() }} do not carry ${r.id}; $why",
            copies.any { it.notification.extras.getLongArray(RelayPoster.EXTRA_IDS)?.contains(r.id) == true })
        assertTrue("step 5 commit: relayState=${relayState(r.id)} reaction=${r.reaction}; $why",
            (relayState(r.id) == NotificationRepository.RELAY_POSTED || relayState(r.id) == NotificationRepository.RELAY_ALERT) && r.reaction == ShadeReaction.RELAYED_BY_RIYO)
        assertFalse("step 6 original taken away: still in the shade; $why", s.key in shadeKeys())
    }

    /** RelayHealth's blocks as the test can observe them now (the save-failure hold is private: read from relay_held). */
    private fun gateNow(r: RiyoNotification, key: String): List<com.riyo.app.domain.engine.RelayHealth.Block> = runBlocking {
        val st = c.settings.current()
        val now = System.currentTimeMillis()
        val vis = com.riyo.app.domain.engine.Visibility.state(paused = !st.processingEnabled || st.captureLocked, accessGranted = NotificationAccess.isGranted(app),
            connected = RiyoNotificationListener.connected, lastAliveAt = RiyoNotificationListener.lastAliveAt, now = now, reconciling = RiyoNotificationListener.reconciling.value)
        com.riyo.app.domain.engine.RelayHealth.blocks(com.riyo.app.domain.engine.RelayHealth.Input(RiyoNotificationListener.connected == true, vis,
            c.storageProblem == null, ingestHeld = false, rowReadBack = c.repository.get(r.id)?.key == key, canNotify = c.relay.canNotify()))
    }

    /** Which way relay() ended, from its own pilot lines (Phase 2's lead: a silent false is KEEP, a held gate or a failed confirm). */
    private fun outcome(lines: List<String>): String = when {
        lines.any { it.startsWith("relay_failed:") } -> "FAILED (an error inside relay)"
        lines.any { it == "relay:KEEP_ON_PHONE" } -> "KEEP (the relay decision kept it on the phone)"
        lines.any { it == "relay_skipped:left_shade" } -> "SKIPPED (left the shade before the relay)"
        lines.any { it.startsWith("relay_held:") } -> "HELD (the health gate)"
        lines.any { it.startsWith("relay_kept:") } -> "NOT CONFIRMED (deliver returned false: no copy carrying it, or the commit failed)"
        lines.any { it.startsWith("relay_posted:") } -> "POSTED"
        lines.none { it.startsWith("relay:") } -> "NO DECISION (not covered, row gone, or failed before deciding)"
        else -> "UNKNOWN"
    }

    /** Content-free: the relay's own pilot lines, Riyo's warnings, the gate inputs and the active copies. */
    private fun diagnosis(r: RiyoNotification, pilotBefore: Int, logsBefore: Int): String {
        val pilot = PilotLog.read().drop(pilotBefore).filter { it.kind.startsWith("relay") || it.kind.startsWith("ingest") }.map { "${it.kind}:${it.detail}" }
        val logs = org.robolectric.shadows.ShadowLog.getLogs().drop(logsBefore).filter { it.tag?.startsWith("Riyo") == true }
            .map { "${it.tag}:${it.msg}:${it.throwable?.javaClass?.name}:${it.throwable?.message}" }
        val st = runBlocking { c.settings.current() }
        return "outcome=${outcome(pilot)} pilot=$pilot logs=$logs riyoLogsSinceStart=${riyoLogs()} reaction=${r.reaction} level=${r.level} state=${r.state} relayState=${relayState(r.id)} " +
            "covered=${st.relayCovers(pkg)} pull=${st.pullMode} paused=${!st.processingEnabled || st.captureLocked} connected=${RiyoNotificationListener.connected} " +
            "aliveAgoMs=${RiyoNotificationListener.lastAliveAt?.let { System.currentTimeMillis() - it }} reconciling=${RiyoNotificationListener.reconciling.value} " +
            "access=${NotificationAccess.isGranted(app)} canNotify=${c.relay.canNotify()} active=${nm.activeNotifications.map { it.tag }} " +
            "tz=${java.util.TimeZone.getDefault().id} at=${java.time.Instant.now()}"
    }

    /**
     * OWNER-MC1-FLAKE-DATEFIX-1015 (2): the relay step fails with an error. Seam: a stored row Riyo can no longer read (a
     * corrupt value in another app's recent row). The app re-posts a notification Riyo already stored; that save is the
     * de-duplicated one, which never reads recent rows, so it succeeds; the relay decision's read of recent rows then fails.
     * The failure is written to the pilot log, content-free (the exception's class only); the item stays stored and the
     * original stays on the phone.
     */
    @Test fun relayFailure_isLoggedContentFree_itemStored_originalKept() {
        val other = sbn("Shop", "Your order has shipped", p = "com.synthetic.other", category = null)
        handle(other)
        val otherId = row(other.key).id
        val s = inShade(sbn("Asha", "Are we still on for dinner tonight?"))
        RiyoNotificationListener.markObservedForTests(false)
        handle(s)                                                               // stored, kept on the phone (gate)
        val id = row(s.key).id
        RiyoNotificationListener.markObservedForTests(true)
        c.database.openHelper.writableDatabase.execSQL("UPDATE notifications SET title = X'00FF' WHERE id = $otherId")
        val before = PilotLog.read().size
        @Suppress("DEPRECATION")
        val again = StatusBarNotification(s.packageName, s.opPkg, s.id, s.tag, s.uid, 0, 0, s.notification, s.user, s.postTime)
        handle(again)                                                           // the app re-posts it
        val lines = PilotLog.read().drop(before)
        assertTrue("the re-post's save succeeded: $lines", lines.none { it.kind == "ingest_failed" })
        val failed = lines.filter { it.kind == "relay_failed" }
        assertEquals("one relay_failed line: $lines", 1, failed.size)
        val detail = failed.single().detail
        assertTrue("the exception's class only: $detail", detail.isNotBlank() && detail.none { it.isWhitespace() || it == '.' || it == ':' })
        listOf(pkg, "com.synthetic", s.key, "Asha", "dinner", "tonight", "Shop", "shipped").forEach { leak ->
            assertFalse("no content, app or key in the log: $detail", detail.contains(leak, ignoreCase = true))
        }
        val stored = runBlocking { c.database.notifications().getById(id) }
        assertTrue("the item stays stored", stored != null)
        assertTrue("the original stays on the phone", s.key in shadeKeys())
        assertEquals("not marked relayed", NotificationRepository.RELAY_NONE, stored!!.relayState)
        assertEquals("no copy", 0, copiesCarrying(id))
    }

    /** relay_failed's detail is the error's class name; an anonymous class (blank simple name) reads "Unknown". */
    @Test fun relayFailureDetail_isTheClassName_orUnknown() {
        assertEquals("IllegalStateException", RiyoNotificationListener.failureType(IllegalStateException("x")))
        assertEquals("Unknown", RiyoNotificationListener.failureType(object : RuntimeException("x") {}))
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
            // A14 (DRAFT): only codes are protected; money is relayed when Riyo is healthy and kept by the gate otherwise.
            val code = inShade(sbn("Bank", "Your one-time code is 482913. Do not share it.", category = null))
            val money = inShade(sbn("Bank", "Rs 5,000 debited from your account ending 1234 at $what", category = null))
            handle(code); handle(money)
            val kept = if (what == "healthy") listOf(code) else listOf(code, money)
            kept.forEach { s ->
                assertTrue("$what: protected stays in the shade", s.key in shadeKeys())
                val r = row(s.key)
                assertFalse("$what: never relayed", r.reaction == ShadeReaction.RELAYED_BY_RIYO)
                assertEquals("$what: no relay state", NotificationRepository.RELAY_NONE, relayState(r.id))
                assertEquals("$what: no copy", 0, copiesCarrying(r.id))
            }
            if (what == "healthy") assertFalse("healthy: money is relayed (A14)", money.key in shadeKeys())
            reconcile()
            listOf(code).forEach { assertTrue("$what: never cleared by the catch-up", it.key in shadeKeys()) }
        }
    }

    /**
     * DIO V1 E-16 (A13, A11, AC-N25): with "Relay missed calls" on, a plain missed call is relayed, but a code or money
     * notification whose title reads "Missed … call" stays on the phone. The setting is read back and restored.
     */
    @Test fun missedCallOptIn_neverRelaysAProtectedItemTitledMissedCall() {
        val saved = runBlocking { c.settings.current().relayMissedCalls }
        try {
            runBlocking { c.settings.setRelayMissedCalls(true) }
            assertTrue("precondition: relayMissedCalls read back on", runBlocking { c.settings.current().relayMissedCalls })
            val code = inShade(sbn("Missed voice call", "Your one-time code is 482913. Do not share it.", category = Notification.CATEGORY_MISSED_CALL))
            val money = inShade(sbn("Missed voice call", "Rs 5,000 debited from your account ending 1234", category = Notification.CATEGORY_MISSED_CALL))
            handle(code); handle(money)
            assertKeptOnThePhone(code, "a code titled missed call")
            // Signed A14 §2.1: money moves (A11 / N-12 superseded).
            assertFalse("money titled missed call moves", money.key in shadeKeys())
            val plain = inShade(sbn("Missed voice call", "Ravi", category = Notification.CATEGORY_MISSED_CALL))
            handle(plain)
            assertFalse("control: a plain missed call is relayed with the opt-in on", plain.key in shadeKeys())
            assertEquals(ShadeReaction.RELAYED_BY_RIYO, row(plain.key).reaction)
        } finally {
            runBlocking { c.settings.setRelayMissedCalls(saved) }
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
        // Fixture (signed A14 §2.5, PM-4): an earlier run's per-item ALERT copy. Summary-counted rows are a count, not a copy,
        // and are recounted after a restart (see pm4_*); per-item copies follow MC-1.
        runBlocking { c.repository.markRelayed(s.key, now = System.currentTimeMillis() - 10_000L, alert = true) }
        RiyoNotificationListener.markObservedForTests(true)
        reconcile()
        assertEquals(NotificationRepository.RELAY_REMOVED, relayState(id))
        runBlocking { c.relay.represent() }
        assertEquals("never re-posted", 0, copiesCarrying(id))
    }

    /** Signed A14 §2.5 / PM-4 (Phase 2 C1): a summary-counted row survives a restart and is recounted; counts are not instances. */
    @Test fun pm4_summaryCountedRow_survivesStartUp_andIsRecounted() {
        val s = sbn("Asha", "Are we still on for dinner tonight?")            // the original is gone; the summary was swiped away
        RiyoNotificationListener.markObservedForTests(false)
        handle(s)
        val id = row(s.key).id
        runBlocking { c.repository.markRelayed(s.key, now = System.currentTimeMillis() - 10_000L) }   // counted (POSTED)
        RiyoNotificationListener.markObservedForTests(true)
        reconcile()
        assertEquals("still counted", NotificationRepository.RELAY_POSTED, relayState(id))
        runBlocking { c.relay.represent() }
        assertEquals("recounted in the summary", 1, nm.activeNotifications.count { it.tag == RelayPoster.DASHBOARD_TAG &&
            it.notification.extras.getLongArray(RelayPoster.EXTRA_IDS)?.contains(id) == true })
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

    /** A14 (DRAFT): relay is on by default; these F-R3 tests are about an app whose relay is off, so it is turned off. */
    private fun chatRelayOff(block: () -> Unit) {
        // A14 rev 4: there is no per-app switch; these items are made "on the shade before the switch-on" (§2.3) instead.
        runBlocking { c.settings.setRelayOnSinceForTests(System.currentTimeMillis() + 3_600_000L) }
        try { block() } finally { runBlocking { c.settings.setRelayOnSinceForTests(relayOnAt) } }
    }

    /** Riyo tidied the summary; the app later posts a genuinely new group; 30 s on, you swipe it: that is your swipe. */
    @Test fun fr3_aNewSummaryAfterTheGrace_clearsRiyosMark_soYourSwipeCounts() = chatRelayOff {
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
    @Test fun fr3_aRepostInsideTheGrace_staysRiyos() = chatRelayOff {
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

    // ------------------------------------------------------------------ B1 (Phase 2 review of d13c3b1)

    /** The same notification, posted again by its app (same key, content and time: it de-dupes onto the stored row). */
    private fun repost(s: StatusBarNotification): StatusBarNotification {
        @Suppress("DEPRECATION")
        val again = StatusBarNotification(s.packageName, s.opPkg, s.id, s.tag, s.uid, 0, 0, s.notification, s.user, s.postTime)
        return inShade(again)
    }

    private fun leftShadeSkips() = PilotLog.read().count { it.kind == "relay_skipped" && it.detail == "left_shade" }

    /**
     * Trace (Master's B1 question): the re-post de-dupes onto the stored row, the relay decision for it is ALREADY_RELAYED,
     * and the listener stops at its left-shade guard before the poster's ALREADY_RELAYED path is reached.
     */
    private fun repostTraced(s: StatusBarNotification, id: Long) {
        val skipsBefore = leftShadeSkips()
        val again = repost(s)
        handle(again)
        assertEquals("de-duped onto the stored row", id, row(s.key).id)
        assertEquals("the decision is ALREADY_RELAYED", com.riyo.app.domain.engine.RelayKind.ALREADY_RELAYED,
            runBlocking { c.repository.relayDecision(id, again.notification.category, false, canNotify = true)!!.second.kind })
        assertTrue("the newest row under the key already left the shade", runBlocking { c.repository.leftShade(s.key) })
        assertEquals("the relay stopped at the left-shade guard", skipsBefore + 1, leftShadeSkips())
    }

    private fun assertKeptAfterRepost(s: StatusBarNotification, id: Long, what: String) {
        assertEquals("$what: the re-post is the same row", id, row(s.key).id)
        assertTrue("$what: the original stays on the phone", s.key in shadeKeys())
        assertEquals("$what: nothing posted", 0, nm.activeNotifications.count { it.tag?.startsWith("relay-") == true || it.tag == RelayPoster.DASHBOARD_TAG })
        assertEquals("$what: never re-presented (V4 D1)", NotificationRepository.RELAY_REMOVED, relayState(id))
        assertEquals("$what: not handled", com.riyo.app.domain.model.AttentionState.OPEN,
            com.riyo.app.domain.engine.AttentionLifecycle.effectiveState(row(s.key), System.currentTimeMillis()))
    }

    /** After a reboot: an earlier run's mark, no copy, original gone → RELAY_REMOVED. The app re-posts: the original stays. */
    @Test fun b1_reconciledRemoved_thenTheAppReposts_theOriginalStays_nothingPosted() {
        val s = sbn("Asha", "Are we still on for dinner tonight?")
        RiyoNotificationListener.markObservedForTests(false)
        handle(s)
        val id = row(s.key).id
        // Fixture (signed A14 §2.5, PM-4): an earlier run's per-item ALERT copy (summary counts are recounted, pm4_*).
        runBlocking { c.repository.markRelayed(s.key, now = System.currentTimeMillis() - 10_000L, alert = true) }
        RiyoNotificationListener.markObservedForTests(true)
        reconcile()
        assertEquals(NotificationRepository.RELAY_REMOVED, relayState(id))
        repostTraced(s, id)
        assertKeptAfterRepost(s, id, "after reboot")
        repostTraced(s, id)                                                    // and again: still kept, still nothing posted
        assertKeptAfterRepost(s, id, "second re-post")
    }

    /** Crash or force-stop: a confirmed relay, then Android drops Riyo's copies; the app re-posts after reconciliation. */
    @Test fun b1_forceStopVariant_theOriginalStays_nothingPosted() {
        // Fixture (signed A14 §2.5, PM-4): an item that gets a per-item ALERT copy (§2.4(iii), a failed payment from a payment
        // app); a quiet item would be a summary count, which is recounted after a restart (pm4_*).
        val s = inShade(sbn("PhonePe", "Your payment of Rs 999 to Amazon failed.", p = "com.phonepe.app", category = null))
        handle(s)
        val id = row(s.key).id
        assertFalse("relayed", s.key in shadeKeys())
        nm.cancelAll()                                                          // force-stop: Riyo's copies are gone
        Thread.sleep(5)
        reconcile()
        assertEquals(NotificationRepository.RELAY_REMOVED, relayState(id))
        repostTraced(s, id)
        assertKeptAfterRepost(s, id, "after force-stop")
    }

    /**
     * B1 reproduced through the listener: the left-shade guard reads only the NEWEST row under the key. After reboot
     * reconciliation (r1 RELAY_REMOVED), the app posts newer content under the same key (r2, kept on the phone: the health
     * gate held it), then re-posts r1's exact content. The re-post de-dupes onto r1; the newest row r2 is still in the shade,
     * so the guard passes; r1 is ALREADY_RELAYED with its relay removed by Riyo, not by you. The original must stay: no
     * cancel, nothing posted, nothing marked.
     */
    @Test fun b1_reconciledRow_repostedUnderAKeyWithANewerRowInTheShade_theOriginalStays() {
        val r1 = sbn("Asha", "Are we still on for dinner tonight?", id = 4242, postTime = System.currentTimeMillis() - 120_000L)
        RiyoNotificationListener.markObservedForTests(false)
        handle(r1)
        val id1 = row(r1.key).id
        // Fixture (signed A14 §2.5, PM-4): an earlier run's per-item ALERT copy (summary counts are recounted, pm4_*).
        runBlocking { c.repository.markRelayed(r1.key, now = System.currentTimeMillis() - 100_000L, alert = true) }   // an earlier run's mark
        RiyoNotificationListener.markObservedForTests(true)
        reconcile()                                                            // original gone, no copy: RELAY_REMOVED
        assertEquals(NotificationRepository.RELAY_REMOVED, relayState(id1))
        RiyoNotificationListener.markObservedForTests(false)
        val r2 = inShade(sbn("Asha", "Actually, can we make it 9?", id = 4242, postTime = System.currentTimeMillis() - 60_000L))
        handle(r2)                                                             // newer content, same key: kept (gate)
        val id2 = rows().first { it.key == r2.key && it.postedAt == r2.postTime }.id
        assertTrue(id2 != id1)
        RiyoNotificationListener.markObservedForTests(true)
        listener.cancelNotification(r2.key)                                  // the app replaces it under the same key
        val again = inShade(sbn("Asha", "Are we still on for dinner tonight?", id = 4242, postTime = System.currentTimeMillis()))
        assertFalse("the guard passes: the newest row is in the shade", runBlocking { c.repository.leftShade(again.key) })
        handle(again)
        assertEquals("de-duped onto r1: no third row", setOf(id1, id2), rows().filter { it.key == again.key }.map { it.id }.toSet())
        assertTrue("the original stays on the phone", again.key in shadeKeys())
        assertEquals("nothing posted", 0, nm.activeNotifications.count { it.tag?.startsWith("relay-") == true || it.tag == RelayPoster.DASHBOARD_TAG })
        assertEquals("r2 not marked relayed", ShadeReaction.NONE, rows().first { it.id == id2 }.reaction)
        assertEquals("r1 never re-presented", NotificationRepository.RELAY_REMOVED, relayState(id1))
    }

    /**
     * You swiped Riyo's copy away; the app re-posts the same notification. Existing behaviour on 33fb424 and d13c3b1, kept
     * unchanged: the re-post de-dupes onto the stored row, which already left the shade, so the listener's left-shade guard
     * skips the relay; the original stays and nothing is posted (the poster's ALREADY_RELAYED path is not reached here; it
     * is covered in RelaySafetyDeliveryTest).
     */
    @Test fun b1_userDismissedCopy_thenRepost_existingBehaviourUnchanged() {
        val s = inShade(sbn("Asha", "Are we still on for dinner tonight?"))
        handle(s)
        val id = row(s.key).id
        runBlocking { c.repository.reactedToRelay(pkg, listOf(id), ShadeReaction.DISMISSED) }
        nm.cancelAll()
        handle(repost(s))
        assertEquals(id, row(s.key).id)
        assertTrue("left-shade guard: the original stays", s.key in shadeKeys())
        assertEquals("never re-presented", 0, copiesCarrying(id))
        assertEquals(ShadeReaction.RELAY_DISMISSED, row(s.key).reaction)
    }

    // ------------------------------------------------------------------ S1 (Phase 2 review of d13c3b1)

    private fun storeElsewhere(n: Int) = repeat(n) { handle(sbn("Shop", "Order update number ${nextId}", p = "com.synthetic.other", category = null)) }

    /** One failed save holds relays; three successful saves that read back release them. */
    @Test fun s1_aFailedSaveHolds_thenThreeGoodSavesRelease() {
        listener.ingestFailedForTests()
        storeElsewhere(2)
        val held = inShade(sbn("Asha", "Are we still on for dinner tonight?"))  // its own save is the third good one
        handle(held)
        val next = inShade(sbn("Ravi", "Can you send the slides before the call?"))
        handle(next)
        assertFalse("released after three good saves", next.key in shadeKeys())
    }

    /** A failure in between starts the count again. */
    @Test fun s1_aFailureInBetween_resetsTheCount() {
        listener.ingestFailedForTests()
        storeElsewhere(2)
        listener.ingestFailedForTests()
        storeElsewhere(1)
        val s = inShade(sbn("Asha", "Are we still on for dinner tonight?"))  // its own save is the second good one
        handle(s)
        assertKeptOnThePhone(s, "two good saves since the last failure")
        val t = inShade(sbn("Ravi", "Can you send the slides before the call?"))  // the third: released, relayed
        handle(t)
        assertFalse(t.key in shadeKeys())
    }

    // ------------------------------------------------------------------ V4 Amendment A14 (DRAFT, MC-5)

    /** A14: money is relayed like everything else, through MC-1's steps (copy carries it, then commit, then the original goes). */
    @Test fun a14_moneyItem_relayedWithConfirmationBeforeRemoval_privateLockScreen() {
        val s = inShade(sbn("Bank", "Rs 5,000 debited from your account ending 1234", category = null))
        val pilotBefore = PilotLog.read().size
        val logsBefore = org.robolectric.shadows.ShadowLog.getLogs().size
        handle(s)
        val r = row(s.key)
        val why = diagnosis(r, pilotBefore, logsBefore)
        assertHealthySteps(s, r, pilotBefore, why)
        assertEquals(why, 1, copiesCarrying(r.id))
        // The relay's own order: posted, confirmed, committed, then the original was taken away.
        val kinds = PilotLog.read().drop(pilotBefore).map { it.kind }.filter { it.startsWith("relay") }
        assertTrue("relay_posted logged: $kinds", "relay_posted" in kinds)
        // A14 §2.6: PRIVATE, and the lock-screen version is the app and a count only.
        val copy = nm.activeNotifications.first { it.notification.extras.getLongArray(RelayPoster.EXTRA_IDS)?.contains(r.id) == true }
        assertEquals("private", NotificationCompat.VISIBILITY_PRIVATE, copy.notification.visibility)
        val pub = copy.notification.publicVersion
        assertTrue("a lock-screen version exists", pub != null)
        // §2.5: quiet items are counted in the one summary; its lock-screen version is a count only.
        assertEquals(RelayPoster.DASHBOARD_TAG, copy.tag)
        assertEquals("Riyo", pub!!.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        assertEquals("no claim, no count (0.57.2 Q2)", "Riyo", pub.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString())
    }

    /** A14: an ordinary chat copy keeps its usual lock-screen version (app and count). */
    @Test fun a14_ordinaryCopy_keepsItsLockScreenVersion() {
        val s = inShade(sbn("Asha", "Are we still on for dinner tonight?"))
        handle(s)
        val r = row(s.key)
        val copy = nm.activeNotifications.first { it.notification.extras.getLongArray(RelayPoster.EXTRA_IDS)?.contains(r.id) == true }
        assertTrue(copy.notification.publicVersion?.extras?.getCharSequence(Notification.EXTRA_TEXT) != null)
    }

    /** A14 §2.1: every collected app moves after the switch-on. */
    @Test fun a14_anAppNeverToggled_isRelayed() {
        val s = inShade(sbn("Order", "Your order has shipped and arrives tomorrow", p = "com.synthetic.never.toggled", category = null))
        handle(s)
        val r = row(s.key)
        assertEquals(ShadeReaction.RELAYED_BY_RIYO, r.reaction)
        assertEquals(1, copiesCarrying(r.id))
        assertFalse(s.key in shadeKeys())
    }

    /** A14: "Don't collect" = neither collected nor relayed. */
    @Test fun a14_dontCollect_isNeitherCollectedNorRelayed() {
        val excluded = "com.synthetic.dont.collect"
        runBlocking { c.repository.applyAppRule(excluded, "Excluded", null, com.riyo.app.domain.engine.AppAttention.NORMAL, collect = false) }
        try {
            val s = inShade(sbn("Order", "Your order has shipped and arrives tomorrow", p = excluded, category = null))
            handle(s)
            assertTrue("stays in the shade", s.key in shadeKeys())
            assertTrue("not stored", rows().none { it.key == s.key })
            assertEquals("no copy for it", 0, nm.activeNotifications.count { it.notification.extras.getString(RelayPoster.EXTRA_PKG) == excluded })
        } finally { runBlocking { c.repository.removeAppRules(excluded) } }
    }

    /** A14 (b): what Android does not let a listener remove stays (FLAG_NO_CLEAR, a ringing alarm, a ringing call). */
    @Test fun a14b_nonRemovable_staysOnThePhone() {
        val noClear = sbn("Asha", "Are we still on for dinner tonight?").also { it.notification.flags = it.notification.flags or Notification.FLAG_NO_CLEAR }
        inShade(noClear); handle(noClear)
        assertKeptOnThePhone(noClear, "FLAG_NO_CLEAR")
        val alarm = inShade(sbn("Alarm", "Wake up 7:00", category = Notification.CATEGORY_ALARM))
        handle(alarm)
        assertKeptOnThePhone(alarm, "ringing alarm")
        val call = inShade(sbn("Asha", "Incoming voice call", category = Notification.CATEGORY_CALL))
        handle(call)
        assertKeptOnThePhone(call, "ringing call")
    }

    // ------------------------------------------------------------------ OWNER-A14-DECISIONS-1015

    private fun switchedOnAt(at: Long) = runBlocking { c.settings.setRelayOnSinceForTests(at) }

    /** (2) An upgrade with items already in the shade: none of them is relayed, by the first catch-up or later. */
    @Test fun r2_upgrade_itemsAlreadyInTheShade_areLeftAlone() {
        val before = (1..5).map { inShade(sbn("Person $it", "Message number $it about the weekend", postTime = System.currentTimeMillis() - 120_000L)) }
        switchedOnAt(System.currentTimeMillis() - 60_000L)                      // the upgrade: relay switched on after they arrived
        reconcile()
        before.forEach { assertKeptOnThePhone(it, "already in the shade at the switch") }
        reconcile()                                                             // a later reconnect
        before.forEach { assertKeptOnThePhone(it, "still left alone") }
    }

    /** (2) A post after the switch is relayed. */
    @Test fun r2_aNewPostAfterTheSwitch_isRelayed() {
        switchedOnAt(System.currentTimeMillis() - 120_000L)
        val s = inShade(sbn("Asha", "Are we still on for dinner tonight?", postTime = System.currentTimeMillis() - 1_000L))
        handle(s)
        assertFalse(s.key in shadeKeys())
        assertEquals(1, copiesCarrying(row(s.key).id))
    }

    /** (2) A reconnect catch-up: what arrived after the switch while Riyo was away is new and relayed; what came before is left. */
    @Test fun r2_reconnectCatchUp_afterTheSwitch_relayed_beforeIt_left() {
        switchedOnAt(System.currentTimeMillis() - 600_000L)
        val old = inShade(sbn("Ravi", "Sent the slides last night", postTime = System.currentTimeMillis() - 900_000L))
        val fresh = inShade(sbn("Mina", "Lunch was lovely, thank you", postTime = System.currentTimeMillis() - 60_000L))
        reconcile()
        assertKeptOnThePhone(old, "posted before the switch")
        assertFalse("posted after the switch, while away: relayed", fresh.key in shadeKeys())
        assertEquals(1, copiesCarrying(row(fresh.key).id))
    }

    /** Signed §2.2(b), OWNER-A14-APPHIDDEN-1015: an app hiding its own text is not Android redaction, so it moves (API 34 here). */
    @Test fun s2b_appHiddenText_moves() {
        val s = inShade(sbn("WhatsApp", "Contents hidden", category = null))
        handle(s)
        assertFalse("moved", s.key in shadeKeys())
        assertEquals(1, copiesCarrying(row(s.key).id))
    }

    /** (3) A failed payment is an alerting copy, not silenced even though the app already sounded; private lock screen. */
    @Test fun r3_failedPayment_alwaysAnAlertingCopy() {
        AppLoudness.record("com.phonepe.app", true)                              // the app already pings (relay §1.3 would silence)
        try { failedPaymentAlerts() } finally { AppLoudness.clear() }
    }

    private fun failedPaymentAlerts() {
        // Reading R1: from a payment app (PhonePe).
        val s = inShade(sbn("PhonePe", "Your payment of Rs 999 to Amazon failed.", p = "com.phonepe.app", category = null))
        handle(s)
        val r = row(s.key)
        assertFalse(s.key in shadeKeys())
        val copy = nm.activeNotifications.first { it.notification.extras.getLongArray(RelayPoster.EXTRA_IDS)?.contains(r.id) == true }
        assertTrue("an alert copy: ${copy.tag}", copy.tag!!.startsWith(RelayPoster.ALERT_PREFIX))
        assertEquals(RelayPoster.CHANNEL_ALERT, copy.notification.channelId)
        assertEquals("not silenced", null, copy.notification.group)
        // T2 (AD-13, AC-R5): the alert's lock-screen version is the app and a count, never the kind ("Payment failed").
        assertEquals("1 update waiting in Riyo", copy.notification.publicVersion!!.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString())
    }

    /** (4) Consequential buttons: the actionable original stays. Reply-only chats are still relayed. */
    @Test fun r4_approveDecline_staysOnThePhone_replyOnly_isRelayed() {
        val approve = sbn("Bank", "Approve login from a new device?", category = null)
        val pi = android.app.PendingIntent.getBroadcast(app, 0, android.content.Intent("x"), android.app.PendingIntent.FLAG_IMMUTABLE)
        approve.notification.actions = arrayOf(Notification.Action.Builder(null, "Approve", pi).build(), Notification.Action.Builder(null, "Decline", pi).build())
        inShade(approve); handle(approve)
        assertKeptOnThePhone(approve, "Approve / Decline")
        val chat = sbn("Asha", "Are we still on for dinner tonight?")
        chat.notification.actions = arrayOf(Notification.Action.Builder(null, "Reply", pi)
            .addRemoteInput(android.app.RemoteInput.Builder("reply").build()).setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY).build())
        inShade(chat); handle(chat)
        assertFalse("reply only: relayed", chat.key in shadeKeys())
    }

    /** A copy is never less private than its original: a SECRET original gives a SECRET copy; otherwise PRIVATE, counts only. */
    /** Signed §2.6: a secret original that alerts gets a secret copy. */
    @Test fun privacy_secretOriginal_alerting_secretCopy() {
        val secret = sbn("PhonePe", "Your payment of Rs 999 to Amazon failed.", p = "com.phonepe.app", category = null)
        secret.notification.visibility = Notification.VISIBILITY_SECRET
        inShade(secret); handle(secret)
        val r = row(secret.key)
        val copy = nm.activeNotifications.first { it.notification.extras.getLongArray(RelayPoster.EXTRA_IDS)?.contains(r.id) == true }
        assertTrue(copy.tag!!.startsWith(RelayPoster.ALERT_PREFIX))
        assertEquals(Notification.VISIBILITY_SECRET, copy.notification.visibility)
    }

    /** Signed §2.6: a secret original that is only counted is counted in the summary's lock-screen version without its app name. */
    @Test fun privacy_secretOriginal_quiet_countedWithoutItsAppName() {
        val secret = sbn("Asha", "Are we still on for dinner tonight?")
        secret.notification.visibility = Notification.VISIBILITY_SECRET
        inShade(secret); handle(secret)
        val r = row(secret.key)
        val copy = nm.activeNotifications.first { it.notification.extras.getLongArray(RelayPoster.EXTRA_IDS)?.contains(r.id) == true }
        assertEquals(RelayPoster.DASHBOARD_TAG, copy.tag)
        val pub = copy.notification.publicVersion!!.extras
        assertEquals("no claim, no count (0.57.2 Q2)", "Riyo", pub.getCharSequence(Notification.EXTRA_TEXT)?.toString())
        assertFalse("no app name", listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT).any { pub.getCharSequence(it)?.toString()?.contains(r.appName) == true })
    }

    @Test fun privacy_ordinaryOriginal_privateCopy_countOnly() {
        val other = inShade(sbn("Ravi", "Can you send the slides before the call?", p = "com.synthetic.relay.two"))
        handle(other)
        val o = row(other.key)
        val c2 = nm.activeNotifications.first { it.notification.extras.getLongArray(RelayPoster.EXTRA_IDS)?.contains(o.id) == true }
        assertEquals(Notification.VISIBILITY_PRIVATE, c2.notification.visibility)
        assertEquals("no claim, no count (0.57.2 Q2)", "Riyo", c2.notification.publicVersion!!.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString())
        assertFalse("no type line", c2.notification.publicVersion!!.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("message"))
    }

    /** Emergency and OS security packages stay on the shade. */
    @Test fun keepList_cellBroadcast_staysOnThePhone() {
        val s = inShade(sbn("Emergency alert", "Severe weather warning for your area", p = "com.google.android.cellbroadcastreceiver", category = null))
        handle(s)
        assertTrue(s.key in shadeKeys())
        assertEquals(0, nm.activeNotifications.count { it.notification.extras.getString(RelayPoster.EXTRA_PKG) == s.packageName })
    }

    /** §2.9: before the switch-on (the notice acknowledged) nothing moves, whatever was chosen before A14. */
    @Test fun s9_beforeTheSwitchOn_nothingMoves() {
        runBlocking { c.settings.setRelayOnSinceForTests(null); c.settings.setRiyoOnly(pkg, true) }
        try {
            val s = inShade(sbn("Asha", "Are we still on for dinner tonight?"))
            runBlocking { listener.handleForTests(s, live = true) }               // not through handle(): it would switch relay back on
            assertKeptOnThePhone(s, "not switched on")
        } finally { runBlocking { c.settings.setRiyoOnly(pkg, false) } }
    }

    /** §2.3: a re-post with new content after the switch-on moves with its full current content; an unchanged one stays. */
    @Test fun s3_repostWithNewContent_movesWithItsFullContent_unchangedStays() {
        val t0 = System.currentTimeMillis()
        switchedOnAt(t0 - 60_000L)
        val first = inShade(sbn("Asha", "Are we still on for dinner tonight?", id = 4242, postTime = t0 - 120_000L))
        handle(first)
        assertKeptOnThePhone(first, "on the shade at the switch-on")
        handle(first)                                                           // the same content posted again: still the old event
        assertKeptOnThePhone(first, "re-posted unchanged")
        val again = inShade(sbn("Asha", "Also, can you bring the cake?", id = 4242, postTime = t0 - 1_000L))   // same key, new message
        handle(again)
        // (The shadow shade lists the key twice here, once per post; Android would show one. Judged on the rows and copies.)
        // Android's re-post replaces the notification: its current content is the new post, which a copy carries; the earlier
        // row under the key is no longer shown separately and is marked with the key (existing markRelayed behaviour).
        val newRow = row2(rows().filter { it.key == again.key }.maxOf { it.id })
        assertEquals("the re-post moved", ShadeReaction.RELAYED_BY_RIYO, newRow.reaction)
        assertEquals("a copy carries its current content", 1, copiesCarrying(newRow.id))
    }

    /** §2.10: Riyo's own alert channel page, for letting alerts through Do Not Disturb (the intent only; opening it is the user's tap). */
    @Test fun s10_dndGuide_opensRiyosAlertChannelPage() {
        val i = AccessReader.channelSettingsIntent(app.packageName, RelayPoster.CHANNEL_ALERT)
        assertEquals(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, i.action)
        assertEquals(app.packageName, i.getStringExtra(Settings.EXTRA_APP_PACKAGE))
        assertEquals(RelayPoster.CHANNEL_ALERT, i.getStringExtra(Settings.EXTRA_CHANNEL_ID))
    }

    // ------------------------------------------------------------------ Phase 2 review of fb11067

    /** C3: a paused media notification (media session extra, no transport category, not ongoing) stays. */
    @Test fun c3_pausedMedia_staysOnThePhone() {
        val m = sbn("Song title", "Artist", category = null)
        m.notification.extras.putParcelable(Notification.EXTRA_MEDIA_SESSION, Bundle())
        inShade(m); handle(m)
        assertKeptOnThePhone(m, "paused media")
    }

    /** C3: a download with a progress bar (no progress category, not ongoing) stays. */
    @Test fun c3_progressBar_staysOnThePhone() {
        val b = NotificationCompat.Builder(app, "c").setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Downloading report.pdf").setContentText("40%").setProgress(100, 40, false)
        @Suppress("DEPRECATION")
        val d = StatusBarNotification(pkg, pkg, nextId++, null, Process.myUid(), 0, 0, b.build(), Process.myUserHandle(), System.currentTimeMillis() - 60_000L)
        inShade(d); handle(d)
        assertKeptOnThePhone(d, "progress bar")
    }

    /** Device precondition: at connect, one content-free line says which redaction mechanism works here. */
    @Test fun redactionSignal_loggedAtConnect_contentFree() {
        val before = PilotLog.read().size
        listener.onListenerConnected()
        val lines = PilotLog.read().drop(before).filter { it.kind == "redaction_signal" }
        assertEquals(1, lines.size)
        assertTrue("one of flag|strings|none, nothing else: ${lines[0].detail}", lines[0].detail in setOf("flag", "strings", "none"))
    }

    // ------------------------------------------------------------------ MC-5 rehearsal defects (FABLE-REHEARSAL-0416)

    private fun bankSbn(p: String, title: String, text: String): StatusBarNotification {
        val b = NotificationCompat.Builder(app, "posts").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
        @Suppress("DEPRECATION")
        return StatusBarNotification(p, p, nextId++, null, Process.myUid(), 0, 0, b.build(), Process.myUserHandle(), System.currentTimeMillis() - 30_000L)
    }

    private fun assertAlertCopyThenTidied(s: StatusBarNotification, what: String, pilotBefore: Int, logsBefore: Int) {
        val r = row(s.key)
        val why = diagnosis(r, pilotBefore, logsBefore)
        val copy = nm.activeNotifications.firstOrNull { it.notification.extras.getLongArray(RelayPoster.EXTRA_IDS)?.contains(r.id) == true }
        assertTrue("$what: an ALERT copy carries it; $why", copy?.tag?.startsWith(RelayPoster.ALERT_PREFIX) == true)
        assertEquals("$what: on Riyo's alert channel", RelayPoster.CHANNEL_ALERT, copy!!.notification.channelId)
        assertEquals("$what: marked as an alert relay; $why", NotificationRepository.RELAY_ALERT, relayState(r.id))
        assertEquals("$what: committed; $why", ShadeReaction.RELAYED_BY_RIYO, r.reaction)
        assertFalse("$what: the original is tidied after the copy is confirmed (MC-1); $why", s.key in shadeKeys())
    }

    /** D1: a payment app's failed payment ("… will be refunded") after the switch-on: an ALERT copy carries it, then the original goes. */
    @Test fun d1_paymentAppFailedPayment_alertCopyPosted_thenOriginalTidied() {
        AppLoudness.record("net.one97.paytm", true)                             // the app pinged (emulator: importance DEFAULT)
        try {
            val s = inShade(bankSbn("net.one97.paytm", "Payment failed",
                "Your payment of Rs 499 to Airtel Prepaid failed. Any amount debited will be refunded in 3-5 days."))
            val pilotBefore = PilotLog.read().size; val logsBefore = org.robolectric.shadows.ShadowLog.getLogs().size
            handle(s)
            assertAlertCopyThenTidied(s, "Paytm failed payment", pilotBefore, logsBefore)
        } finally { AppLoudness.clear() }
    }

    /** D2: a card's failed payment from the bank's own app alerts (§2.4(iii)); it is not held as a bill (§2.8). */
    @Test fun d2_bankAppCardFailedPayment_alertCopyPosted_notKeptAsABill() {
        val s = inShade(bankSbn("com.snapwork.hdfc", "HDFC Bank", "Payment of Rs 1,999 on your HDFC card at NETFLIX failed due to insufficient balance."))
        val pilotBefore = PilotLog.read().size; val logsBefore = org.robolectric.shadows.ShadowLog.getLogs().size
        handle(s)
        assertAlertCopyThenTidied(s, "HDFC card failed payment", pilotBefore, logsBefore)
    }

    /** D2: every KEEP decision logs one content-free reason line (the A14 clause code), right after the decision. */
    @Test fun d2_everyKeep_logsAContentFreeClause() {
        val cases = listOf(
            bankSbn("com.sbi.lotusintouch", "SBI", "739104 is your OTP for login. Valid for 5 mins. Do not share.") to "2.2a_code",
            bankSbn("net.one97.paytm", "Water bill", "Your water bill of Rs 640 is due on 20-Oct. Pay via UPI to avoid a late fee.") to "2.8_bill",
            sbn("Emergency alert", "Severe weather warning for your area", p = "com.google.android.cellbroadcastreceiver", category = null) to "2.2e_protected_source",
        )
        cases.forEach { (s, clause) ->
            inShade(s)
            val before = PilotLog.read().size
            handle(s)
            val lines = PilotLog.read().drop(before).filter { it.kind.startsWith("relay") }.map { "${it.kind}:${it.detail}" }
            assertEquals("${s.packageName}: $lines", listOf("relay:KEEP_ON_PHONE", "relay_keep:$clause"), lines)
            assertKeptOnThePhone(s, clause)
        }
    }

    /**
     * Ruling OWNER-MC5-SWITCHON-RULINGS-1016 (3), end to end: a bill's "Pay now" button no longer keeps it by §2.2(c); it stays by
     * §2.8 (bills wait for OD-1) and the keep line says so. A Truecaller "Block" no longer keeps a notification: it moves. A UPI
     * request's "Pay" still keeps it (§2.2(c), control).
     */
    @Test fun ruling3_billPayNow_keptAsABill_truecallerBlock_moves_upiPay_stays() {
        val pi = android.app.PendingIntent.getBroadcast(app, 0, android.content.Intent("x"), android.app.PendingIntent.FLAG_IMMUTABLE)
        fun withActions(s: StatusBarNotification, vararg labels: String) =
            s.also { it.notification.actions = labels.map { l -> Notification.Action.Builder(null, l, pi).build() }.toTypedArray() }
        fun relayLines(s: StatusBarNotification): List<String> {
            inShade(s)
            val before = PilotLog.read().size
            handle(s)
            return PilotLog.read().drop(before).filter { it.kind.startsWith("relay") }.map { "${it.kind}:${it.detail}" }
        }
        val bill = withActions(bankSbn("net.one97.paytm", "Water bill", "Your water bill of Rs 640 is due on 20-Oct. Pay now to avoid a late fee."), "Pay now")
        assertEquals(listOf("relay:KEEP_ON_PHONE", "relay_keep:2.8_bill"), relayLines(bill))
        assertKeptOnThePhone(bill, "bill with Pay now")
        val spam = withActions(sbn("Likely spam: +91 98765 43210", "Identified as spam by 2,345 people", p = "com.truecaller", category = null), "Block")
        relayLines(spam)
        assertFalse("Truecaller Block: moved", spam.key in shadeKeys())
        val upi = withActions(bankSbn("com.google.android.apps.nbu.paisa.user", "Ravi", "Ravi has requested Rs 500 from you"), "Pay", "Decline")
        assertEquals(listOf("relay:KEEP_ON_PHONE", "relay_keep:2.2c_action"), relayLines(upi))
        assertKeptOnThePhone(upi, "UPI request with Pay")
    }

    /**
     * D3: a second delivery of the same post (two listener bindings after install -r) decided before the first committed must
     * not post a second alert: the hourly alert count stays 1 and the copy carries the item once.
     */
    @Test fun d3_aStaleSecondAlertDelivery_postsNoSecondAlert() {
        val s = inShade(bankSbn("com.phonepe.app", "PhonePe", "Your payment of Rs 999 to Amazon failed."))
        handle(s)
        val r = row(s.key)
        assertEquals("first delivery: one alert", 1, c.relay.limits(r).first)
        // The second binding's decision was ALERT too (made before the first marked the row): it reaches the poster again.
        val again = runBlocking { c.relay.deliver(r, com.riyo.app.domain.engine.RelayKind.ALERT) { c.repository.markRelayed(s.key, alert = true).isNotEmpty() } }
        assertFalse("the duplicate is not a new delivery", again)
        assertEquals("no second alert (no second ping, hourly budget used once)", 1, c.relay.limits(r).first)
        assertEquals("still one copy carrying it", 1, copiesCarrying(r.id))
        assertEquals(NotificationRepository.RELAY_ALERT, relayState(r.id))
    }

    /** D3: Android delivering the same post twice (two bindings) is handled once: one decision, one copy, no doubled lines. */
    @Test fun d3_theSamePostDeliveredTwice_isHandledOnce() {
        ensureSettings("before d3")
        val s = inShade(sbn("Asha", "Are we still on for dinner tonight?"))
        val before = PilotLog.read().size
        listener.onNotificationPosted(s)
        listener.onNotificationPosted(s)                                         // the second binding's delivery of the same post
        runBlocking { withTimeout(10_000) { while (PilotLog.read().drop(before).none { it.kind == "relay_posted" }) kotlinx.coroutines.delay(25) } }
        runBlocking { kotlinx.coroutines.delay(1_500) }
        val decisions = PilotLog.read().drop(before).filter { it.kind == "relay" }
        assertEquals("one decision: ${PilotLog.read().drop(before).map { it.kind + ":" + it.detail }}", 1, decisions.size)
        assertEquals(1, copiesCarrying(row(s.key).id))
    }

    /**
     * D4 (diagnostic; root cause not established): the same post (same key and Android post time) read with different words
     * logs one content-free line, so the next rehearsal shows whether the duplicate History row is one post read two ways.
     */
    @Test fun d4_samePostReadWithDifferentText_logsAContentFreeLine() {
        val t = System.currentTimeMillis() - 30_000L
        val first = sbn("Sensitive notification content hidden", "Sensitive notification content hidden", id = 4343, category = null, postTime = t)
        handle(first)
        val before = PilotLog.read().size
        val again = sbn("Electricity bill", "Your electricity bill of Rs 2,340 is due on 20-Oct.", id = 4343, category = null, postTime = t)
        runBlocking { listener.handleForTests(again, live = false) }
        val lines = PilotLog.read().drop(before).filter { it.kind == "ingest_same_post_new_text" }.map { it.detail }
        assertEquals(listOf("catch_up"), lines)
        val unrelated = PilotLog.read().size
        handle(sbn("Asha", "Are we still on for dinner tonight?"))
        assertTrue("an ordinary new post logs nothing", PilotLog.read().drop(unrelated).none { it.kind == "ingest_same_post_new_text" })
    }

    // ------------------------------------------------------------------ N2 (Phase 2 review of c89228b)

    /**
     * The same post (key and post time) delivered twice with different text (D4 suspicion: one binding read it redacted): the
     * first still wins and the second is still dropped, and one content-free line per connection records the difference.
     */
    @Test fun n2_twiceDeliveredWithDifferentText_logsOneContentFreeLine() {
        LiveDeliveries.clearForTests()
        val before = PilotLog.read().size
        val first = sbn("Asha", "Are we still on for dinner tonight?")
        @Suppress("DEPRECATION")
        fun copy(title: String, text: String): StatusBarNotification {
            val n = NotificationCompat.Builder(app, "c").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(title).setContentText(text)
                .setCategory(Notification.CATEGORY_MESSAGE).build()
            return StatusBarNotification(first.packageName, first.opPkg, first.id, first.tag, first.uid, 0, 0, n, first.user, first.postTime)
        }
        listener.onNotificationPosted(first)
        listener.onNotificationPosted(copy("Asha", "Contents hidden"))           // the other binding, redacted
        listener.onNotificationPosted(copy("Asha", "New message"))               // again: still one line this connection
        listener.onNotificationPosted(copy("Asha", "Are we still on for dinner tonight?"))   // a plain duplicate
        settle()
        val lines = PilotLog.read().drop(before)
        val differs = lines.filter { it.kind == "post_delivered_twice_text_differs" }
        assertEquals("one line per connection: $lines", 1, differs.size)
        assertEquals("content-free", "", differs.single().detail)
        listOf(pkg, "com.synthetic", first.key, "Asha", "dinner", "hidden", "New message").forEach { leak ->
            assertTrue("no content in the log: $lines", lines.none { it.detail.contains(leak, ignoreCase = true) || it.kind.contains(leak, ignoreCase = true) })
        }
        assertEquals("post_delivered_twice still logged once per connection", 1, lines.count { it.kind == "post_delivered_twice" })
        runBlocking { withTimeout(20_000) { while (rows().none { it.key == first.key }) kotlinx.coroutines.delay(25) } }
        assertEquals("the first delivery wins (stored once, its own text)", listOf("Are we still on for dinner tonight?"),
            rows().filter { it.key == first.key }.map { it.text })
        LiveDeliveries.clearForTests()
    }
}
