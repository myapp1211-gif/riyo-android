# RIO Rituals contract (architecture name: Anchors)

**Status:** **APPROVED by the owner on 2026-10-07**, with decisions AN-1 to AN-4 (see the end of this document).
**Not implemented:** Gate 5 is built only on the owner's explicit instruction.

- **Naming (AN-1):** the user sees **"Rituals"** everywhere. "Anchor" is the architecture and code name only.
- **The governing rule:** Rituals are passive relationship context, not tasks. Riyo implements no completion, adherence,
  compliance or performance tracking of any kind.

- **Authority:**
  - RIO Domain Contract v2.0 (master contract v2.0 #36–46), especially A10 (Anchors defined, a future gate) and A13 (each
    future capability needs its own contract with consent scope, sensitivity, retention, deletion, provenance, evidence
    ownership and a privacy review);
  - the locked v1.8 extension rules it carries forward: Extended gate 8 "Anchors/Rituals", U14 ("define at their own
    gate"), and the prompts rule "Anchor next occurrence" (prompts stay out of scope here).
- **Builds on:** Gate 4 (0.46.0, DB v25). Implemented as Gate 5 (DB v26) only when the owner says so.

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
- **Next occurrence:** computed when shown, never stored, and always shown as a **day or date, never a countdown**:
  "Sunday", "12 May", "Some time this month". Never "in 3 days" or "2 days left". For NONE it shows nothing.
- **If the referenced Lio date is deleted:** the reference is cleared and the Anchor stays, without a date ("now and
  then"). Nothing is copied.

## 5. Surfaces

- **Person Detail (Rio tab):**
  - a "Rituals" section listing the person's Rituals and when each next comes round (a day or date);
  - add, edit, change rhythm, archive and delete;
  - share with other people (an Anchor is always about at least one person).
- **Call / Message** may appear on an Anchor and opens the phone picker (ruling C3; nothing stored).
- **Rio tab "Coming up" (AN-2, approved with modification).** It is optional. Its only purpose:
  *"Something you chose to remember is coming up."*
  - It lists only Rituals whose next occurrence falls within the **next 7 days**, literally ("Sunday call with Mom ·
    Sunday").
  - It is **not an always-visible agenda**. When nothing is relevant the section is **absent**: no header, no empty
    state, no "nothing this week".
  - You can **turn it off** (a setting; default on, because it only shows what you wrote). When off, it never appears.
  - Never present: a badge, a notification, a reminder, a countdown, a missed or overdue state, completion tracking, a
    streak, "it's been X weeks", any count, Tio input, evidence, or any inferred relationship quality.
  - Rituals that are archived, about only hidden people, or about sealed (deleted) people are never listed.
  - Rhythm NONE ("now and then") never appears here: it has no occurrence.
- **Nowhere else.** No Home card, no notification, no lock-screen content, no widget, no Relay, no Tio, no Mirror.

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

## Owner decisions (2026-10-07)

| # | Decision |
|---|---|
| AN-1 | **Approved:** the user-facing name is **"Rituals"** ("Anchor" is the architecture and code name only) |
| AN-2 | **Approved with modification:** an optional Rio-tab "Coming up" section with Rituals in the next 7 days. It is absent when nothing is relevant, can be turned off, and is not an always-visible agenda. It has no badge, notification, reminder, countdown, missed or overdue state, completion tracking, streak, "it's been X weeks", Tio input, evidence or inferred relationship quality (§5) |
| AN-3 | **Approved:** weekly, monthly, yearly and "now and then" only. No "every N weeks" in v1 |
| AN-4 | **Approved:** at most 140 characters of Ritual text |
| — | **Additional rule:** Rituals are passive relationship context, not tasks. No completion, adherence, compliance or performance tracking is ever implemented |

## Gate 5 additions to the tests (from the decisions)

- "Coming up" is absent when there is nothing in the next 7 days, and absent when turned off.
- It lists only Rituals within 7 days, excluding NONE, archived, hidden-only and sealed ones.
- No countdown wording ("in N days", "days left"), no count and no badge, checked by a static wording test.
- The setting is stored and defaults to on; turning it off removes the section at once.
- No Rituals code in Tio, evidence, notifications, Home, the widget or Relay.
