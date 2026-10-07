# RIO Domain Contract v2.0 (APPROVED) and Master Contract Amendment v2.0

**Status:** the RIO Domain Contract v2.0 was **approved by the owner on 2026-10-07** and is the governing architecture
for RIO.

**Owner decisions on the open questions:**

| # | Decision |
|---|---|
| F1 | Seasons are the locked five: Close · Becoming closer · Quiet · Distant but not broken · Reconnecting |
| F2 | The Rio tab contains the Core People Directory. Person Detail combines Core identity, Lio references and RIO relationship context |
| F3 | The gaps on main are cleaned up now (Gate 2, commit c5dd942) |
| F4 | The legacy Person fields are not migrated or reinterpreted (still deferred) |
| — | Relationship Gestures / Flowers remain **future, not authorised** |
| — | D-18 is fixed in Gate 3 |

**Master contract:** the amendment in section E was **applied** to docs/RIYO_MASTER_CONTRACT.md as AMENDMENT v2.0 (items
36–46) on 2026-10-07, at the owner's instruction "apply the amendment".
- The owner decisions F1, F2 and F4 are written into items 41 and 45.
- v1.8 #29 and #30 are marked superseded.

**Implemented:**
- Gate 2: c5dd942;
- Gate 3: docs/GATE3_RIO_REWORK_DESIGN.md.

The text below is the contract as approved. Section F lists the questions that the decisions above answered.

- **State:** main = 5f63678 (M1, DB v22); clean baseline cfe4e92; legacy Gate 1 = `lio-gate1-v1.8` / ebdc61f
  (untouched).
- **Sources:**
  - the owner's RIO ADR (2026-10-07);
  - the "RIO Domain Contract + Contract Reconciliation" brief (2026-10-07);
  - master contract v1.1–v1.9;
  - docs/RIO_CONTRACT.md (v1.7);
  - the locked Phase 2 extension text (`docs/LIO_RELATIONSHIP_CONTRACT.md` on the Gate 1 branch);
  - docs/LIO_RELATIONSHIP_READINESS.md;
  - docs/M1_CLOUD_READY_SEMANTICS.md.

Principles used throughout:
- Facts have owners.
- No domain owns inference authority.
- Integration does not automatically mean inference.
- Communication is not automatically connection.
- Location is not automatically companionship.
- Silence is not automatically a relationship problem.
- Missing data does not mean nothing happened.
- Riyo provides evidence. The user provides meaning.
- Real-life value matters more than app engagement.

---

## A. RIO DOMAIN CONTRACT

### A1. Purpose

RIO (Relationship Intelligence) is the sixth intelligence domain. It helps people notice, understand, remember and gently
nurture the relationships that matter to them.

> "RIO should make time spent in Riyo meaningful — and help turn that meaning into real-life connection."

RIO encourages real life without commanding it.

RIO is **not**:
- a social network, CRM, contact manager or messaging app;
- a relationship score, social score or popularity system;
- a gamification system;
- a relationship surveillance system.

User-facing name: **Rio**. Architecture name: **RIO**.

### A2. Principles

1. **The user authors every relationship fact.** RIO never creates, changes, scores, ranks or infers a relationship
   record on its own.
2. **A relationship is not a score.** There is no health, strength, quality, closeness, importance, ranking or trend,
   whether stored, computed or displayed.
3. **Communication is not connection.**
   - Frequency is not quality.
   - Silence is not a problem.
   - Location is not a companion.
   - Presence is not a relationship.
   - A payment is not a shared experience.
4. **Connection is not always more.** Healthy space, distance and quiet seasons are valid. A distant Season never means a
   broken relationship.
