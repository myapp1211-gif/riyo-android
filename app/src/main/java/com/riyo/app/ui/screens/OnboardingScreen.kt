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
        StorageNotices(Modifier.padding(horizontal = 16.dp))
        HorizontalPager(state = pager, modifier = Modifier.weight(1f)) { page ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 40.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (page) {
                    0 -> MeetRiyo(name) { name = it }
                    1 -> OnePlace()
                    2 -> AttentionStaysYours(name) { name = it }
                    else -> AllowAccess(vm)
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
                    else com.riyo.app.ui.design.RiyoPrimaryButton("Turn on notifications", { NotificationAccess.openSettings(context) })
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
    Hero("You don't need to check everything.", "Riyo understands what deserves your attention, and keeps the rest quietly organized in Dio.", sunX = 0.5f)
    PrivacyPoint(com.riyo.app.ui.design.RiyoGlyphs.Important, "Now, Today, Later", "The few things that need you, in order.")
    PrivacyPoint(com.riyo.app.ui.design.RiyoGlyphs.Spaces, "Dio: the areas of your life", "Money, Work, Personal… as counts, never message text.")
}

@Composable
private fun ColumnScope.AttentionStaysYours(name: String, onName: (String) -> Unit) {
    Hero("And helps you understand your habits.", "Fio shows how you use your attention, compared only with you.", sunX = 0.8f)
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

/**
 * The one access step: Riyo explains what it can use, and you choose. Notifications are the core;
 * everything else is optional and can be set later in Settings → Riyo access. Same list as there.
 */
@Composable
private fun ColumnScope.AllowAccess(vm: SettingsViewModel) {
    Hero(
        "Choose what Riyo can use",
        "Riyo works better when it can understand your phone and your life. Notifications are the core; the rest is up to you, " +
            "and you can change any of it later in Settings → Riyo access.",
        showSun = false,
    )
    PrivacyPoint(com.riyo.app.ui.design.RiyoGlyphs.Phone, "Processed on this phone", "No account, no server, no internet permission.")
    PrivacyPoint(com.riyo.app.ui.design.RiyoGlyphs.Privacy, "Shoulder-safe by design", "Cards show who and how many, never message text.")
    // Contract v4 Decision 7: what is stored, for how long, and that it is encrypted.
    PrivacyPoint(com.riyo.app.ui.design.RiyoGlyphs.Data, "Stored on this phone, encrypted", "Riyo keeps the title and text of your notifications for 7 days (you can choose 1 to 30), encrypted with a key kept in this phone's Android Keystore. Nothing leaves the phone. $A20_TEXT_NOT_SHOWN_SENTENCE")
    // Contract v2.3 #53: the microphone is never offered at onboarding, only when you first record.
    RiyoAccessList(vm, com.riyo.app.domain.access.AccessKind.entries.filter { it != com.riyo.app.domain.access.AccessKind.MICROPHONE })
}
