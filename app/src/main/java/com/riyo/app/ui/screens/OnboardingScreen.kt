package com.riyo.app.ui.screens

import com.riyo.app.ui.design.RiyoIcons

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.riyo.app.domain.model.Category
import com.riyo.app.service.NotificationAccess
import com.riyo.app.ui.SettingsViewModel
import com.riyo.app.ui.components.CategoryBadge
import com.riyo.app.ui.components.RiyoCard
import com.riyo.app.ui.components.rememberNotificationAccess
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(vm: SettingsViewModel, onDone: () -> Unit) {
    val pager = rememberPagerState(pageCount = { 4 })
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf("") }
    val granted = rememberNotificationAccess()
    val context = LocalContext.current

    fun finish() {
        vm.completeOnboarding(name)
        onDone()
    }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding().imePadding()
    ) {
        HorizontalPager(state = pager, modifier = Modifier.weight(1f)) { page ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 40.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (page) {
                    0 -> MeetRiyo(name) { name = it }
                    1 -> OnePlace()
                    2 -> AttentionStaysYours(name) { name = it }
                    else -> AllowAccess(granted)
                }
            }
        }

        // Page dots
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.Center) {
            repeat(4) { i ->
                val active = pager.currentPage == i
                val w by animateDpAsState(if (active) 22.dp else 8.dp, label = "dot")
                val c by animateColorAsState(
                    if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, label = "dotColor",
                )
                Box(Modifier.padding(horizontal = 4.dp).height(8.dp).width(w).clip(CircleShape).background(c))
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val last = pager.currentPage == 3
            if (!last) {
                TextButton(onClick = { scope.launch { pager.animateScrollToPage(3) } }) { Text("Skip intro") }
                Spacer(Modifier.weight(1f))
                com.riyo.app.ui.design.RiyoPrimaryButton("Continue", { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } })
            } else {
                // No dark patterns: "later" is a real, equally visible option.
                if (!granted) TextButton(onClick = ::finish) { Text("Not now") }
                Spacer(Modifier.weight(1f))
                AnimatedContent(granted, label = "cta") { ok ->
                    if (ok) com.riyo.app.ui.design.RiyoPrimaryButton("Go to Riyo", ::finish)
                    else com.riyo.app.ui.design.RiyoPrimaryButton("Continue", { NotificationAccess.openSettings(context) })
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.Hero(title: String, body: String, showSun: Boolean = true, sunX: Float = 0.78f) {
    val c = com.riyo.app.ui.theme.RiyoTheme.colors
    // A Riyo landscape, not a permission screen.
    com.riyo.app.ui.design.RiyoLandscape(
        Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(com.riyo.app.ui.theme.RiyoRadius.hero)).background(c.backgroundSecondary),
        sunX = sunX, sunY = 0.32f, showSun = showSun,
    )
    Spacer(Modifier.height(com.riyo.app.ui.theme.RiyoSpacing.s))
    Text(title, style = MaterialTheme.typography.headlineLarge, color = c.textPrimary)
    Text(body, style = MaterialTheme.typography.bodyLarge, color = c.textSecondary)
}

@Composable
private fun ColumnScope.MeetRiyo(name: String, onName: (String) -> Unit) {
    Hero("Your phone knows everything.", "Messages. Money. Work. Shopping. Travel. People.", sunX = 0.22f)
    val cats = listOf(Category.PERSONAL, Category.FINANCE, Category.WORK, Category.SHOPPING, Category.TRAVEL_DELIVERY, Category.SOCIAL)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        cats.forEach { c -> CategoryBadge(c, 44.dp) }
    }
}

@Composable
private fun ColumnScope.OnePlace() {
    Hero("You don't need to check everything.", "Riyo understands what deserves your attention, and keeps the rest quietly organized in Spio.", sunX = 0.5f)
    PrivacyPoint(com.riyo.app.ui.design.RiyoGlyphs.Important, "Now, Today, Later", "The few things that need you, in order.")
    PrivacyPoint(com.riyo.app.ui.design.RiyoGlyphs.Spaces, "Spio: the areas of your life", "Money, Work, Personal… as counts, never message text.")
}

@Composable
private fun ColumnScope.AttentionStaysYours(name: String, onName: (String) -> Unit) {
    Hero("And helps you understand your habits.", "Srio shows how you use your attention, compared only with you.", sunX = 0.8f)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        com.riyo.app.ui.design.RiyoLogo(com.riyo.app.ui.design.LogoVariant.STACKED, height = 120.dp)
    }
    OutlinedTextField(
        value = name,
        onValueChange = onName,
        label = { Text("What should Riyo call you? (optional)") },
        singleLine = true,
        shape = RoundedCornerShape(com.riyo.app.ui.theme.RiyoRadius.pill),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
fun PrivacyPoint(glyph: com.riyo.app.ui.design.RiyoGlyph, title: String, body: String) {
    val c = com.riyo.app.ui.theme.RiyoTheme.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        com.riyo.app.ui.design.RiyoIconTile(glyph, c.teal, size = 44.dp)
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
        }
    }
}

@Composable
private fun ColumnScope.AllowAccess(granted: Boolean) {
    Hero(
        "Notification access",
        "Riyo needs to see incoming notifications so it can understand what deserves your attention. Android asks you to turn this on in system settings; " +
            "Riyo can't do it for you. It sees notifications after they arrive, and never blocks them.",
        showSun = false,
    )
    PrivacyPoint(com.riyo.app.ui.design.RiyoGlyphs.Phone, "Processed on this phone", "No account, no server, no internet permission.")
    PrivacyPoint(com.riyo.app.ui.design.RiyoGlyphs.Privacy, "Shoulder-safe by design", "Cards show who and how many, never message text.")
    PrivacyPoint(com.riyo.app.ui.design.RiyoGlyphs.Delete, "Kept briefly, deleted easily", "History is removed after 7 days by default.")
    AccessExplainer(granted)
}

@Composable
fun AccessExplainer(granted: Boolean) {
    val context = LocalContext.current
    if (granted) {
        RiyoCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(RiyoIcons.Handled, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Text("Access is on. Riyo will start organizing new notifications.", style = MaterialTheme.typography.bodyLarge)
            }
        }
    } else {
        AccessDetails(onOpenAppInfo = { NotificationAccess.openAppInfo(context) })
    }
}

@Composable
private fun AccessDetails(onOpenAppInfo: () -> Unit) {
    RiyoCard {
        Text("What Riyo will be able to see", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(6.dp))
        Text(
            "The title and text of notifications as they arrive, which app sent them, and whether you tapped or dismissed them.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        Text("What it will not do", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(6.dp))
        Text(
            "Send anything off your phone, reply on your behalf, or read old notifications you already cleared. You can switch access off any time.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    RiyoCard {
        Text("If the switch is greyed out", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(6.dp))
        Text(
            "Android 13+ restricts this setting for apps installed outside an app store. Open App info → ⋮ menu → “Allow restricted settings”, then come back.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onOpenAppInfo) { Text("Open App info") }
    }
}

@Composable
fun AccessScreen(onBack: () -> Unit) {
    val granted = rememberNotificationAccess()
    val context = LocalContext.current
    RiyoScaffold(title = "Notification access", onBack = onBack) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Riyo only works with the Android permission called Notification access. You grant it in system settings, and you can revoke it there at any time.",
                    style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AccessExplainer(granted)
                if (!granted) {
                    Button(onClick = { NotificationAccess.openSettings(context) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Open notification access settings")
                    }
                } else {
                    TextButton(onClick = { NotificationAccess.openSettings(context) }) { Text("Manage or revoke access") }
                }
            }
        }
    }
}
