package com.riyo.app.domain

import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.domain.engine.DashboardApp
import com.riyo.app.domain.engine.PullDashboard
import com.riyo.app.domain.engine.RelayContext
import com.riyo.app.domain.engine.RelayKind
import com.riyo.app.domain.engine.RelayPolicy
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import com.riyo.app.domain.model.ShadeReaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Contract V4 Decision 1-A (Pull mode, PM-1..PM-9). Synthetic notifications only. */
class PullModeTest {
    private val now = 1_800_000_000_000L
    private val wa = "com.whatsapp"
    private val shop = "com.example.shop"

    private fun n(
        title: String = "Asha", text: String = "Are we still on for dinner?", sender: String? = "Asha",
        level: PriorityLevel = PriorityLevel.NORMAL, pkg: String = wa, codes: Set<Reason> = emptySet(), pinned: Boolean = false,
    ) = RiyoNotification(1, "k1", pkg, "App", title, text, sender, now - 30_000L, Category.PERSONAL, 50, level, emptyList(),
        isRead = false, isPinned = pinned, feedback = 0, isDemo = false, reaction = ShadeReaction.NONE, isGroupConversation = false, reasonCodes = codes)

    private fun ctx(pull: Boolean = true, exceptions: Set<String> = emptySet(), cat: String? = "msg", now0: Boolean = false, off: Set<String> = emptySet()) =
        RelayContext(off, false, true, AttentionMode.NORMAL, emptyList(), cat, false, surfacedNow = now0, now = now, pullMode = pull, pullExceptions = exceptions)

    private fun kind(n: RiyoNotification, c: RelayContext = ctx()) = RelayPolicy.decide(n, c).kind

