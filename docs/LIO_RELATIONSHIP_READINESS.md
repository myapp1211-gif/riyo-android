# Engineering readiness report: Phase 2 extension, Lio / Relationship Intelligence (Rio lens)

2026-10-06 · Android · audit only, no code changed. Source: the owner's locked prompt "Phase 2 Extension: Lio /
Relationship Intelligence" (the separately "attached" contract document was not received; the prompt is treated as the
specification).

## A. Repository state

`main` at `ff1cb73`, app **0.42.0 / 73** (not installed; the phone runs 0.40.0). Room **v20**, SQLCipher, 40 tables, no
INTERNET permission. Unit suite 1110 tests (160 files, Robolectric), green. Instrumented tests run on the emulator only.

## B. Existing Lio / People / Moment architecture

There are **two different "moment" objects** today:

| Object | Table | What it is | Owner/phase |
|---|---|---|---|
| **Lio Moment** | `lio_memories` (+ `moment_labels`, `user_labels`) | Something from real life the user created or confirmed: occurred time, optional title (2B-lite), Place/Activity labels, meaning, notes, value tags | Lio, 2B-lite |
| **Life Moment** | `life_moments` | A remembered **date**: birthday, anniversary, day to remember; `personId`, recurring month/day, reminder | People (Phase 1 / Life 4A) |

