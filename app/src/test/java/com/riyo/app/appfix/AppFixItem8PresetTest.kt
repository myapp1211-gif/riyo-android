package com.riyo.app.appfix

import com.riyo.app.domain.rio.RelationshipLabels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** App fixes 25 Nov, item 8 (FD-4): the "Important Person" preset is not offered; a label already saved stays as typed. */
class AppFixItem8PresetTest {
    @Test fun importantPersonIsNotOffered_butASavedLabelStays() {
        assertFalse("Important Person" in RelationshipLabels.presets)
        assertFalse(RelationshipLabels.presets.any { it.contains("Important", ignoreCase = true) })
        assertEquals("Important Person", RelationshipLabels.clean("Important Person"))
    }
}
