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
