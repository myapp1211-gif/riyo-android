package com.riyo.app.ui.dio.centre

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.riyo.app.domain.mirror.MirrorText
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.dio.freeze.DioCalmRow
import com.riyo.app.ui.dio.freeze.DioSmallCaps

/*
 * RIYO CENTRE: MORE (quiet). Where the rest of the old Notification Centre went: Your week, History, What Riyo learned,
 * Rules, Modes, Settings (existing screens, same routes). A18 (OWNER-0572-COVERAGE-Q4): the gap log and the "no gaps since"
 * line were removed; gaps are still recorded on the phone, never listed here. Nothing here is primary; the Centre's job is notifications.
 */

@Composable
fun CentreMoreScreen(nav: Nav) {
    CentreMoreContent(onBack = nav::back, onNavigate = nav::to)
}

/** Everything More draws, with no ViewModel and no Nav (tests read the routes it opens). */
@Composable
fun CentreMoreContent(onBack: () -> Unit, onNavigate: (String) -> Unit, modifier: Modifier = Modifier) {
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
    }
}

@Composable
private fun MoreRow(title: String, line: String, onClick: () -> Unit) =
    DioCalmRow(title = title, line = line, barColor = null, spoken = "$title. $line", onClick = onClick, lineMaxLines = 2)
