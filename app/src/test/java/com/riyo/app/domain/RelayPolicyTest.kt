package com.riyo.app.domain

import com.riyo.app.domain.engine.RelayBundle
import com.riyo.app.domain.engine.RelayContext
import com.riyo.app.domain.engine.RelayKind
import com.riyo.app.domain.engine.RelayPolicy
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import com.riyo.app.domain.model.ShadeReaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** docs/RIYO_RELAY_ALGORITHM.md §2, §7, §9: one test per case, synthetic notifications only. */
class RelayPolicyTest {
    private val now = 1_800_000_000_000L
    private val wa = "com.whatsapp"

    private fun n(
        title: String = "Asha", text: String = "Are we still on for dinner?", sender: String? = "Asha",
        level: PriorityLevel = PriorityLevel.NORMAL, group: Boolean = false, pkg: String = wa, at: Long = now - 30_000L,
        demo: Boolean = false, pinned: Boolean = false, reaction: ShadeReaction = ShadeReaction.NONE, id: Long = 1,
    ) = RiyoNotification(id, "k$id", pkg, "WhatsApp", title, text, sender, at, Category.PERSONAL, 50, level, emptyList(),
        isRead = false, isPinned = pinned, feedback = 0, isDemo = demo, reaction = reaction, isGroupConversation = group)

    private fun ctx(
        relayAll: Boolean = false, apps: Set<String> = setOf(wa), missed: Boolean = false, canNotify: Boolean = true,
        mode: AttentionMode = AttentionMode.NORMAL, rules: List<Rule> = emptyList(), cat: String? = "msg", ongoing: Boolean = false,
        shares: Boolean = false, alerts: Int = 0, lastForChat: Long? = null,
    ) = RelayContext(relayAll, apps, missed, canNotify, mode, rules, cat, ongoing, shares, alerts, lastForChat, now)

    private fun kind(n: RiyoNotification, c: RelayContext = ctx()) = RelayPolicy.decide(n, c).kind
    private val ashaFirst = Rule(scope = RuleScope.SENDER, action = RuleAction.PRIORITIZE, packageName = wa, sender = "Asha")

