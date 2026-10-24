package com.riyo.app.ui.screens

import com.riyo.app.ui.design.RiyoIcons

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.ThreadViewModel
import com.riyo.app.ui.components.AppIcon
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.SectionLabel
import com.riyo.app.ui.components.formatTime
import com.riyo.app.ui.components.stateLabel

/**
 * A thread, opened on purpose: who, how many, when. A20: Riyo never shows the words of a message, so there is no reveal
 * switch and no body; each row shows its time and state (and, in a group, who sent it, with Hide names applied) and opens the
 * single-notification screen. Each notification is still its own record; Handled and Not important act on every active one.
 */
@Composable
fun ThreadScreen(nav: Nav) {
    val vm: ThreadViewModel = viewModel(factory = RiyoViewModels.Factory)
    val s by vm.state.collectAsStateWithLifecycle()
    val first = s.items.firstOrNull()
    // Identity: a name, a masked number or the app (Hide names applied).
    val name = first?.let { com.riyo.app.domain.engine.PrivacyPresentationPolicy.identity(it) }.orEmpty()

    RiyoScaffold(title = name, onBack = nav::back, subtitle = first?.appName) {
        if (!s.loaded || first == null) return@RiyoScaffold
        item {
            val c = com.riyo.app.ui.theme.RiyoTheme.colors
            val oldest = s.items.minOf { it.postedAt }
            val newest = s.items.maxOf { it.postedAt }
            com.riyo.app.ui.design.RiyoSurface {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(first.packageName, first.appName, 48.dp)
                        Spacer(Modifier.width(com.riyo.app.ui.theme.RiyoSpacing.m))
                        Column(Modifier.weight(1f)) {
                            Text("${s.items.size} message${if (s.items.size == 1) "" else "s"}", style = com.riyo.app.ui.theme.RiyoType.stat, color = c.textPrimary)
                            Text(if (oldest == newest) formatTime(newest) else "${formatTime(oldest)} – ${formatTime(newest)}",
                                style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                        }
                        s.lead?.let { com.riyo.app.ui.design.RiyoAttentionBadge(it.level,
                            label = if (s.active.isEmpty()) "Handled" else "${s.active.size} open · ${com.riyo.app.domain.engine.ClaimWords.levelLabel(it)}") }
                    }
                    if (s.active.isNotEmpty()) {
                        Spacer(Modifier.height(com.riyo.app.ui.theme.RiyoSpacing.m))
                        Row(horizontalArrangement = Arrangement.spacedBy(com.riyo.app.ui.theme.RiyoSpacing.s)) {
                            com.riyo.app.ui.design.RiyoPrimaryButton("Handled", { vm.handled(); nav.back() }, glyph = com.riyo.app.ui.design.RiyoGlyphs.Check)
                            com.riyo.app.ui.design.RiyoSecondaryButton("Not important", { vm.notImportant(); nav.back() })
                        }
                    }
                }
            }
        }
        s.items.forEach { n ->
            item(key = n.id) {
                ThreadMessageRow(n, groupThread = first.conversation?.isGroup == true, now = System.currentTimeMillis(), onClick = { nav.notification(n.id) })
            }
        }
    }
}

/** One message in a thread: time and state, plus (in a group) the sender's name. Never the message text (A20). */
@Composable
internal fun ThreadMessageRow(
    n: com.riyo.app.domain.model.RiyoNotification, groupThread: Boolean, now: Long, onClick: () -> Unit,
    hide: Boolean = com.riyo.app.domain.engine.PrivacyPresentationPolicy.hideNames,
) {
    val c = com.riyo.app.ui.theme.RiyoTheme.colors
    Column(Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(com.riyo.app.ui.theme.RiyoRadius.medium))
        .clickable(onClick = onClick).padding(horizontal = com.riyo.app.ui.theme.RiyoSpacing.s, vertical = com.riyo.app.ui.theme.RiyoSpacing.s)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(formatTime(n.postedAt), style = com.riyo.app.ui.theme.RiyoType.numeric, color = c.textPrimary, modifier = Modifier.weight(1f))
            Text(stateLabel(n, now) ?: com.riyo.app.domain.engine.ClaimWords.levelLabel(n), style = MaterialTheme.typography.labelMedium, color = c.textMuted)
        }
        if (groupThread) {
            com.riyo.app.domain.engine.PrivacyPresentationPolicy.senderName(n, hide)?.let {
                Text(it, style = MaterialTheme.typography.labelMedium, color = c.teal)
            }
        }
    }
}
