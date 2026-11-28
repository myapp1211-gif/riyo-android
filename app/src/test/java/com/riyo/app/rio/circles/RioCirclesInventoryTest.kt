package com.riyo.app.rio.circles

import com.riyo.app.data.local.DataInventory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Circles phase 0 R4, section 3.8, T-I1 (signed A (1), A section 9 test 9; the owner's C-Q11 "Class A, phone only"): both circle
 * tables are Rio's, class A (device only, never a sync candidate), T4, user-authored, LOCAL_ONLY, kept until you delete them, and
 * may never leave the device. Their notes are W-C33 and W-C34 exactly (draft words, for the owner's approval by name).
 */
class RioCirclesInventoryTest {
    @Test fun t_i1_bothCircleTables_areRiosClassADeviceOnlyT4_userAuthored_localOnly_withTheirNotesExactly() {
        val notes = mapOf(
            "rio_circles" to "RIO: your circles: the name you typed and, if you moved it, its place in the RIO Circle picture (a layout choice only, never an order or a meaning); kept, empty, by Clear people and moments; removed by you or by Erase Everything",
            "rio_circle_members" to "RIO: who you put in each circle (by the Core Person uid); removed with the person, by Clear people and moments, when you take them out, or with the circle",
        )
        notes.forEach { (name, note) ->
            val e = DataInventory.tables.single { it.name == name }
            assertEquals(name, DataInventory.Kind.ROOM_TABLE, e.kind)
            assertEquals(name, DataInventory.Owner.RIO, e.owner)
            assertEquals("$name: class A, never a sync candidate (C-Q11)", DataInventory.SyncCandidacy.DEVICE_ONLY, e.sync)
            assertEquals("$name: T4 (signed A (1))", DataInventory.Tier.T4_HIGHEST, e.tier)
            assertEquals(name, DataInventory.Sensitivity.USER_AUTHORED, e.sensitivity)
            assertEquals(name, DataInventory.Location.LOCAL_ONLY, e.location)
            assertEquals("$name: kept until you delete it", DataInventory.RetentionRule.UNTIL_USER_DELETES, e.retention.rule)
            assertTrue("$name is authored", e.userAuthored)
            assertFalse("$name may not leave the device", DataInventory.mayLeaveDevice(e))
            assertEquals("$name: the note exactly (W-C33 / W-C34)", note, e.note)
            assertEquals("$name: settled by the approved model, no review flag", null, e.review)
        }
    }
}
