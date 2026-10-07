# RIO Anchors / Rituals contract: DRAFT for owner sign-off

**Status:** proposed, not in force. Date 2026-10-07.

- **Authority:**
  - RIO Domain Contract v2.0 (master contract v2.0 #36–46), especially A10 (Anchors defined, a future gate) and A13 (each
    future capability needs its own contract with consent scope, sensitivity, retention, deletion, provenance, evidence
    ownership and a privacy review);
  - the locked v1.8 extension rules it carries forward: Extended gate 8 "Anchors/Rituals", U14 ("define at their own
    gate"), and the prompts rule "Anchor next occurrence" (prompts stay out of scope here).
- **Builds on:** Gate 4 (0.46.0, DB v25). If approved, this becomes Gate 5 (DB v26).

---

## 1. Purpose

An Anchor is a recurring part of a relationship that you want to keep in view, in your own words.

**Examples:**
- "Sunday call with Mom";
- "Monthly dinner with the cousins";
- "Our anniversary trip";
- "Weekly walk with Ravi";
- "Diwali at Nani's".

It answers "what do we do together, and when does it come round?". It never answers "how well are we keeping it up?".

> Anchors keep what matters in view. They never keep score.

## 2. What an Anchor is, and is not

| An Anchor IS | An Anchor is NOT |
|---|---|
| Your words, about one or more people | A task, habit, goal, appointment or reminder |
| An optional rhythm you choose (weekly, monthly, yearly, or "now and then") | Something you "complete", "keep", "miss" or "break" |
| Shown literally, with when it next comes round | A streak, a count, adherence, "overdue", or "it's been N weeks" |
| Owned by RIO (relationship context) | Evidence, a Tio input, or a notification |

## 3. Ownership (RIO Domain Contract A3 / A14)

| Data | Owner | Notes |
|---|---|---|
| Anchor (text, rhythm, people, archived) | **RIO** | User-authored only |
| A remembered date an Anchor points at (e.g. an anniversary) | **Lio** | The Anchor stores a **reference** to the Lio date, never a copy |
| The people | **Core** | Referenced by Person uid |

## 4. Data model (logical; built only after sign-off)

`relationship_anchors`:

| Field | Meaning |
|---|---|
| `id` | Local auto-numbered ID |
| `uid` | M1 identity: random UUID v4, immutable |
| `text` | Your words (≤ 140 characters) |
| `rhythm` | NONE ("now and then") / WEEKLY / MONTHLY / YEARLY |
| `weekday` | 1–7, for WEEKLY; optional |
| `dayOfMonth` | 1–31, for MONTHLY; optional ("some time each month" when absent) |
| `month`, `day` | For YEARLY, unless `lifeMomentUid` is set |
| `lifeMomentUid` | Optional reference to a Lio remembered date (YEARLY only) |
| `archived` | 0/1 |
| `createdAt`, `editedAt` | Timestamps |

`anchor_people`: (`anchorId`, `personUid`), one or more people.

- **Forbidden fields:**
  - last done, kept, missed or completed;
  - count, streak or score;
  - overdue, due or deadline;
  - remind, notify or snooze;
  - time of day;
  - location or duration.
- **Next occurrence:** computed when shown, never stored. "Next: Sunday", "Next: 12 May", "Some time this month". For
  NONE it shows nothing.
- **If the referenced Lio date is deleted:** the reference is cleared and the Anchor stays, without a date ("now and
  then"). Nothing is copied.

## 5. Surfaces

- **Person Detail (Rio tab):**
  - an "Anchors" section listing the person's Anchors and their next occurrence;
  - add, edit, change rhythm, archive and delete;
  - share with other people (an Anchor is always about at least one person).
- **Call / Message** may appear on an Anchor and opens the phone picker (ruling C3; nothing stored).
- **Nowhere else by default.** No Home card, no notification, no lock-screen content, no widget, no Relay, no Tio, no
  Mirror. See open decision AN-2 for an optional calm list on the Rio tab.

## 6. Rules

1. **User-authored only.** Riyo never creates, suggests, infers, changes or archives an Anchor. It never derives one from
   calls, messages, calendar, location or Moments.
2. **No accounting:**
   - no record of whether an occurrence "happened";
   - no "you kept it 4 times";
   - no "last time was 3 weeks ago";
   - no ordering by recency or frequency.

   Lists are ordered by the next occurrence only, then alphabetically.
3. **No pressure.** The wording is neutral and literal: "Sunday call with Mom · Next: Sunday". It never says "Don't
   forget", "You missed", "Keep your streak" or "It's been a while".
4. **No interruption.** Anchors never trigger notifications.
   - A future pull-only prompts contract may use "Anchor next occurrence" for eligibility (locked §14 priority 2), but
     only under that contract, respecting Boundaries (suggestions OFF / PAUSED / UNSET suppress) and budgets.
   - This contract authorises none of that.
5. **Boundaries:**
   - Hidden people: their Anchors are kept, but shown only in their detail (reachable from Settings → Hidden people).
   - Sealed (deleted) people: unreadable everywhere.

## 7. Provenance, evidence, Tio

- **Provenance:** USER. Never DERIVED or OBSERVED.
- **Evidence:** none. No Anchor, rhythm, date reference, person or occurrence enters the Shared Life Event Layer.
- **Tio / Life Mirror:** receive nothing. #43 stands: no person data in Tio.

## 8. Sensitivity, consent, retention, deletion

| Topic | Rule |
|---|---|
| Sensitivity | **T4** (a relationship pattern about third parties); LOCAL_ONLY; not a sync candidate before a sync contract |
| Consent | None needed: user-authored, nothing collected. No COLLECT scope is used. Any future purpose (sync, backup, AI) needs its own purpose consent; analytics never |
| Retention | Until you delete it, delete the person, or Erase Everything. Archived Anchors are kept until deleted |
| Remove relationship context | Deletes Anchors about only that person; shared Anchors lose them |
| Person deletion (Core purge) | Order becomes: Moment links → gestures (none) → Intentions → **Anchors** → relationship context → remembered dates → person → verify zero references |
| "Forget all People" / Erase Everything | Anchors and their links are cleared |
| Future cloud | A content-free deletion record keyed by the Anchor `uid` (M1 §5); not built |

## 9. Privacy review (checklist for the gate)

- No new permission; no network; no notification channel.
- Nothing about Anchors in logs, diagnostics or the pilot report (not even counts).
- The DataInventory lists `relationship_anchors` and `anchor_people` (owner RIO, T4, LOCAL_ONLY).
- Static tests:
  - no Anchor code in evidence, Tio, Mirror, Home, Relay, widget or notifications;
  - no forbidden fields;
  - no writer except user actions.
- Wording tests: no "missed", "streak", "overdue", "don't forget", "it's been" or "keep it up".

## 10. Tests required at the gate

- Migration v25→v26 is additive, and the tables start empty.
- Next-occurrence calculation for each rhythm: weekday, day of month (31 → last day), yearly, 29 February, and a Lio
  date reference (including the date being deleted).
- Rhythm NONE shows no date.
- Sharing, unsharing (the last person can't be removed), archiving, deleting.
- Purge and Remove relationship context: own Anchors deleted, shared ones lose the person, zero references remain.
- No person or Anchor data in evidence or Tio.
- Hidden and sealed people behave as in §6.5.

---

## Open decisions (for sign-off)

| # | Decision | Proposal |
|---|---|---|
| AN-1 | **Name the user sees:** "Anchors", "Rituals" or "Traditions"? | **Rituals** (warmer; "Anchor" stays the architecture name) |
| AN-2 | Beyond Person Detail, may the **Rio tab** show a calm "Coming up" list (rituals in the next 7 days, literal, no badge, no notification, no count)? | **Yes**, pull-only, below the year ahead; can be turned off |
| AN-3 | **Rhythms:** weekly, monthly (optional day), yearly (date or a Lio date), "now and then". Enough? Any "every N weeks"? | The four listed; no "every N weeks" in v1 |
| AN-4 | **Text length** | 140 characters (same as the locked flower note) |
