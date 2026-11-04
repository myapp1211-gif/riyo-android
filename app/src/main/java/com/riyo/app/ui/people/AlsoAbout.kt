package com.riyo.app.ui.people

import com.riyo.app.domain.people.Person
import com.riyo.app.ui.PeopleUi

/**
 * Owner Q3 (OWNER-RIO-Q1-Q6-1029): the other people on a shared Intention or Ritual ("Also about ...", "Also with ..."),
 * shown on one person's detail. With "Hide names" on, a hidden person is not named there: the line says "A person" and
 * never carries the name. With it off, names are shown as before. Pure, so it can be tested without a screen.
 */
internal const val HIDDEN_PERSON_STAND_IN = "A person"   // PROPOSED wording, owner approval pending

internal fun alsoNames(people: List<Person>, hideNames: Boolean, shared: Set<String>, selfUid: String): List<String> =
    people.filter { it.uid in shared && it.uid != selfUid }
        .map { if (hideNames && it.hidden) HIDDEN_PERSON_STAND_IN else it.name }

/**
 * What the screens show. Owner ruling 4 Nov 2026 (OWNER-RIO-2A-SEALED-NO-PLACEHOLDER-1104): a HIDDEN participant is "A person"
 * whatever "Hide names" says (Q3 masking is independent of the global switch). A SEALED participant is not in [PeopleUi.people]
 * (Core lists ACTIVE people only), so they are never named, never a placeholder, and nothing hints they were on the record.
 */
internal fun alsoNames(ui: PeopleUi, shared: Set<String>, selfUid: String): List<String> = alsoNames(ui.people, hideNames = true, shared, selfUid)
