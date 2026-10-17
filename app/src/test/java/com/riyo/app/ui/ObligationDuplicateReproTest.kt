package com.riyo.app.ui

import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.engine.AttentionInputs
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.Dashboard
import com.riyo.app.domain.engine.EventThreads
import com.riyo.app.domain.engine.Horizon
import com.riyo.app.domain.engine.HorizonView
import com.riyo.app.domain.engine.Moment
import com.riyo.app.domain.engine.Obligations
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.Reminder
import com.riyo.app.domain.model.ReminderKind
import com.riyo.app.domain.model.RiyoNotification
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * Reproduction (test only): can ONE dated payment obligation appear on Home twice (NOW and NEXT/LATER), and does the
 * headline count disagree with NOW? Device read 11 Oct 01:25 (docs/OD1_OBSERVATION_2026-10-08.md §7.4): "1 thing needs
 * you · Now 2, next 74, later 4"; NOW = "Messages · Scheduled auto-debit · Critical" + the collapsed YOU card; LATER also
 * listed "Messages · Scheduled auto-debit · 12:00 am".
 *
 * Home is built exactly as the app builds it: Dashboard.build → HomeUiModel.build → HomeFlow.of → Horizon.of, with the
 * same arguments HomeViewModel / HomeScreen pass. The alerts go through the REAL ingestion (classifier + FinancialParser).
 * Synthetic content only: the wording follows BillAutopayChainTest / WidgetCountParityTest (placeholder amounts, UPI
 * ending 0000); every amount here is unique to this file.
 *
 * Invariant (OD-1 + PD-4, docs/CONTRACT_V4_OPEN_DECISIONS.md: "one entry per real bill on Home and in Coming up (the
 * latest alert speaks for it)"): every obligation Riyo recognises ([Obligations.Index] with the user's "Same bill?"
 * answers) is at most ONE object across NOW, NEXT and LATER. Two alerts Riyo could not tell apart (UNSURE, unanswered)
 * are two obligations by design ("two entries are better than a hidden bill").
 *
 * The "Same bill?" answers are passed in memory (as raw pair keys), never written to the process-wide settings store.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ObligationDuplicateReproTest {
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val c get() = app.container
    private val zone: ZoneId = ZoneId.systemDefault()
    /**
     * The device's Wednesday 7 Oct 2026, moved to a recent Wednesday (8 to 14 days before the real today) so that the
     * alerts stay inside observeAll()'s 30-day window, which is cut by the real clock, whatever day the test runs. Day N
     * below is N − 7 days after it; times of day, the weekday and every gap are the device's (labels keep the device's
     * dates).
     */
    private val day7: LocalDate = LocalDate.now(zone).minusDays(8).with(TemporalAdjusters.previousOrSame(DayOfWeek.WEDNESDAY))
    private fun at(day: Int, h: Int, m: Int = 0) = day7.plusDays(day - 7L).atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private val due = day7.plusDays(3)                               // the device's 10 Oct
    private val nextDue = due.plusMonths(1)                          // the device's 10 Nov: the next debit
    private fun LocalDate.slashed() = format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))     // as IDFC writes it
    private fun LocalDate.dashed() = format(DateTimeFormatter.ofPattern("dd-MM-yy"))        // as RBL writes it
    private val MESSAGES = "com.google.android.apps.messaging"; private val AMAZON = "in.amazon.mShop.android.shopping"

    @After fun stop() { runCatching { c.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() } }

    // ------------------------------------------------------------------------------------------------------ fixtures
    private fun amazon(amount: Int, posted: Long, key: String = "dup-amazon-$amount") = RawNotification(key, AMAZON, "Amazon",
        "Your AutoPay for Mobile Recharge will happen in the next 24 hours.",
        "Your payment of INR $amount towards Mobile Recharge is due on ${due.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH))} and will be automatically paid from the UPI ending in 0000. Please keep sufficient funds in your account.",
        postedAt = posted)
    private fun idfc(amount: Int, posted: Long, date: String = due.slashed(), key: String = "dup-idfc-$amount-$posted") = RawNotification(key, MESSAGES, "Messages", "JM-IDFCFB-S",
        "Your account will be debited with Rs $amount towards Amazon India for the Jio on $date. Pause mandate to stop execution. IDFC FIRST Bank",
        postedAt = posted)
    private fun rbl(amount: Int, posted: Long, prefix: String = "", key: String = "dup-rbl-$amount-$posted", sender: String? = null) = RawNotification(key, MESSAGES, "Messages", "JD-RBLBNK-S",
        "${prefix}Dear Customer, your A/C will be debited for Rs $amount for the Jio mandate to Amazon India on ${due.dashed()}. Kind Regards, Amazon -RBL bank",
        postedAt = posted, sender = sender)
    /** The PD-4 chain as in BillAutopayChainTest: Amazon 7 Oct 21:00, IDFC 8 Oct 00:00 ("12:00 am"), RBL 7 Oct 22:00. */
    private fun chain(amount: Int) = listOf(amazon(amount, at(7, 21)), idfc(amount, at(8, 0)), rbl(amount, at(7, 22)))

    private suspend fun ingest(raws: List<RawNotification>): List<RiyoNotification> {
        raws.forEach { assertNotNull("ingested: ${it.key}", c.repository.ingest(it)) }
        val all = c.repository.observeAll().first()
        return raws.map { r -> all.filter { it.title == r.title && it.text == r.text }.maxBy { it.id } }
    }
    private suspend fun everything() = c.repository.observeAll().first()

    // ------------------------------------------------------------------------------------- Home, exactly as the app
    class Home(val bands: List<FlowBand>, val horizon: HorizonView, val ui: HomeUiState, val index: Obligations.Index) {
        val objects get() = bands.flatMap { it.objects }
        fun describe() = bands.joinToString(" | ") { b -> "${b.zone}: " + b.objects.joinToString("; ") { "${it.kind} ${it.appName} · ${it.title} · ${it.meta}${if (it.needsYou) " (needs you)" else ""} [lead ${it.leadId}]" } } +
            " || headline \"${horizon.centre}\" · Now ${horizon.now}, next ${horizon.next}, later ${horizon.later}"
    }

    /** The app's Home on [now] from the rows the phone would have by then. [links]: raw pair key → the user's answer. */
    private suspend fun home(rows: List<RiyoNotification>, now: Long, links: Map<String, Boolean> = emptyMap(), reminders: Map<Long, Reminder> = emptyMap()): Home {
        val all = rows.filter { it.postedAt <= now }
        val settings = c.settings.current()
        val billLinks: (String) -> Boolean? = { raw -> links[raw] }
        val known = AttentionInputs.known(c.repository.observeRules().first())
        // HomeViewModel.state
        val snap = Dashboard.build(all, now, zone, mode = ModeContext.NORMAL, reminders = reminders, billLinks = billLinks, known = known)
        // HomeViewModel.ui
        val ui = HomeUiModel.build(snap, all, now, { "t" }, "g", "u", AttentionMode.NORMAL, Protection.ON, null,
            model = AttentionInputs.model(all, now, settings), moment = Moment(AttentionMode.NORMAL), zone = zone,
            snoozed = reminders.filterValues { it.kind == ReminderKind.SNOOZE && !it.isDue(now) }.keys, billLinks = billLinks)
        // HomeScreen
        val current = ui.live.filter { Horizon.isNow(it) }
        val approaching = ui.live.filter { !Horizon.isNow(it) }
        val bands = HomeFlow.of(current, approaching, ui.urgent, ui.waiting, ui.people, ui.upcoming, ui.asks, emptyList(),
            routines = emptyList(), now = now, zone = zone)
        val critical = ui.urgent.count { AttentionPlanner.isSafetyCritical(it.lead) }
        val urgentShown = Horizon.standalone(ui.urgent.map { it.thread.ids }, current).size
        val horizon = Horizon.of(ui.urgent.size, critical, current, ui.people.size, bands[1].objects.size, ui.held?.count ?: 0,
            folded = ui.urgent.size - urgentShown, invites = 0, worth = bands[2].objects.size,
            needsYou = HomeFlow.needsYou(bands), allClearAllowed = true)
            .copy(now = bands[0].objects.size, next = bands[1].objects.size, later = bands[2].objects.size, kept = 0)
        return Home(bands, horizon, ui, Obligations.Index(all, zone, billLinks))
    }

    /** Every Home object that speaks for one of [members] (its lead, or any notification of its thread). */
    private fun objectsOf(h: Home, members: Collection<RiyoNotification>): List<FlowObject> {
        val ids = members.map { it.id }.toSet()
        return h.objects.filter { o -> (listOfNotNull(o.leadId) + o.thread?.thread?.ids.orEmpty()).any { it in ids } }
    }

    /** OD-1 / PD-4: each obligation Riyo recognises is at most one object across all zones. Returns objects per obligation. */
    private fun assertOneObjectPerObligation(h: Home, rows: List<RiyoNotification>, now: Long, label: String): Map<Long, List<FlowObject>> {
        val groups = rows.filter { it.postedAt <= now }.mapNotNull { n -> h.index.groupOf(n)?.let { it to n } }.groupBy({ it.first }, { it.second })
        val per = groups.mapValues { (_, members) -> objectsOf(h, members) }
        per.forEach { (g, objs) ->
            assertTrue("$label: obligation $g (rows ${groups[g]!!.map { it.id }}) is ${objs.size} objects, at most one allowed. Home: ${h.describe()}", objs.size <= 1)
        }
        return per
    }

    /** The headline's number (Horizon centre "N thing(s) need(s) you"), or null when the centre says something else. */
    private fun headlineNumber(h: Home): Int? = Regex("""^(\d+) things? needs? you$""").find(h.horizon.centre)?.groupValues?.get(1)?.toInt()

    /**
     * What the headline counts, as defined (owner 2026-10-11, SharedAttentionCountTest): Home's urgent threads. In PRESENT
     * / STRONG the centre says ui.urgent.size; only in GENTLE (no urgent thread) does it fall back to HomeFlow.needsYou.
     */
    private fun assertHeadlineIsUrgentCount(h: Home, label: String) {
        if (h.ui.urgent.isNotEmpty()) assertEquals("$label: headline = urgent threads. ${h.describe()}", h.ui.urgent.size, headlineNumber(h))
    }

    // ============================================================== (a) one AutoPay, two alerts in one app (Messages)
    @Test fun a_oneAutopay_twoSmsInOneApp_isOneObject_fromTminus1ToTplus2() = runBlocking<Unit> {
        val first = ingest(listOf(rbl(7101, at(7, 22)))).single()
        val reminder = ingest(listOf(rbl(7101, at(9, 22), prefix = "Reminder: "))).single()
        val rows = everything()
        listOf(first, reminder).forEach { assertEquals(EventType.AUTOPAY, it.event?.type); assertEquals(due, Obligations.dueDay(it.event!!.dueAt!!, zone)) }
        assertEquals("one app's own updates: one obligation", Obligations.Index(rows, zone).groupOf(first), Obligations.Index(rows, zone).groupOf(reminder))
        for ((label, now, zoneExpected) in listOf(
            Triple("T-1 (9 Oct 23:00)", at(9, 23), FlowZone.NEXT),
            Triple("T-0 (10 Oct 10:00)", at(10, 10), FlowZone.NOW),
            Triple("T+1 (11 Oct 01:25, the device read)", at(11, 1, 25), FlowZone.NOW),
            Triple("T+2 (12 Oct 10:00)", at(12, 10), FlowZone.NOW),
        )) {
            val h = home(rows, now)
            val per = assertOneObjectPerObligation(h, rows, now, label)
            val obj = per.values.single().single()
            assertEquals("$label: the latest alert speaks for it. ${h.describe()}", reminder.id, obj.leadId)
            assertEquals("$label: ${h.describe()}", zoneExpected, obj.zone)
            assertHeadlineIsUrgentCount(h, label)
        }
    }

    // ============================================================ (b) the PD-4 chain, before and after "Same bill"
    @Test fun b_pd4Chain_unanswered_isThreeObligations_eachOneObject() = runBlocking<Unit> {
        val rows = ingest(chain(7201)).let { everything() }
        for ((label, now) in listOf("T-1" to at(9, 10), "T-0" to at(10, 10), "T+1 01:25" to at(11, 1, 25))) {
            val h = home(rows, now)
            val per = assertOneObjectPerObligation(h, rows, now, "unanswered $label")
            assertEquals("unanswered $label: kept apart until the user answers (PD-4). ${h.describe()}", 3, per.size)
            assertEquals("unanswered $label: three entries. ${h.describe()}", 3, per.values.sumOf { it.size })
            assertHeadlineIsUrgentCount(h, "unanswered $label")
        }
    }

    @Test fun b_pd4Chain_allAnsweredSameBill_isOneObjectEverywhere() = runBlocking<Unit> {
        val rows = ingest(chain(7202)).let { everything() }
        val links = answerAll(rows, at(9, 10), same = true)
        assertTrue("asked at least once", links.isNotEmpty())
        for ((label, now, expected) in listOf(
            Triple("T-1", at(9, 10), FlowZone.NEXT), Triple("T-0", at(10, 10), FlowZone.NOW), Triple("T+1 01:25", at(11, 1, 25), FlowZone.NOW))) {
            val h = home(rows, now, links)
            val per = assertOneObjectPerObligation(h, rows, now, "same bill $label")
            assertEquals("same bill $label: one obligation. ${h.describe()}", 1, per.size)
            val obj = per.values.single().single()
            assertEquals("same bill $label: ${h.describe()}", expected, obj.zone)
            assertEquals("same bill $label: nothing else on Home. ${h.describe()}", 1, h.objects.size)
            assertHeadlineIsUrgentCount(h, "same bill $label")
        }
    }

    /** As the device showed on 9 Oct (§7.2): one Messages alert linked with Amazon, the other still separate. */
    @Test fun b_pd4Chain_partlyAnswered_isTwoObligations_eachOneObject() = runBlocking<Unit> {
        val (a, i, _) = ingest(chain(7203))
        val rows = everything()
        val links = mapOf(Obligations.pairKey(Obligations.evidence(a, zone)!!, Obligations.evidence(i, zone)!!) to true)
        for ((label, now) in listOf("T-1" to at(9, 10), "T-0" to at(10, 10), "T+1 01:25" to at(11, 1, 25))) {
            val h = home(rows, now, links)
            val per = assertOneObjectPerObligation(h, rows, now, "partly answered $label")
            assertEquals("partly answered $label: ${h.describe()}", 2, per.size)
            assertHeadlineIsUrgentCount(h, "partly answered $label")
        }
    }

    /** Answers every "Same bill?" Riyo asks with [same], in memory (raw pair key → answer), until none is left. */
    private fun answerAll(rows: List<RiyoNotification>, now: Long, same: Boolean): Map<String, Boolean> {
        val links = HashMap<String, Boolean>()
        while (true) {
            val q = Obligations.Index(rows.filter { it.postedAt <= now }, zone) { links[it] }.question(now) { it.title } ?: return links
            links[q.pairKey] = same
            check(links.size <= 3) { "asked the same pair again" }
        }
    }

    // ============================== (c) the obligation's newest alert (ComingUp's lead) differs from a planned thread lead
    /**
     * A snooze (or a "remind me") on an EARLIER alert of an obligation, whose time has come, after a newer alert of the
     * same obligation arrived. Repository.setReminder stores the event-thread key exactly like this.
     */
    private fun reminderOn(n: RiyoNotification, rows: List<RiyoNotification>, at: Long, kind: ReminderKind) =
        mapOf(n.id to Reminder(1, n.id, EventThreads.link(rows)[n.id]?.key, at, kind))

    @Ignore("reproduces OBL-DUP-1: a due/ended reminder on an older alert bypasses Obligations.hides in AttentionPlanner.planWithGuard (Attention.kt:160), so the superseded alert and the obligation's latest alert are both planned threads with different leads; HomeFlow's only dedupe is fresh(leadId)")
    @Test fun c_endedSnoozeOnTheOlderAlert_obligationShownOnce() = runBlocking<Unit> {
        val first = ingest(listOf(rbl(7301, at(7, 22)))).single()
        val newer = ingest(listOf(rbl(7301, at(9, 22), prefix = "Reminder: "))).single()
        val rows = everything()
        val snooze = reminderOn(first, rows, at(8, 9), ReminderKind.SNOOZE)       // snoozed until 8 Oct 09:00: long over
        for ((label, now) in listOf("T-1 (9 Oct 23:00)" to at(9, 23), "T-0" to at(10, 10), "T+1 01:25" to at(11, 1, 25))) {
            val h = home(rows, now, reminders = snooze)
            assertOneObjectPerObligation(h, rows, now, "ended snooze on the older alert, $label")
            assertTrue(newer.id > 0)
        }
    }

    @Ignore("reproduces OBL-DUP-1 (REMIND variant): a due 'remind me' on an older alert bypasses Obligations.hides (Attention.kt:160); two threads with different leads, HomeFlow dedupes by leadId only")
    @Test fun c_dueRemindMeOnTheOlderAlert_obligationShownOnce() = runBlocking<Unit> {
        val first = ingest(listOf(rbl(7302, at(7, 22)))).single()
        ingest(listOf(rbl(7302, at(9, 22), prefix = "Reminder: ")))
        val rows = everything()
        val remind = reminderOn(first, rows, at(9, 23, 30), ReminderKind.REMIND)
        val now = at(10, 10)
        assertOneObjectPerObligation(home(rows, now, reminders = remind), rows, now, "due remind-me on the older alert, T-0")
    }

    /** Pins the mechanism behind OBL-DUP-1 (passes today): which objects, which zones, which leads. */
    @Test fun c_mechanism_endedSnoozeOnOlderAlert_givesTwoObjects_currentBehaviour() = runBlocking<Unit> {
        val first = ingest(listOf(rbl(7303, at(7, 22)))).single()
        val newer = ingest(listOf(rbl(7303, at(9, 22), prefix = "Reminder: "))).single()
        val rows = everything()
        val snooze = reminderOn(first, rows, at(8, 9), ReminderKind.SNOOZE)
        assertTrue("the event-thread key does not move the reminder to the newer alert", EventThreads.link(rows)[first.id]?.latest?.id != newer.id)

        // T-1: the older alert (reminder due) is pinned to NOW; the newer one is "Coming up". One bill, NOW + NEXT.
        val t1 = home(rows, at(9, 23), reminders = snooze)
        val o1 = objectsOf(t1, listOf(first, newer))
        assertEquals("T-1: ${t1.describe()}", setOf(first.id to FlowZone.NOW, newer.id to FlowZone.NEXT), o1.map { it.leadId to it.zone }.toSet())
        assertTrue("the planner keeps the superseded alert because its reminder is due", t1.ui.urgent.any { it.lead.id == first.id })
        assertTrue("ComingUp's lead is the latest alert", t1.ui.upcoming.any { it.leadId == newer.id })

        // T-0: both NOW, both threads (the newer one's DUE object folds into its thread by leadId): two NOW cards, one bill.
        val t0 = home(rows, at(10, 10), reminders = snooze)
        val o0 = objectsOf(t0, listOf(first, newer))
        assertEquals("T-0: ${t0.describe()}", 2, o0.size)
        assertTrue("T-0: ${t0.describe()}", o0.all { it.zone == FlowZone.NOW })
        assertEquals("headline counts both: '2 things need you' for one bill", 2, headlineNumber(t0))

        // ✓ Handled on the newer card (in memory) closes the obligation for 10 Oct, yet the older alert stays in NOW:
        // the due reminder bypasses Obligations.hides (isClosed) as well as isSuperseded.
        val handled = rows.map { if (it.id == newer.id) it.copy(state = com.riyo.app.domain.model.AttentionState.HANDLED) else it }
        val th = home(handled, at(10, 10), reminders = snooze)
        assertEquals("after ✓ Handled on the latest alert: ${th.describe()}", listOf(first.id to FlowZone.NOW), objectsOf(th, listOf(first, newer)).map { it.leadId to it.zone })
    }

    /**
     * The device's 11 Oct shape from OBL-DUP-1: the older alert of the obligation (due 10 Oct, its snooze long over) pinned
     * in NOW as "Messages · Scheduled auto-debit · Critical", and the obligation's latest alert (the same app, posted at
     * 00:00 on 11 Oct, a date beyond Coming up's 7 days) as a LATER thread: "Messages · Scheduled auto-debit · <time>".
     * Index says ONE obligation; Home shows two objects. Pinned as current behaviour (passes today).
     */
    @Test fun c_mechanism_deviceShape_nowCriticalThread_plusLaterThread_currentBehaviour() = runBlocking<Unit> {
        val first = ingest(listOf(rbl(7304, at(7, 22)))).single()
        val latest = ingest(listOf(idfc(7304, at(11, 0), date = nextDue.slashed(), key = "dup-idfc-next-7304")
            .copy(title = "JD-RBLBNK-S", text = "Dear Customer, your A/C will be debited for Rs 7304 for the Jio mandate to Amazon India on ${nextDue.dashed()}. Kind Regards, Amazon -RBL bank"))).single()
        val rows = everything()
        val idx = Obligations.Index(rows, zone)
        assertEquals("one obligation (same app, same title: the later date updates it, OD-1)", idx.groupOf(first), idx.groupOf(latest))
        val snooze = reminderOn(first, rows, at(8, 9), ReminderKind.SNOOZE)
        val now = at(11, 1, 25)
        val h = home(rows, now, reminders = snooze)
        val objs = objectsOf(h, listOf(first, latest))
        assertEquals("device shape: ${h.describe()}", listOf(Triple(first.id, FlowZone.NOW, FlowKind.THREAD), Triple(latest.id, FlowZone.LATER, FlowKind.THREAD)),
            objs.map { Triple(it.leadId, it.zone, it.kind) })
        assertTrue(objs.all { it.appName == "Messages" && it.title == "Scheduled auto-debit" })
        assertEquals("headline '1 thing needs you' (the pinned older alert)", 1, headlineNumber(h))
        // Without the stale reminder, the same rows give one object (the latest, LATER).
        val clean = home(rows, now)
        assertEquals("no reminder: ${clean.describe()}", listOf(latest.id to FlowZone.LATER), objectsOf(clean, listOf(first, latest)).map { it.leadId to it.zone })
    }

    // ================================================ (d) the obligation alert also posted as an ordinary message
    /** The same SMS re-posted under a new key (a resync), and as a MessagingStyle conversation (a sender): one object. */
    @Test fun d_sameSmsRepostedAndAsConversation_isOneObject() = runBlocking<Unit> {
        val original = ingest(listOf(rbl(7401, at(9, 8)))).single()
        val reposted = ingest(listOf(rbl(7401, at(9, 8, 5), key = "dup-rbl-repost-7401"))).single()
        val asChat = ingest(listOf(rbl(7401, at(9, 8, 10), key = "dup-rbl-chat-7401", sender = "JD-RBLBNK-S"))).single()
        val rows = everything()
        val idx = Obligations.Index(rows, zone)
        val obligationRows = listOf(original, reposted, asChat).filter { idx.groupOf(it) != null }
        assertEquals("all three are the same obligation: ${listOf(original, reposted, asChat).map { it.event?.type to idx.groupOf(it) }}",
            1, obligationRows.map { idx.groupOf(it) }.toSet().size)
        for ((label, now) in listOf("T-1" to at(9, 10), "T-0" to at(10, 10), "T+1 01:25" to at(11, 1, 25))) {
            val h = home(rows, now)
            assertOneObjectPerObligation(h, rows, now, "re-posted / as conversation, $label")
            assertEquals("$label: and no separate plain message object for it. ${h.describe()}", 1, objectsOf(h, listOf(original, reposted, asChat)).size)
        }
    }

    // ======================================= device reconstruction: a next-cycle notice for a partly linked PD-4 chain
    /**
     * The device's 11 Oct shape without any duplicate: the 9 Oct read (§7.2) showed the Amazon alert linked with one
     * Messages alert and another Messages alert separate. If a new IDFC notice for the NEXT debit arrived at 00:00 on
     * 11 Oct, the linked group's latest alert is now the next cycle (LATER, a thread at "12:00 am" when it is beyond Coming
     * up's 7 days), and the unlinked RBL alert for the 10 Oct debit is NOW (overdue). Two obligations as Riyo sees them,
     * one object each: the invariant holds; whether the 10 Oct occurrence should survive a next-cycle notice is a product
     * question (see the report), not asserted here.
     */
    @Test fun e_nextCycleNotice_partlyLinkedChain_givesNowAndLaterCards_oneObjectEach() = runBlocking<Unit> {
        val (a, i, r) = ingest(chain(7501))
        val next = ingest(listOf(idfc(7501, at(11, 0), date = nextDue.slashed()))).single()
        val rows = everything()
        assertEquals(nextDue, Obligations.dueDay(next.event!!.dueAt!!, zone))
        val links = mapOf(Obligations.pairKey(Obligations.evidence(a, zone)!!, Obligations.evidence(i, zone)!!) to true)
        val now = at(11, 1, 25)
        val h = home(rows, now, links)
        val per = assertOneObjectPerObligation(h, rows, now, "next-cycle notice")
        val idx = h.index
        assertEquals("the next-cycle IDFC notice joins the linked group (same app, same title): ${rows.map { it.id to idx.groupOf(it) }}", idx.groupOf(i), idx.groupOf(next))
        assertEquals(2, per.size)
        val nowCard = objectsOf(h, listOf(r)).single(); val laterCard = objectsOf(h, listOf(a, i, next)).single()
        assertEquals("the 10 Oct debit via the unlinked RBL alert: ${h.describe()}", FlowZone.NOW to FlowKind.THREAD, nowCard.zone to nowCard.kind)
        assertEquals("the next cycle: ${h.describe()}", FlowZone.LATER to FlowKind.THREAD, laterCard.zone to laterCard.kind)
        assertEquals("Scheduled auto-debit", nowCard.title); assertEquals("Scheduled auto-debit", laterCard.title)
        assertEquals("Messages", nowCard.appName); assertEquals("Messages", laterCard.appName)
        assertTrue("the RBL / IDFC pair is never asked (superseded or different dates): ${idx.question(now) { it.title }}", idx.question(now) { it.title } == null)
    }

    // ===================================================================== headline vs NOW cards (what each counts)
    /**
     * The device header "1 thing needs you · Now 2": the headline counts Home's urgent THREADS (owner 2026-10-11); "Now N"
     * counts NOW's objects, which include the YOU card (people waiting, needsYou = true) and invitations. Pinned as current
     * behaviour; no contract defines headline = NOW cards.
     */
    @Test fun headline_countsUrgentThreads_nowCountsAllNowObjects_currentBehaviour() = runBlocking<Unit> {
        ingest(listOf(rbl(7601, at(9, 22))))
        // A person waiting (synthetic row, in memory; ids far from the database's): an Important WhatsApp chat.
        val chat = com.riyo.app.domain.Fixtures.note(level = com.riyo.app.domain.model.PriorityLevel.IMPORTANT, space = com.riyo.app.domain.model.Category.PERSONAL,
            title = "Asha", text = "See you at six", app = "WhatsApp", pkg = "com.whatsapp", sender = "Asha").copy(id = 976_001L, key = "dup-chat-7601", postedAt = at(10, 23, 30))
        val rows = everything() + chat
        val now = at(11, 1, 25)
        val h = home(rows, now)
        assertOneObjectPerObligation(h, rows, now, "with a person waiting")
        assertEquals("one urgent thread (the overdue auto-debit). ${h.describe()}", 1, h.ui.urgent.size)
        assertTrue("a person is waiting (the YOU card). ${h.describe()}", h.ui.people.isNotEmpty())
        assertEquals("headline: '1 thing needs you'. ${h.describe()}", 1, headlineNumber(h))
        assertEquals("Now 2: the auto-debit and the YOU card. ${h.describe()}", listOf(FlowKind.THREAD, FlowKind.WAITING), h.bands[0].objects.map { it.kind })
        assertEquals("Now 2", 2, h.horizon.now)
        assertEquals("HomeFlow.needsYou counts both", 2, HomeFlow.needsYou(h.bands))
    }
}
