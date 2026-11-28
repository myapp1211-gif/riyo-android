package com.riyo.app.domain.mio.recurring

import com.riyo.app.domain.mio.recurring.RecurringTestKit.CFG
import com.riyo.app.domain.mio.recurring.RecurringTestKit.d
import com.riyo.app.domain.mio.recurring.RecurringTestKit.monthly23
import org.junit.Assert.assertEquals
import org.junit.Test

/** Mio MB-2 T-13 (plan R5; E-3, MB-1 re-check RC2 l.186): OwnerAnswers.remove makes its code under the Q-I key, as removeCancelled does. */
class OwnerAnswersRemoveQiKeyTest {
    private fun hashedKey(r: RecurringRecord): String {
        var seen = ""
        OwnerAnswers.remove(listOf(r), r.id, emptyList(), d(2026, 11, 29), CFG) { seen = it; "salted:$it" }
        return seen
    }

    @Test fun aRecordLeftWithAnOldKeyIsRemovedUnderTheQiKeyOfItsName() {
        val old = monthly23("p", "Prime Shop").copy(merchantKey = "primeshop")
        assertEquals("prime shop", hashedKey(old))
        // Negative control: the unfixed form hashed the stored key.
        assertEquals("primeshop", old.merchantKey)
    }

    @Test fun aNameThatGivesNoQiKeyFallsBackToTheStoredKey() {
        val handle = monthly23("h", "Streamflix").copy(displayName = "98765@ybl", merchantKey = "streamflix")
        assertEquals(null, merchantKeyOf(handle.displayName))
        assertEquals("streamflix", hashedKey(handle))
    }
}
