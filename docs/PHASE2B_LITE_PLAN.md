# Phase 2B-lite: Human Context (plan; no code yet)

Status: **PLAN for owner review** (2026-10-04, owner decision D12). No production code. Not to be confused with the
older `PHASE_2B_PLAN.md` / `PHASE_2B_V2_PLAN.md`, which belong to the pre-V4 phase numbering.

Authority: Freeze v1.0 §14 and the 2B-lite exit line; the Master Plan v1.0 "2B-lite: Human Context"; the Handoff (OD-F6
"user-authored text may be displayed but never analysed"); owner decisions D1–D12 (PHASE2A_PLAN.md §14 onwards); the
master contract ("Riyo may understand private information without automatically displaying it"); and the owner's
standing UX principle ("zero manual input": suggest + one tap; never forms or setup).

Gate (Freeze): *2A passed; 2B-lite criteria; OD-F6 decided.* 2A's last item (the normal-use soak) runs on 2026-10-05.
2B-lite code starts only after the owner accepts this plan and 2A is closed (D12).

## 1. Scope

**Build (Freeze §14, Master Plan):**
1. **Log a Moment.** Title, occurred time (user-entered or "recorded now", with the UTC offset stored), optional
   description.
2. **Place labels** and **Activity labels**: user-authored plain tags. Not Zone entities, not inferred.
3. **Optional user-authored context** on a Moment.
4. **Honest empty states.** Nothing recorded means "You haven't recorded anything yet". Never "nothing happened".
5. **Provenance display.** A Moment shows "you recorded" (Freeze exit line).

**Not built (Freeze §14 exclusions, Master Plan "Do NOT build"):** automatic People, persons on a Moment,
relationship inference, automatic Zones, Zone entities, location intelligence, evidence attachment to a Moment, Buddy
database, sender-key mapping, Time Zones, Anchors, automatic social classification.

## 2. What already exists (Phase 1 Lio) and the gap

| 2B-lite item | Exists today | Gap |
|---|---|---|
| Log a Moment | `LioRepository.log(meaning, words, again)`. One tap on a meaning (Pause, Connection, Family…), optional words, "again?". Stored in `lio_memories` with `confirmationSource = MANUAL`, `start = end = now` | No **title**. No **occurred time** other than "now". No **offset** stored |
| Optional description / context | `notes` ("words", up to MAX_WORDS) | Fits; becomes the description (see Q2) |
| Place labels | `placeLabel` exists but is **Phase 1-derived** (from a payment's merchant via Lio's prompt engine) | User-authored Place labels don't exist. They must be separate from the derived field |
| Activity labels | `MomentMeaning` (closed list) and `ExperienceType` (closed list) | User-authored free-text Activity labels don't exist |
| Provenance | `confirmationSource` (MANUAL / prompt yes…) is stored but not shown as "you recorded" | Display only |
| Where user text appears | Lio screens, and Trio's detail sheet (`TrioView` shows title and notes). Never Home or relay | Must match OD-F6 (Q1) |
| 2A link | `LIFE_MOMENT` evidence for manual or confirmed memories, content-free; deletion propagates | No change needed. Titles and labels never enter evidence |
| Erase | `lio_memories` is cleared by Erase Everything | New label storage must be too (exit criterion) |

## 3. Proposed design (engineering; subject to the questions in §5)

- **Moments stay in `lio_memories`** (one migration, v18 → v19). Add nullable `title`, `occurredOffsetMinutes`,
  `timeSource` (`RECORDED_NOW` / `USER_ENTERED`). Existing rows keep working, with no title and their time unchanged.
  This reuses Lio's deletion, 2A `LIFE_MOMENT` propagation and Erase paths, so there's no second Moment store.
- **Labels:** a new `user_labels` table (id, kind PLACE|ACTIVITY, text, createdAt, lastUsedAt) and a join table
  `moment_labels` (memoryId, labelId). Labels are created only inside the Moment sheet, by the user typing. Earlier
  labels are offered back as one-tap chips (the zero-manual-input principle: type once, then tap).
