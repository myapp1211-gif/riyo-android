package com.riyo.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.domain.engine.SundayReset
import com.riyo.app.ui.SettingsViewModel
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.theme.RiyoTheme
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/** Contract v2.3 #51 (a): the Sunday Reset switch, and its day and time once it is on. DRAFT wording, not yet approved by name. */
internal object SundayResetText {
    const val TITLE = "Sunday Reset"
    const val BODY = "Once a week, one silent notification inviting you to look at what's coming up: your dues, appointments and deliveries " +
        "on Home. The lock screen shows only \"Riyo\". Off by default."
    const val CHANGE_TIME = "Change the time"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SundayResetCard(s: RiyoSettings, vm: SettingsViewModel) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    RiyoCard {
        ToggleRow(title = SundayResetText.TITLE, body = SundayResetText.BODY, checked = s.sundayReset, onChange = vm::setSundayReset)
        if (s.sundayReset) {
            Spacer(Modifier.height(10.dp))
            Text(SundayReset.whenLine(DayOfWeek.of(s.sundayResetDay), s.sundayResetMinute), style = MaterialTheme.typography.bodyMedium,
                color = RiyoTheme.colors.textSecondary)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DayOfWeek.entries.forEach { d ->
                    com.riyo.app.ui.design.RiyoChip(d.getDisplayName(TextStyle.SHORT, Locale.ENGLISH), d.value == s.sundayResetDay,
                        onClick = { vm.setSundayResetTime(d.value, s.sundayResetMinute) })
                }
            }
            TextButton(onClick = {
                android.app.TimePickerDialog(ctx, { _, h, m -> vm.setSundayResetTime(s.sundayResetDay, h * 60 + m) },
                    s.sundayResetMinute / 60, s.sundayResetMinute % 60, false).show()
            }) { Text(SundayResetText.CHANGE_TIME) }
        }
    }
}
