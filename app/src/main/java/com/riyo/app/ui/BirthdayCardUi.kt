package com.riyo.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyo.app.RiyoApplication
import com.riyo.app.data.repository.PeopleRepository
import com.riyo.app.domain.people.PersonNames
import com.riyo.app.domain.profile.BirthdayCode
import com.riyo.app.service.BirthdayCards
import com.riyo.app.service.PilotLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Gate C: an image someone shared to Riyo, opened with Riyo, or picked inside Riyo, waiting to be read. */
object IncomingCard {
    val pending = MutableStateFlow<Uri?>(null)

    /** Only images; the image itself is read once and never kept. */
    fun offer(intent: Intent?) {
        if (intent == null || intent.type?.startsWith("image/") != true) return
        val uri = when (intent.action) {
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            Intent.ACTION_VIEW -> intent.data
            else -> null
        }
        if (uri != null) pending.value = uri
    }
}

sealed interface CardState {
    data class Found(val shared: BirthdayCode.Shared) : CardState
    data object Own : CardState
    data object NotFound : CardState
    data class Done(val name: String, val result: PeopleRepository.CardResult) : CardState
}

/** "Remember Asha's birthday, 19 November?" Nothing is stored until Remember. */
@Composable
fun BirthdayCardInbox() {
    val context = LocalContext.current
    val container = (context.applicationContext as RiyoApplication).container
    val uri by IncomingCard.pending.collectAsStateWithLifecycle()
    var state by remember { mutableStateOf<CardState?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(uri) {
        val u = uri ?: return@LaunchedEffect
        val shared = withContext(Dispatchers.IO) { BirthdayCards.read(context, u) }
        val own = shared != null && runCatching { container.profile.current() }.getOrNull()?.let {
            it.birth != null && PersonNames.same(it.name, shared.name) && it.birth.dayOfMonth == shared.day && it.birth.monthValue == shared.month
        } == true
        state = when { shared == null -> CardState.NotFound; own -> CardState.Own; else -> CardState.Found(shared) }
        PilotLog.event("birthday_card_read", if (shared == null) "none" else "found")
        IncomingCard.pending.value = null
    }

    val close = { state = null }
    when (val s = state) {
        null -> Unit
        is CardState.Found -> AlertDialog(onDismissRequest = close,
            title = { Text("Remember ${s.shared.name}'s birthday, ${s.shared.dayText}?") },
            text = { Text("${s.shared.name} shared their birthday with you. Riyo keeps only the name and the day, on this phone.") },
            confirmButton = { TextButton(onClick = {
                scope.launch {
                    val r = runCatching { container.people.rememberCard(s.shared) }.getOrNull()
                    if (r != null) PilotLog.event("birthday_card_remembered", r.name)
                    state = r?.let { CardState.Done(s.shared.name, it) }
                }
            }) { Text("Remember") } },
            dismissButton = { TextButton(onClick = close) { Text("Not now") } })
        CardState.Own -> AlertDialog(onDismissRequest = close,
            title = { Text("This is your own birthday card") },
            text = { Text("Share it with the people you'd like to remember your day.") },
            confirmButton = { TextButton(onClick = close) { Text("OK") } })
        CardState.NotFound -> AlertDialog(onDismissRequest = close,
            title = { Text("No Riyo birthday card here") },
            text = { Text("Riyo couldn't find a birthday card in this image. Nothing was kept.") },
            confirmButton = { TextButton(onClick = close) { Text("OK") } })
        is CardState.Done -> AlertDialog(onDismissRequest = close,
            title = { Text(if (s.result == PeopleRepository.CardResult.REMEMBERED) "Riyo will remember ${s.name}'s birthday" else "You already remember ${s.name}'s birthday") },
            text = { Text("It's with the people and days Riyo remembers for you.") },
            confirmButton = { TextButton(onClick = close) { Text("OK") } },
            // Riyo's own People screen (an internal route, not one an outside app can ask for).
            dismissButton = { TextButton(onClick = { state = null; LaunchRoute.pending.value = Routes.RIO }) { Text("See it") } })
    }
}
