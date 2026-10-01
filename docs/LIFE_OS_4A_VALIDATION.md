# Life 4A (Foundation): what was built and how it was validated (0.19.0)

The design is in `LIFE_OS_PHASE_4_PLAN.md`. The contract amendment is **v1.3** (§7–11).

## What was actually implemented
| Area | Delivered | Where |
|---|---|---|
| Model | Person, Relationship (11 kinds in 4 circles), PersonPrivacy, LifeMoment (9 kinds), and provenance on every memory: source, confidence, confirmedAt, created/updated, privacy scope, optional expiry | `domain/people/People.kt` |
| Calendar | Next occurrence; Feb 29 falls on Feb 28 in other years; one-offs pass and don't recur; years only when the year is known; age for the person sheet only | `MomentCalendar` |
| Tell Riyo | Rule-based, on-device parser for English plus common Hinglish (ka/ki, janamdin, barsi, griha pravesh). Numeric dates are day-first, and ISO dates are read as ISO. If a date is missing, it asks for one. | `MomentParser.kt` |
| Discovery | Contacts birthdays and anniversaries are read on request (when People opens and the permission is granted). Duplicate contacts merge; anything already remembered or declined is skipped. "Not now" is stored as a salted hash. | `LifeMoments.candidates`, `data/repository/ContactDates.kt` |
| People seen | "You hear from Rahul often" needs ≥3 of the last 30 days. Counts come from `source_days`. Numbers and masked labels are never proposed. | `LifeMoments.seen` |
| Storage | Room **v13**: `people` and `life_moments`, an additive migration, deletion in one transaction, and undo by restore | `Entities.kt`, `Daos.kt`, `RiyoDatabase.MIGRATION_12_13`, `PeopleRepository.kt` |
| Home | The Life Moment card sits directly under the sky, showing one moment for today, tomorrow or the next 3 days (remembrance only on the day). It has a warm, rose or moonlight bloom with drifting motes (still with reduced motion). Its buttons are Call, Message, Plan and Later; each opens the user's own app, prefilled, and Riyo never sends or schedules anything. | `ui/people/MomentCard.kt`, `HomeScreen.kt`, `HomeViewModel.lifeMoment` |
| People | Life Tree header → **People in your life**: the constellation (orbits around "You"), the year-of-moments ring, coming-up rows, Riyo found, Tell Riyo, and everyone by circle | `ui/people/PeopleScreen.kt`, `PeopleViewModel.kt` |
| Person sheet | Relationship (one tap), important (user-set only), discreet on Home, moments with a per-moment reminder switch, add-a-moment in words, a private note, link to a contact through the system picker (no permission needed), and remove with undo | `PeopleScreen.kt` |
| Alert | Once, at 9:00 on the day (between 9:00 and 21:00 if the phone was off). The notification is private; its public version has no name. There is a global switch in Settings and a per-moment switch. | `service/Outside.kt` `MomentAlerts` |
| Privacy | Privacy centre text updated; a new "Clear people and moments" control; "Erase everything" now includes people; diagnostics are counts only | `PrivacyCenterScreen.kt`, `DiagnosticsScreen.kt` |

## Not implemented (by design, in later stages)
- **Life 4B:** goals, commitments, the Life Timeline, and Payday.
- **Life 4C:** moments in the Life Tree, and the 100y → moment zoom.
- **Life 4D:** What matters now, and assistance.
- **Life 4E:** Life Replay, the Life Graph, and external integrations.
- Health Connect is not used.

## Known limitations
- **Numeric dates are read day-first.** 05/06 means 5 June. This is documented in the parser.
- **Contacts can store events in other formats.** Riyo reads ISO, `--MM-DD` and dd.mm.yyyy. Anything else is skipped rather than guessed.
- **People seen are matched by display name only.** A person whose name differs from how they appear in notifications won't show "heard from" yet; linking a sender is part of Life 4B.
- **Call and Message open the dialler or the contact.** If READ_CONTACTS is not granted, they open the contact card instead of a prefilled number.
- **The alert is an inexact alarm (10-minute window).** After a reboot it is rescheduled when Riyo's process starts; the notification listener starts it.

## Automated evidence
- **`PeopleDomainTest` (23)**
  - Calendar: next occurrence, leap day, one-offs, years only when known, and the local day boundary.
  - Parser: eight phrasings, a missing date, invalid input, one-off own moments, and kinship that only pre-selects.
  - Contact dates and candidates: duplicates, already known, declined, soonest first, and hashed keys.
  - People seen: never numbers. Heard-from counts.
  - Home: the order of moments; handled and Later; remembrance only on the day and never celebratory; discreet shows no name or years; never an age or a note.
  - Alerts: the 9:00–21:00 window, once per day, and a public title with no name. When the next alert is due.
  - Every Life 4A sentence passes `HealthLanguagePolicy`, and diagnostics contain no names, notes, keys or dates.
- **`PeopleRepositoryTest` (7)**
  - Telling Riyo creates the person once.
  - Discovery needs the permission and stores nothing until confirmed; a decline is a hash.
  - Corrections stick; delete and undo restore.
  - Handled and Later are kept.
  - Clear and erase-everything remove people.
  - **Migration v12 → v13 keeps existing data.**
- **`PeopleUiTest` (1)**
  - In the real app, a remembered moment shows under the sky, without an age.
  - Later hides it.
  - People opens from the Life Tree.
- **Test infrastructure**
  - UI tests now let the previous test's app stop before the next one starts (an outer `RuleChain`). This fixes the intermittent cross-test failures seen before, including in 0.18.1.
  - The Spaces UI test waits for its off-main-thread state instead of a fixed clock.
- **Full suite: 657 tests, 0 failures.**
- **Visual QA (`-PriyoScreens=true`):** `home_light` (the moment card under the sky) and `people_light`, `people2_light`, `people3_light` render the real screens with synthetic people. They were reviewed.

## Real-device validation: not done yet
The build is ready. The procedure is in `LIFE_OS_PHASE_4_PLAN.md` §13. Record the results here, counts only, with no names.
