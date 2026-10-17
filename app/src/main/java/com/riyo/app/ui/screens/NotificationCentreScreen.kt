package com.riyo.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/*
 * The old Notification Centre SCREEN is retired (task DIO-RC-UX-001): Routes.CENTRE now renders the DIO-owned Riyo Centre
 * (ui/dio/centre/CentreHome). Its suggestion cards moved to CentreSuggestionsScreen, its History / Your week / What Riyo learned /
 * Rules / Modes / Settings rows and the Decision 9 "When Riyo couldn't see" log moved to CentreMoreScreen. Only the helper below
 * stays, because TodayCapNoteTest still covers it.
 */

/**
 * Riyo Centre lists at most [com.riyo.app.domain.engine.NotificationCentre.TODAY_MAX] of the last 24 hours. When more
 * arrived, say so and lead to History, which keeps them all. Shown only when the list is actually capped and the user
 * has opened the full list with "Show all" ([expanded]); the true total stays in the Today count either way.
 */
@Composable
internal fun TodayCapNote(total: Int, shown: Int, expanded: Boolean, onHistory: () -> Unit) {
    if (!expanded || total <= shown) return
    Text(
        "Showing the newest $shown of $total from the last 24 hours. History has them all.",
        style = MaterialTheme.typography.bodySmall,
        color = com.riyo.app.ui.theme.RiyoTheme.colors.textMuted,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onHistory)
            .padding(horizontal = 4.dp, vertical = 8.dp),
    )
}
