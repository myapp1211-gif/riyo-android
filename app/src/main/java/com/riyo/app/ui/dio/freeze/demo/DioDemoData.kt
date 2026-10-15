package com.riyo.app.ui.dio.freeze.demo

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.riyo.app.ui.dio.freeze.DioFreezeShape
import com.riyo.app.ui.dio.freeze.DioFreezeTheme
import com.riyo.app.ui.dio.freeze.DioFreezeType

/*
 * DIO FREEZE — DEMO DATA RULES (owner brief OWNER-DIO-FINAL-IMPL-1015). Deterministic prototype data is allowed ONLY
 * for a component with no real data path, isolated in this file, every demo item visibly labelled "Demo" ([DemoMarker])
 * and never mixed into real lists ([DioDemo.withoutDemo]).
 *
 * As of this commit NO component needs demo items: every freeze component takes the contract types
 * (domain/engine/dio/world) and real data. The component gallery's sample values are constructed in the gallery only,
 * under its own "Component gallery · sample values" label. This file therefore holds only the rule helpers.
 */
object DioDemo {
    const val LABEL = "Demo"
    /** Every demo id starts with this, so a demo item can be recognised and filtered anywhere. */
    const val ID_PREFIX = "demo:"
    fun isDemo(id: String): Boolean = id.startsWith(ID_PREFIX)
    /** Guards a real list: drops anything carrying a demo id. */
    fun <T> withoutDemo(items: List<T>, id: (T) -> String): List<T> = items.filterNot { isDemo(id(it)) }
}

/** The visible "Demo" label for a demo item. */
@Composable
fun DemoMarker(modifier: Modifier = Modifier) {
    val c = DioFreezeTheme.colors
    Text(DioDemo.LABEL, style = DioFreezeType.meta, color = c.coverageInk,
        modifier = modifier.clip(DioFreezeShape.pill).border(1.dp, c.coverage, DioFreezeShape.pill)
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .semantics { contentDescription = "Demo item: sample data, not from your phone" })
}