    // R0
    @Test fun r0_relayOffForThisApp_keeps() {
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(), ctx(apps = emptySet())))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(pkg = "org.telegram.messenger")))
        assertEquals("relay all covers every app", RelayKind.BUNDLE, kind(n(pkg = "org.telegram.messenger"), ctx(relayAll = true, apps = emptySet())))
    }

    // R4
    @Test fun r4_demoData_neverRelayed() = assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(demo = true)))

    // R1c: no setting changes it
    @Test fun r1c_incomingWhatsAppCall_alwaysStaysOnThePhone() {
        val call = n(title = "Asha", text = "Incoming voice call")
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(call, ctx(cat = "call")))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(call, ctx(cat = "call", missed = true, relayAll = true, rules = listOf(ashaFirst))))
        assertEquals("ongoing", RelayKind.KEEP_ON_PHONE, kind(n(), ctx(ongoing = true)))
    }

    // R1m
    @Test fun r1m_missedCall_keptUnlessOptedIn_thenAlertForPriority_bundleOtherwise() {
        val missed = n(title = "Missed voice call", text = "Asha")
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(missed, ctx(cat = "missed_call")))
        assertEquals(RelayKind.BUNDLE, kind(missed.copy(level = PriorityLevel.LOW), ctx(cat = "missed_call", missed = true)))
        assertEquals(RelayKind.ALERT, kind(missed, ctx(cat = "missed_call", missed = true, rules = listOf(ashaFirst))))
        assertEquals("regex on a call-category notification", RelayKind.KEEP_ON_PHONE, kind(missed, ctx(cat = "call")))
    }

    // R1
    @Test fun r1_otpInsideAWhatsAppMessage_staysOnThePhone() =
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(title = "WhatsApp", sender = null, text = "Your WhatsApp code is 482-913. Don't share it.")))

    @Test fun r1_pinned_staysOnThePhone() = assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(pinned = true)))

    @Test fun r1_sharesItsNotificationWithSomethingProtected_keeps() = assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(), ctx(shares = true)))

    // R2
    @Test fun r2_riyoCantNotify_keepsEverything() {
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(), ctx(canNotify = false)))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(), ctx(canNotify = false, rules = listOf(ashaFirst))))
    }

    // How loudly
    @Test fun priorityPerson_alerts_andAGroupBundles() {
        assertEquals(RelayKind.ALERT, kind(n(), ctx(rules = listOf(ashaFirst))))
        assertEquals(RelayKind.BUNDLE, kind(n(title = "Family", group = true, sender = "Ravi")))
    }

    @Test fun priorityGroup_alerts_viaAConversationRule() {
        val family = Rule(scope = RuleScope.CONVERSATION, action = RuleAction.PRIORITIZE, packageName = wa, sender = "Family")
        assertEquals(RelayKind.ALERT, kind(n(title = "Family", group = true, sender = "Ravi"), ctx(rules = listOf(family))))
    }

    @Test fun mentionedInAGroup_alerts() =
        assertEquals(RelayKind.ALERT, kind(n(title = "Family", group = true, sender = "Ravi", text = "Ravi mentioned you: dinner at 8?")))

    @Test fun importantDirectMessage_alerts_importantGroupMessage_bundles() {
        assertEquals(RelayKind.ALERT, kind(n(level = PriorityLevel.IMPORTANT)))
        assertEquals(RelayKind.BUNDLE, kind(n(level = PriorityLevel.IMPORTANT, group = true, title = "Family")))
    }

    @Test fun noiseAndRoutineUpdates_quiet_noRiyoNotification() {
        assertEquals(RelayKind.QUIET, kind(n(level = PriorityLevel.NOISE)))
        assertEquals(RelayKind.QUIET, kind(n(level = PriorityLevel.LOW, sender = null, title = "Sale")))
        assertEquals("a low message from a person still bundles", RelayKind.BUNDLE, kind(n(level = PriorityLevel.LOW)))
    }

    // §7 limits
    @Test fun priorityPersonWrites30Times_oneAlert_thenUpdatedQuietly() {
        assertEquals(RelayKind.ALERT, kind(n(), ctx(rules = listOf(ashaFirst))))
        assertEquals(RelayKind.BUNDLE, kind(n(), ctx(rules = listOf(ashaFirst), lastForChat = now - 60_000L)))
        assertEquals("after 5 minutes it may ping again", RelayKind.ALERT, kind(n(), ctx(rules = listOf(ashaFirst), lastForChat = now - 6 * 60_000L)))
    }

    @Test fun hourlyBudget_alertsBecomeBundles() =
        assertEquals(RelayKind.BUNDLE, kind(n(), ctx(rules = listOf(ashaFirst), alerts = RelayPolicy.ALERTS_PER_HOUR)))

    @Test fun somethingThatArrivedAWhileAgo_neverPings() =
        assertEquals(RelayKind.BUNDLE, kind(n(at = now - 20 * 60_000L), ctx(rules = listOf(ashaFirst))))

    // §7 modes
    @Test fun focus_onlyPriorityAndCriticalAlert() {
        assertEquals(RelayKind.BUNDLE, kind(n(level = PriorityLevel.IMPORTANT), ctx(mode = AttentionMode.FOCUS)))
        assertEquals(RelayKind.ALERT, kind(n(), ctx(mode = AttentionMode.FOCUS, rules = listOf(ashaFirst))))
    }

    @Test fun sleep_onlyCriticalAlerts_priorityBundles() {
        assertEquals(RelayKind.BUNDLE, kind(n(), ctx(mode = AttentionMode.SLEEP, rules = listOf(ashaFirst))))
        assertEquals(RelayKind.ALERT, kind(n(level = PriorityLevel.CRITICAL), ctx(mode = AttentionMode.SLEEP)))
    }

    // §9 re-post
    @Test fun appRepostsSomethingAlreadyInRiyo_takenAwayQuietly_noSecondPing() {
        listOf(ShadeReaction.RELAYED_BY_RIYO, ShadeReaction.SEEN_IN_APP, ShadeReaction.CLEARED_BY_RIYO).forEach { r ->
            assertEquals(r.name, RelayKind.QUIET, kind(n(reaction = r), ctx(rules = listOf(ashaFirst))))
        }
    }

    // §3 bundle
    @Test fun busyGroup_oneBundleLine_andTheLockScreenShowsCountsOnly() {
        val msgs = (1..200).map { n(id = it.toLong(), title = "Family group", group = true, sender = "P$it", at = now - it * 1000L) } +
            listOf(n(id = 900, at = now), n(id = 901, title = "Ravi", sender = "Ravi", at = now - 500))
        val v = RelayBundle.of(wa, msgs)!!
        assertEquals(202, v.count)
        assertEquals("Asha, Ravi and 1 other · 202 messages", v.text)
        assertEquals(listOf("Asha", "Ravi", "Family group · 200"), v.lines)
        assertEquals("202 messages waiting in Riyo", v.publicText)
        assertNull("nothing waiting, no bundle", RelayBundle.of(wa, emptyList()))
        assertNull("other apps' items never join", RelayBundle.of("org.telegram.messenger", msgs))
    }
}
