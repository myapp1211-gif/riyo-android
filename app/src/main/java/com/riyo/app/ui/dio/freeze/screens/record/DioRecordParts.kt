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

/** Back (≥48dp, round, labelled), the Prototype marker (every record screen can show Needs me), a serif title and subtitle. */
internal fun LazyListScope.recordHeader(back: () -> Unit, title: String, subtitle: String, marker: Boolean = true) {
    item(key = "header") {
        com.riyo.app.ui.dio.freeze.DioHeroHeader(title, subtitle, back, backLabel = DioRecordWords.BACK, trailing = { if (marker) PrototypeMarker() })
    }
}

/** When Riyo isn't observing now: Riyo's existing headline + body (Visibility.headline) and the existing way to fix it. */
internal fun LazyListScope.recordObservingNotice(state: VisibilityState?, go: (String) -> Unit) {
    val (title, body) = state?.let(Visibility::headline) ?: return
    if (state == VisibilityState.UNKNOWN) return       // the coverage lines already say Riyo can't vouch
    item(key = "observing") {
        val c = DioFreezeTheme.colors
        com.riyo.app.ui.dio.freeze.DioFogMark(title, body, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, action = when (state) {
            VisibilityState.NO_ACCESS -> ({ CardAction("Turn on notification access", { go(Routes.ACCESS) }, c.coverageInk) })
            VisibilityState.PAUSED -> ({ CardAction("Open privacy settings", { go(Routes.PRIVACY) }, c.coverageInk) })
            else -> null
        })
    }
}

/**
 * EVERY recorded gap in a window (DioWorld.coverageGaps: 1 minute or more), most recent first. Only gaps that earn a
 * BANNER (still open, or 10 minutes or more: DioWorldModel.bannerGaps) are drawn as banners (up to three); every other
 * gap is a fog mark. So a list, its count and its text always agree, and a short gap never produces a banner.
 */
internal fun LazyListScope.recordGaps(gaps: List<LongRange>, now: Long, zone: ZoneId, go: (String) -> Unit) {
    val all = gaps.sortedByDescending { it.first }
    val banners = com.riyo.app.domain.engine.dio.world.DioWorldModel.bannerGaps(all, now).take(3)
    banners.forEach { g -> item(key = "gap:${g.first}") { CoverageBanner(g, now, zone, onReview = { go(Routes.CENTRE) }) } }
    val rest = all.filter { it !in banners }
    rest.take(GAP_LIST_CAP).forEach { g ->
        item(key = "gap:${g.first}") {
            com.riyo.app.ui.dio.freeze.DioFogMark(DioRecordArchive.fogTitle(g, now, zone), DioRecordArchive.FOG_BODY)
        }
    }
    if (rest.size > GAP_LIST_CAP) item(key = "gap-more") {
        RecordCaption("Riyo also couldn't observe ${rest.size - GAP_LIST_CAP} other time${if (rest.size - GAP_LIST_CAP == 1) "" else "s"} in this period.")
    }
}

private const val GAP_LIST_CAP = 12

@Composable
internal fun RecordCaption(text: String, modifier: Modifier = Modifier) {
    Text(text, style = DioFreezeType.meta, color = DioFreezeTheme.colors.inkSoft, modifier = modifier.fillMaxWidth())
}

/** An honest empty state in glass (spoken politely when it appears). */
@Composable
internal fun RecordEmpty(text: String) {
    val c = DioFreezeTheme.colors
    Text(text, style = DioFreezeType.body, color = c.ink,
        modifier = Modifier.fillMaxWidth().padding(vertical = DioFreezeSpace.gap).semantics { liveRegion = LiveRegionMode.Polite })
}

internal fun LazyListScope.recordLoading() {
    item(key = "loading") { RecordCaption(DioRecordWords.LOADING, Modifier.padding(top = DioFreezeSpace.gap)) }
}
