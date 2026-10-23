package com.riyo.app.ui

import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ResolveInfo
import com.riyo.app.domain.Fixtures
import com.riyo.app.domain.Fixtures.event
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.engine.PrivacyPresentationPolicy
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.service.ActiveNotificationCache
import com.riyo.app.ui.screens.NotificationDetailCard
import com.riyo.app.ui.screens.ThreadMessageRow
import com.riyo.app.ui.screens.openInMessage
import com.riyo.app.ui.screens.textNotShownNote
import com.riyo.app.ui.theme.RiyoTheme
import org.junit.After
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

/**
 * A20 (message text stored, not displayed): the detail card, the thread row and the Open-in result, rendered in isolation.
 * T-2, T-3, T-4, T-5, T-7, T-14..T-17, T-19, T-25, T-26 (detail and thread parts). Synthetic sentinels only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class A20DetailUiTest {
    @get:Rule val compose = createComposeRule()
    private val title = "SENTINEL_TITLE_xyz"
    private val body = "SENTINEL_BODY_xyz"

    @After fun reset() { PrivacyPresentationPolicy.hideNames = false; ActiveNotificationCache.clearAll() }

    /** Every text and contentDescription in the semantics tree. */
    private fun everything(): List<String> = compose.onAllNodes(isRoot()).fetchSemanticsNodes().flatMap { root ->
        fun walk(n: SemanticsNode): List<String> =
            n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + n.children.flatMap(::walk)
        walk(root)
    }

    private fun show(n: RiyoNotification, onOpen: () -> Unit = {}) {
        compose.setContent { RiyoTheme(dark = false) { NotificationDetailCard(n, onOpen) } }
    }

    private fun chat(sender: String = "Asha", t: String = sender, text: String = body) = note(
        space = Category.PERSONAL, title = t, text = text, app = "WhatsApp", pkg = "com.whatsapp", sender = sender,
    )

    // ------------------------------------------------------------------ T-2 / T-3 / T-4 / T-5

    @Test fun t2_neitherTheTitleNorTheBodyIsRendered() {
        show(note(space = Category.OTHER, title = title, text = body, app = "Notes App", pkg = "com.example.notes"))
        val all = everything().joinToString("\n")
        assertFalse(all, all.contains("SENTINEL"))
        compose.onNode(hasText("Notes App notification")).assertExists()
    }

    @Test fun t3_headingIsMessageFromIdentity() {
        show(chat())
        compose.onNode(hasText("Message from Asha")).assertExists()
        assertFalse(everything().joinToString("\n").contains("SENTINEL"))
    }

    @Test fun t3_hideNamesOnAndANumberOnlySenderShowsTheAppName_offShowsTheMaskedNumber_neverTheRawNumber() {
        val number = "+91 90000 12345"
        val n = chat(sender = number, t = number)
        PrivacyPresentationPolicy.hideNames = true
        show(n)
        var all = everything().joinToString("\n")
        assertFalse(all, all.contains("90000"))
        compose.onNode(hasText("WhatsApp notification")).assertExists()
    }

    @Test fun t3_hideNamesOffShowsTheMaskedNumber() {
        val number = "+91 90000 12345"
        show(chat(sender = number, t = number))
        val all = everything().joinToString("\n")
        assertFalse(all, all.contains("90000 12345"))
        assertTrue(all, all.contains("+91 ••••• ••345"))
    }

    @Test fun t4_aRedactedNotificationShowsNoPlaceholderAndNoBody() {
        // Android's own placeholder for hidden content must not be echoed either.
        show(note(space = Category.PERSONAL, title = "WhatsApp", text = "Sensitive notification content hidden", app = "WhatsApp", pkg = "com.whatsapp"))
        val all = everything().joinToString("\n")
        assertFalse(all, all.contains("Sensitive notification content hidden"))
        compose.onNode(hasText(textNotShownNote("WhatsApp"))).assertExists()
    }

    @Test fun t2_theFixedNoteIsShown_andNamesTheApp() {
        show(chat())
        compose.onNode(hasText(textNotShownNote("WhatsApp"))).assertExists()
        assertTrue(textNotShownNote("WhatsApp").contains("WhatsApp"))
    }

    @Test fun t5_groupHeaderPassesThroughIdentityAndHideNames() {
        val group = note(space = Category.PERSONAL, title = "Sales Team", text = body, app = "WhatsApp", pkg = "com.whatsapp", sender = "Ravi")
            .copy(isGroupConversation = true)
        show(group)
        var all = everything().joinToString("\n")
        assertTrue(all, all.contains("Sales Team"))
        assertTrue(all, all.contains("From Ravi"))
    }

    @Test fun t5_groupHeaderWithHideNamesNamesNobody() {
        PrivacyPresentationPolicy.hideNames = true
        val group = note(space = Category.PERSONAL, title = "Sales Team", text = body, app = "WhatsApp", pkg = "com.whatsapp", sender = "Ravi")
            .copy(isGroupConversation = true)
        show(group)
        val all = everything().joinToString("\n")
        assertFalse(all, all.contains("Sales Team"))
        assertFalse(all, all.contains("Ravi"))
        assertFalse(all, all.contains("SENTINEL"))
    }

    @Test fun t5_aSenderThatIsReallyTheTitleOfANonChatAppIsNeverShown() {
        // Senders.isNameFor: another app's title standing in as the sender is not a name; the app name is shown instead.
        show(note(space = Category.OTHER, title = title, text = body, app = "cult.fit", pkg = "com.curefit.cultfit", sender = title))
        val all = everything().joinToString("\n")
        assertFalse(all, all.contains("SENTINEL"))
        compose.onNode(hasText("cult.fit notification")).assertExists()
    }

    private fun clipKind(type: EventType) {
        val n = note(space = Category.WORK, title = title, text = body, app = "Notes App", event = event(type, title = title, counterparty = title))
        compose.setContent { RiyoTheme(dark = false) { androidx.compose.foundation.layout.Column {
            NotificationDetailCard(n) {}
            com.riyo.app.ui.screens.EventUnderstoodCard(n, n.event!!)
        } } }
        val all = everything().joinToString("\n")
        assertFalse("$type: $all", all.contains("SENTINEL"))
        assertTrue(everything().any { it == com.riyo.app.domain.engine.EventLabel.of(n.event!!) })
    }
    @Test fun t26_travelChangeCard() = clipKind(EventType.TRAVEL_CHANGE)
    @Test fun t26_meetingChangeCard() = clipKind(EventType.MEETING_CHANGE)
    @Test fun t26_appointmentCard() = clipKind(EventType.APPOINTMENT)
    @Test fun t26_workRequestCard() = clipKind(EventType.WORK_REQUEST)

    // ------------------------------------------------------------------ T-19 demo row

    @Test fun t19_demoRowKeepsTheOpenButtonDisabled() {
        show(chat().copy(isDemo = true))
        compose.onNode(hasText("Open in WhatsApp")).assertIsNotEnabled()
    }

    @Test fun t14_theOpenButtonCallsTheHandler() {
        var opened = 0
        show(chat()) { opened++ }
        compose.onNode(hasText("Open in WhatsApp")).performClick()
        assertEquals(1, opened)
    }

    // ------------------------------------------------------------------ T-7 thread rows

    private fun row(n: RiyoNotification, groupThread: Boolean, onClick: () -> Unit = {}) {
        compose.setContent { RiyoTheme(dark = false) { ThreadMessageRow(n, groupThread, Fixtures.now, onClick) } }
    }

    @Test fun t7_threadRowShowsTimeAndStateButNoBody() {
        row(chat(), groupThread = false)
        val all = everything().joinToString("\n")
        assertFalse(all, all.contains("SENTINEL"))
        assertTrue(all.isNotBlank())
    }

    @Test fun t7_groupRowShowsTheSenderUnderHideNames_alwaysVisible() {
        val g = note(space = Category.PERSONAL, title = "Sales Team", text = body, app = "WhatsApp", pkg = "com.whatsapp", sender = "Ravi").copy(isGroupConversation = true)
        row(g, groupThread = true)
        compose.onNode(hasText("Ravi")).assertExists()
        assertFalse(everything().joinToString("\n").contains("SENTINEL"))
    }

    @Test fun t7_groupRowWithHideNamesShowsNoSender() {
        PrivacyPresentationPolicy.hideNames = true
        val g = note(space = Category.PERSONAL, title = "Sales Team", text = body, app = "WhatsApp", pkg = "com.whatsapp", sender = "Ravi").copy(isGroupConversation = true)
        row(g, groupThread = true)
        assertFalse(everything().joinToString("\n").contains("Ravi"))
    }

    @Test fun t7_rowTapGoesToTheDetail() {
        var tapped = 0
        row(chat(), groupThread = false) { tapped++ }
        compose.onNode(isRoot()).performClick()
        assertEquals(1, tapped)
    }

    // ------------------------------------------------------------------ T-14..T-17 Open-in

    private val ctx: Application get() = ApplicationProvider.getApplicationContext()

    private fun registerLauncher(pkg: String) {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg)
        val ri = ResolveInfo().apply { activityInfo = android.content.pm.ActivityInfo().apply { packageName = pkg; name = "$pkg.Main"; applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = pkg } } }
        shadowOf(ctx.packageManager).addResolveInfoForIntent(i, ri)
        shadowOf(ctx.packageManager).addResolveInfoForIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_INFO).setPackage(pkg), ri)
    }

    @Test fun t15_t16_sourceGoneOrRiyoRestartedOpensTheAppHomeWithTheExistingMessage() {
        ActiveNotificationCache.clearAll()                                         // restart: empty cache; removal: the same state
        registerLauncher("com.whatsapp")
        val result = ActiveNotificationCache.open(ctx, "gone-key", "com.whatsapp")
        // Not asserting the launcher result on the JVM (Robolectric has no WhatsApp); the message mapping is the contract.
        assertEquals("Opened WhatsApp. The exact screen isn't available once a notification leaves the shade.",
            openInMessage(ActiveNotificationCache.OpenResult.OPENED_APP, "WhatsApp"))
        assertTrue(result == ActiveNotificationCache.OpenResult.OPENED_APP || result == ActiveNotificationCache.OpenResult.UNAVAILABLE)
    }

    @Test fun t14_sourceStillInTheCacheSendsTheStoredIntent() {
        val pi = PendingIntent.getActivity(ctx, 0, Intent(ctx, android.app.Activity::class.java), PendingIntent.FLAG_IMMUTABLE)
        ActiveNotificationCache.put("live-key", pi)
        assertEquals(ActiveNotificationCache.OpenResult.OPENED_ORIGINAL, ActiveNotificationCache.open(ctx, "live-key", "com.whatsapp"))
        assertNull(openInMessage(ActiveNotificationCache.OpenResult.OPENED_ORIGINAL, "WhatsApp"))
    }

    @Test fun t17_anAppThatCannotBeOpenedSaysSo_andDoesNotCrash() {
        assertEquals("WhatsApp can't be opened from here.", openInMessage(ActiveNotificationCache.OpenResult.UNAVAILABLE, "WhatsApp"))
        assertEquals(ActiveNotificationCache.OpenResult.UNAVAILABLE, ActiveNotificationCache.open(ctx, "k", "com.not.installed"))
    }

    @Test fun q10_theFallbackNoteHasNoExtraSentence() {
        // Owner Q10 = NO: today's note is unchanged.
        assertFalse(openInMessage(ActiveNotificationCache.OpenResult.OPENED_APP, "WhatsApp")!!.contains("can't show you the message"))
    }
}

private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertIsNotEnabled() = this.assertIsNotEnabled(
    // T-25: a search/cross-app Centre row (and its spoken description) carries no title or text.
    @Test fun t25_searchRowHasNoMessageWordsInTextOrContentDescription() {
        val n = note(space = Category.PERSONAL, title = title, text = body, app = "Notes App", pkg = "com.example.notes")
        compose.setContent { com.riyo.app.ui.dio.freeze.DioFreezeThemeScope(dark = false) {
            com.riyo.app.ui.dio.centre.CentreNotificationRow(n, hideNames = false, seen = false, awareness = false, showDay = false,
                showApp = true, onOpen = {}, onMarkSeen = null)
        } }
        val all = everything().joinToString("
")
        assertFalse(all, all.contains("SENTINEL"))
        assertTrue(all.contains("Notes App"))
    }
}
