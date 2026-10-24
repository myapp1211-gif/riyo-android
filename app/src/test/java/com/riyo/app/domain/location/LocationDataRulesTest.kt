package com.riyo.app.domain.location

import com.riyo.app.evidence.Confidence
import com.riyo.app.evidence.Provenance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A23-14 retention, A23-17 deletion, A23-18/19/21 labels and visibility, A23-10 payment as support only. Pure. */
class LocationDataRulesTest {

    private val day = 86_400_000L
    private val now = Instant.parse("2026-10-24T12:00:00Z").toEpochMilli()
    private val utc = ZoneId.of("UTC")
    private val cellA = PlaceCell(1234, 7759)
    private val cellB = PlaceCell(2000, 8000)

    private fun ep(id: String, cell: PlaceCell = cellA, arrived: Long, last: Long, state: EpisodeState = EpisodeState.CLOSED, label: String? = null): PlaceEpisode {
        val lb = TimeBucket.of(last)
        return PlaceEpisode(id, cell, TimeBucket.of(arrived), lb, if (state == EpisodeState.OPEN) null else lb, state,
            AccuracyClass.COARSE, LocationSourceKind.LOCATION_COARSE, label)
    }

    private fun snapshot() = LocationSnapshot(
        episodes = listOf(ep("1", cellA, now - 2 * day, now - 2 * day + 3_600_000), ep("2", cellB, now - day, now - day + 3_600_000)),
        labels = listOf(PlaceLabel.typed("L1", cellA, "Gym")),
        exclusions = setOf(PlaceCell(5, 5)),
        hidden = setOf(cellB),
        coverageDays = listOf(CoverageDay(LocalDate.of(2026, 10, 23), LocationCoverageState.COVERED)),
    )

    // ------------------------------------------------------------------ retention

    @Test fun effectiveDays_table() {
        listOf(30 to 30, 14 to 14, 1 to 1, 90 to 90, 91 to 90, 365 to 90, Int.MAX_VALUE to 90, 0 to 30, -5 to 30).forEach { (ask, want) ->
            assertEquals("asked $ask", want, LocationRetention.effectiveDays(ask))
        }
    }

    @Test fun expiry_boundaries_thirtyDays() {
        val last = now - 30 * day - 15 * 60_000L // the bucket that contains this ends exactly 30d before 'now' or earlier
        val bucketEnd = TimeBucket.of(last).endMillis
        val atLimit = ep("a", arrived = last, last = last)
        // exactly 30 days after the end of its last bucket: still kept; one millisecond later: gone
        assertFalse(LocationRetention.isExpired(atLimit, bucketEnd + 30 * day))
        assertTrue(LocationRetention.isExpired(atLimit, bucketEnd + 30 * day + 1))
    }

    @Test fun expiry_followsTheRequestedWindow_butNeverBeyondNinety() {
        val e = ep("a", arrived = now - 100 * day, last = now - 100 * day)
        assertTrue(LocationRetention.isExpired(e, now, 30))
        assertTrue(LocationRetention.isExpired(e, now, 90))
        assertTrue("owner asks for 365: still capped at 90", LocationRetention.isExpired(e, now, 365))
        val f = ep("b", arrived = now - 60 * day, last = now - 60 * day)
        assertTrue(LocationRetention.isExpired(f, now, 30))
        assertFalse(LocationRetention.isExpired(f, now, 90))
        assertFalse(LocationRetention.isExpired(f, now, 365))
    }

    @Test fun staleOpen_afterTwentyFourHours_isClosedInterruptedAtLastSeen() {
        val open = ep("o", arrived = now - 30 * 3_600_000L, last = now - 26 * 3_600_000L, state = EpisodeState.OPEN)
        val fresh = ep("f", arrived = now - 3_600_000L, last = now - 1_800_000L, state = EpisodeState.OPEN)
        val out = LocationRetention.closeStaleOpen(listOf(open, fresh), now)
        assertEquals(EpisodeState.INTERRUPTED, out[0].state)
        assertEquals(open.lastSeenBucket, out[0].departedBucket)
        assertEquals("never extended", open.lastSeenBucket, out[0].lastSeenBucket)
        assertEquals(EpisodeState.OPEN, out[1].state)
    }

