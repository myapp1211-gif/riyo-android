package com.riyo.app.domain.engine

/*
 * THE ATTENTION HORIZON — Home answers one question: "Do I need to pay attention to anything right
 * now?" Everything Home shows sits at a distance from you:
 *
 *   NOW    happening now, or genuinely needs you (open urgent threads, live events, people waiting)
 *   NEXT   approaching: due soon, open asks, things for today
 *   LATER  things worth knowing, not urgent (a suggestion, an offer, something Riyo noticed). What Riyo
 *          kept out of your way is said separately: "212 kept out of your way", never counted as attention.
 *
 * The pulse is how much attention Riyo believes should reach you: never a score, never a grade.
 * Built only from items that are current (LiveEvents already excludes finished and stale events).
 */

enum class HorizonLayer(val label: String) { NOW("Now"), NEXT("Next"), LATER("Later") }

/** How present the pulse is. STILL means Riyo has nothing for you, and says so. */
enum class PulseLevel(val words: String) {
    STILL("quiet"), GENTLE("something is happening"), PRESENT("something needs you"), STRONG("several things need you")
}

data class HorizonView(
    val pulse: PulseLevel,
    val now: Int,
    val next: Int,
    /** Things worth knowing (LATER). */
    val later: Int,
    /** Which layer opens first: the closest one with anything in it. */
    val start: HorizonLayer,
    /** The words in the middle of the surface. */
    val centre: String,
    val sub: String?,
    /** Low-priority notifications Riyo kept out of your way (not attention; said once, quietly). */
    val kept: Int = 0,
) {
    /** "212 kept out of your way", or null. */
    val keptLine: String? get() = if (kept > 0) "$kept kept out of your way" else null
    fun count(l: HorizonLayer) = when (l) { HorizonLayer.NOW -> now; HorizonLayer.NEXT -> next; HorizonLayer.LATER -> later }
    /** For a screen reader: the whole surface in one sentence. */
    val description: String get() = "$centre ${sub ?: ""} Now $now, next $next, later $later. ${keptLine ?: ""}".replace("  ", " ").trim()
}

object Horizon {
    /**
     * @param urgent open threads that need you now
     * @param critical of those, safety-critical (security, failed payment, a one-time code in use)
     * @param live real-world events in progress (current and fresh only)
     * @param waitingPeople people or chats waiting on you
     * @param next things approaching (due soon, open asks, waiting for today)
     * @param held items Riyo kept out of your way (said as [HorizonView.keptLine], not counted in LATER)
     * @param worth things worth knowing in LATER (suggestions, offers, an observation)
     * @param folded of [urgent], threads shown as the live event they belong to
     * @param needsYou how many objects on Home need you: the ONE definition ([com.riyo.app.ui.HomeFlow.needsYou]). When it
     *   is above zero, nothing here says that nothing needs you.
     * @param allClearAllowed whether Riyo may claim that nothing needs you at all (observing, storage healthy, no
     *   unresolved gap: [Visibility.allClear]). Required: no caller gets an all-clear by omission.
     * @param updated A18 NO-CLAIM state: when the all-clear is not allowed and nothing is up, the centre says "Updated {updated}"
     *   (the clock time of Riyo's last read), never "Nothing needs you".
     */
    fun of(urgent: Int, critical: Int, live: List<LiveEvent>, waitingPeople: Int, next: Int, held: Int, folded: Int = 0, invites: Int = 0, worth: Int = 0,
           needsYou: Int, allClearAllowed: Boolean, updated: String? = null): HorizonView {
        val current = live.filter { !it.done }
        // [folded] urgent threads are shown as their event: they still move the pulse, but are one object.
        // [invites]: a life moment or one Lio question. They sit in NOW (gentle), but never move the pulse.
        val nowCount = (urgent - folded).coerceAtLeast(0) + current.size + (if (waitingPeople > 0) 1 else 0) + invites
        val pulse = when {
            critical > 0 || urgent >= 3 -> PulseLevel.STRONG
            urgent > 0 -> PulseLevel.PRESENT
            current.isNotEmpty() || waitingPeople > 0 || needsYou > 0 -> PulseLevel.GENTLE   // something needs you: never still
            else -> PulseLevel.STILL
        }
        val mayDenyNeeds = needsYou == 0 && allClearAllowed
        val (centre, sub) = when (pulse) {
            PulseLevel.STRONG, PulseLevel.PRESENT -> "$urgent ${if (urgent == 1) "thing needs" else "things need"} you" to
                (if (critical > 0) "One of them is about your safety." else "The most important first.")
            PulseLevel.GENTLE -> (current.firstOrNull()?.let { "${it.title} · ${it.stage.label}" }
                ?: if (waitingPeople > 0) "$waitingPeople ${if (waitingPeople == 1) "person is" else "people are"} waiting on you"
                else "$needsYou ${if (needsYou == 1) "thing needs" else "things need"} you") to
                (if (mayDenyNeeds) "Nothing needs you yet." else null)   // FO-gated: needsYou == 0 && allClearAllowed
            PulseLevel.STILL -> when {
                !allClearAllowed -> (if (updated != null) "Updated $updated" else "Riyo") to null
                invites > 0 -> "Nothing urgent." to "One small thing is in Now, whenever you have a moment."
                else -> "Nothing needs you." to (if (next > 0) "$next coming up next. Nothing urgent." else "Go live your life.")
            }
        }
        val start = when {
            nowCount > 0 -> HorizonLayer.NOW
            next > 0 -> HorizonLayer.NEXT
            else -> HorizonLayer.NOW
        }
        return HorizonView(pulse, nowCount, next, worth, start, centre, sub, kept = held)
    }

    /**
     * Is this event NOW, or NEXT? Now means in motion: a ride or a meal order, out for delivery, boarding,
     * a stay or a service under way, or anything that changed and may need a look. A parcel in transit for
     * days, a booking or a scheduled meeting is approaching: NEXT.
     */
    fun isNow(e: LiveEvent): Boolean = !e.done && (e.alert || e.stage in IN_MOTION ||
        (e.kind == EventKind.FOOD) || (e.kind == EventKind.RIDE && e.stage != EventStage.RIDE_BOOKED))   // a ride booked for later is NEXT

    private val IN_MOTION = setOf(
        EventStage.OUT_FOR_DELIVERY, EventStage.CHECK_IN_OPEN, EventStage.BOARDING, EventStage.DEPARTED,
        EventStage.STAY_CHECKED_IN, EventStage.SERVICE_IN_PROGRESS, EventStage.RETURN_PICKUP,
    )

    /**
     * One real thing is one object. A thread whose notifications include the latest update of an event
     * shown in NOW folds into that event; returns the indices of the threads that stand on their own.
     */
    fun standalone(threadIds: List<List<Long>>, live: List<LiveEvent>): List<Int> {
        val leads = live.map { it.leadId }.toSet()
        return threadIds.indices.filter { i -> threadIds[i].none { it in leads } }
    }

    /** "Longest 7h 22m": how long the longest wait has been, for the compact YOU object. */
    fun longest(waitedMs: Long): String {
        val m = waitedMs / 60_000L
        return when {
            m < 1 -> "just now"
            m < 60 -> "${m}m"
            else -> "${m / 60}h ${m % 60}m"
        }
    }
}