**People** (`people`, Life 4A): created by the user, from a contact the user picked, from a contact birthday Riyo found
("Riyo found a birthday for Mom"), or from a notification sender Riyo hears from often ("You hear from Rahul often. Who is
Rahul to you?"). Screen `ui/people/PeopleScreen.kt`, reached from Tio's header; grouped by circle (Family/Friends/…),
ordered by id. Lio Moments have **no** person link today.

## C. Existing schema (relevant tables)

- `people`: `id, name, relationship (enum: Partner, Family, Close friend, Friend, …), label?, important, note?,
  contactKey?, senderLabel?, source (USER/CONTACTS/SEEN), confidence, privacy, createdAt, updatedAt`.
- `life_moments`: `id, personId?, kind, title?, month, day, year?, recurring, source, confidence, confirmedAt, remind,
  handledFor?, snoozedUntil?, expiresAt?, …`.
- `lio_memories`: `id, start, end, placeKey?, placeLabel?, experienceType, category?, valueTags, rating?, repeatIntent?,
  notes?, evidenceSummary, confirmationSource, phoneActiveMin?, unlocks?, createdAt, updatedAt, meaning?, title?,
  occurredOffsetMinutes?, timeSource?`.
- `moment_labels (memoryId, kind, labelId)`, `user_labels (id, kind PLACE|ACTIVITY, text, textKey, …)`.
- Evidence (2A): `evidence_items / evidence_links / evidence_outbox`. Lio publishes **`LIFE_MOMENT`** records that only
  point at `lio_memories:{id}` with **`summary = {}`**: no text, place, phone counts, people, or duration.

## D. Deletion / retention infrastructure

- **People:** `deletePerson` is an immediate hard delete of the person and their Life Moments, with **undo** (restore).
- **Lio Moments:** `forget` / `restore` (undo), `forgetAll`; 2A retracts the matching `LIFE_MOMENT` evidence.
- **Erase Everything:** clears **all** Room tables (`clearAllTables`) and deletes the DB files and key, so any new table
  is covered automatically; plus settings and files.
- **Retention:** 2A `RetentionClass` (user content has no expiry). **No delayed-purge machinery exists** (no 7-day
  sealed state). Work runs at process start and in the listener; there is no WorkManager. A purge-at-start hook fits the
  existing pattern (`RiyoApplication` app scope), with no background job, as the contract requires.

## E. Navigation / UI patterns

Compose, `RiyoScaffold`, design system in `ui/design`. Bottom bar (v1.6): Dio · Fio · Lio · Home · Mio · **Rio** · Tio.
Lio tab = `LioScreen` (possible moments, remembered moments, labels). People = separate route from Tio's header. Settings
sections in `SettingsScreen` (Data & privacy exists). A FileProvider exists (`pilot_paths`) for sharing a file.

## F. Test infrastructure

Robolectric unit tests incl. UI (`RiyoUiTest`), Room migration tests (`EvidenceMigrationTest` pattern), evidence schema
and producer tests, language-policy tests (judging words), static source tests (`CanonicalNamesTest`, access tests).
Emulator-only instrumented tests (`EvidenceEraseDeviceTest`).

## G. Exact migration impact (U13 audit result)

**The existing `people` table holds data the contract forbids:**

| Column | Contract | Finding |
|---|---|---|
| `contactKey` | No contact ID | **Present**: Android contact lookup key, written when the user picks a contact or accepts a contact birthday. Used to look up the phone number at Call/Message time (number never stored) |
| `senderLabel` | No external identifier; no Dio signals | **Present**: the notification sender name used to link a person to Dio's per-sender counts |
| `source`, `confidence` | Person = id, name, lifecycle, hidden, purge info | **Present**: whether Riyo found the person (contacts, notifications) |
| `relationship` (enum) | Free-text label, never inferred | **Present**: fixed vocabulary, used for grouping by circle |
| `label`, `note`, `important`, `privacy` | — | **Present**: user-authored |

Per U13 nothing is migrated silently. Proposed minimum-safe migration **v21 → v22** (pending the decisions in §N):
add new tables and new `people` columns; **leave every existing column and value in place**; stop writing
`contactKey`/`senderLabel` from the new flows; no existing `relationship`, `label` or `note` value is converted into a
label, Season, Intention or context note; no existing Lio Moment gets a person link.

## H. New tables / entities

| Entity | Shape |
|---|---|
| `people` (new columns) | `hidden` (bool), `lifecycle` (ACTIVE/PENDING_DELETION), `deletedAt?`, `purgeAt?`, `purgeAttempts` |
| `relationship_facets` | `personId` (PK, FK), `label?`, `season?`, `seasonSetAt?`, `contextNote?`, `suggestions` (ON/PAUSED/OFF; absent = UNSET), `pausedUntilDay?`. Row absent = relationship context REMOVED |
| `moment_people` | `(memoryId, personId)`, both indexed |
| `intentions` | `id, text, status (ACTIVE/ARCHIVED), createdAt, editedAt` |
| `intention_people` | `(intentionId, personId)` |
| `gestures` | `id, personId, flower, emotion, note?, createdAt` (no sent/delivered/seen; no target app) |
| Gratitude | a Moment tag: one new nullable column on `lio_memories` (not a separate entity) |
| Settings | global relationship-suggestions master switch (DataStore, default OFF) |
| Extended (later gates) | `duration_minutes` on `lio_memories`; prompt state; anchors; milestones; export format |

The four Boundary axes stay independent: suggestions (facet), visibility (`people.hidden`), context (facet row present),
lifecycle (`people.lifecycle`).

## I. Reused components

Room/SQLCipher and the migration pattern; `PeopleRepository` and `LioRepository` (extended, not duplicated); the Lio
Moment composer (`MomentCapture`) and label picker pattern; the contact picker (`resolvePicked`, name only);
Erase Everything (covers new tables automatically); 2A evidence schema tests (extended to assert no person fields);
language-policy tests (extended to relationship wording); FileProvider for the flower card; `RiyoScaffold` and the design
system.

## J. Conflicts found

| # | Conflict |
|---|---|
| C1 | **Rio tab.** Contract v1.6 (today) added a locked Rio tab; this contract says no Rio tab, Rio is a lens inside Lio |
| C2 | **Dio-based People features.** "You hear from Rahul often" suggestions and "Heard from on 5 of 14 days" counts come from notification senders (Dio signals, communication frequency). Forbidden for relationship intelligence |
| C3 | **Contacts.** `contactKey` is stored; contact birthdays are read from Contacts and offered ("Riyo found a birthday"). Without a stored key, "Call" / "Message" on a birthday card cannot find the number |
| C4 | **Home and notifications.** The Life Moment card on Home shows a name ("Amma's birthday") and the day-of alert names the person after unlock (contract v1.1 #9–10). This contract: no relationship content on Home, Relay, lock screen or notifications |
| C5 | **Tio.** Tio's Connection area says "N moments with people you kept" (a person count) and the tree draws People birthday lights. This contract: no person data or counts in Tio |
| C6 | **Undo.** People delete has an undo today; U1 says no undo and a 7-day sealed purge |
| C7 | **Relationship enum vs free-text label.** Existing people keep their enum; the contract forbids converting it, so existing people show no label until the user sets one. Grouping by circle goes; the list becomes alphabetical |
| C8 | **Two moment types.** Contract "Moments" = Lio Moments (`lio_memories`). Birthdays/anniversaries (`life_moments`) look like Extended "Milestones" (gate 10, U14). Proposed: leave them unchanged until gate 10 |

## K. Risks

Purge correctness across process death (needs a deterministic, idempotent purge step at start); migration on the
encrypted phone database (2A precedent: tested on the emulator first); share-sheet completion reliability on OxygenOS
(see Gate 4); the 7-tab bar if C1 keeps Rio; scope size (5 Core gates). Robolectric cannot exercise the real share
sheet; that part needs the emulator and the phone.

## L. Proposed build order (gates as specified)

**Gate 0 (before code):** owner rulings on §N; migration v21 design written and reviewed.

- **Gate 1:** People (existing) + relationship facets (label, Season) + Boundaries (4 axes) + deletion lifecycle (sealed
  state, purge at start, verification of zero references, bounded retry).
- **Gate 2:** `moment_people` + composer person picker + Gratitude tag + Person Detail (user-authored only) +
  alphabetical People list inside Lio.
- **Gate 3:** Intentions (text, ACTIVE/ARCHIVED, multi-person links) + context note.
- **Gate 4:** Flowers: locked vocabulary, 140-grapheme note, card render, system share sheet, gesture recorded only on a
  reliable signal, otherwise "Mark as shared"; temp-file cleanup.
- **Gate 5:** Core integration audit: replay/restart, deletion, privacy (no person data in evidence, Tio, Mirror, Home,
  Relay, notifications), static checks (no permissions, no INTERNET).
- **Gates 6–11 (Extended), one at a time after Core passes:** Memory Lane; pull-only prompts; anchors/rituals; manual
  time together; milestones; encrypted export/restore.

## M. Tests required (mapped to the contract's list)

Schema (no person id/name/count/duration in any evidence summary; migration v20→21 keeps all rows); People (picker stores
name only; re-add creates a new person); labels never auto-assigned; Seasons (only user action writes; set/clear; no
history; restart safe); Boundaries (ON/PAUSED with date/OFF/UNSET, hidden, remove context, suppression precedence,
restart); deletion (immediate UI removal, no undo, sealed reads blocked, purge at day 7, process death mid-purge, device
off past purge_at, failure + bounded retry, multi-person Moment, optional single-person Moment deletion, zero remaining
references); flowers (all 7 × 8, 140-grapheme boundary with emoji, cancel, success, unreliable callback, no network, temp
file cleanup, no Sent/Delivered/Seen); Tio/Mirror (no structured person references; literal title rule); no relationship
content on Home/Relay/lock screen/notifications. Extended tests at their gates.

## Proposed numeric limits (U10, to confirm)

Purge delay **7 days** from deletion (contract). Purge retry **5 attempts per process start, then shown as "couldn't
finish, retry"**; no automatic retry loop. Flower note **140 graphemes** (contract). Intention text **500 characters**,
context note **1,000 characters** (proposed). Extended prompt budgets and back-off: proposed at Gate 7.

## N. Blocking questions for the owner

C1–C7 above. Each needs a ruling before Gate 1, because they change the existing product (Phase 1 / Life 4A features and
today's v1.6 tab).

## Owner rulings (2026-10-06)

| # | Ruling |
|---|---|
| C1 | **Remove the Rio tab.** Bar: Dio · Fio · Lio · Home · Mio · Tio. Rio is the People/relationship lens inside Lio. Contract v1.8 |
| C2 | **Remove** notification-sender person suggestions ("You hear from …") and "heard from" counts from People |
| C3 | **Stop storing contact IDs** for new people; "Call"/"Message" on a birthday opens the contact picker. Existing `contactKey` / `senderLabel` values are **kept** until the owner confirms clearing them in the migration review (nothing silent) |
| C4 | **Birthdays stay** on Home and in the day-of alert (own reminders, contract v1.1 #9–10). No Rio data (labels, Seasons, notes, Intentions, flowers, links) ever appears on Home, Relay, lock screen or in notifications |
| C5 | **Remove person counts from Tio:** "N moments with people you kept" and the People birthday lights. Phone time in messaging apps stays (Fio data, not person data) |
| C6 | U1 applies: People delete loses its undo; 7-day sealed purge |
| C7 | Per contract: existing enum values are not converted; People list becomes alphabetical; grouping by circle removed |
| C8 | Birthdays/anniversaries (`life_moments`) unchanged until the Milestones gate (10) |

## Gate 0: migration v21 → v22 design (for review before Gate 1 code)

(v21 is taken by the profile table, Gate P, contract v1.9.)

Additive only, one Room migration, tested on the emulator (2A pattern) before any phone install:

1. `ALTER TABLE people ADD COLUMN hidden INTEGER NOT NULL DEFAULT 0`, `lifecycle TEXT NOT NULL DEFAULT 'ACTIVE'`,
   `deletedAt INTEGER`, `purgeAt INTEGER`, `purgeAttempts INTEGER NOT NULL DEFAULT 0`.
2. `CREATE TABLE relationship_facets (personId INTEGER PRIMARY KEY NOT NULL, label TEXT, season TEXT, seasonSetAt
   INTEGER, contextNote TEXT, suggestions TEXT, pausedUntilDay TEXT, updatedAt INTEGER NOT NULL)`. **No rows created**:
   every existing person starts with relationship context absent (UNSET = OFF).
3. `CREATE TABLE moment_people (memoryId INTEGER NOT NULL, personId INTEGER NOT NULL, PRIMARY KEY(memoryId, personId))`
   + index on `personId`. **No rows created.**
4. `CREATE TABLE intentions (...)`, `intention_people (...)`, `gestures (...)` as §H. Empty.
5. `ALTER TABLE lio_memories ADD COLUMN gratitude INTEGER NOT NULL DEFAULT 0`.
6. Unchanged: `people.relationship / label / note / important / privacy / contactKey / senderLabel / source /
   confidence` and all values; `life_moments`; evidence tables.

Clearing existing `contactKey` / `senderLabel` values (C3) is a separate, explicit step proposed for owner confirmation,
not part of v22.

Migration tests: every existing row and value preserved; new tables empty; `gratitude` 0; schema export matches.
