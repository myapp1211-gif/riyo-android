package com.riyo.app.domain.rio

import com.riyo.app.domain.people.Person
import com.riyo.app.domain.people.PersonNames

/*
 * Signed RIO Amendment A (circles), with the owner's D2 Option 3 line (L2498 item 3), the C-Q answers (L2494) and the R5 RIO
 * Circle picture approved by name (L2498 item 3). A circle is yours: its name is the text you typed, its people are the ones you
 * put in it, and its place in the picture is a layout choice only. Riyo never makes, fills, orders, counts, ranks or reads a
 * circle for anything but showing it; nothing here infers or suggests anyone.
 */

/**
 * One circle you made. [place] is null until you move it, then 1..6 (clause (3)). [memberUids] are the Core Person uids you put
 * in it (clause (5)); the screens show only who is shown (active and not hidden), never a count.
 */
data class RioCircle(val uid: String, val name: String, val place: Int?, val memberUids: Set<String>)

/** Signed A section 7: the circle's name takes the shared name rule (NFC, trim, 40 at a whole character); blank is none. */
object CircleNames {
    const val MAX = 40

    fun clean(raw: String?): String? = raw?.let { PersonNames.clean(it, MAX) }?.ifBlank { null }
}

/** Which caption the picture shows (the two approved words): "Placed A to Z." or "Placed where you put them." */
enum class CircleCaption { A_TO_Z, WHERE_YOU_PUT_THEM }

/**
 * The RIO Circle picture's six places (R5): 1 to 3 on the outer arc, left to right, 4 and 5 on the middle arc, 6 on the inner
 * arc. Circles fill the places A to Z in that order; a circle you moved keeps its place and Riyo never moves it; the circles you
 * did not move fill the free places A to Z. More than six circles: the plain A to Z list shows instead. A place is a layout
 * choice only: nothing reads it to order, sort, filter, search or suggest.
 */
object RioCircleLayout {
    const val PLACES = 6

    /** The fill order: outer left to right, then middle, then inner. */
    val FILL_ORDER: List<Int> = listOf(1, 2, 3, 4, 5, 6)

    /** A to Z by name, exactly as the People list ([com.riyo.app.domain.people.PeopleList]): `name.lowercase()`. */
    fun aToZ(circles: List<RioCircle>): List<RioCircle> = circles.sortedBy { it.name.lowercase() }

    /** True while the picture can show every circle (six or fewer); otherwise the plain list shows. */
    fun showsPicture(circles: List<RioCircle>): Boolean = circles.size <= PLACES

    /** A stored place Riyo will draw (1..6). */
    private fun drawable(place: Int?): Int? = place?.takeIf { it in 1..PLACES }

    /**
     * Where each circle sits: place to circle. Moved circles keep their own place; the others fill the free places A to Z in
     * [FILL_ORDER]. Empty when the picture does not show (more than six circles).
     */
    fun placed(circles: List<RioCircle>): Map<Int, RioCircle> {
        if (!showsPicture(circles)) return emptyMap()
        val out = LinkedHashMap<Int, RioCircle>()
        val unmoved = ArrayList<RioCircle>()
        aToZ(circles).forEach { c ->
            val p = drawable(c.place)
            if (p != null && p !in out) out[p] = c else unmoved += c
        }
        val free = FILL_ORDER.filter { it !in out }.iterator()
        unmoved.forEach { c -> if (free.hasNext()) out[free.next()] = c }
        return out
    }

    /** The places no circle sits in (move mode shows them as "Free place"). */
    fun freePlaces(circles: List<RioCircle>): List<Int> {
        if (!showsPicture(circles)) return emptyList()
        val taken = placed(circles).keys
        return FILL_ORDER.filter { it !in taken }
    }

    /** Move is offered only when the picture shows and a free place exists (otherwise the approved "Not available" line). */
    fun canMove(circles: List<RioCircle>): Boolean = freePlaces(circles).isNotEmpty()

    /** "Placed A to Z." while no circle has a place of its own; "Placed where you put them." once any has. */
    fun caption(circles: List<RioCircle>): CircleCaption =
        if (circles.any { drawable(it.place) != null }) CircleCaption.WHERE_YOU_PUT_THEM else CircleCaption.A_TO_Z
}

/**
 * A circle mark's person marks (the owner's C-Q5): the first two shown members A to Z, then a plain "+" with no number only when
 * more than two are shown. Shown means active and not hidden; hidden, sealed and purged members never affect it. It is the same
 * wherever the circle is placed.
 */
data class RioCircleMarks(val first: List<Person>, val more: Boolean) {
    companion object {
        fun of(shown: List<Person>): RioCircleMarks {
            val sorted = shown.sortedBy { it.name.lowercase() }
            return RioCircleMarks(sorted.take(2), sorted.size > 2)
        }
    }
}
