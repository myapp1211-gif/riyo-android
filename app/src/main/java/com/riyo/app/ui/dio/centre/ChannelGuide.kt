package com.riyo.app.ui.dio.centre

import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.domain.engine.ChannelCountSource
import com.riyo.app.domain.engine.ChannelGuide
import com.riyo.app.domain.engine.NoisyChannelGuide
import com.riyo.app.service.AccessReader
import com.riyo.app.service.AppIdentityResolver
import com.riyo.app.service.OngoingChannelCounts
import com.riyo.app.ui.screens.SuggestionCompact
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * NEW COPY (A14 §2.11, needs owner approval). Every string of the noisy-channel guide, in one place. The choice line is the
 * signed one, verbatim. No notification content ever reaches this card: an app label, a channel id for the tap, a count.
 */
internal object ChannelGuideText {
    fun title(app: String) = "A noisy notification from $app"
    /** The signed line (A14 §2.11), verbatim. */
    const val CHOICE = "Silent: stays in the shade quietly and still reaches Riyo. Off: gone everywhere, Riyo too."
    fun count(n: Int) = if (n == 1) "1 update seen recently" else "$n updates seen recently"
    fun action(app: String) = "Open $app's notification settings"
    const val NEVER_CHANGES = "Riyo never changes another app's settings. You choose on that page."
}

/** What opens an app's notification page. The live one is [AccessReader.openChannelSettings]; tests use a fake. */
internal fun interface ChannelSettingsLauncher { fun open(context: Context, packageName: String, channelId: String) }

/** The seams for the guide (live defaults). Only tests replace them. */
internal object ChannelGuideSeams {
    @Volatile var source: ChannelCountSource = OngoingChannelCounts
    @Volatile var launcher: ChannelSettingsLauncher = ChannelSettingsLauncher { c, p, ch -> AccessReader.openChannelSettings(c, p, ch) }
    @Volatile var clock: () -> Long = System::currentTimeMillis
}

/** The channels to guide now, from the in-memory counts and the stored "shown once" keys. */
@Composable
internal fun rememberChannelGuides(prefs: RiyoSettings?): List<ChannelGuide> {
    val source = ChannelGuideSeams.source
    val version by source.changes.collectAsState()
    val declined = prefs?.noticedDeclined.orEmpty()
    // A1 Q1 b: held while the "Not now" list (which holds "shown once") can't be read.
    val held = prefs?.notNowUnreadable == true
    return remember(version, declined, prefs == null, held) {
        if (prefs == null || held) emptyList() else NoisyChannelGuide.qualifying(source.counts(ChannelGuideSeams.clock()), declined)
    }
}

/** App labels for the guides, looked up off the main thread (the label lookup asks the package manager). */
@Composable
internal fun rememberGuideLabels(guides: List<ChannelGuide>): Map<String, String> {
    val ctx = LocalContext.current.applicationContext
    val pkgs = guides.map { it.packageName }.distinct()
    var labels by remember(pkgs) { mutableStateOf(emptyMap<String, String>()) }
    LaunchedEffect(pkgs) {
        labels = withContext(Dispatchers.IO) { pkgs.associateWith { AppIdentityResolver.label(ctx, it) } }
    }
    return labels
}

internal const val CHANNEL_GUIDE_TAG = "channel-guide"

/** One guide card: the count, the signed choice line, one tap to the app's page, and "Not now". Riyo changes nothing itself. */
@Composable
internal fun ChannelGuideCard(guide: ChannelGuide, appLabel: String, onOpen: () -> Unit, onDismiss: () -> Unit) {
    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.testTag(CHANNEL_GUIDE_TAG)) {
        SuggestionCompact(ChannelGuideText.title(appLabel), ChannelGuideText.NEVER_CHANGES, ChannelGuideText.action(appLabel),
            onAccept = onOpen, onDecline = onDismiss,
            provenance = ChannelGuideText.count(guide.updates) + ". " + ChannelGuideText.CHOICE)
    }
}
