package com.riyo.app.ui.mio

import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.isRoot
import androidx.room.Room
import com.riyo.app.data.local.RiyoDatabase

/** Shared helpers of the MB-2 Route B UI tests: every Text, editable value and content description in the tree, unmerged. */
internal object MioUiTestKit {
    fun allText(p: SemanticsNodeInteractionsProvider): List<String> = p.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().flatMap { root ->
        fun walk(n: SemanticsNode): List<String> =
            n.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty() +
                n.config.getOrNull(SemanticsProperties.EditableText)?.text?.let { listOf(it) }.orEmpty() +
                n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
                n.config.getOrNull(SemanticsProperties.StateDescription)?.let { listOf(it) }.orEmpty() +
                n.children.flatMap(::walk)
        walk(root)
    }

    fun has(p: SemanticsNodeInteractionsProvider, text: String) = allText(p).any { it.contains(text) }

    /** Every row of the three A22 tables, for "byte-unchanged" checks. */
    fun a22(db: RiyoDatabase): Map<String, List<List<String?>>> = listOf("mio_recurring", "mio_recurring_payments", "mio_recurring_dismissed").associateWith { t ->
        db.openHelper.readableDatabase.query("SELECT * FROM `$t` ORDER BY 1").use { c ->
            generateSequence { if (c.moveToNext()) (0 until c.columnCount).map { if (c.isNull(it)) null else c.getString(it) } else null }.toList()
        }
    }

    /** Runs the main looper (where viewModelScope works) until [cond] holds, at most 20 s. */
    fun idleUntil(cond: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!cond() && System.currentTimeMillis() < end) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(5) }
        org.junit.Assert.assertTrue("timed out", cond())
    }

    fun memoryDb(context: android.content.Context) = Room.inMemoryDatabaseBuilder(context, RiyoDatabase::class.java).allowMainThreadQueries().build()
}
