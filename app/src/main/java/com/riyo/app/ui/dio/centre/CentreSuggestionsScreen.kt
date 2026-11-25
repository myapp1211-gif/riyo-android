package com.riyo.app.ui.dio.centre

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.ui.HomeViewModel
import com.riyo.app.ui.LearningViewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.Routes
import com.riyo.app.ui.SettingsViewModel
import com.riyo.app.ui.dio.freeze.DioFreezeSpace
import com.riyo.app.ui.screens.DigestOfferCard
import com.riyo.app.ui.screens.RelayNotice
import com.riyo.app.ui.screens.SettingsSection
import com.riyo.app.ui.screens.SuggestionCompact
import com.riyo.app.ui.screens.rememberCanPost
import com.riyo.app.ui.screens.rememberSnackbar
import kotlinx.coroutines.launch

/*
 * RIYO CENTRE: SUGGESTIONS (quiet, subordinate). The suggestion cards that used to sit in the middle of the old Notification
 * Centre screen, MOVED here unchanged in logic and wording: the relay switch-on notice (A14 §2.9), the Do Not Disturb guide
 * (A14 §2.10), the priority offer, the "keep in Riyo" offer, the bill-link question, learned offers, the calm-summary offer and
 * the auto-clear offer. Contract v4 Decision 11: Riyo's suggestions live here only (not in Rules, not on Home).
 * The Centre header shows a count badge built from the SAME inputs ([suggestionCount]).
 */

/** The switch and the declined-keys rules behind three of the cards (verbatim from the old screen). */
internal object SuggestionRules {
    // A1 Q1 b: each is held while the "Not now" list can't be read (RiyoSettings.notNowUnreadable), so a declined one never comes back.
    fun shadeOffer(prefs: RiyoSettings?): Boolean = prefs?.autoClearNoise == false && !prefs.notNowUnreadable && "shade_offer" !in prefs.noticedDeclined
    /** A14 §2.9: the one-time relay notice. Until it is acknowledged nothing is relayed by default. */
    fun relayNotice(prefs: RiyoSettings?): Boolean = prefs?.let { it.relayOnSince == null && !it.notNowUnreadable && "relay_notice" !in it.noticedDeclined } == true
    /** A14 §2.10: once, after the switch-on, a user-initiated one-tap guide to Riyo's own alert-channel page. */
    fun dndGuide(prefs: RiyoSettings?): Boolean = prefs?.let { it.relayOnSince != null && !it.notNowUnreadable && "relay_dnd_guide" !in it.noticedDeclined } == true
}

/** How many suggestions are waiting (the same sum the old screen showed beside "Suggestions"). */
internal fun suggestionCount(
    priorityOffer: Boolean, riyoOnlyOffer: Boolean, shadeOffer: Boolean, relayNotice: Boolean, dndGuide: Boolean,
    noticed: Boolean, digestOffer: Boolean, billQuestion: Boolean, prioritySuggestions: Int, moveSuggestions: Int,
    channelGuides: Int = 0,
): Int = listOf(priorityOffer, riyoOnlyOffer, shadeOffer, relayNotice, dndGuide, noticed, !noticed && digestOffer, billQuestion).count { it } +
    prioritySuggestions + moveSuggestions + channelGuides

/** The count for the Centre header, from the same view models and state the cards use. Also refreshes the chat-app offer on return. */
@Composable
internal fun rememberSuggestionCount(): Int {
    val home: HomeViewModel = viewModel(factory = RiyoViewModels.Factory)
    val settingsVm: SettingsViewModel = viewModel(factory = RiyoViewModels.Factory)
    val learning: LearningViewModel = viewModel(factory = RiyoViewModels.Factory)
    val homeUi by home.ui.collectAsStateWithLifecycle()
    val prefs by settingsVm.settings.collectAsStateWithLifecycle()
    val priorityOffer by home.priorityOffer.collectAsStateWithLifecycle()
    val riyoOnlyOffer by home.riyoOnlyOffer.collectAsStateWithLifecycle()
    val prioritySuggestions by learning.prioritySuggestions.collectAsStateWithLifecycle()
    val moveSuggestions by learning.suggestions.collectAsStateWithLifecycle()
    // The offer for a chat app is worked out from what you did (usage access); refreshed whenever you come here.
    LifecycleResumeEffect(Unit) { home.reconcileSeen(); onPauseOrDispose { } }
    val channelGuides = rememberChannelGuides(prefs)
    return suggestionCount(
        priorityOffer, riyoOnlyOffer != null, SuggestionRules.shadeOffer(prefs), SuggestionRules.relayNotice(prefs), SuggestionRules.dndGuide(prefs),
        homeUi.noticed != null, homeUi.digestOffer != null, homeUi.billQuestion != null, prioritySuggestions.size, moveSuggestions.size, channelGuides.size,
    )
}

