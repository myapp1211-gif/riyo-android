package com.riyo.app.ui.dio.freeze.screens.record

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.riyo.app.domain.engine.Visibility
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.dio.PrototypeMarker
import com.riyo.app.ui.dio.freeze.CardAction
import com.riyo.app.ui.dio.freeze.CoverageBanner
import com.riyo.app.ui.dio.freeze.DioFreezePage
import com.riyo.app.ui.dio.freeze.DioFreezeShape
import com.riyo.app.ui.dio.freeze.DioFreezeSpace
import com.riyo.app.ui.dio.freeze.DioFreezeTheme
import com.riyo.app.ui.dio.freeze.DioFreezeType
import com.riyo.app.ui.dio.freeze.GlassSurface
import java.time.ZoneId

/* DIO FREEZE wave 2 — RECORD stream: the page frame and small parts the three record screens share (private wrappers). */

/** A freeze page with one lazy list: organic background, system-bar padding, the gutter. */
@Composable
internal fun RecordPage(content: LazyListScope.() -> Unit) {
    DioFreezePage {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            contentPadding = PaddingValues(start = DioFreezeSpace.gutter, end = DioFreezeSpace.gutter, bottom = DioFreezeSpace.section * 2),
            verticalArrangement = Arrangement.spacedBy(DioFreezeSpace.tight),
            content = content,
        )
    }
}

/** Back (≥48dp, labelled), the Prototype marker (every record screen can show Needs me), title and subtitle. */
internal fun LazyListScope.recordHeader(nav: Nav, title: String, subtitle: String) {
    item(key = "header") {
        val c = DioFreezeTheme.colors
        Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(top = DioFreezeSpace.tight), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(DioFreezeSpace.touch).clip(DioFreezeShape.pill)
                    .clickable(role = Role.Button, onClickLabel = DioRecordWords.BACK, onClick = nav::back)
                    .semantics { contentDescription = DioRecordWords.BACK },
                contentAlignment = Alignment.Center,
            ) { Icon(RiyoGlyphs.Back.vector, contentDescription = null, tint = c.ink, modifier = Modifier.size(24.dp)) }
            Spacer(Modifier.weight(1f))
            PrototypeMarker()
        }
        Text(title, style = DioFreezeType.headline, color = c.ink, modifier = Modifier.padding(top = DioFreezeSpace.hair).semantics { heading() })
        Text(subtitle, style = DioFreezeType.body, color = c.inkSoft)
        Spacer(Modifier.height(DioFreezeSpace.tight))
        }
    }
}

/** When Riyo isn't observing now: Riyo's existing headline + body (Visibility.headline) and the existing way to fix it. */
internal fun LazyListScope.recordObservingNotice(state: VisibilityState?, nav: Nav) {
    val (title, body) = state?.let(Visibility::headline) ?: return
    if (state == VisibilityState.UNKNOWN) return       // the coverage lines already say Riyo can't vouch
    item(key = "observing") {
        val c = DioFreezeTheme.colors
        GlassSurface(Modifier.fillMaxWidth(), tint = c.coverageContainer) {
            Text(title, style = DioFreezeType.rowTitle, color = c.ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            Text(body, style = DioFreezeType.body, color = c.inkSoft)
            when (state) {
                VisibilityState.NO_ACCESS -> CardAction("Turn on notification access", { nav.to(Routes.ACCESS) }, c.coverageInk)
                VisibilityState.PAUSED -> CardAction("Open privacy settings", { nav.to(Routes.PRIVACY) }, c.coverageInk)
                else -> Unit
            }
        }
    }
}

/** Up to three CoverageBanners (most recent first) for the gaps in a window; "Review coverage" opens the Centre's gap log. */
internal fun LazyListScope.recordGaps(gaps: List<LongRange>, now: Long, zone: ZoneId, nav: Nav) {
    val recent = gaps.sortedByDescending { it.first }
    recent.take(3).forEach { g ->
        item(key = "gap:${g.first}") { CoverageBanner(g, now, zone, onReview = { nav.to(Routes.CENTRE) }) }
    }
    if (recent.size > 3) item(key = "gap-more") {
        RecordCaption("Riyo also couldn't observe ${recent.size - 3} other time${if (recent.size - 3 == 1) "" else "s"} in this period.")
    }
}

@Composable
internal fun RecordCaption(text: String, modifier: Modifier = Modifier) {
    Text(text, style = DioFreezeType.meta, color = DioFreezeTheme.colors.inkSoft, modifier = modifier.fillMaxWidth())
}

/** An honest empty state in glass (spoken politely when it appears). */
@Composable
internal fun RecordEmpty(text: String) {
    val c = DioFreezeTheme.colors
    GlassSurface(Modifier.fillMaxWidth()) {
        Text(text, style = DioFreezeType.body, color = c.ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
}

internal fun LazyListScope.recordLoading() {
    item(key = "loading") { RecordCaption(DioRecordWords.LOADING, Modifier.padding(top = DioFreezeSpace.gap)) }
}
