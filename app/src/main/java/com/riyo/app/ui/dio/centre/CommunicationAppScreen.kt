package com.riyo.app.ui.dio.centre

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.AppAttention
import com.riyo.app.domain.engine.AppRuleState
import com.riyo.app.domain.engine.CentreFilter
import com.riyo.app.domain.engine.CentreModel
import com.riyo.app.domain.engine.CommPerson
import com.riyo.app.domain.engine.CommunicationApps
import com.riyo.app.domain.engine.CommunicationModel
import com.riyo.app.domain.engine.CommunicationView
import com.riyo.app.ui.AppRow
import com.riyo.app.ui.AppRulesViewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.components.AppIcon
import com.riyo.app.ui.design.AwarenessRow
import com.riyo.app.ui.design.GlanceAction
import com.riyo.app.ui.design.GlanceCard
import com.riyo.app.ui.dio.dial.home.DioLookCopy
import com.riyo.app.ui.dio.freeze.DioFreezeSpace
import com.riyo.app.ui.dio.freeze.DioFreezeTheme
import com.riyo.app.ui.dio.freeze.DioSmallCaps
import com.riyo.app.ui.screens.AppRuleSheet
import com.riyo.app.ui.screens.AppsAndChatsText

/*
 * DIO CENTRE: ONE CHAT APP (WhatsApp, WhatsApp Business, Telegram, Instagram, Messenger, Signal). DIO V2, 25 Oct 2026.
 *
 * What it shows: who needs your awareness in this app, which people or groups have a Riyo quiet rule, and Riyo's own rule for the
 * whole app (Riyo priority, Riyo quiet rule, Riyo attention rule: keep out). What it never says: that the app's own chat is
 * muted, or that Riyo changed anything in the app. Android gives a listener no per-chat mute, so a muted chat posts nothing and
 * Riyo cannot know (Audit 5.2). Per-chat rows exist only where the notification names the person or group; when it does not,
 * or Hide names is on, the page says the choice applies to the whole app (no faked per-chat precision).
 */

/** The strings of this view. CV-* are PROPOSED (wording sheet); RR-02 and EM-01 are approved. */
object CommunicationText {
    // PROPOSED wording, owner approval pending (CV-01)
    fun sub(app: String) = "How Riyo treats $app."
    // PROPOSED wording, owner approval pending (CV-03, CV-05, CV-06)
    const val QUIET = "Quiet"
    const val RIYO_ATTENTION = "Riyo attention"
    const val ADJUST = "Adjust"
    // PROPOSED wording, owner approval pending (CV-04)
    fun appLevel(app: String) = "Riyo cannot tell the chats in $app apart here, so your choice applies to the whole app."
    // PROPOSED wording, owner approval pending (CV-04b)
    fun namesHidden(app: String) = "Names are hidden, so $app is shown as a whole."
    /** EM-01 (approved). */
    const val EMPTY = "Riyo has not seen any people or groups here yet. They appear after a notification from them."
}

@Composable
fun CommunicationAppScreen(pkg: String, nav: Nav) {
    val rulesVm: AppRulesViewModel = viewModel(factory = RiyoViewModels.Factory)
    val centreVm: RiyoCentreViewModel = viewModel(factory = RiyoViewModels.Factory)
    val apps by rulesVm.apps.collectAsStateWithLifecycle()
    val catalog by rulesVm.catalog.collectAsStateWithLifecycle()
    val centre by centreVm.state.collectAsStateWithLifecycle()
    val row = apps?.firstOrNull { it.packageName == pkg }
    val appName = row?.appName ?: CommunicationApps.PACKAGES[pkg] ?: pkg
    val notes = remember(centre.data, centre.now, pkg) { CentreModel.notificationsOf(centre.data, pkg, null, CentreFilter.ALL, centre.now) }
    val unseen = remember(centre.data, pkg) { appOf(centre.data, pkg, null)?.unseenIds.orEmpty().toSet() }
    val view = remember(row, notes, unseen, centre.hideNames, centre.now) {
        CommunicationModel.of(
            pkg, appName, row?.state?.attention ?: AppAttention.NORMAL, row?.state?.personalRules.orEmpty(), notes, centre.hideNames,
            unseenNeeding = { it.id in unseen && CentreModel.needsAwareness(it, centre.now) },
        )
    }
    val effective = row ?: AppRow(pkg, appName, 0, 0, AppRuleState(pkg), "")
    var sheet by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    CommunicationContent(
        view = view, loaded = centre.loaded && apps != null, onBack = nav::back,
        onSetRule = { a -> rulesVm.apply(effective, effective.state.spaceId, a, effective.state.collect) },
        onAdjust = { sheet = true },
        onOwnSettings = { com.riyo.app.service.AccessReader.openAppNotificationSettings(ctx, pkg) },
    )
    if (sheet) AppRuleSheet(
        effective, catalog, centre.hideNames, onDismiss = { sheet = false },
        onSave = { space, attention, collect -> rulesVm.apply(effective, space, attention, collect); sheet = false },
        onRemove = { rulesVm.remove(effective); sheet = false },
        onRemovePersonal = rulesVm::removePersonalRule,
    )
}

