package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.engine.ModePolicy
import com.riyo.app.domain.engine.ModeTreatment
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.ModeSettings
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.SpaceTreatment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Modes are Space-aware: defaults per Space, custom Spaces, and the user's adjustments. */
class ModeSpaceTest {
    @Test fun focusDefaultsPerSpace() {
        val s = ModeSettings()
        val expected = mapOf(
            Category.FINANCE to SpaceTreatment.LET_THROUGH, Category.CALENDAR to SpaceTreatment.LET_THROUGH,
            Category.TRAVEL_DELIVERY to SpaceTreatment.LET_THROUGH, Category.WORK to SpaceTreatment.LATER,
            Category.PERSONAL to SpaceTreatment.LATER, Category.SOCIAL to SpaceTreatment.QUIET,
            Category.SHOPPING to SpaceTreatment.QUIET, Category.ENTERTAINMENT to SpaceTreatment.QUIET, Category.NEWS to SpaceTreatment.QUIET,
        )
        expected.forEach { (space, t) -> assertEquals(space.name, t, s.treatmentFor(AttentionMode.FOCUS, space.name)) }
    }

    @Test fun normalIsNeverAdjustable() {
        val s = ModeSettings().with(AttentionMode.NORMAL, Category.SOCIAL.name, SpaceTreatment.QUIET)
        assertEquals(SpaceTreatment.LET_THROUGH, s.treatmentFor(AttentionMode.NORMAL, Category.SOCIAL.name))
        assertTrue(s.encode().isEmpty())
    }

    @Test fun customSpacesUseTheOtherColumnUntilAdjusted() {
        val s = ModeSettings()
        assertEquals(SpaceTreatment.LATER, s.treatmentFor(AttentionMode.FOCUS, "custom:clients"))
        assertEquals(SpaceTreatment.QUIET, s.treatmentFor(AttentionMode.SLEEP, "custom:clients"))
        val adjusted = s.with(AttentionMode.FOCUS, "custom:clients", SpaceTreatment.LET_THROUGH)
        assertEquals(SpaceTreatment.LET_THROUGH, adjusted.treatmentFor(AttentionMode.FOCUS, "custom:clients"))
        val item = note(space = Category.WORK, level = PriorityLevel.IMPORTANT).copy(customSpaceId = "custom:clients")
        assertEquals(ModeTreatment.SURFACE, ModePolicy.decide(item, ModeContext(AttentionMode.FOCUS, settings = adjusted), now).treatment)
        assertEquals(ModeTreatment.DEFER, ModePolicy.decide(item, ModeContext(AttentionMode.FOCUS), now).treatment)
    }

    @Test fun adjustmentsRoundTripAndResetToDefault() {
        val s = ModeSettings()
            .with(AttentionMode.FOCUS, Category.SOCIAL.name, SpaceTreatment.LET_THROUGH)
            .with(AttentionMode.WORK, "custom:family", SpaceTreatment.QUIET)
        val restored = ModeSettings.decode(s.encode())
        assertEquals(s, restored)
        assertTrue(restored.isAdjusted(AttentionMode.FOCUS, Category.SOCIAL.name))
        val reset = restored.with(AttentionMode.FOCUS, Category.SOCIAL.name, null)
        assertFalse(reset.isAdjusted(AttentionMode.FOCUS, Category.SOCIAL.name))
        // Setting a treatment equal to the default stores nothing.
        assertTrue(ModeSettings().with(AttentionMode.FOCUS, Category.WORK.name, SpaceTreatment.LATER).encode().isEmpty())
        assertEquals(ModeSettings(), ModeSettings.decode(setOf("garbage", "FOCUS|x", "NOPE|WORK|QUIET")))
    }

    @Test fun modeDecisionUsesWhereTheItemLivesNotWhatItIs() {
        // An Amazon item the user moved into Money: in Focus it follows Money (let through), not Shopping (quiet).
        val moved = note(space = Category.SHOPPING, level = PriorityLevel.IMPORTANT).copy(category = Category.FINANCE)
        assertEquals(ModeTreatment.SURFACE, ModePolicy.decide(moved, ModeContext(AttentionMode.FOCUS), now).treatment)
    }
}