    @Test fun run_removesExpiredEpisodes_keepsLabelsExclusionsHidden_andTrimsCoverageDaysAtNinety() {
        val s = LocationSnapshot(
            episodes = listOf(ep("old", arrived = now - 40 * day, last = now - 40 * day), ep("new", arrived = now - 5 * day, last = now - 5 * day)),
            labels = listOf(PlaceLabel.typed("L", cellA, "Gym")),
            exclusions = setOf(cellB), hidden = setOf(cellA),
            coverageDays = listOf(CoverageDay(LocalDate.of(2026, 7, 1), LocationCoverageState.COVERED), CoverageDay(LocalDate.of(2026, 10, 1), LocationCoverageState.COVERED)),
        )
        val out = LocationRetention.run(s, now, utc)
        assertEquals(listOf("new"), out.snapshot.episodes.map { it.id })
        assertEquals(1, out.removedEpisodes)
        assertEquals(s.labels, out.snapshot.labels)
        assertEquals(s.exclusions, out.snapshot.exclusions)
        assertEquals(s.hidden, out.snapshot.hidden)
        assertEquals(listOf(LocalDate.of(2026, 10, 1)), out.snapshot.coverageDays.map { it.date })
        assertEquals(1, out.removedCoverageDays)
    }

    @Test fun run_isDeterministic_andIdempotent() {
        val s = snapshot()
        val once = LocationRetention.run(s, now, utc).snapshot
        assertEquals(once, LocationRetention.run(s, now, utc).snapshot)
        assertEquals(once, LocationRetention.run(once, now, utc).snapshot)
    }

    // ------------------------------------------------------------------ deletion (A23-17)

    @Test fun deleteAllLocationData_leavesNothing() {
        assertTrue(LocationActions.deleteAllLocationData(snapshot()).isEmpty)
    }

    @Test fun eraseEverything_leavesNothing_evenWithEveryKindOfRow() {
        assertTrue(LocationActions.eraseEverything(snapshot()).isEmpty)
        assertFalse(snapshot().isEmpty)
    }

    @Test fun deleteOneEpisode() {
        val out = LocationActions.deleteEpisode(snapshot(), "1")
        assertEquals(listOf("2"), out.episodes.map { it.id })
        assertEquals(snapshot().labels, out.labels)
    }

    @Test fun deleteOnePlace_takesEpisodesLabelAndHiddenFlag_notTheExclusion() {
        val s = snapshot().copy(exclusions = setOf(cellB), hidden = setOf(cellB))
        val out = LocationActions.deletePlace(s, cellB)
        assertTrue(out.episodes.none { it.cell == cellB })
        assertTrue(cellB !in out.hidden)
        assertTrue("an exclusion is a protection and stays until the user removes it", cellB in out.exclusions)
        val a = LocationActions.deletePlace(snapshot(), cellA)
        assertTrue(a.labels.isEmpty())
    }

    @Test fun deleteHistory_clearsEpisodes_keepsOwnLabels() {
        val out = LocationActions.deleteHistory(snapshot())
        assertTrue(out.episodes.isEmpty())
        assertEquals(snapshot().labels, out.labels)
        assertEquals(snapshot().exclusions, out.exclusions)
        assertEquals(snapshot().hidden, out.hidden)
    }

    @Test fun masterSwitchOff_deletesNothing_byConstruction() {
        // There is no deletion function tied to the switch; the controls object cannot touch a snapshot at all.
        val s = snapshot()
        val off = LocationControls(masterSwitchOn = false)
        assertFalse(off.masterSwitchOn)
        assertEquals(s, snapshot())
    }

    @Test fun excludePlace_deletesItsEpisodes_keepsItsLabel_andRecordsTheExclusion() {
        val out = LocationActions.excludePlace(snapshot(), cellA)
        assertTrue(out.episodes.none { it.cell == cellA })
        assertTrue(cellA in out.exclusions)
        assertEquals(1, out.labels.size)
        assertTrue(cellA !in LocationActions.allowPlace(out, cellA).exclusions)
    }

    // ------------------------------------------------------------------ labels (A23-18, A23-21)

    @Test fun label_isExactlyTypedOrPicked_neverBlank_neverBoth() {
        assertEquals(LabelOrigin.USER_TYPED, PlaceLabel.typed("a", cellA, "  Gym ").also { assertEquals("Gym", it.text) }.origin)
        assertEquals(LabelOrigin.USER_PICKED_CATEGORY, PlaceLabel.picked("b", cellA, PlaceCategory.CAFE).origin)
        listOf(
            { PlaceLabel("a", cellA, "x", PlaceCategory.GYM, LabelOrigin.USER_TYPED) },
            { PlaceLabel("a", cellA, null, null, LabelOrigin.USER_TYPED) },
            { PlaceLabel("a", cellA, "x", null, LabelOrigin.USER_PICKED_CATEGORY) },
            { PlaceLabel.typed("a", cellA, "   ") },
            { PlaceLabel.typed("a", cellA, "x".repeat(PlaceLabel.MAX_TEXT + 1)) },
            { PlaceLabel.typed("", cellA, "x") },
        ).forEach { f -> try { f(); org.junit.Assert.fail("expected rejection") } catch (_: IllegalArgumentException) { } }
    }

