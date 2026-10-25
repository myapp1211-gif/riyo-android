package com.riyo.app.ui.dio.centre

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.screens.SettingsSection
import com.riyo.app.ui.dio.freeze.DioCalmRow
import com.riyo.app.ui.dio.freeze.DioSmallCaps

/*
 * DIO CENTRE: MORE (quiet). DIO V2 (25 Oct): the Dio controls have one home here, in plain groups.
 *  - "Dio": Apps and chats, Rules (with Undo), History, Dashboard (the counts, one level down), Delivery. Every row opens an EXISTING route (no new setting, no new storage).
 *  - "Across Riyo": What Riyo learned (Forget), Modes, Settings. They are not Dio's; they stay reachable from here until the Riyo
 *    Centre exists (Forget and Undo must never become unreachable), then they leave.
 *  - "Your week" left: it lives in Lio.
 * A18 (OWNER-0572-COVERAGE-Q4): no gap log, no "no gaps since" line.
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
        item(key = "dio-label") { DioSmallCaps(CentreText.GROUP_DIO) }
        item(key = "apps") { MoreRow(CentreText.APPS_AND_CHATS, CentreText.APPS_AND_CHATS_LINE) { onNavigate(Routes.APPS) } }
        item(key = "rules") { MoreRow("Rules", "Your rules and undo") { onNavigate(Routes.LEARNING) } }
        item(key = "history") { MoreRow("History", "Handled, expired and kept quietly") { onNavigate(Routes.HISTORY) } }
        // The counts (all notifications, apps, categories) are EVIDENCE: one level down, not on the front (ruling Q11).
        item(key = "dashboard") { MoreRow(CentreText.DASHBOARD, CentreText.DASHBOARD_SUB) { onNavigate(CentreRoutes.DASHBOARD) } }
        item(key = "delivery") { MoreRow(CentreText.DELIVERY, CentreText.DELIVERY_LINE) { onNavigate(Routes.settings(SettingsSection.NOTIFICATIONS)) } }
        item(key = "across-label") { DioSmallCaps(CentreText.GROUP_ACROSS) }
        item(key = "learned") { MoreRow("What Riyo learned", "Your habits, the people you answer, and Forget") { onNavigate(Routes.LEARNED) } }
        item(key = "modes") { MoreRow("Modes", "Normal, Work, Focus, Sleep, Weekend") { onNavigate(Routes.MODES) } }
        item(key = "settings") { MoreRow("Settings", CentreText.SETTINGS_LINE) { onNavigate(Routes.SETTINGS) } }
    }
}

@Composable
private fun MoreRow(title: String, line: String, onClick: () -> Unit) =
    DioCalmRow(title = title, line = line, barColor = null, spoken = "$title. $line", onClick = onClick, lineMaxLines = 2)