    /** Pull mode is off by default; A14 (DRAFT): the per-app relay is on by default once the notice is acknowledged (policy level: default-on). */
    @Test fun offByDefault() {
        val s = RiyoSettings()
        assertFalse(s.pullMode); assertTrue(s.pullExceptions.isEmpty())
        assertFalse(s.relayActive); assertFalse(s.relayCovers(wa))
        assertEquals(RelayKind.BUNDLE, kind(n(), ctx(pull = false)))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(), ctx(pull = false, off = setOf(wa))))
    }

    @Test fun everyAppIsCovered_exceptTheExceptions() {
        assertEquals(RelayKind.BUNDLE, kind(n()))
        assertEquals(RelayKind.BUNDLE, kind(n(pkg = "org.installed.later")))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(), ctx(exceptions = setOf(wa))))
        // A14 rev 5 §2.1 (DRAFT): Pull mode, its exceptions and the per-app list are no longer controls; the switch-on decides.
        val s = RiyoSettings(pullMode = true, pullExceptions = setOf(shop), riyoOnlyApps = emptySet())
        assertFalse(s.relayActive); assertFalse(s.relayCovers(wa)); assertFalse(s.relayCovers(shop))
        val on = RiyoSettings(pullMode = true, pullExceptions = setOf(shop), relayOnSince = 1L)
        assertTrue(on.relayActive); assertTrue(on.relayCovers(wa)); assertTrue(on.relayCovers(shop))
        val off = RiyoSettings(riyoOnlyApps = setOf(wa))
        assertFalse(off.relayCovers(wa)); assertFalse(off.relayCovers(shop))
    }

    @Test fun keptQuietAndPromotions_areCountedOnTheDashboard() {
        assertEquals(RelayKind.BUNDLE, kind(n(level = PriorityLevel.NOISE)))
        assertEquals(RelayKind.BUNDLE, kind(n(level = PriorityLevel.LOW, sender = null, title = "Sale", pkg = shop)))
        assertEquals(RelayKind.BUNDLE, kind(n(codes = setOf(Reason.PROMOTIONAL), pkg = shop)))
    }

    @Test fun safetyRuleUnchanged_PM7() {
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(text = "Incoming voice call"), ctx(cat = "call")))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(title = "Missed voice call"), ctx(cat = "missed_call")))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(title = "Bank", sender = null, text = "Your verification code is 482-913")))
        assertEquals("A14: pinned is relayed", RelayKind.BUNDLE, kind(n(pinned = true)))
        // Quiet does not override protection: a quiet code still stays.
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(level = PriorityLevel.NOISE, title = "Bank", sender = null, text = "OTP 482913 for login")))
    }

    @Test fun priorityStillAlertsOnce_PM6() {
        assertEquals(RelayKind.ALERT, kind(n(level = PriorityLevel.IMPORTANT), ctx(now0 = true)))
        // A14: only Now alerts; a safety-floor item not in Now bundles until open question 2 is decided.
        assertEquals(RelayKind.BUNDLE, kind(n(codes = setOf(Reason.SAFETY_FLOOR))))
        val c = ctx(now0 = true).copy(lastAlertForChatAt = now - 60_000L)
        assertEquals("later messages update silently", RelayKind.BUNDLE, kind(n(level = PriorityLevel.IMPORTANT), c))
    }

    private val mom = Rule(scope = RuleScope.SENDER, action = RuleAction.PRIORITIZE, packageName = wa, sender = "Mom", label = "Mom")
    private val shopApp = Rule(scope = RuleScope.APP, action = RuleAction.PRIORITIZE, packageName = shop, label = "Shop")

    @Test fun yourPriorityListAlwaysAlerts() {
        fun k(n: RiyoNotification, c: RelayContext = ctx()) = kind(n, c.copy(rules = listOf(mom, shopApp)))
        // Whatever Riyo judges: chatter, kept quiet, not in Now.
        assertEquals(RelayKind.ALERT, k(n(title = "Mom", sender = "Mom", text = "hi")))
        assertEquals(RelayKind.ALERT, k(n(title = "Mom", sender = "Mom", text = "ok", level = PriorityLevel.NOISE)))
        assertEquals(RelayKind.ALERT, k(n(pkg = shop, sender = null, title = "Shop", text = "Good morning team", level = PriorityLevel.LOW)))
        // In any mode (Sleep included), past the hourly budget, however late it reached Riyo.
        assertEquals(RelayKind.ALERT, k(n(sender = "Mom", title = "Mom"), ctx().copy(mode = AttentionMode.SLEEP)))
        assertEquals(RelayKind.ALERT, k(n(sender = "Mom", title = "Mom"), ctx().copy(alertsThisHour = 50)))
        assertEquals(RelayKind.ALERT, k(n(sender = "Mom", title = "Mom").copy(postedAt = now - 3 * 3_600_000L)))
        // Still one alert per chat: a second message within 5 minutes updates it silently.
        assertEquals(RelayKind.BUNDLE, k(n(sender = "Mom", title = "Mom"), ctx().copy(lastAlertForChatAt = now - 60_000L)))
        // Not on the list: unchanged.
        assertEquals(RelayKind.BUNDLE, k(n(sender = "Ravi", title = "Ravi")))
        // Safety unchanged: a code from Mom, a call, an exception app all stay on the phone.
        assertEquals(RelayKind.KEEP_ON_PHONE, k(n(sender = "Mom", title = "Mom", text = "OTP 482913 for login")))
        assertEquals(RelayKind.KEEP_ON_PHONE, k(n(sender = "Mom", title = "Mom", text = "Incoming voice call"), ctx(cat = "call")))
        assertEquals(RelayKind.KEEP_ON_PHONE, k(n(sender = "Mom", title = "Mom"), ctx(exceptions = setOf(wa))))
        // A priority app's ads are counted, not alerted (owner 2026-10-05).
        assertEquals(RelayKind.BUNDLE, k(n(pkg = shop, sender = null, title = "Shop", text = "50% off today", codes = setOf(Reason.PROMOTIONAL))))
        // The most specific rule wins: a muted sender inside a prioritized app does not alert.
        val muted = Rule(scope = RuleScope.SENDER, action = RuleAction.MUTE, packageName = shop, sender = "Deals", label = "Deals")
        assertEquals(RelayKind.BUNDLE, kind(n(pkg = shop, sender = "Deals", title = "Deals"), ctx().copy(rules = listOf(shopApp, muted))))
    }

    @Test fun dashboard_busiestFirst_capped_andNullWhenEmpty() {
        assertNull(PullDashboard.of(emptyList(), needYou = 0))
        assertNull(PullDashboard.of(listOf(DashboardApp(wa, "WhatsApp", 0)), needYou = 0))
        val apps = (1..8).map { DashboardApp("p$it", "App $it", it) } + DashboardApp(wa, "WhatsApp", 30)
        val v = PullDashboard.of(apps, needYou = 2)!!
        assertEquals(6, v.apps.size)
        assertEquals(wa, v.apps.first().pkg)
        assertEquals(listOf(30, 8, 7, 6, 5, 4), v.apps.map { it.count })
        assertEquals(3, v.moreApps); assertEquals(1 + 2 + 3, v.moreItems)
        assertEquals(30 + 36, v.waiting)
        assertEquals("66 waiting · 2 need you", v.text)
        assertEquals("Riyo", v.title)
    }

    @Test fun dashboard_onlyNeedYou_andTies() {
        val v = PullDashboard.of(emptyList(), needYou = 1)!!
        assertEquals("0 waiting · 1 need you", v.text)
        val t = PullDashboard.of(listOf(DashboardApp("b", "beta", 2), DashboardApp("a", "Alpha", 2)), needYou = 0)!!
        assertEquals(listOf("Alpha", "beta"), t.apps.map { it.appName })
        assertEquals("4 waiting", t.text)
    }

    @Test fun dashboard_countsOnly_PM3() {
        val v = PullDashboard.of(listOf(DashboardApp(wa, "WhatsApp", 3)), needYou = 1)!!
        assertEquals(v.text, v.publicText)
        assertFalse(v.text.contains("WhatsApp"))
    }

    @Test fun badge() {
        assertEquals("1", PullDashboard.badge(1)); assertEquals("99", PullDashboard.badge(99)); assertEquals("99+", PullDashboard.badge(100))
    }
}
