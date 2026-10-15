package com.riyo.app.ui.dio.integration

import com.riyo.app.ui.FlowKind
import com.riyo.app.ui.FlowObject
import com.riyo.app.ui.FlowZone
import com.riyo.app.ui.dio.DioMoving
import com.riyo.app.ui.dio.home.CalmHomeInDio
import com.riyo.app.ui.dio.situations.dioSituationFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Integration joins (prototype): R-H3 moved-from-Home list and In progress → situation detail. */
@RunWith(RobolectricTestRunner::class)
class DioIntegrationJoinsTest {
    private fun obj(key: String, kind: FlowKind, lead: Long?, thread: String? = null) =
        FlowObject(key, FlowZone.NEXT, kind, "com.example", "Example", "Title $key", "Open request", "2 h ago",
            needsYou = false, leadId = lead, threadId = thread)

    @Test fun movedListSkipsWhatSituationsAlreadyShow() {
        val inDio = listOf(
            obj("e:parcel", FlowKind.EVENT, 1),          // same event key as a situation
            obj("due:bill", FlowKind.DUE, 2),            // same lead as a dated situation
            obj("t:chat", FlowKind.THREAD, 3, "chat"),   // same conversation
            obj("ask:x", FlowKind.ASK, 4, "x"),          // not a situation: stays
            obj("due:later", FlowKind.DUE, 5),           // not a situation: stays
        )
        val out = CalmHomeInDio.notInSituations(inDio, setOf("e:parcel", "d:2"), setOf(1L, 2L), setOf("chat"))
        assertEquals(listOf("ask:x", "due:later"), out.map { it.key })
    }

    @Test fun movedLineUsesHomeWordsOnly() {
        assertEquals("Open request · 2 h ago · Example", CalmHomeInDio.line(obj("ask:x", FlowKind.ASK, 4, "x")))
    }

    @Test fun inProgressRowsOpenTheirSituation() {
        val live = DioMoving("live:abc", "Package delivery", "Out for delivery", "Shop", null, null, 7, 0, DioMoving.Kind.LIVE)
        val up = DioMoving("up:bill-1", "Card payment", "Due tomorrow", "Bank", null, null, 9, 0, DioMoving.Kind.COMING_UP)
        assertEquals("dio/situations/" + android.net.Uri.encode("e:abc"), dioSituationFor(live))
        assertEquals("dio/situations/" + android.net.Uri.encode("d:9"), dioSituationFor(up))
    }

    private val banned = Regex("""(?i)\b(quiet|calm|busy|busier|quieter|peace|needs you|need you|waiting on you|nothing happened|awareness|escalat|score|streak|badge|\bAI\b)""")

    @Test fun newCopyAvoidsBannedWords() {
        (CalmHomeInDio.newCopy + listOf(
            "Home tab shows the prototype Home (Now only). Show the signed Home instead",
            "Home tab shows the signed Home (rev 2.6). Show the prototype Home instead",
        )).forEach { assertFalse(it, banned.containsMatchIn(it)) }
    }
}
