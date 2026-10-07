# Gate 3: RIO / Gate 1 rework (design + implementation), 2026-10-07

- **Authority:**
  - RIO Domain Contract v2.0 (approved, with F1 Seasons = the locked five; F2 Rio tab = Core People Directory + Person
    Detail; F4 legacy fields deferred);
  - the owner's Gate 2 brief;
  - the owner's instruction "fix D-18 in Gate 3".
- **Gate 1 branch:** `lio-gate1-v1.8` is used as **reference only**. Nothing is merged or cherry-picked, and its v22
  migration is not reused.
- **Baseline:** main after Gate 2 (0.44.2, DB v23).
- **Target:** 0.45.0, DB **v24**.

## 1. Scope (review plan D, items that are KEEP / MOVE / REWORK now)

| D # | Feature | Owner | Done here |
|---|---|---|---|
| 2, 3, 5 | Person hidden state; lifecycle (ACTIVE / PENDING_DELETION); sealed reads | Core | v24 columns on `people`; normal reads return ACTIVE people only |
| 4, 6, 14 | Person deletion: sealed at once, no undo, purged 7 days later at start or foreground, ordered, verified, 5 attempts per start, Retry in Settings | Core | `PersonPurge` (Core), with RIO and Lio each removing their own records |
| 13 | Settings → Hidden people | Core | Yes |
| 7, 8, 9, 10, 12 | Relationship label (free text, presets as suggestions), Season (5), context note, suggestions boundary (ON / PAUSED [until a date] / OFF / UNSET), "Remove relationship context" | RIO | New `relationship_context` table, keyed by the Person `uid` |
| 18 | **D-18:** no relationship pre-selected from a name (`suggestRelationship` removed) | — | Yes |
| 20, 21, 22 | Alphabetical People list; no circles, constellation or "important" halo; **Rio tab = People Directory** (F2) | Core / RIO | Yes |
| 27, 29 | DataInventory entries; tests | — | Yes |
| 11 | Global relationship-suggestions switch | RIO | **Deferred** (nothing reads it until the prompts gate) |
| 23, 24 | Legacy fields (`relationship`, `important`, `note`, `privacy`, `source`, `confidence`) | — | **F4 deferred:** columns and values untouched, never converted |

Not in this gate (contract A13, future): Intentions, Anchors, gestures (not authorised), Moment→Person links, prompts,
export.

## 2. Migration v23 → v24 (additive only)

1. `people`: add `hidden INTEGER NOT NULL DEFAULT 0`, `lifecycle TEXT NOT NULL DEFAULT 'ACTIVE'`, `deletedAt INTEGER`,
   `purgeAt INTEGER` and `purgeAttempts INTEGER NOT NULL DEFAULT 0`. Every existing person becomes ACTIVE and visible.
2. New RIO table `relationship_context`:

   | Column | Type |
   |---|---|
   | `personUid` | TEXT PRIMARY KEY NOT NULL |
   | `label` | TEXT |
   | `contextNote` | TEXT |
   | `season` | TEXT |
   | `seasonSetAt` | INTEGER |
   | `suggestions` | TEXT |
   | `pausedUntilDay` | TEXT |
   | `updatedAt` | INTEGER NOT NULL |

   **No rows are created:** relationship context starts absent (suggestions UNSET, which means OFF). Nothing is
   converted from the legacy `relationship`, `label` or `note`.
3. Unchanged: every other table and column; evidence, link IDs and fingerprints; `life_moments`; `lio_memories`.

The table is keyed by the Core Person's portable `uid` (M1), never by a name or a local integer. Rollback is the same as
any Room upgrade: older builds cannot open v24.

## 3. Ownership in code

- **Core (`PeopleRepository` people section, `PersonPurge`):**
  - creating people;
  - hide and unhide;
  - delete (seal), purge and Retry;
  - sealed reads.
- **RIO (`RelationshipRepository`, `domain/rio`):** reads and writes only `relationship_context`. Its only deletion
  entry points are `removeContext(uid)` (user action) and `purgeFor(uid)` (called by Core's purge).
- **Lio:** remembered dates (`life_moments`). A sealed person's dates are not shown, and they are removed by the purge.
  A **hidden** person's dates still appear on Home and in alerts, because they are the user's own reminders (C4 / I1).

**Purge order:** derived caches (none) → Moment→Person links (none yet) → gestures (none) → Intentions (none) → the
person's remembered dates (Lio) → relationship context (RIO) → Person (Core) → verify zero references, otherwise roll
back.

## 4. UI

- **Rio tab** (no longer the locked screen): the People Directory. It contains:
  - the coming dates (Lio, read-only display);
  - "Riyo found" contact birthdays (name only);
  - Tell Riyo;
  - everyone, alphabetical.
- **Person Detail:**
  - Core: name, Call / Message (phone picker, nothing stored), Hide, Delete (sealed, no undo, 7-day cleanup explained);
  - Lio: their remembered dates and reminders;
  - RIO: label, Season, context note, suggestions, Remove relationship context.
- **What is gone:** the relationship chips, the "Someone important to me" toggle, the circles and the halo. Their stored
  values remain (F4).
- **Kept from the legacy fields:** the "Discreet on Home" switch stays, because it is a user privacy setting for Home and
  not relationship data.
- **Settings → People & privacy:** Hidden people (unhide), and people being removed, with "Couldn't finish removing" and
  Retry.

## 5. Decisions taken under the deadline (conservative; for owner review)

| # | Decision |
|---|---|
| G3-1 | New people get the legacy `relationship = OTHER`, because the relationship chips are gone (D-18 / C7). Existing values stay unchanged and are used only for the "Discreet on Home" wording |
| G3-2 | The legacy `important` and `note` stay stored but are no longer edited in the UI. `note` is still shown read-only, under "Your earlier note", when present, so nothing the user wrote disappears from view |
| G3-3 | Suggestions PAUSED offers "for a week", "for a month" and "until I change it". The setting is stored; nothing reads it until the prompts gate |
| G3-4 | Home's birthday card and Tio's "Read your tree" open the Rio tab (the People Directory) |
