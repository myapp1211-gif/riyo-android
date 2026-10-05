package com.riyo.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.design.RiyoGlyph
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoIcon
import com.riyo.app.ui.theme.RiyoTheme

/*
 * Contract v1.6 #22: a Riyo intelligence system that is part of Riyo but not built yet (Mio, Rio). It is shown, calm and
 * intentionally locked: its name, its question, and that it is under construction. It reads no data at all, so it can
 * never show a number, an amount, a currency or a sample; no error or warning styling.
 */
enum class LockedWorld(val route: String, val title: String, val kind: String, val question: String, val promise: String) {
    MIO(Routes.MIO, "Mio", "Money Intelligence", "What's happening with my money?", "Your money world will live here when it's ready."),
    RIO(Routes.RIO, "Rio", "Relationship Centre", "Who matters in my life?", "Your relationships will live here when they're ready."),
    ;

    val glyph: RiyoGlyph get() = when (this) { MIO -> RiyoGlyphs.Money; RIO -> RiyoGlyphs.Personal }
}

@Composable
fun LockedWorldScreen(world: LockedWorld, nav: Nav) {
    val c = RiyoTheme.colors
    RiyoScaffold(
        title = world.title,
        onBack = null,
        actions = { RiyoGlyphButton(false) { nav.to(Routes.CENTRE) } },
        subtitle = world.kind,
    ) {
        item(key = "locked") {
            Column(
                Modifier.fillMaxWidth().padding(top = 48.dp, bottom = 32.dp, start = 12.dp, end = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(Modifier.size(96.dp).clip(CircleShape).background(c.surface).border(1.dp, c.divider, CircleShape), contentAlignment = Alignment.Center) {
                    RiyoIcon(world.glyph, c.textSecondary, size = 40.dp)
                }
                Spacer(Modifier.height(4.dp))
                Text(world.question, style = MaterialTheme.typography.headlineSmall, color = c.textPrimary, textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() })
                Text("UNDER CONSTRUCTION", style = MaterialTheme.typography.labelMedium, color = c.textSecondary, letterSpacing = 1.6.sp,
                    modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(c.surfaceMuted).padding(horizontal = 12.dp, vertical = 6.dp))
                Text(world.promise, style = MaterialTheme.typography.bodyLarge, color = c.textSecondary, textAlign = TextAlign.Center)
                Text("${world.title} is part of Riyo. Nothing is collected or shown here yet.", style = MaterialTheme.typography.bodySmall,
                    color = c.textMuted, textAlign = TextAlign.Center)
            }
        }
    }
}
