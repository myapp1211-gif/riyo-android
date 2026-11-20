package com.riyo.app.rt1

import com.riyo.app.domain.lio.PlaceCategory
import com.riyo.app.domain.lio.Places
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * LI-3 (LIO-02 / DIO-04): `Places.category` matches its online, table and business lists by whole words (a single-word entry
 * also with one trailing "s"), with the order of the checks unchanged.
 *
 * The first five tests are the overlay's X-B cases (Rt1LioRulesTest at V), copied unchanged: a person's first name is not a
 * place. The tests after them are new. `control_...` tests pass at V and after; every other test fails at V and passes after.
 * Known limit, not tested here: a name that is exactly a list entry (for example "Sagar") still reads as a place.
 * Synthetic merchant names only; the first names are the plan's and the brief's inputs (generic names, not any real record).
 */
class Li3PlaceCueTest {

    // ------------------------------------------------------------------ X-B: a person's name is not a place (from the overlay)

    @Test fun control_aBusinessNameStillHasAPlaceCategory_passesAtV() {
        assertNotNull("control: a coffee house is a place", Places.category("Lantern Coffee House"))
    }

    @Test fun firstNameChaitanyaIsNotReadAsAPlace_failsIfLio02Confirmed() =
        assertNull("a person's name must not be read as a place; read as ${Places.category("Chaitanya")}", Places.category("Chaitanya"))

    @Test fun firstNameParthIsNotReadAsAPlace_failsIfLio02Confirmed() =
        assertNull("a person's name must not be read as a place; read as ${Places.category("Parth")}", Places.category("Parth"))

    @Test fun firstNameKartikIsNotReadAsAPlace_failsIfLio02Confirmed() =
        assertNull("a person's name must not be read as a place; read as ${Places.category("Kartik")}", Places.category("Kartik"))

    @Test fun firstNameAartiIsNotReadAsAPlace_failsIfLio02Confirmed() =
        assertNull("a person's name must not be read as a place; read as ${Places.category("Aarti")}", Places.category("Aarti"))

    // ------------------------------------------------------------------ the online and business lists are whole words too

    @Test fun firstNameShubhamIsNotABusinessThroughHub_failsAtV() =
        assertNull("\"hub\" inside a name is not a business marker; read as ${Places.category("Shubham")}", Places.category("Shubham"))

    @Test fun firstNameRaviIsNotOnlineThroughVi_failsAtV() =
        assertNull("\"vi\" inside a name is not an online service; read as ${Places.category("Ravi")}", Places.category("Ravi"))

    @Test fun firstNameLolaIsNotOnlineThroughOla_failsAtV() =
        assertNull("\"ola\" inside a name is not an online service; read as ${Places.category("Lola")}", Places.category("Lola"))

    // ------------------------------------------------------------------ one trailing "s"

    @Test fun pluralOfAPaddedEntryMatches_teas_failsAtV() =
        assertEquals("\"tea\" with one trailing s is still a café", PlaceCategory.CAFE, Places.category("Fern Teas"))

    @Test fun control_pluralMedicalsKeepsItsCategory_passesAtV() =
        assertEquals("\"medical\" with one trailing s is still health", PlaceCategory.MEDICAL, Places.category("City Medicals"))

    @Test fun control_pluralStoresKeepsItsCategory_passesAtV() =
        assertEquals("\"store\" with one trailing s is still a shop", PlaceCategory.SHOPPING, Places.category("Fern Stores"))
}