/** Everything the view draws, with no ViewModel and no Nav (tests feed it a [CommunicationView]). */
@Composable
fun CommunicationContent(
    view: CommunicationView,
    loaded: Boolean,
    onBack: () -> Unit,
    onSetRule: (AppAttention) -> Unit,
    onAdjust: () -> Unit,
    onOwnSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = DioFreezeTheme.colors
    val colors = dioStateColors()
    CentreFrame(modifier) {
        centreHeader(view.appName, CommunicationText.sub(view.appName), onBack, leading = { AppIcon(view.pkg, view.appName, 48.dp) })
        if (!loaded) { item(key = "loading") { CentreNote(CentreText.LOADING) }; return@CentreFrame }

        // 1. who needs the user, or the honest app-level fallback
        item(key = "needs-h") { DioSmallCaps(DioLookCopy.AWARENESS) }
        when {
            view.hiddenNames -> item(key = "fallback") { GlanceCard(view.appName, CommunicationText.namesHidden(view.appName), Modifier.padding(top = DioFreezeSpace.tight), colors) }
            view.appLevelOnly -> item(key = "fallback") {
                GlanceCard(view.appName, if (view.needs.isEmpty() && view.quiet.isEmpty()) CommunicationText.EMPTY else CommunicationText.appLevel(view.appName),
                    Modifier.padding(top = DioFreezeSpace.tight), colors)
            }
            view.needs.isEmpty() -> Unit
            else -> view.needs.forEachIndexed { i, p -> item(key = "need:$i") { PersonRow(p) } }
        }
        if (!view.hiddenNames && !view.appLevelOnly) {
            item(key = "appnote") { Text(RR02_NOTE, style = MaterialTheme.typography.bodySmall, color = c.inkFaint, modifier = Modifier.padding(top = DioFreezeSpace.tight)) }
        }

        // 2. people and groups Riyo holds back
        if (view.quiet.isNotEmpty()) {
            item(key = "quiet-h") { DioSmallCaps(CommunicationText.QUIET) }
            view.quiet.forEachIndexed { i, p -> item(key = "quiet:$i") { PersonRow(p) } }
        }

        // 3. Riyo's rule for the whole app
        item(key = "attention-h") { DioSmallCaps(CommunicationText.RIYO_ATTENTION) }
        AppAttention.entries.forEach { a ->
            item(key = "rule:${a.name}") {
                Row(
                    Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                        .selectable(selected = view.appRule == a, role = Role.RadioButton, onClick = { onSetRule(a) }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = view.appRule == a, onClick = null)
                    Spacer(Modifier.width(8.dp))
                    Text(a.label, style = MaterialTheme.typography.bodyLarge, color = c.ink)
                }
            }
        }
        item(key = "explain") { Text(view.appRule.explain(view.appName), style = MaterialTheme.typography.bodySmall, color = c.inkSoft, modifier = Modifier.padding(top = DioFreezeSpace.hair)) }
        item(key = "adjust") { GlanceAction(CommunicationText.ADJUST, onAdjust, c.energyInk, Modifier.padding(top = DioFreezeSpace.tight)) }
        item(key = "own") { GlanceAction(AppsAndChatsText.ownSettings(view.appName), onOwnSettings, c.energyInk) }
    }
}

private const val RR02_NOTE = AppsAndChatsText.NOTE

@Composable
private fun PersonRow(p: CommPerson) {
    val c = DioFreezeTheme.colors
    val colors = dioStateColors().copy(accent = c.energyInk)
    val chip = p.rule.takeIf { it != AppAttention.NORMAL }?.label
    AwarenessRow(
        title = p.name, chip = chip, colors = colors,
        spoken = p.name + (if (p.needsAwareness) ". ${CentreText.NEED_AWARENESS}" else "") + (chip?.let { ". $it" } ?: "") + ".",
    )
}