- **Never analysed (OD-F6):** no text is ever read by an engine. A static test asserts that no domain/engine or
  evidence code references `title`, `notes` or label text. The 2A schema allowlist already blocks text in evidence.
- **Display:** only on the surfaces the owner allows (Q1). A Moment card shows "you recorded" plus the time; an edited
  time shows "you set this time".
- **Retention:** user content is kept until the user deletes it (owner answer recorded in §11 of PHASE2A_PLAN). Labels
  too, see Q5. Deleting a Moment removes its label links. A label no Moment uses any more stays in the chip list until
  the user removes it, see Q5.
- **No location:** a Place label is text the user typed. It is never matched to coordinates, the derived `placeLabel`
  or a merchant (D1).

## 4. Exit criteria (Freeze 2B-lite line, plus engineering)

1. A label or Moment is created only by a user action (static and UI tests: no code path writes them from an engine,
   a prompt or a scan).
2. A Moment shows "you recorded".
3. User text is displayed, never analysed (static test plus the 2A evidence allowlist; only the OD-F6 surfaces show it).
4. Erase Everything removes Moments and labels (JVM test plus the emulator device test on real SQLCipher).
5. Migration v18 → v19 keeps every existing memory. 2A `LIFE_MOMENT` evidence is unchanged for existing rows;
   rebuild = incremental.
6. Honest empty states. The occurred time is stored with its offset and shown in local time.
7. The full gate passes. Then device validation on the OnePlus (install on pass under D12's 2B scope only if the owner
   extends "auto install ok" to 2B; otherwise "install" as usual).

## 5. Questions for the owner (product decisions; nothing is assumed)

**Q1, OD-F6: where may your typed text appear?** Freeze recommendation: *Lio, the Mirror and Tio views only; never
Home, relay or any glance surface.* Today it also appears in **Trio's** detail sheet (Phase 1). The owner earlier
decided "Trio stays separate from Tio". Does Trio's detail sheet count as an allowed surface (keep), or should 2B-lite
remove typed text from Trio (Lio only until the Mirror and Tio exist)?

**Q2: title vs your existing "words".** Today a logged moment has a meaning (one tap) and optional words. Proposal:
the meaning stays the one-tap start, the title is optional (with no title, the card shows the meaning, e.g. "Joy"),
and existing words become the **description**. Accept, or should the title be required?

**Q3: occurred time.** "Recorded now" by default. The user may also set an earlier time. How far back: same day only,
last 7 days, or any time? And may the time be edited later?

**Q4: prompt-confirmed memories.** Memories created by tapping "yes" on a Lio prompt are user actions but were
suggested by Riyo. Should they show **"you confirmed"** (my recommendation, truthful provenance) or "you recorded"
like manual ones? And can the user add a title or labels to them? Those inferred from a place signal stay excluded
from 2A evidence (D1 interpretation) either way.

**Q5: labels' lifetime.** Labels are user content, so they're kept until you delete them. Confirm. And should a label
no Moment uses any more stay as a chip until you remove it (proposal), or disappear automatically?

**Q6: zero manual input vs typed context.** 2B-lite is about your own words, which your standing principle normally
avoids. Proposal: one tap always logs a Moment (meaning only); title, time, description and labels are optional extras
in the same sheet, and earlier labels come back as one-tap chips. No setup screens and no required fields. Accept?

## 6. Not in 2B-lite (unchanged)

2C-1 (Mirror) and its open items (OD-F1, OD-F2, OD-F8 UX, OD-F10, OD-F13, P2–P5/P14), 2C-2, Mio, 2D, People.

## 7. Owner decisions (FINAL, 2026-10-04): B1–B7