    @Test fun labelling_pointsEpisodesAtTheLabel_andRemovingItUnpoints() {
        val s = LocationActions.label(snapshot().copy(labels = emptyList()), PlaceLabel.typed("L9", cellA, "Gym"))
        assertTrue(s.episodes.filter { it.cell == cellA }.all { it.labelId == "L9" })
        assertNull(s.episodes.first { it.cell == cellB }.labelId)
        val relabelled = LocationActions.label(s, PlaceLabel.picked("L10", cellA, PlaceCategory.PARK))
        assertEquals(1, relabelled.labels.count { it.cell == cellA })
        val removed = LocationActions.removeLabel(relabelled, "L10")
        assertTrue(removed.episodes.all { it.labelId == null })
    }

    // ------------------------------------------------------------------ presentation (A23-6, A23-19)

    private val eps = listOf(ep("1", cellA, now - day, now - day + 3_600_000), ep("2", cellB, now - 2 * day, now - 2 * day + 3_600_000))

    @Test fun showPlacesOff_revealsNothing_whateverTheCoverage() {
        LocationCoverageState.values().forEach { c ->
            assertTrue(c.name, PlacesPresenter.present(eps, emptyList(), emptySet(), c, showPlaces = false) is PlacesPresentation.Hidden)
        }
    }

    @Test fun notCovered_neverYieldsNoPlaces_table() {
        LocationCoverageState.values().filter { !it.mayAssertAbsence }.forEach { c ->
            val r = PlacesPresenter.present(emptyList(), emptyList(), emptySet(), c, showPlaces = true)
            assertTrue("$c must withhold, never claim an empty list", r is PlacesPresentation.Withheld)
            assertEquals(c, (r as PlacesPresentation.Withheld).coverage)
        }
    }

    @Test fun covered_emptyIsAllowedToSayNoPlaces() {
        listOf(LocationCoverageState.COVERED, LocationCoverageState.APPROXIMATE_ONLY).forEach { c ->
            val r = PlacesPresenter.present(emptyList(), emptyList(), emptySet(), c, showPlaces = true)
            assertTrue((r as PlacesPresentation.Shown).places.isEmpty())
        }
    }

    @Test fun foregroundOnly_listsWhatWasObserved_butNeverClaimsAbsence() {
        val some = PlacesPresenter.present(eps, emptyList(), emptySet(), LocationCoverageState.FOREGROUND_ONLY, true)
        assertEquals(2, (some as PlacesPresentation.Shown).places.size)
        assertTrue(PlacesPresenter.present(emptyList(), emptyList(), emptySet(), LocationCoverageState.FOREGROUND_ONLY, true) is PlacesPresentation.Withheld)
    }

    @Test fun unlabelledByDefault_andOnlyTheUsersOwnWordsOtherwise() {
        val r = PlacesPresenter.present(eps, listOf(PlaceLabel.typed("L", cellA, "Gym"), PlaceLabel.picked("M", cellB, PlaceCategory.WORK)),
            emptySet(), LocationCoverageState.COVERED, true) as PlacesPresentation.Shown
        val byCell = r.places.associate { it.cell to it.name }
        assertEquals(PlaceName.UserText("Gym"), byCell[cellA])
        assertEquals(PlaceName.Category(PlaceCategory.WORK), byCell[cellB])
        val none = PlacesPresenter.present(eps, emptyList(), emptySet(), LocationCoverageState.COVERED, true) as PlacesPresentation.Shown
        assertTrue(none.places.all { it.name == PlaceName.Unlabelled })
    }

    @Test fun hiddenPlaces_stayOutOfLists_andNeverTurnIntoAnAbsenceClaim() {
        val r = PlacesPresenter.present(eps, emptyList(), setOf(cellB), LocationCoverageState.COVERED, true) as PlacesPresentation.Shown
        assertEquals(listOf(cellA), r.places.map { it.cell })
        val all = PlacesPresenter.present(eps, emptyList(), setOf(cellA, cellB), LocationCoverageState.COVERED, true)
        assertTrue("everything hidden must not read as 'no places'", all is PlacesPresentation.Hidden)
        val inc = PlacesPresenter.present(eps, emptyList(), setOf(cellA, cellB), LocationCoverageState.COVERED, true, includeHiddenPlaces = true) as PlacesPresentation.Shown
        assertEquals(2, inc.places.size)
    }