@Composable
fun CentreSuggestionsScreen(nav: Nav) {
    val home: HomeViewModel = viewModel(factory = RiyoViewModels.Factory)
    val settingsVm: SettingsViewModel = viewModel(factory = RiyoViewModels.Factory)
    val learning: LearningViewModel = viewModel(factory = RiyoViewModels.Factory)
    val homeUi by home.ui.collectAsStateWithLifecycle()
    val prefs by settingsVm.settings.collectAsStateWithLifecycle()
    val priorityOffer by home.priorityOffer.collectAsStateWithLifecycle()
    val riyoOnlyOffer by home.riyoOnlyOffer.collectAsStateWithLifecycle()
    val prioritySuggestions by learning.prioritySuggestions.collectAsStateWithLifecycle()
    val moveSuggestions by learning.suggestions.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) { home.reconcileSeen(); onPauseOrDispose { } }
    val snackbar = rememberSnackbar()
    val scope = rememberCoroutineScope()
    fun say(msg: String, undo: (() -> Unit)? = null) = scope.launch {
        snackbar.currentSnackbarData?.dismiss()
        if (snackbar.showSnackbar(msg, actionLabel = if (undo != null) "Undo" else null, withDismissAction = undo != null) == SnackbarResult.ActionPerformed) undo?.invoke()
    }

    val shadeOffer = SuggestionRules.shadeOffer(prefs)
    val relayNotice = SuggestionRules.relayNotice(prefs)
    val dndGuide = SuggestionRules.dndGuide(prefs)
    val channelGuides = rememberChannelGuides(prefs)
    val guideLabels = rememberGuideLabels(channelGuides)
    val guideContext = androidx.compose.ui.platform.LocalContext.current
    val count = suggestionCount(
        priorityOffer, riyoOnlyOffer != null, shadeOffer, relayNotice, dndGuide, homeUi.noticed != null, homeUi.digestOffer != null,
        homeUi.billQuestion != null, prioritySuggestions.size, moveSuggestions.size, channelGuides.size,
    )

    /** One suggestion card with a little air above it. */
    fun LazyListScope.card(key: String, content: @Composable () -> Unit) =
        item(key = key) { Box(Modifier.padding(top = DioFreezeSpace.tight)) { content() } }

    CentreFrame(overlay = { SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding()) }) {
        centreHeader(CentreText.SUGGESTIONS, CentreText.SUGGESTIONS_SUB, onBack = nav::back)
        if (count == 0) item(key = "none") { CentreNote(CentreText.SUGGESTIONS_EMPTY) }

        // One bill, many apps (approved 2026-10-04): when Riyo can't tell, it asks once and remembers the answer.
        homeUi.billQuestion?.let { q ->
            card("bill-question-${q.first.id}-${q.second.id}") {
                SuggestionCompact(q.title, q.line, "Same bill", onAccept = { home.answerBill(q, true); say("Riyo will show it once") },
                    onDecline = { home.answerBill(q, false); say("Riyo will keep them apart") }, provenance = q.evidence, declineLabel = "Different")
            }
        }
        prioritySuggestions.forEach { p ->
            card("learned-priority-${p.packageName}|${p.key}") {
                SuggestionCompact(com.riyo.app.ui.screens.priorityQuestionShown(p), p.appName, "Yes", onAccept = { learning.acceptPriority(p) }, onDecline = { learning.declinePriority(p) }, provenance = p.evidence)
            }
        }
        moveSuggestions.forEach { m ->
            card("learned-move-${m.packageName}|${m.toSpaceId}") {
                SuggestionCompact(m.question, "Riyo noticed you keep moving these. Nothing changes unless you say so.", "Always do this",
                    onAccept = { learning.accept(m) }, onDecline = { learning.decline(m) }, provenance = "From your own moves on this phone. Nothing changes unless you say so.")
            }
        }
        if (relayNotice) card("relay-notice") {
            SuggestionCompact(RelayNotice.TITLE, RelayNotice.BODY, RelayNotice.ACCEPT,
                onAccept = { home.acknowledgeRelayNotice(); say("New notifications now go to Riyo") },
                onDecline = { home.declineNoticedKey("relay_notice") })
        }
        if (dndGuide) card("relay-dnd-guide") {
            val ctx = androidx.compose.ui.platform.LocalContext.current
            SuggestionCompact(RelayNotice.DND_TITLE, RelayNotice.DND_BODY, RelayNotice.DND_ACTION,
                onAccept = { home.declineNoticedKey("relay_dnd_guide")
                    com.riyo.app.service.AccessReader.openChannelSettings(ctx, ctx.packageName, com.riyo.app.service.RelayPoster.CHANNEL_ALERT) },
                onDecline = { home.declineNoticedKey("relay_dnd_guide") })
        }
        // A14 §2.11: a noisy ongoing channel, once per channel; the tap opens that app's own page, Riyo changes nothing.
        channelGuides.forEach { g ->
            card("channel-guide-${g.key}") {
                ChannelGuideCard(g, guideLabels[g.packageName] ?: g.packageName.substringAfterLast('.'),
                    onOpen = { home.declineNoticedKey(g.key); ChannelGuideSeams.launcher.open(guideContext, g.packageName, g.channelId) },
                    onDismiss = { home.declineNoticedKey(g.key) })
            }
        }
        if (priorityOffer) card("priority-offer") {
            SuggestionCompact("Who should reach you at once?", "Riyo moves your notifications out of the shade and tells you about them. " +
                "Tick the people and chats who should alert you right away; everyone else waits, bundled, one quiet line per app.",
                "Choose people", onAccept = { nav.to(Routes.settings(SettingsSection.PRIORITY)) }, onDecline = { home.declineNoticedKey("priority_offer") })
        }
        riyoOnlyOffer?.let { (pkg, appName) ->
            card("riyo-only-$pkg") {
                SuggestionCompact("Keep $appName messages in Riyo?", "New $appName notifications leave your phone's notification shade and wait here; " +
                    "Riyo tells you about them. Opening $appName clears them here too. Calls, codes and money always stay on your phone.",
                    "Keep in Riyo", onAccept = { home.setRiyoOnly(pkg, true); home.riyoOnlyOffer.value = null; say("$appName now lives in Riyo") { home.setRiyoOnly(pkg, false) } },
                    onDecline = { home.declineNoticedKey("riyo_only:$pkg"); home.riyoOnlyOffer.value = null })
            }
        }
        if (shadeOffer) card("shade-offer") {
            SuggestionCompact("Clear what you've seen here from your phone?", "Once you open something in Riyo, mark it Handled, or its order or trip finishes, " +
                "its notification leaves your phone's shade. Codes, money, security, calls and anything still needing you always stay.",
                "Turn on", onAccept = { settingsVm.setAutoClearNoise(true); say("Done") { settingsVm.setAutoClearNoise(false) } },
                onDecline = { home.declineNoticedKey("shade_offer") })
        }
        homeUi.noticed?.let { n ->
            card("noticed-${n.key}") {
                SuggestionCompact(n.line, n.title, n.action, onAccept = {
                    home.acceptNoticed(n)
                    say(if (n.kind == com.riyo.app.domain.engine.NoticedKind.ALWAYS_THROUGH) "Done. They'll always reach you" else "Done. ${n.appName} will be held quietly") { home.undoNoticed(n) }
                }, onDecline = { home.declineNoticed(n) }, provenance = n.evidence)
            }
        }
        if (homeUi.noticed == null) homeUi.digestOffer?.let { hours ->
            card("digest-offer") {
                val canPost = rememberCanPost()
                DigestOfferCard(hours, onTurnOn = {
                    home.enableDigest(hours)
                    say(if (canPost()) "Calm summary on: ${com.riyo.app.domain.engine.DigestTimes.label(hours)}" else "Calm summary on. Allow Riyo's notifications in Permissions to receive it")
                }, onNotNow = { home.declineDigest() }, basisDays = homeUi.digestBasisDays)
            }
        }
    }
}