| # | Decision |
|---|---|
| B1 (Q1, OD-F6) | User-authored Moment text appears only in Lio, the future Life Mirror and Tio views. **Removed from Trio.** Never in Home, relay, Dio, Fio, Mio, analytics or learning |
| B2 (Q2) | The meaning stays the one-tap start. Title optional, never required, never auto-generated. Existing "words" become the description |
| B3 (Q3) | Default "recorded now". The user may set an earlier time up to 7 days in the past and edit it later. No future Moments. `occurred_at` is stored separately from `created_at`, with the UTC offset and `timeSource` (RECORDED_NOW / USER_ENTERED) |
| B4 (Q4) | Direct user-created → "you recorded". Riyo-suggested and user-confirmed → "you confirmed". Confirmed Moments may later get a title, description and labels. The underlying inference is never shown as confirmed fact |
| B5 (Q5) | User-authored Place and Activity labels are kept until the user deletes them. Unused labels stay as reusable chips. Plain tags, not Zones. No automatic creation or matching |
| B6 (Q6) | One tap is always enough to create a Moment. Every other field is optional. No required fields, forms, setup screens or Moment onboarding |
| B7 (rule) | User-authored Moment text is memory, not intelligence input. Never analysed, summarised, classified, sentiment-scored, ranked, learned from or inferred from. Never in Phase 2 evidence |

**Exit criterion 2 replaced:** provenance by creation source: user-created → "you recorded"; Riyo-suggested and
user-confirmed → "you confirmed".

**Gate:** production code and any 2B install wait for the 2A soak to be formally green. Then implementation starts
immediately, without another planning cycle. 2B builds install only on "install" (the "auto install ok" was for 2A).

## 8. Implementation spec (engineering only; ready to start)

**Code review findings (2026-10-04):**
- `LioMemory.title` is currently a *computed* name (`meaning?.label ?: experienceType.label`). It is renamed to
  `name`, and the stored user title becomes `title`, so no call site silently switches to user text.
