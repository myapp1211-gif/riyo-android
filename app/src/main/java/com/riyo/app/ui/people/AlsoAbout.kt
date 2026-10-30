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

internal fun alsoNames(ui: PeopleUi, shared: Set<String>, selfUid: String): List<String> = alsoNames(ui.people, ui.hideNames, shared, selfUid)
