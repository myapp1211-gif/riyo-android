package com.riyo.app.domain.location

import java.time.LocalDate

/** Where a label came from. There is no third origin: Riyo never names a place by itself (A23-18). */
enum class LabelOrigin { USER_TYPED, USER_PICKED_CATEGORY }

/**
 * The shipped, on-device list of generic categories (A23-18b): names only, no coordinates, no address, no business. A
 * category is something the user picks for a place; nothing ever picks one for them. Their wording on screen is the
 * owner's to approve and is not part of this slice.
 */
enum class PlaceCategory { HOME, WORK, GYM, CAFE, SHOP, PARK, TRANSPORT, OTHER }

/**
 * A23-18: the user's own tag on one place cell. Exactly one of [text] (the user typed it) or [category] (the user chose it).
 * A label is a plain tag: not a Zone, not a person, never joined to a Moment (B5, B7). Class U: kept until the user deletes it.
 *
 * INTENDED ENTITY SHAPE (design note only): table `place_labels` (id TEXT PK, cellLat INT, cellLon INT, text TEXT NULL,
 * category TEXT NULL, origin TEXT). Exclusions: `place_exclusions` (cellLat, cellLon). Hidden places: `place_hidden`
 * (cellLat, cellLon). Coverage days: `location_coverage_days` (date TEXT PK, state TEXT), content-free, 90 days.
 */
data class PlaceLabel(
    val id: String,
    val cell: PlaceCell,
    val text: String?,
    val category: PlaceCategory?,
    val origin: LabelOrigin,
) {
    init {
        require(id.isNotBlank())
        require((text != null) != (category != null)) { "exactly one of typed text or a picked category" }
        require(origin == if (text != null) LabelOrigin.USER_TYPED else LabelOrigin.USER_PICKED_CATEGORY) { "origin follows the choice" }
        if (text != null) require(text.isNotBlank() && text.length <= MAX_TEXT) { "label text length" }
    }

    companion object {
        const val MAX_TEXT = 40
        fun typed(id: String, cell: PlaceCell, text: String) = PlaceLabel(id, cell, text.trim(), null, LabelOrigin.USER_TYPED)
        fun picked(id: String, cell: PlaceCell, category: PlaceCategory) = PlaceLabel(id, cell, null, category, LabelOrigin.USER_PICKED_CATEGORY)
    }
}

data class CoverageDay(val date: LocalDate, val state: LocationCoverageState)

/**
 * Everything A23 would keep, as plain data, so deletion and retention can be proven without a database. Nothing in it is
 * raw: no coordinates finer than a cell, no time finer than a bucket, no accuracy, no identifier of a person or device.
 */
data class LocationSnapshot(
    val episodes: List<PlaceEpisode> = emptyList(),
    val labels: List<PlaceLabel> = emptyList(),
    /** "Don't record here" cells (class U). */
    val exclusions: Set<PlaceCell> = emptySet(),
    /** "Hide" cells: kept, but left out of lists. */
    val hidden: Set<PlaceCell> = emptySet(),
    val coverageDays: List<CoverageDay> = emptyList(),
) {
    /** The analogue of the `tablesWithRows` check: nothing at all is held. */
    val isEmpty: Boolean get() = episodes.isEmpty() && labels.isEmpty() && exclusions.isEmpty() && hidden.isEmpty() && coverageDays.isEmpty()
}

/** A23-17 and A23-21: the user's deletion and privacy acts, as pure functions. */
object LocationActions {
    /** (a) Delete all location data: episodes, labels, exclusions, hidden flags and coverage days. The caller also stops collection. */
    fun deleteAllLocationData(@Suppress("UNUSED_PARAMETER") s: LocationSnapshot): LocationSnapshot = LocationSnapshot()

    /** (d) Erase Everything must leave nothing of A23 behind. */
    fun eraseEverything(@Suppress("UNUSED_PARAMETER") s: LocationSnapshot): LocationSnapshot = LocationSnapshot()

    /** (b) Delete one episode. */
    fun deleteEpisode(s: LocationSnapshot, episodeId: String) = s.copy(episodes = s.episodes.filterNot { it.id == episodeId })

    /** (b) Delete one place: all its episodes, its label and its hidden flag. An exclusion is a protection and stays. */
    fun deletePlace(s: LocationSnapshot, cell: PlaceCell) =
        s.copy(episodes = s.episodes.filterNot { it.cell == cell }, labels = s.labels.filterNot { it.cell == cell }, hidden = s.hidden - cell)

    /**
     * (c) Delete history clears episodes (sensitive derived content) and KEEPS the user's own labels (owner answer 8), the
     * exclusions and hidden flags (the user's protections) and the content-free coverage days.
     */
    fun deleteHistory(s: LocationSnapshot) = s.copy(episodes = emptyList())