- Trio (`TrioView.kt` line 168) shows `m.title` plus `m.notes ?: m.placeLabel`. Under B1 and B4 it will show only
  `name` (the meaning or type). No notes, no title, no derived place (Riyo's suggestion must not read as a confirmed fact).
- `LioEngine` reads `valueTags` and `rating` (closed enums, not typed text) for its wording. It never reads `notes`.
  Unchanged; a static test pins that no engine or evidence code reads `title`, `notes` or label text (B7).
- Riyo Centre search covers notifications only, never Lio. Phase 1 retention never deletes `lio_memories` (only
  candidates). Erase uses `clearAllTables()`, so new tables are covered automatically (proved by test).
- 2A: `lio_memories` triggers already queue `LIFE_MOMENT` work on insert, update and delete. Editing the occurred time
  moves its evidence: the record id includes the time, so the old record is removed and one at the new time replaces it (corrected during implementation). Editing text produces an identical fingerprint, so nothing changes.
  Label tables have no triggers, because labels are never evidence (B7).

**Schema (v18 → v19, additive only):**
- `lio_memories`: add `title TEXT NULL`, `occurredOffsetMinutes INTEGER NULL`, `timeSource TEXT NULL`
  (RECORDED_NOW | USER_ENTERED; NULL = time taken from Riyo's suggestion, or an existing row). `start`/`end` remain the
  occurred time; `createdAt` stays the recording time (B3). `notes` is the description (max 280 chars, unchanged). Title
  max 80 chars.
- `user_labels(id PK, kind TEXT PLACE|ACTIVITY, text TEXT, createdAt, lastUsedAt)`, unique on (kind, text) with
  case-insensitive collation. Typing a label's exact text again reuses it; there is no fuzzy matching (B5).
- `moment_labels(memoryId → lio_memories ON DELETE CASCADE, labelId → user_labels ON DELETE CASCADE, PK both)`.

**Repository:** `log(meaning, …)` unchanged as the one-tap path (B6), now also storing RECORDED_NOW and the offset.
New: `setTitle`, `setDescription` (= notes), `setOccurredAt(id, at)` (validated: not future, within the window in §9
A), `addLabel(id, kind, text)`, `removeLabel(id, labelId)`, `labels(kind)` (chips, most recent first),
`deleteLabel(labelId)`.

**UI (Lio only):** the Moment sheet gets optional fields under the existing one-tap meanings: Title, "When" (Now ·
pick a time within the window), Description, Place and Activity label chips with "+ add". Cards show the provenance line
("you recorded" / "you confirmed" · time). Empty state: "You haven't recorded anything yet." No new screens, no
onboarding.

**Tests:** migration 18 → 19 (rows kept, new columns null); one tap creates a Moment with RECORDED_NOW and the offset;
occurred-time bounds (future rejected, earlier than the window rejected); provenance strings by source; labels: create,
reuse exact text, chips list, delete, cascade on Moment delete; Erase leaves 0 rows in `lio_memories`, `user_labels`,
`moment_labels` (JVM, plus the emulator SQLCipher device test); B7 static test (no engine, evidence, Home, relay or
Trio code references `title`/`notes`/label text); Trio shows no user text; 2A `LIFE_MOMENT` unchanged by text edits and
re-versioned by a time edit; rebuild = incremental.

## 9. Remaining owner questions (implementation surfaced these; nothing assumed)

**A. The 7-day window: measured from when?** Recommendation: from when the Moment was **recorded**. A Moment's time
may be set anywhere from 7 days before it was recorded up to the recording time, and later edits keep that same
window. Alternative: from *now* at each edit, which would stop older Moments from being re-timed at all.

**B. Editing the time of a "you confirmed" Moment.** Its time came from Riyo's suggestion. Recommendation: allow it
(same window). It then counts as user-entered, and the card still says "you confirmed".

**C. "Forget all" in Lio and labels.** Today "Forget all" deletes all memories. Recommendation: it also deletes your
labels (a full Lio reset). Alternative: labels survive as chips.

**D. People "Moments" are a different feature.** Phase 1's People dates (birthdays, occasions) also have typed titles
and appear on Home. Recommendation: B1 applies to **Lio Moments only**; People is out of 2B scope and unchanged.
Confirm.

**E. Labels per Moment.** Recommendation: at most **one Place label and one Activity label** per Moment, matching your
wording. Alternative: several of each.

## 10. Owner decisions A–E (FINAL, 2026-10-04): answers to §9

| # | Decision | Implementation consequence |
|---|---|---|
| A | The 7-day window is measured from the Moment's original creation (recorded) time, never from now. Later edits don't extend or reset it, so an old Moment can't be kept editable by re-timing it. `created_at` is stored independently of `occurred_at` | Valid `occurred_at` ∈ [`createdAt` − 7 d, `createdAt`] and ≤ now. `createdAt` is never changed by an edit. Test: repeated edits can't move outside the window |
| B | A "you confirmed" Moment's occurred time may be edited within the same window. Provenance stays "you confirmed" and never turns into "you recorded" | Provenance comes only from `confirmationSource`, never from `timeSource`. A time edit sets `timeSource = USER_ENTERED` and leaves `confirmationSource` alone. Test pins it |
| C | Lio "Forget all" deletes Moments, user-created Place and Activity labels, Moment-label links and all user-authored Moment metadata, and propagates to dependent Phase 2 evidence under the 2A deletion contract | `forgetAll` clears `moment_labels`, `user_labels`, `lio_memories` (and candidates, as today) in one transaction. The 2A delete triggers queue `LIO_MOMENT` work per row, which leaves no evidence rows and turns links UNAVAILABLE. Test covers labels gone, evidence gone, links UNAVAILABLE |
| D | People dates (birthdays, occasions) are a separate Phase 1 feature and stay unchanged. B1's text and provenance rules apply to Lio Moments only. No People redesign in 2B | People code is untouched. The B1 static test covers Lio Moment fields only |
| E | At most one Place label and one Activity label per Moment. Labels are reusable across Moments and stay plain user-authored tags | `moment_labels` gets a unique (memoryId, kind) constraint (kind denormalised from the label). Setting a new label of the same kind replaces the old link. Test covers the limit and reuse |

No further product decisions are open for 2B-lite. Production implementation starts immediately after the scheduled
2A soak is green. 2B builds install only on explicit "install".

## 11. D13 (owner, 2026-10-04 night): write 2B on a branch now

"ok write". The owner lifted "no production code until the soak is green" for **writing only**. 2B-lite is written on
branch `phase2b-lite`. Nothing is merged to `main`, built for the phone or installed until the 2A soak (2026-10-05
08:30) is green. If the soak finds a 2A defect, it is fixed on `main` first and the branch is brought up to date.
Install still needs explicit "install".

## 12. Implementation status (0.39.0, versionCode 70, 2026-10-05)

Written on `phase2b-lite` (D13), merged into `main` after 2A closed (`docs/PHASE2A_EXIT_AUDIT.md`).

- DB v19 (MIGRATION_18_19, additive); `lio_memories.title / occurredOffsetMinutes / timeSource`; `user_labels`,
  `moment_labels` (one per kind).
- One-tap logging unchanged, now stored with RECORDED_NOW and the offset. Lio sheet: optional Title, When (7-day window
  from recording), Description, Place and Activity chips; provenance line ("you recorded" / "you confirmed"; "you set
  this time" after an edit). Riyo's suggested place is shown only as "Riyo suggested it from a payment at …". Honest
  empty state. "Your labels" with Delete in Settings → Lio. Forget all includes labels and links.
- Trio shows only the meaning or kind (B1/B4). Two older tests updated to that rule.
- Tests: `HumanContextTest` (12). Migration; one tap; title; provenance by source; 7-day window never moves; labels one
  per kind, reuse, chips, delete; forget and undo; Forget all with 2A propagation; Erase; text never in evidence; Trio;
  static scan. Device Erase test (real SQLCipher, emulator only) extended to Moments and labels: PASS.
- Gate on `main`: 1065 tests, 0 failures; lint and builds pass.

Next: device validation on the OnePlus after the owner's explicit "install".

## 13. Device validation (OnePlus 13R, 0.39.0, 2026-10-05) and exit

| 2B-lite exit criterion | Device result | Verdict |
|---|---|---|
| Migration v18 → v19 on the real encrypted database, data kept | Installed over 0.38.4 at 07:34; Riyo started normally, listener connected, relay active; 0 crashes | PASS |
| Honest empty state | Lio showed "You haven't recorded anything yet." (0 moments) | PASS |
| One tap is enough (B6); created only by a user action | Owner logged one Moment (meaning "Pause") with one tap, plus a description | PASS |
| Provenance by source (B4) | Sheet: "You recorded · Mon 5 Oct · 7:37 AM" | PASS |
| Title optional, never generated (B2) | No title: the heading shows the meaning "Pause" | PASS |
| Occurred-time window (owner A) | "When" offers Today back to Mon 28 Sep (exactly 7 days before recording), nothing later | PASS |
| Optional fields only (B6) | Title, When, Description, Place, Activity are all optional; no required field | PASS |
| User text only in Lio (B1/B7) | Trio: "1 key moments you kept", with no user text anywhere on Trio. Text in evidence: excluded by the schema allowlist and `HumanContextTest` | PASS |
| 2A propagation | Diagnostics: LIFE_MOMENT 0 → 1; PLACE_STAY 0; queue 4, all 0 attempts, no error | PASS |
| Forget all / Erase remove Moments and labels | Emulator only (real SQLCipher, `EvidenceEraseDeviceTest`) plus JVM; not run on the owner's phone (real data) | PASS (emulator) |
| Phase 1 unchanged | No crashes; tidy, relay and catch-up normal after the install | PASS |

**Verdict: Phase 2B-lite PASSES its exit criteria (2026-10-05).** Next sub-phase (2C-1) needs the owner's go and its
open decisions (OD-F1, OD-F2, OD-F8 UX, OD-F10, OD-F13, P2–P5/P14).