5. **Contextual, never constant.** The default for anything RIO might surface is no interruption.
6. **Engagement is allowed; manipulation is not** (v1.7 #28). RIO never uses:
   - guilt, fear, shame, pressure or obligation;
   - artificial scarcity;
   - streaks, points, completion or rewards for opening the app.
7. **Wording invites, never instructs.**
   - Allowed: "Maybe today.", "You could…", "Would you like to…".
   - Never: "You should…", "You need to call…", "You haven't talked to…", "You are neglecting…".

### A3. Ownership

**RIO owns** relationship-specific, user-authored context about a Person:

| Concept | Definition |
|---|---|
| Relationship context | The fact that the user has given a Person relationship context at all (present / removed) |
| Relationship facets | Relationship label (free text; presets are suggestions only); one context note (verbatim, never analysed) |
| Relationship Season | One current value from a controlled vocabulary plus the time it was set (A7) |
| Relationship Intention | User-authored text, ACTIVE/ARCHIVED, linked to one or more People (A8) |
| Relationship Boundary | The user's suggestions setting per Person, any pause date, and future quiet windows (A9) |
| Relationship Anchor / Ritual | A user-authored recurring relationship pattern (A10) |
| Relationship annotations | Any other user-authored relationship-specific note a future RIO contract approves |
| Relationship gestures | Flower records ("Shared from Riyo"), when built |
| Relationship settings | The global relationship-suggestions master switch (default OFF) |
| Future relationship intelligence | Relationship-specific suggestions and prompts, only when a RIO contract authorises them (A13) |

**RIO does NOT own**, and never writes:

| Concept | Owner |
|---|---|
| Person identity (ID, display name, hidden/active, lifecycle) | Riyo Core (People Directory) |
| Moments, real-life events, Moment meaning, Place/Activity labels, Moment time | Lio |
| Moment-to-Person references | Lio |
| Remembered dates (birthdays, anniversaries, days to remember) | Lio |
| Notifications, sender/app facts, digital events | Dio |
| Attention observations | Fio |
| Financial facts and transactions | Mio |
| Raw calls, SMS, email, calendar events, location | Not collected by Riyo today; if ever, owned by the collecting domain under its own contract |
| Cross-domain statements | Tio (synthesis only, no primary facts) |

### A4. Inputs (currently authorised)

RIO's only inputs are:
1. what the user types or selects in a RIO surface;
2. read-only references to Core Person identity;
3. read-only display of Lio records that the user linked to a Person (Moments, remembered dates), only to show the user
   their own records.

RIO does **not** use:
- Dio or Fio signals;
- notification text or senders;
- calls, SMS, email, calendar;
- location, Bluetooth, proximity;
- transactions;
- device activity;
- background monitoring;
- LLM or NLP interpretation;
- any new permission or network.

This restates v1.8 #31.

### A5. Outputs (currently authorised)

| Destination | Allowed now |
|---|---|
| RIO's own surfaces (the Rio tab and Person Detail) | The user's own RIO records, displayed literally |
| Lio surfaces | None (Lio may show a Person chip from its own Moment→Person reference, not RIO context) |
| Home, Relay, lock screen, notifications | **No RIO data.** Remembered birthdays remain Lio's own reminders (v1.1 #9–10, ruling C4) |
| Tio, Life Mirror | **None** (A14) |
| Shared Life Event Layer | **None** (A15) |
| Export (future) | Only through a user-initiated, local, encrypted export a contract defines |
| Any network, cloud, analytics | None |

### A6. Data model (logical; no schema is created by this contract)

Every record is keyed to the Core Person by the Person's portable `uid` (M1), never by a name, contact ID, phone number,
email or sender identifier.

| Record | Fields (logical) | Cardinality |
|---|---|---|
| RelationshipContext | personUid, label?, contextNote?, createdAt, updatedAt | 0..1 per Person; absent = context REMOVED |
| RelationshipSeason | personUid, season (vocabulary), setAt | 0..1 per Person; current value only, no history |
| RelationshipIntention | uid, text, status ACTIVE/ARCHIVED, createdAt, editedAt; links → 1..N personUid | many |
| RelationshipBoundary | personUid, suggestions ON/PAUSED/OFF/UNSET, pausedUntilLocalDate? (future: quiet windows) | 0..1 per Person; absent = UNSET = OFF |
| RelationshipAnchor | uid, personUid(s), text, optional recurrence (user-chosen), optional reference to a Lio remembered date | many (future gate) |
| RelationshipGesture | uid, personUid, flower, emotion, note?, createdAt, "Shared from Riyo" | many (future gate) |
| RIO settings | relationshipSuggestionsEnabled (default OFF) | one |

**Forbidden fields** (they must never exist on any RIO record):
- score, strength or health;
- rank or priority;
- frequency, count or total;
- last-contact, elapsed-silence or "days since";
- streak or completion percentage;
- inferred state;
- Season history;
- sent, delivered or seen;
- destination app.

### A7. Relationship Seasons

- A Season is a user-authored, contextual, non-scoring description of where a relationship is right now.
- **Vocabulary:** the locked v1.8 vocabulary is Close · Becoming closer · Quiet · Distant but not broken ·
  Reconnecting. The brief names Close, Distant and Becoming closer. **See open decision F1.** Whichever list is chosen
  is closed: there are no custom Seasons.
- Only an explicit user action sets or clears a Season. Riyo never changes one.
- One current value and its set time only. There is no history, score, filtering, sorting, count by Season or Season
  dashboard.
- A distant or quiet Season never implies a problem, never triggers a prompt or notification, and never makes a Person
  eligible for anything. It may only choose the wording of an already-eligible suggestion (future, A13).

### A8. Relationship Intentions

- **What they are:** user-authored text about a relationship ("More Sunday calls.", "Reconnect this month.", "Keep it
  this way."). Status ACTIVE or ARCHIVED, changed by the user only. Linked to one or more People.
- **What they are not:**
  - tasks, goals, deadlines or obligations;
  - reminders;
  - streaks, progress, completion percentages, or success/failure;
  - measurable outcomes.
- **How Riyo treats them:** RIO never analyses intention text and never infers fulfilment. Intentions are displayed
  literally.
- **Separation from other "Intentions":** Relationship Intentions are a RIO concept and are distinct from the draft
  Phase 2C-2a "Intentions" (docs/PHASE2C2_SPEC_DRAFT.md: life intentions with evidence criteria and weekly counts, owner
  domain not yet assigned). A Relationship Intention can never be given evidence criteria, counted or evaluated. This is
  the documented conflict with v1.8 #30, which assigned "Intentions" to Lio; it is resolved in E (item 43).

### A9. Relationship Boundaries

Four independent axes, never collapsed into one status:

| Axis | Values | Owner |
|---|---|---|
| Suggestions | ON / PAUSED (optionally until a local date, then ON) / OFF / UNSET (= OFF) | RIO |
| Relationship context | PRESENT / REMOVED | RIO |
| Visibility | VISIBLE / HIDDEN | Core (identity-level privacy) |
| Lifecycle | ACTIVE / PENDING_DELETION / PURGED | Core |

- **Defaults:**
  - The global relationship-suggestions switch is OFF.
  - Per-Person suggestions are UNSET, which behaves as OFF.
  - So no relationship suggestion can ever appear until the user turns it on.
- **Suppression order:** master switch → lifecycle → hidden → the Person's suggestions setting → (future) quiet windows
  and budgets.
- **Remove relationship context** deletes at once:
  - the label;
  - the Season;
  - the context note;
  - the suggestions setting;
  - any Intention linked only to that Person. Multi-person Intentions just lose the link.

  The Person, their Moments, their dates, their gestures and the hidden state remain.
- **Future, not authorised now:** "no prompts during a defined window" (quiet windows); this needs the prompts contract
  (A13).
- RIO must respect every boundary and never use guilt, fear, manipulation or pressure to change one.

### A10. Relationship Anchors / Rituals (future gate; definition only)

- **What they are:** optional, user-authored recurring relationship patterns, e.g. a Sunday call, a monthly dinner, a
  weekly walk, an annual tradition. A birthday Anchor is a RIO record that **references** Lio's remembered date; Lio
  still owns the date.
- **What they are not:** tasks or compliance items.
- **Never computed or stored:**
  - kept/missed counts or adherence;
  - streaks;
  - "it's been N weeks".
- **Allowed use (future):** an Anchor's next occurrence may make an already-allowed, pull-only suggestion eligible
  (A13).

### A11. Provenance

- Every RIO record has provenance **USER**. No RIO record is ever DERIVED, OBSERVED or inferred.
- A future suggestion must cite the specific user-authored record it draws from. If there is no such record, there is no
  suggestion.

### A12. Sensitivity, consent, retention, deletion, privacy

**Sensitivity (T0–T4, M1 framework, by actual semantics)**

| Data | Tier | Why |
|---|---|---|
| Relationship context (label, context note) | **T4** | Relationship data about a third party |
| Season | **T4** | Relationship state |
| Relationship Intention | **T4** | Names relationship aims about third parties |
| Gesture (flower + emotion, e.g. "Sorry", "Missing you") | **T4** | Emotional relationship content |
| Anchor | **T4** | Relationship pattern about a third party |
| Per-Person suggestions setting / pause date | **T3** | User configuration attached to a Person; reveals only that a Person exists in the directory (Core T4) |
| Global suggestions switch | **T0** | Configuration, no personal content |
| Future raw communication data (calls, SMS, email) | **T4** | Third-party, high-risk; not collected |

- Every RIO record is LOCAL_ONLY until a contract and the user's purpose-bound consent say otherwise.
- None of these is a sync candidate before a sync contract.

**Consent**
- The collection vocabulary is COLLECT:DIO, COLLECT:FIO, COLLECT:LIO, COLLECT:MIO, **COLLECT:RIO** (plus
  COLLECT:LOCATION).
- Adding COLLECT:RIO to the vocabulary **grants nothing**. No RIO consent is granted, no RIO collection behaviour or UI
  exists, and user-authored RIO records need no collection consent (as with Lio Moments).
- COLLECT:RIO becomes meaningful only if a future contract authorises a non-user-authored RIO input.
- **Purpose consents** (M1 `purpose_consents`: sync, backup, analytics, AI processing, support diagnostics) apply to RIO
  data per purpose, per data class, per scope.
  - One purpose never implies another.
  - **Analytics may never include RIO data.**
  - AI processing of RIO data needs its own contract in addition to consent.

**Retention**
- User-authored RIO records have no automatic expiry.
- They end only by user removal, Person deletion (Core), or Erase Everything.

**Deletion**
- **Person deletion is a Core operation:** Core seals the Person at once. RIO then deletes its Person-linked records
  (context, Season, boundary, Intention links / single-person Intentions, Anchors, gestures) during Core's purge, in
  Core's order, verified to leave zero references.
- **Relationship-context removal is a RIO operation** (A9) and is immediate.
- **Evidence:** RIO publishes no evidence, so there is nothing to invalidate. If a future contract adds RIO evidence, it
  must define invalidation.
- **Future cloud tombstones** are **not** implemented. When sync is contracted, a deletion record keyed by the record's
  `uid` (content-free, expiring) is the attachment point (M1 §5).
- Existing deletion behaviour on main is unchanged by this contract.

**Privacy**
- RIO data is never shown on Home, Relay, the lock screen or in notifications.
- It is never sent anywhere, never in logs, never in diagnostics or pilot reports.
- A hidden or pending-deletion Person's RIO data is unreadable outside Core's purge.

### A13. Future capabilities (NOT authorised by this contract)

Each item below needs its own approved contract defining:
- consent scope;
- sensitivity tier;
- retention;
- deletion;
- provenance;
- evidence ownership;
- a privacy review.

Roadmap mention is not authorisation.

| Future capability | Owning domain of the raw data | Minimum extra conditions |
|---|---|---|
| Pull-only relationship suggestions / icebreaker templates | RIO | Prompts contract (eligibility only from user records; budgets; back-off; never absence/silence) |
| Quiet windows (no prompts during a boundary) | RIO | Prompts contract |
| Anchors / Rituals, gestures (flowers), Memory Lane, manual time together, milestones, export | RIO (Lio for time-together on a Moment) | One gate each (locked v1.8 order) |
| Calls, SMS, email | Collecting domain (not RIO) | Permission, COLLECT scope, T4, retention, evidence model |
| Calendar | Collecting domain | Same |
| Communication patterns, meaningful-interaction detection, personalised patterns | Tio synthesis rules + RIO | Must not equate communication with connection |
| Notification intelligence for relationships | Dio | No raw notification text ever becomes relationship evidence |
| Real-world / in-person encounters, shared and group Moments | Lio | User-confirmed only |
| Optional proximity | Collecting domain | Highest-risk class; separate privacy review |
| Context-aware suggestions | RIO | Gentleness rules; default no interruption |

### A14. RIO and the other domains

- **RIO and Lio.**
  - Lio owns "Saturday: dinner at X" (the Moment) and its reference "this Moment involved Dad".
  - RIO owns what is about the relationship: "Dad · Close · More Sunday calls".
  - Neither writes the other's primary record or keeps a copy of it.
  - RIO may list a Person's Moments by reading Lio's references, for display only.
- **RIO and Dio.** Dio owns notifications, senders and digital events. RIO consumes nothing from Dio. No raw notification
  text, sender name or per-sender count may become relationship data. Any future use needs a contract.
- **RIO and Fio.** Fio owns attention observations. RIO consumes nothing from Fio. A future relationship reflection that
  places a Moment inside a quiet-phone period is Tio synthesis, not RIO ownership.
- **RIO and Mio.** Mio owns financial facts. A transaction never implies companionship ("dinner with Dad because a
  restaurant payment occurred" is forbidden). Any future cross-domain link needs explicit evidence and a Tio rule.
- **RIO and Tio.**
  - **Today:** Tio receives **no** person data (no IDs, names, counts, Seasons, Intentions or time-together). This is
    v1.8 #30, kept.
  - **Future, only under an explicit Tio-relationship contract:** factual, user-sourced statements such as "Three Moments
    you recorded this month included Dad."
  - **Never:** relationship scores, health, emotional conclusions, causal claims or trend judgments ("Your relationship
    with Dad is getting stronger").
  - The Life Mirror literal-title exception (locked v1.8 §12) stays: a name the user typed in a Moment title may be shown
    verbatim, never extracted, linked, counted or highlighted.

### A15. Shared Life Event Layer

The Shared Life Event Layer stays:
- privacy-scoped and evidence-based;
- not a duplicate source database, event bus, inference engine or memory store.

**No person-specific RIO evidence enters it.** Lio's LIFE_MOMENT evidence keeps `summary = {}` with no person ID, name,
count or duration (enforced by tests). Person-specific evidence needs an explicit future contract.

### A16. Forbidden behaviour (summary)

- Inferring quality, love, closeness, neglect, importance, friendship quality, emotional state or relationship health.
- Treating communication as connection, frequency as quality, silence as a problem, location as a companion, presence as
  a relationship, or a payment as a shared experience.
- Scores, rankings, streaks, points, leaderboards, completion, "days since", or sorting People by anything but name.
- Automatic labels, Seasons, Moment links or Person creation from contacts, notifications or text.
- Push notifications carrying RIO content.
- Guilt, fear, pressure, obligation or absence wording.
- Social-network features: inbox, feed, reactions, delivery or read state, recipient accounts.
- A second People store in Lio, RIO or Tio.

---

## B. LIO / RIO OWNERSHIP MATRIX

**Key:**
- "RIO may reference": RIO may read it to show the user their own records (no computation).
- "Tio may synthesize": allowed under the current contract; "future" means only under an explicit contract.

| Data / Concept | Owner | RIO may reference? | Tio may synthesize? |
|---|---|---|---|
| Person (identity, display name) | Core | Yes (by `uid`) | No (no person data in Tio, v1.8 #30); future only by contract |
| Person hidden / lifecycle | Core | Yes (to suppress) | No |
| Moment | Lio | Yes, only Moments the user linked to the Person | Yes, content-free LIFE_MOMENT evidence only (no person fields) |
| Moment → Person reference | Lio | Yes (display only) | No; future factual counts only by contract |
| Place label | Lio | Yes, as part of a linked Moment | Existing Lio rules; no person link |
| Activity label | Lio | Yes, as part of a linked Moment | Existing Lio rules; no person link |
| Moment meaning / description / time | Lio | Yes, display only | Existing Lio rules |
| Gratitude tag (Moment tag) | Lio | Yes, display only | No person link |
| Remembered date (birthday, anniversary) | **Lio** | Yes ("Mom's birthday is coming up", future, pull-only) | No (C5: no People dates in Tio) |
| Relationship context (label, note) | RIO | — (own) | No |
| Season | RIO | — (own) | No; never as a score or trend |
| Relationship Intention | RIO | — (own) | No |
| Boundary (suggestions, pause) | RIO | — (own) | No |
| Hidden (visibility boundary) | Core | Yes | No |
| Anchor / Ritual | RIO | — (own) | No |
| Gesture (flower) | RIO | — (own) | No |
| Call | Not collected (future: collecting domain) | No | No |
| SMS | Not collected | No | No |
| Email | Not collected | No | No |
| Calendar event | Not collected for relationships (Lio candidates use calendar under existing Lio rules) | No | Existing Lio rules only |
| Notification / sender | Dio | **No** | Content-free Dio evidence only; never person-linked |
| Location | Lio (user-authored labels); raw location not collected | No | No |
| Transaction | Mio | **No** | Mio evidence only; never implies companionship |
| Attention observation | Fio | **No** | Yes (Fio evidence); never person-linked |

## C. CORE / RIO OWNERSHIP MATRIX

| Concern | Riyo Core | RIO |
|---|---|---|
| Person identity (opaque ID, portable `uid`, display name) | **Owns** (one People Directory) | References by `uid` |
| Creating a Person | Owns (user action only; contact picker keeps the display name only) | Never creates |
| Re-adding a deleted Person | New unrelated Person | — |
| Visibility (hidden / visible) | **Owns** (identity-level privacy) | Respects |
| Lifecycle (ACTIVE / PENDING_DELETION / PURGED) | **Owns** | Respects; sealed data unreadable |
| Person deletion orchestration (seal, 7-day purge, ordered purge, verification, bounded retry, no undo, no tombstone) | **Owns** | Implements "delete my records for this Person" when Core asks |
| Relationship context, Season, Intentions, Boundaries (suggestions), Anchors, gestures | — | **Owns** |
| Remove relationship context | — | **Owns** (Person untouched) |
| Consent vocabulary and records (COLLECT:*, purpose consents) | **Owns** | Is subject to them |
| Classification, inventory, retention policy, audit | **Owns** (DataInventory names RIO as owner of RIO tables) | Declares its records |
| Erase Everything | **Owns** | Covered |
| Forbidden on a Person record | Phone number, email, contact ID, notification sender identifier, relationship data | — |

---

## D. GATE 1 REVIEW PLAN (`lio-gate1-v1.8` / ebdc61f, not modified)

Classification of every Gate 1 feature under this contract. Nothing from Gate 1 survives unchanged: anything kept is
re-implemented on main (M1, DB v22) under a new gate.

**Blocking structural fact:** Gate 1's migration is **also numbered v21 → v22**, with a different schema from M1's v22.
The phone and main are now on M1's v22. Gate 1 can never be installed or merged as built. Any reuse needs a new migration
(v22 → v23) on top of M1.

| # | Gate 1 feature | Classification | Note |
|---|---|---|---|
| 1 | Migration v21→v22 (people columns, `relationship_facets`, clear `contactKey`/`senderLabel`) | **REWORK** | New v22→v23 on M1; split into Core columns and a RIO table keyed by Person `uid` |
| 2 | `people.hidden` | **MOVE TO CORE** | Visibility axis |
| 3 | `people.lifecycle`, `deletedAt`, `purgeAt`, `purgeAttempts` | **MOVE TO CORE** | Lifecycle axis |
| 4 | `PersonPurge` (7-day sealed purge, ordered, verified, 5 attempts per start, Retry) | **MOVE TO CORE** + **REWORK** | Becomes a Core orchestrator that asks RIO and Lio to purge their own records |
| 5 | Sealed reads (normal queries return ACTIVE people only; dates of sealed people hidden) | **MOVE TO CORE** | — |
| 6 | No undo on Person delete (C6) | **KEEP** (Core rule) | Locked |
| 7 | `relationship_facets` table (label, Season, set time, context note, suggestions, pause date) | **MOVE TO RIO** + **REWORK** | Key by `uid`; possibly split context/Season/boundary per A6 |
| 8 | Free-text relationship label, presets as suggestions only | **MOVE TO RIO** | — |
| 9 | Seasons (5 values, user-only, no history, static writer test) | **MOVE TO RIO** | Vocabulary per F1 |
| 10 | Suggestions boundary ON/PAUSED/OFF/UNSET + pause date | **MOVE TO RIO** | — |
| 11 | Global relationship-suggestions switch (stored, default OFF, read by nothing) | **DEFER** | Ship with the prompts gate, when something reads it |
| 12 | "Remove relationship context" action | **MOVE TO RIO** | — |
| 13 | Settings → Hidden people | **MOVE TO CORE** | — |
| 14 | Settings → People & privacy ("Couldn't finish removing", Retry) | **MOVE TO CORE** | — |
| 15 | No `contactKey` / `senderLabel` stored; existing values cleared (G1-b) | **KEEP** (Core rule) + **REWORK** (in the new migration) | Also required by v1.8 #31 (see F3) |
| 16 | Call/Message via the phone-number picker (nothing stored) | **MOVE TO LIO** | It is an action on Lio's remembered-date card |
| 17 | Removal of "You hear from …" sender suggestions and "heard from" counts (C2) | **KEEP** | Required by A4 / v1.8 #31 (see F3) |
| 18 | Removal of kinship guessing from a name (`suggestRelationship`) | **KEEP** | A16 |
| 19 | Tio: no People birthday lights, no "N moments with people you kept" (C5) | **KEEP** | v1.8 #30 / A14 (see F3) |
| 20 | Alphabetical People list; no circles, constellation or "important" halo (C7) | **KEEP** + **REWORK** | The list belongs to Core's directory UI; its location depends on F2 |
| 21 | "People" row inside Lio as the entry point | **REWORK** | Entry point decided with F2 |
| 22 | Rio tab (locked "Under construction" screen, restored) | **KEEP** | Contents per F2 |
| 23 | Legacy Person fields left in place (`relationship` enum, `important`, `note`, `privacy`, `source`, `confidence`) (I2, I3) | **DEFER** | Fate per F4 |
| 24 | "Discreet on Home" wording from the legacy relationship enum (I2) | **DEFER** | With F4 |
| 25 | A hidden Person's birthdays still on Home and alerts (I1) | **KEEP** | Hidden is a Core identity state; dates are Lio's own reminders (C4). Revisit only if the owner says otherwise |
| 26 | Person undo removed; single-date undo kept (I5) | **KEEP** | A date is not a Person |
| 27 | DataInventory entries for the new tables | **REWORK** | M1 model: owner (CORE / RIO), tier (A12), LOCAL_ONLY |
| 28 | `docs/LIO_RELATIONSHIP_CONTRACT.md` (locked v1.8 text) | **KEEP** as history | Superseded where it says Lio owns People/relationship data; its locked rules (Seasons, Boundaries, deletion, flowers, prompts) carry into RIO |
| 29 | `LioGate1Test`, `PeopleGate1UiTest` (+ autoAdvance fix), test edits | **REWORK** | Re-target to Core/RIO ownership |
| 30 | Version 0.45.0 / build 77, Gate 1 DB v22 schema JSON | **DELETE** | Collides with M1 (0.44.1 is also build 77; DB v22); superseded by M1 numbering |
| 31 | Gate 1 doc note "Rio tab removed" (C1 / G1-a) | **DELETE** | Superseded by the ADR |

---

## E. MASTER CONTRACT AMENDMENT v2.0: DRAFT

Numbering continues after v1.9 (#33–35), so it starts at #36. This replaces the earlier M1 draft
(docs/MASTER_CONTRACT_AMENDMENT_RIO_DRAFT.md on main, numbered 35–44, which collided with v1.9 #35 and proposed
remembered dates for RIO).

```text
------------------------------------------------------------
AMENDMENT v2.0 (DRAFT, owner ADR 2026-10-07: RIO is a domain)
------------------------------------------------------------

36. SIX DOMAINS. Riyo has six canonical intelligence domains: DIO (digital
   life), FIO (attention), LIO (real life), MIO (money), RIO (relationship
   intelligence) and TIO (total life / synthesis). RIYO CORE above them owns
   identity, consent, privacy, security, policy, lifecycle, retention,
   deletion, access control and the People Directory. Supersedes v1.8 #29
   ("Rio is NOT a domain") and restores v1.6 #20–22 for Rio. Body, emotion,
   social, learning and values remain a conceptual taxonomy only.

37. RIO PURPOSE. RIO helps people notice, understand, remember and gently
   nurture the relationships that matter to them. "RIO should make time
   spent in Riyo meaningful — and help turn that meaning into real-life
   connection." RIO is not a social network, CRM, contact manager,
   messaging app, score, popularity or gamification system, or
   surveillance. Full contract: docs/RIO_DOMAIN_CONTRACT.md.

38. RIO OWNERSHIP. RIO owns user-authored relationship context: relationship
   facets (label, context note), Seasons, Relationship Intentions,
   relationship Boundaries (suggestions, pause, future quiet windows),
   Anchors/Rituals, gestures, relationship settings, and future
   relationship intelligence a RIO contract authorises. RIO owns no person
   identity, Moment, life event, remembered date, notification, call, SMS,
   email, calendar event, location, transaction or attention observation.

39. LIO / RIO BOUNDARY. Lio owns Moments, real-life events, user-confirmed
   meaning, Place and Activity labels, Moment descriptions and times,
   Gratitude tags, Moment-to-Person references and REMEMBERED DATES
   (birthdays, anniversaries, days to remember). RIO may reference a Lio
   record to show the user their own records; it never copies, changes or
   computes from it. Neither domain writes the other's primary record.

40. CORE PEOPLE DIRECTORY AND PERSON LIFECYCLE. Riyo Core owns the one
   Person identity: opaque ID and portable uid, display name, hidden/
   visible state, lifecycle (ACTIVE / PENDING_DELETION / PURGED) and
   identity-level privacy. No Lio, RIO or Tio People store may exist. A
   Person never holds a phone number, email, contact ID or notification
   sender identifier. Person deletion is Core-orchestrated: sealed at once,
   each domain purges its own Person-linked records after 7 days in Core's
   order, zero references verified, bounded retry, no undo, no tombstone
   (restates the locked v1.8 deletion rules at Core level).

41. RELATIONSHIP CONTEXT, INTENTIONS, SEASONS AND BOUNDARIES. All are
   user-authored only; Riyo never sets, changes, analyses, counts or
   evaluates them. Seasons are a closed vocabulary, current value and set
   time only, no history, never a score, never a trigger; a distant Season
   never implies a broken relationship. Relationship Intentions are text,
   ACTIVE/ARCHIVED, never tasks, goals, reminders, streaks or completion,
   and are distinct from any other "Intentions" concept (Phase 2C-2a life
   intentions may never apply evidence criteria or counts to them).
   Boundaries: suggestions ON/PAUSED/OFF/UNSET (UNSET = OFF), the global
   relationship-suggestions switch OFF by default, visibility and lifecycle
   held by Core; the axes stay independent; RIO never pressures the user
   about a boundary. Supersedes v1.8 #30's assignment of People,
   relationship facets, Boundaries and Intentions to Lio (Gratitude stays
   with Lio).

42. RIO CONSENT AND SENSITIVITY. The collection vocabulary includes
   COLLECT:RIO; its existence grants nothing, no RIO consent is granted and
   no RIO collection exists. User-authored RIO records need no collection
   consent. Every future purpose (sync, backup, analytics, AI processing,
   support diagnostics) needs its own purpose-bound consent per data class
   and scope; one purpose never implies another; analytics never includes
   RIO data. Relationship context, Seasons, Intentions, Anchors and
   gestures are T4; per-Person suggestion settings T3; all LOCAL_ONLY.

43. TIO AND THE SHARED LIFE EVENT LAYER. Tio and the Life Mirror receive no
   person data (IDs, names, counts, Seasons, Intentions, time together)
   until a Tio-relationship contract authorises specific, factual,
   user-sourced statements ("Three Moments you recorded this month included
   Dad"). Never: relationship scores, health, emotional conclusions, causal
   claims or trend judgments. The Shared Life Event Layer receives no
   person-specific evidence without an explicit contract. No RIO content on
   Home, Relay, lock screen or notifications; remembered birthdays remain
   the user's own Lio reminders (v1.1 #9–10). Restates v1.8 #30.

44. FUTURE RIO DATA SOURCES. Calls, SMS, email, calendar, communication
   patterns, meaningful-interaction detection, notification intelligence,
   in-person, shared and group Moments, proximity, icebreakers and
   context-aware suggestions are NOT authorised by roadmap mention. Each
   requires an explicit contract with consent scope, sensitivity, retention,
   deletion, provenance, evidence ownership and a privacy review.
   Communication is not connection; silence is not a problem; location is
   not companionship; a payment is not a shared experience. v1.8 #31
   stands until such a contract.

45. GATE 1 WORK. The Lio Gate 1 implementation (branch lio-gate1-v1.8,
   built under v1.8) is not merged and not part of the product. Its
   features are reviewed one by one (KEEP / REWORK / MOVE TO RIO / MOVE TO
   CORE / MOVE TO LIO / DEFER / DELETE) and any reuse is re-implemented on
   main under a new gate and a new migration on top of M1. The Rio tab stays
   (owner, 2026-10-07) as the locked screen until a RIO gate defines it.

46. SUPERSEDED TEXT. In docs/RIO_CONTRACT.md (v1.7), the following are
   superseded or moved to "future, not authorised": the multi-signal list
   (recency, frequency, duration, interaction type) in §6; silence-derived
   wording ("A little quiet with Dad lately") in §4 and §8; relationship
   growth / Connection Garden in §3; "relationship importance" as a
   Gentleness Engine input in §8; and the interpretive Tio example in §9.
   Its principles (§1–3, §5, §7, §10–11) stand.
```

---

## F. OPEN DECISIONS (only those genuinely unresolved)

| # | Decision | Why it is open | Proposal |
|---|---|---|---|
| F1 | **Season vocabulary:** the locked v1.8 five (Close · Becoming closer · Quiet · Distant but not broken · Reconnecting) or the brief's three (Close · Distant · Becoming closer)? | The two sources differ | Keep the locked five. They include the brief's three in meaning, and "Distant but not broken" encodes the rule that distance is not failure |
| F2 | **What the Rio tab contains, and where the People list lives** once RIO is unlocked | The ADR keeps the tab; nothing defines it. Gate 1 put People inside Lio | Rio tab = alphabetical People list (Core directory) + Person Detail (RIO surface), reached from the Rio tab. Decided at the first RIO gate |
| F3 | **Main does not currently conform to v1.8 #30–31**, because Gate 1 left main. Main still has sender-based person suggestions, "heard from" counts, stored contact IDs, People birthday lights and "N moments with people" in Tio | It's an existing contract gap, not new work | Make D-15/17/19 the first gate after sign-off (they need no RIO ownership decision), or accept the gap until then |
| F4 | **Legacy Person fields:** `relationship` enum, `important`, `note`, `privacy`, `source`, `confidence` | No contract says whether they become RIO data, stay Core, or are dropped. Nothing is converted silently (U13) | Decide at the Gate 1 rework migration |