    /** (f) Master switch OFF deletes nothing: there is deliberately no snapshot function for it. */

    /**
     * "Don't record here" (owner, 25 Oct): stores the centre cell as the exclusion (the one-cell ring is derived, never
     * stored) and, retrospectively, DELETES every visit already kept in the centre cell and the 8 ring cells (open ones
     * included); readings in the whole area are discarded from now on. Nothing else changes: labels, hidden flags, other
     * exclusions and coverage days stay. Calling it again for a neighbouring centre expands the excluded area the same way.
     * Removing the exclusion later does not bring deleted visits back.
     */
    fun excludePlace(s: LocationSnapshot, cell: PlaceCell): LocationSnapshot {
        val area = cell.ring()
        return s.copy(episodes = s.episodes.filterNot { it.cell in area }, exclusions = s.exclusions + cell)
    }

    fun allowPlace(s: LocationSnapshot, cell: PlaceCell) = s.copy(exclusions = s.exclusions - cell)

    fun hidePlace(s: LocationSnapshot, cell: PlaceCell) = s.copy(hidden = s.hidden + cell)
    fun unhidePlace(s: LocationSnapshot, cell: PlaceCell) = s.copy(hidden = s.hidden - cell)

    /** The user labels a place. A cell has at most one label; the episodes there point to it. */
    fun label(s: LocationSnapshot, label: PlaceLabel) = s.copy(
        labels = s.labels.filterNot { it.cell == label.cell } + label,
        episodes = s.episodes.map { if (it.cell == label.cell) it.copy(labelId = label.id) else it },
    )

    fun removeLabel(s: LocationSnapshot, labelId: String) = s.copy(
        labels = s.labels.filterNot { it.id == labelId },
        episodes = s.episodes.map { if (it.labelId == labelId) it.copy(labelId = null) else it },
    )
}

/** How a place is called. [Unlabelled] until the user says otherwise: Riyo never guesses "home", "work" or anything else. */
sealed interface PlaceName {
    data object Unlabelled : PlaceName
    data class UserText(val text: String) : PlaceName
    data class Category(val category: PlaceCategory) : PlaceName
}

class PlaceListItem(val cell: PlaceCell, val name: PlaceName, val episodes: List<PlaceEpisode>)

sealed interface PlacesPresentation {
    /** "Show places" is off, or everything in range is a hidden place: nothing at all is revealed, not even a count. */
    data object Hidden : PlacesPresentation

    /** Coverage does not allow the statement: neither a list nor "no places" may be shown. Missing is never zero. */
    data class Withheld(val coverage: LocationCoverageState) : PlacesPresentation

    /** [places] is empty only when coverage allowed the statement of absence. */
    class Shown(val places: List<PlaceListItem>) : PlacesPresentation
}

object PlacesPresenter {
    /**
     * A23-6, A23-19, A23-21: what may be shown for one period. [episodes] are already limited to the period and
     * [coverage] is the period's reported coverage. Hidden by default (A23-19); a period that was not covered never
     * yields "no places"; hidden places stay out unless [includeHiddenPlaces].
     */
    fun present(
        episodes: List<PlaceEpisode>,
        labels: List<PlaceLabel>,
        hiddenCells: Set<PlaceCell>,
        coverage: LocationCoverageState,
        showPlaces: Boolean,
        includeHiddenPlaces: Boolean = false,
    ): PlacesPresentation {
        if (!showPlaces) return PlacesPresentation.Hidden
        if (!coverage.mayListObserved && !coverage.mayAssertAbsence) return PlacesPresentation.Withheld(coverage)
        val visible = episodes.filter { includeHiddenPlaces || it.cell !in hiddenCells }
        if (visible.isEmpty()) {
            return when {
                episodes.isNotEmpty() -> PlacesPresentation.Hidden // only hidden places: say nothing, claim no absence
                coverage.mayAssertAbsence -> PlacesPresentation.Shown(emptyList())
                else -> PlacesPresentation.Withheld(coverage) // foreground-only and nothing seen: not "no places"
            }
        }
        val byCell = visible.groupBy { it.cell }
        val items = byCell.map { (cell, eps) ->
            val label = labels.firstOrNull { it.cell == cell }
            val name = when {
                label == null -> PlaceName.Unlabelled
                label.text != null -> PlaceName.UserText(label.text)
                else -> PlaceName.Category(label.category!!)
            }
            PlaceListItem(cell, name, eps.sortedBy { it.arrivedBucket })
        }.sortedBy { it.episodes.first().arrivedBucket }
        return PlacesPresentation.Shown(items)
    }
}
