package com.riyo.app.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material.icons.outlined.DeleteOutline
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
                    2 -> AttentionStaysYours()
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
                Button(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }) { Text("Continue") }
            } else {
                // No dark patterns: "later" is a real, equally visible option.
                if (!granted) TextButton(onClick = ::finish) { Text("Not now") }
                Spacer(Modifier.weight(1f))
                AnimatedContent(granted, label = "cta") { ok ->
                    if (ok) Button(onClick = ::finish) { Text("Go to Riyo") }
                    else Button(onClick = { NotificationAccess.openSettings(context) }) { Text("Open settings") }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.Hero(title: String, body: String) {
    Box(
        Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
        Box(Modifier.size(12.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondary))
    }
    Spacer(Modifier.height(8.dp))
    Text(title, style = MaterialTheme.typography.displaySmall)
    Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ColumnScope.MeetRiyo(name: String, onName: (String) -> Unit) {
    Hero(
        "Meet Riyo",
        "Your phone receives everything.\nRiyo helps you decide what deserves your attention.",
    )
    Spacer(Modifier.height(12.dp))
    Text(
        "Less noise. More meaning.",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
    )
    Spacer(Modifier.height(20.dp))
    OutlinedTextField(
        value = name,
        onValueChange = onName,
        label = { Text("What should Riyo call you? (optional)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ColumnScope.OnePlace() {
    Hero("Spaces for your life", "Riyo sorts notifications into Spaces like Money, Work and Personal, and pulls out the few things that actually need you.")
    val cats = listOf(Category.FINANCE, Category.WORK, Category.PERSONAL, Category.SOCIAL, Category.SHOPPING, Category.ENTERTAINMENT)
    cats.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            pair.forEach { c ->
                RiyoCard(Modifier.weight(1f)) {
                    CategoryBadge(c, 36.dp)
                    Spacer(Modifier.height(10.dp))
                    Text(c.shortLabel, style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.AttentionStaysYours() {
    Hero("Your attention stays yours", "Notifications can contain private things: bank alerts, messages, codes. Riyo is built so they never leave your phone.")
    PrivacyPoint(Icons.Outlined.PhoneAndroid, "Processed on this phone", "Sorting and ranking run on-device. No account, no server.")
    PrivacyPoint(Icons.Outlined.WifiOff, "No internet permission", "This build of Riyo cannot connect to the internet at all. Android enforces it.")
    PrivacyPoint(Icons.Outlined.DeleteOutline, "Kept briefly, deleted easily", "History is auto-deleted after 7 days by default. Wipe it any time.")
    PrivacyPoint(Icons.Outlined.Lock, "Never sold, never shared", "Not for ads, not for training, not for anyone.")
}

@Composable
fun PrivacyPoint(icon: ImageVector, title: String, body: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp).size(22.dp))
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ColumnScope.AllowAccess(granted: Boolean) {
    Hero(
        "Allow notification access",
        "To organize notifications, Android requires you to turn on “Notification access” for Riyo in system settings. Riyo can't do this for you. " +
            "Riyo sees notifications after they arrive: it helps you stop reacting to every one, it doesn't block them.",
    )
    AccessExplainer(granted)
}

@Composable
fun AccessExplainer(granted: Boolean) {
    val context = LocalContext.current
    if (granted) {
        RiyoCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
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