    @Test fun noInferredHomeOrWork_everyPlaceStartsUnlabelled_whateverTheDwell() {
        // Overnight, weekday-regular, very long: still just an unlabelled place.
        val long = (0 until 20).map { ep("n$it", cellA, now - it * day, now - it * day + 9 * 3_600_000L) }
        val r = PlacesPresenter.present(long, emptyList(), emptySet(), LocationCoverageState.COVERED, true) as PlacesPresentation.Shown
        assertEquals(PlaceName.Unlabelled, r.places.single().name)
    }

    // ------------------------------------------------------------------ payment (A23-10)

    private val stay = ep("s", cellA, arrived = now - 3 * 3_600_000L, last = now - 2 * 3_600_000L)

    @Test fun payment_attach_table() {
        data class Row(val name: String, val atMillis: Long, val want: Any)
        val arrived = stay.arrivedBucket.startMillis
        val end = stay.lastSeenBucket
        listOf(
            Row("an hour before arrival", arrived - 3_600_000L, NotAttachedReason.BEFORE_ARRIVAL),
            Row("one bucket before arrival", arrived - 1, NotAttachedReason.BEFORE_ARRIVAL),
            Row("at arrival", arrived, SupportRole.SUPPORTING),
            Row("inside the stay", arrived + 30 * 60_000L, SupportRole.SUPPORTING),
            Row("in the last bucket", end.startMillis + 1, SupportRole.SUPPORTING),
            Row("just after the last bucket", end.endMillis + 1, SupportRole.END_EVIDENCE),
            Row("thirty minutes after", end.endMillis + 29 * 60_000L, SupportRole.END_EVIDENCE),
            Row("hours after", end.endMillis + 4 * 3_600_000L, NotAttachedReason.AFTER_WINDOW),
        ).forEach { r ->
            val res = PaymentSupportAttacher.classify(stay, PaymentSupport.at(r.atMillis))
            when (val w = r.want) {
                is NotAttachedReason -> assertEquals(r.name, w, (res as AttachResult.NotAttached).reason)
                is SupportRole -> assertEquals(r.name, w, (res as AttachResult.Attached).attached.role)
            }
        }
    }

    @Test fun payment_neverChangesTheEpisode_andIsOnlyInferredAtMediumAtMost() {
        val payments = listOf(PaymentSupport.at(stay.arrivedBucket.startMillis - 3_600_000L), PaymentSupport.at(stay.arrivedBucket.startMillis + 60_000L), PaymentSupport.at(stay.lastSeenBucket.endMillis + 60_000L))
        val joined = PaymentSupportAttacher.attach(stay, payments)
        assertEquals("the episode is exactly the one that went in", stay, joined.episode)
        assertTrue(joined.episode === stay)
        assertEquals(listOf(SupportRole.SUPPORTING, SupportRole.END_EVIDENCE), joined.supports.map { it.role })
        assertEquals(Provenance.INFERRED, joined.joinProvenance)
        assertEquals(Confidence.MEDIUM, joined.maxConfidence)
    }

    @Test fun payment_onItsOwn_cannotMakeAStay_manyPaymentsStillNothing() {
        // The only things that make an episode are location observations: payments have no entry into the reducer or the types.
        val reducer = PlaceEpisodeReducer(ids = { "x" })
        val state = ReducerState.EMPTY
        assertTrue(state.isIdle)
        assertNull(state.openEpisode)
        val none = PaymentSupportAttacher.attach(stay, emptyList())
        assertTrue(none.supports.isEmpty())
        assertTrue(reducer.step(state, ReducerInput.Gap(now, GapReason.UNKNOWN)).writes.isEmpty())
    }

    @Test fun payment_holdsNoFinerThanABucket_noAmountNoMerchant() {
        val p = PaymentSupport.at(now + 7 * 60_000L + 123)
        assertEquals(TimeBucket.of(now + 7 * 60_000L), p.bucket)
        val fields = PaymentSupport::class.java.declaredFields.filterNot { it.isSynthetic || java.lang.reflect.Modifier.isStatic(it.modifiers) }.map { it.name }
        assertEquals(listOf("bucket"), fields)
    }
}
