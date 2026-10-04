package com.riyo.app.service

import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.engine.Disposition
import com.riyo.app.domain.engine.ShadeTidy
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.PriorityLevel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Session 24 on the OnePlus (E run): two live listener bindings; a tidied notification was recorded "Removed by App". */
class OwnRemovalsTest {
    @After fun clear() = OwnRemovals.clearForTests()

    @Test fun aRemovalDeliveredTwice_isRiyosBothTimes() {
        OwnRemovals.mark("k", OwnRemovals.By.TIDY, now = 1_000)
        assertEquals(OwnRemovals.By.TIDY, OwnRemovals.of("k", now = 1_100))
        assertEquals("the second delivery still finds the mark", OwnRemovals.By.TIDY, OwnRemovals.of("k", now = 1_200))
    }

    @Test fun aRepostAfterTheRemoval_isNoLongerRiyos_aDuplicateOfTheOldPostChangesNothing() {
        OwnRemovals.mark("k", OwnRemovals.By.RELAY, now = 5_000)
        OwnRemovals.repostedAt("k", postTime = 4_000)          // the same old post, delivered again
        assertEquals(OwnRemovals.By.RELAY, OwnRemovals.of("k", now = 6_000))
        OwnRemovals.repostedAt("k", postTime = 7_000)          // the app posted it again
        assertNull(OwnRemovals.of("k", now = 7_100))
    }

    @Test fun marksExpire() {
        OwnRemovals.mark("k", OwnRemovals.By.TIDY, now = 0)
        assertNull(OwnRemovals.of("k", now = OwnRemovals.TTL_MS + 1))
    }

    // Session 24: "Asha · Open request" stayed on Home while Riyo tidied its notification (rated noise) from the shade.
    @Test fun anOpenRequestFromAPerson_staysInTheShade_evenRatedNoise() {
        val ask = note(level = PriorityLevel.NOISE, space = Category.PERSONAL, title = "Asha", text = "can you send the file today?",
            sender = "Asha", app = "WhatsApp", pkg = "com.whatsapp")
        assertEquals(Disposition.RETAIN, ShadeTidy.decide(ask, null, enabled = true))
        val chatter = ask.copy(text = "haha nice")
        assertEquals("plain noise is still tidied", Disposition.DISMISS, ShadeTidy.decide(chatter, null, enabled = true))
    }
}
