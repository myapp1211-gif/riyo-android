package com.riyo.app.rt1

import com.riyo.app.domain.lio.CandidateEngine
import com.riyo.app.domain.lio.CandidateState
import com.riyo.app.domain.lio.LioHistory
import com.riyo.app.domain.lio.LioPrefs
import com.riyo.app.domain.lio.PaymentSignal
import com.riyo.app.domain.lio.PlaceCategory
import com.riyo.app.domain.lio.Places
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * LI-3 (LIO-02 / DIO-04): `Places.category` matches its online, table and business lists by whole words (a single-word entry
 * also with one trailing "s"), with the order of the checks unchanged.
 *
 * The first five tests are the overlay's X-B cases (Rt1LioRulesTest at V), copied unchanged: a person's first name is not a
 * place. The tests after them are new. `control_...` tests pass at V and after; every other test fails at V and passes after.
 * Known limit, not tested here: a name that is exactly a list entry (for example "Sagar") still reads as a place.
 * Synthetic merchant names only; the first names are the plan's and the brief's inputs (generic names, not any real record).
 *
 * Round 2 (owner's rule for review F-1: "V1's exclusions still apply"): the `..._failsAtRound1` tests pass at V and fail at
 * round 1 (e65be159). A payment V kept out of Lio's questions (health or online) stays out; a name stays a name.
 * The merchant strings there are the review's illustrative shapes, not records from any phone.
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

    // ------------------------------------------------------------------ V's exclusions still apply (round 2, review F-1 and F-2)

    /** [merchant] gets V's category, and it is one Lio's scan drops before any candidate exists (online or sensitive). */
    private fun assertKeptOutAsAtV(atV: PlaceCategory, merchant: String) {
        val now = Places.category(merchant)
        assertEquals("V kept \"$merchant\" out of Lio's questions as $atV; read as $now", atV, now)
        assertTrue("\"$merchant\" must be a category the scan excludes", now!!.online || now.sensitive)
    }

    @Test fun healthCompaniesWithBusinessWordsStayHealth_failsAtRound1() = listOf(
        "DR LAL PATHLABS LTD", "Dr. Lal PathLabs Ltd.", "Metropolis Healthcare Ltd", "Fortis Healthcare Ltd", "Max Healthcare Institute Ltd",
        "XYZ Pharmaceuticals Ltd", "City Polyclinic Pvt Ltd", "Sai Pathlab Pvt Ltd", "HealthKart Pvt Ltd", "HEALTHIANS PVT LTD",
        "Wellness Pharmacies Pvt Ltd", "ApolloPharmacy Pvt Ltd", "CUREFIT HEALTHCARE PVT LTD",
    ).forEach { assertKeptOutAsAtV(PlaceCategory.MEDICAL, it) }

    @Test fun healthNamesJoinedToDigitsStayHealth_failsAtRound1() =
        listOf("Apollo247", "Pharmacy24", "Tata1mg").forEach { assertKeptOutAsAtV(PlaceCategory.MEDICAL, it) }

    @Test fun healthUpiAddressesStayHealth_failsAtRound1() =
        listOf("apollopharmacy@hdfcbank", "lalpathlabs@ybl", "healthkart.payu@hdfcbank", "cityclinic@ybl", "apollo247@icici")
            .forEach { assertKeptOutAsAtV(PlaceCategory.MEDICAL, it) }

    @Test fun healthWordsBesideAShopOrGymWordStayHealth_failsAtRound1() =
        listOf("Herbal Healthcare Store", "Pharmacist Store", "Cult Fit Healthcare", "Fitness Healthclub")
            .forEach { assertKeptOutAsAtV(PlaceCategory.MEDICAL, it) }

    @Test fun insuranceAndOtherOnlineUpiAddressesStayOnline_failsAtRound1() =
        listOf("healthinsurance@ybl", "carehealthinsurance@icici", "lifeinsurance@ybl", "electricitybill@ybl", "AMAZONPAY INDIA")
            .forEach { assertKeptOutAsAtV(PlaceCategory.ONLINE, it) }

    /** Ravi, Lola, Kola and Viola were ONLINE at V (excluded); the whole-word null (a person) stands, so the check gives no category. */
    @Test fun theSafetyCheckNeverTurnsANameBackIntoAPlace_failsAtV() =
        listOf("Ravi", "Lola", "Kola", "Viola", "Chaitanya", "Parth", "Shubham").forEach {
            assertNull("\"$it\" is a person's name, not a place; read as ${Places.category(it)}", Places.category(it))
        }

    // ------------------------------------------------------------------ the scan: a health payment creates no candidate

    private val zone = ZoneId.of("Asia/Kolkata")
    private val saturdayEvening = LocalDate.of(2026, 10, 3).atTime(19, 40).atZone(zone).toInstant().toEpochMilli()

    /** One payment on a Saturday at 19:40, scanned three hours later with Lio on: weekend or evening (+1) and the payment (+1) ask. */
    private fun scan(merchant: String) = CandidateEngine.detect(listOf(PaymentSignal(saturdayEvening, merchant, "Bank")), emptyList(), emptyList(),
        LioHistory(emptyList(), emptyList()), LioPrefs(enabled = true), saturdayEvening + 3 * 3_600_000L, zone, "salt")

    @Test fun control_aSaturdayEveningPaymentAtAPlaceBecomesAQuestion_passesAtV() =
        assertEquals(CandidateState.CANDIDATE, scan("Orbit Traders Pvt Ltd").single().state)

    @Test fun aSaturdayEveningHealthOrOnlinePaymentCreatesNoCandidate_failsAtRound1() =
        listOf("DR LAL PATHLABS LTD", "lalpathlabs@ybl", "Pharmacy24", "Herbal Healthcare Store", "healthinsurance@ybl", "AMAZONPAY INDIA").forEach {
            assertTrue("\"$it\" must create no candidate, as at V", scan(it).isEmpty())
        }
}
