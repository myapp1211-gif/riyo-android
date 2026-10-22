package com.riyo.app.ui.dio.centre

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.BlindPeriod
import com.riyo.app.domain.engine.Visibility
import com.riyo.app.domain.mirror.MirrorText
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.Routes
import com.riyo.app.ui.dio.freeze.DioCalmRow
import com.riyo.app.ui.dio.freeze.DioFogMark
import com.riyo.app.ui.dio.freeze.DioSmallCaps
import com.riyo.app.ui.screens.dayAndTime

/*
 * RIYO CENTRE: MORE (quiet). Where the rest of the old Notification Centre went: Your week, History, What Riyo learned,
 * Rules, Modes, Settings (existing screens, same routes) and the Decision 9 log "When Riyo couldn't see" (interval only,
 * never what was missed). Nothing here is primary; the Centre's job is notifications.
 */

@Composable
fun CentreMoreScreen(nav: Nav) {
    val vm: RiyoCentreViewModel = viewModel(factory = RiyoViewModels.Factory)
    val gaps by vm.gaps.collectAsStateWithLifecycle()
    val since by vm.observingSince.collectAsStateWithLifecycle()
    CentreMoreContent(gaps = gaps, observingSince = since, onBack = nav::back, onNavigate = nav::to)
}

/** Everything More draws, with no ViewModel and no Nav (tests feed it gaps and read the routes it opens). */
@Composable
fun CentreMoreContent(gaps: List<BlindPeriod>, observingSince: Long?, onBack: () -> Unit, onNavigate: (String) -> Unit, modifier: Modifier = Modifier, now: Long = System.currentTimeMillis()) {
    CentreFrame(modifier) {
        centreHeader(CentreText.MORE, CentreText.MORE_SUB, onBack)
        item(key = "look-label") { DioSmallCaps("Look back") }
        item(key = "week") { MoreRow("Your week", MirrorText.HEADER) { onNavigate(Routes.MIRROR) } }
        item(key = "history") { MoreRow("History", "Handled, expired and kept quietly") { onNavigate(Routes.HISTORY) } }
        item(key = "learned") { MoreRow("What Riyo learned", "Your habits, the people you answer, and Forget") { onNavigate(Routes.LEARNED) } }
        item(key = "control-label") { DioSmallCaps("Control") }
        item(key = "rules") { MoreRow("Rules", "Your rules and undo") { onNavigate(Routes.LEARNING) } }
        item(key = "modes") { MoreRow("Modes", "Normal, Work, Focus, Sleep, Weekend") { onNavigate(Routes.MODES) } }
        item(key = "settings") { MoreRow("Settings", "Everything you can change, in one place") { onNavigate(Routes.SETTINGS) } }
        // Decision 9: when Riyo couldn't see (30 minutes or more). The interval only, never what was missed.
        // Always present, so More never looks like it lacks the log; empty says so plainly.
        item(key = "gaps-label") { DioSmallCaps(if (gaps.isEmpty()) CentreText.GAPS else "${CentreText.GAPS} · ${gaps.size}") }
        if (gaps.isEmpty()) item(key = "gaps-none") { CentreNote(CentreText.gapsNone(observingSince, now, java.time.ZoneId.systemDefault()), Modifier.padding(top = 0.dp)) }
        gaps.take(10).forEach { p ->
            item(key = "gap${p.id}") { DioFogMark(Visibility.noticeText(p, ::dayAndTime), null, Modifier.padding(top = 8.dp)) }
        }
    }
}

@Composable
private fun MoreRow(title: String, line: String, onClick: () -> Unit) =
    DioCalmRow(title = title, line = line, barColor = null, spoken = "$title. $line", onClick = onClick, lineMaxLines = 2)
