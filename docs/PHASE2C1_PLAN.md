# Phase 2C-1: Life Mirror (plan; no code yet)

Status: **PLAN, owner decisions recorded (§8); Q1–Q7 resolved, Q8 deferred** (2026-10-05). No production code. Gate (Freeze §37): 2A passed (closed 2026-10-05) and
2B-lite passed (2026-10-05). Then all 2C-1 technical criteria, and the product test with its control.

Authority, in order: owner decisions D1–D13 and B1–B7 / A–E (PHASE2A_PLAN.md, PHASE2B_LITE_PLAN.md); the owner-ratified
Handoff and Master Plan v1.0 (OD-F and P answers); Freeze v1.0 §15–22, §25–31. The Logical & Sophisticated Plan docx is
not an authority where it conflicts.

## 1. What 2C-1 is

"Your week, as Riyo saw it." One weekly view, generated on first look after the week closes. It reports only what the
evidence shows, says how much Riyo could see, and leaves interpretation to the user. Tio is a deterministic template
renderer, **not a language model** (Freeze §17).

**Structure (Freeze §15, frozen):**
1. Header "Your week, as Riyo saw it" plus the coverage line.
2. **What stood out:** at most 3 statements (P1) from a closed menu (C1–C5), selected by fixed rules; otherwise
   "Nothing stood out this week."
3. **The week's shape:** neutral day-by-day evidence (counts per covered hour), with no good/bad colours.
4. **What you recorded:** your Moments and labels, shown as your own content (B1: allowed in the Mirror).
5. **One chronological timeline:** evidence and Moments on one time axis. No connecting lines, no "during", no causal
   or cross-domain claims.
6. **Your turn:** one optional prompt, "Does this look like your week?" (OD-F9), with an optional note.
7. Every generated statement offers **View evidence · Not true · Why am I seeing this?**

**Never:** push by default, a Home badge, a "Mirror ready" signal, reflection reminders, scores or streaks, multi-week
trends, emotion/cause/productivity words, absence claims, reading your Moment text or notes (Freeze §15, §29; B7).

## 2. Decisions already in force (no question needed)

| Item | Decision | Source |
|---|---|---|
| P1 | At most 3 "What stood out" statements | Handoff |
| P6 | The Mirror day is the full 24-hour local calendar day | Handoff, D8 |
| P7 | Week Monday → Sunday, local time zone | Handoff |
| P8 | Settle window 6 hours after the week ends | Handoff |
| P9 | C4 minimum stretch 30 minutes | Handoff, D8 |
| P11 | "Not true" twice on a template (different weeks) suppresses it until re-enabled | Handoff |
| P12 | 60-minute evidence windows (built in 2A) | Handoff, D8 |
| P13 | C3 windows 00:00–11:59 · 12:00–17:59 · 18:00–23:59; share threshold 60% | Handoff |
| P15 | Tie tolerance 5% | Handoff |
| OD-F1 | Pull-only by default | Handoff |
| OD-F2 | A past Mirror is regenerable and evidence-backed | Handoff |
| OD-F6 / B1 | Your text may appear in the Mirror (displayed, never analysed) | Handoff, B1 |
| OD-F8 | Cross-domain bridges OFF by default | Handoff |
| OD-F9 | Prompt: "Does this look like your week?" | Handoff |
| OD-F11 | Day groups are named explicitly | Handoff |
| OD-F12 | Non-selected observations are not viewable | Handoff |
| OD-F14 | Below coverage: suppress generated statements; keep your Moments | Handoff |
| R2 | Mirror statements are kept until you delete them, but never outlive their evidence | Handoff |
| D5 | Notification evidence follows notification retention; an incomplete Mirror is acceptable with suppression and disclosure | D5 |
| D7 | C4 wording: "observed stretch without a phone check"; never quiet, peaceful, rest, calm. ("Quiet digital time" in the Handoff is superseded by D7.) | D7 |

## 3. What 2A and 2B already provide

| Mirror input | Evidence (built) | Retention it inherits |
|---|---|---|
| C1 / C2 / C3 notifications | `NOTIFICATION_SUMMARY` per app per hour (received / surfaced / kept quiet) + Dio coverage | Your notification retention (1/3/7/30 days; default **7**) |
| C5 phone checks | `ATTENTION_WINDOW` per hour (checks, only when the hour is fully COVERED) + Fio coverage | 14 days |
| C4 stretch without a check | `QUIET_PERIOD` (≥ 30 min, only inside COVERED time) | 14 days |
| What you recorded | `LIFE_MOMENT` (reference only) + Lio's own Moments, titles, labels (user content) | Until you delete |
| Statement → evidence | 2A `DERIVED_FROM` links; a link turns UNAVAILABLE when its evidence goes | follows evidence |
| "Not true" history | Phase 1's **Learned** screen exists; suppressions will show there | until you remove |

**Consequence of D5 you should see concretely (no new decision unless you want one):** with the default 7 days, when the
Mirror becomes available (Monday 06:00), the previous Monday's notification hours before 06:00 have already expired.
Each later day of viewing loses another day. At 1 or 3 days' retention most of the week's notification data is gone.
Notification statements (C1–C3) are then suppressed with "Riyo had limited visibility into part of this week."
Phone-check statements (C4, C5) and your Moments are unaffected (14 days / your content).

## 4. Proposed design (engineering; changes nothing Riyo claims, collects or keeps)

- **Pure engine** `domain/mirror/`: `MirrorWeek` (Mon 00:00 → Sun 24:00 local, stored offsets), a **template registry**
  (Freeze §18 record: id, version, level, domain, inputs, definition, parameters, wording id, provenance, confidence
  cap, coverage requirement, suppression, why-text id, lexicon status), and `MirrorEngine`:
  evidence + coverage + parameters → eligible candidates → thresholds → rank by effect size (tie → earlier date) → cap
  3, one per measure → statements. Same inputs give the same output, always.
- **Storage (DB v20):** `mirror_weeks` (week, first generated, rule and parameter versions), `mirror_statements`
  (id = hash of template, version, week, evidence ids; numbers only; state), `mirror_not_true` and
  `mirror_template_off` (P11; reversible from Learned), `mirror_notes` (your optional note; user content).
- **Lazy generation** on first open after Sunday 24:00 + 6 h. No background job (Freeze §15). Each statement is linked
  to its evidence through 2A links. When evidence expires or is deleted or revoked, the statement becomes unavailable
  and leaves the view (R2).
- **UI:** a Mirror screen (sections 1–7), the evidence view, the "Why" sheet, "Not true", and Learned entries with
  re-enable. Your note field is under "Your turn".
- **Guards (tests):**
  - a lexicon lint over every template string;
  - a static check that no code reads notes or Moment text;
  - determinism, rebuild = incremental, and replay making no duplicate statements;
  - coverage gating, with no absence wording;
  - Erase removes everything new.

## 5. Exit criteria

Technical (Freeze §26, all):
- 100% of statements map to stored evidence and pass the allowlist.
- The lexicon lint is clean.
- Statements below coverage are suppressed.
- No statement crosses a disabled bridge.
- "Not true" persists across restart and replay.
- Unobserved time is never quiet, and no template can express absence.
- Expired, deleted or revoked evidence never supports a statement.
- Selection is deterministic, symmetric and not personalised.
- "Nothing stood out" renders when nothing passes.
- Notes are never read (static check).
- Replay makes no duplicate statements.
- There is no Home indicator.
- Erase removes Mirror data, notes and suppressions.

Product (Freeze §25): truthfulness, non-generic recognition, no judgment, no unsupported attribution, plus the swapped-data
control. Open-rate and engagement are explicitly not measures.

## 6. Questions for the owner (answered 2026-10-05; see §8 for the decisions)

**Q1. Where the Mirror lives, and any reminder (OD-F1 remainder; V1 O1).** Pull-only is decided. Where do you open it?
Recommendation: a quiet **"Your week"** entry in Riyo Centre and at the top of Lio. No new tab, no badge. Reminder:
recommendation **none in 2C-1**; the Freeze leaves an optional user-scheduled reminder (default off) to you, and it
must not conflict with "no reflection reminders".

**Q2. Past Mirrors (OD-F2 remainder).** "Regenerable and evidence-backed" is decided. Two details:
(a) **Rule version:** keep each week on the rules it was first generated with (recommended), or always regenerate
with today's rules?
(b) **After evidence expires** (notifications ≤ 7 days by default, phone checks 14 days), its statements leave that
week. Should the past Mirror then say so in a fixed line, for example "Riyo no longer keeps the data behind some of
this week's observations"? Your Moments, labels and note stay.

**Q3. One view showing several domains (OD-F8 remainder).** Bridges are OFF by default. The frozen Mirror shows
notifications, phone checks and your Moments side by side on one timeline, without relating them. Recommendation:
**side-by-side display with no relating statement is not a bridge,** so the Mirror works with bridges off. Each
template stays single-domain. Confirm, or say the Mirror needs a consent step.

**Q4. C2 day groups (OD-F11).** "Named explicitly" is decided. Which groups? Options: (a) Monday–Friday vs
Saturday–Sunday; (b) Monday–Saturday vs Sunday; (c) you choose your own grouping once. Recommendation: (a), stated
in words in every C2 statement.

**Q5. The numbers per template (P2, P3, P4, P5, P14: "template-specific").** Recommended starting values, yours to set:

| Template | Min count per compared unit (P2) | Min absolute diff (P3) | Min relative diff (P4) | Coverage (P5) | Other |
|---|---|---|---|---|---|
| C1 notifications, highest/lowest day | ≥ 15 notifications on each day | ≥ 1 per covered hour | ≥ 1.5× | each day ≥ 80% of its hours COVERED | — |
| C2 day group vs day group | ≥ 15 per group | ≥ 1 per covered hour | ≥ 1.5× | as C1 | P14: ≥ 20 covered hours per group |
| C3 share in a clock window | ≥ 15 that day | — | share ≥ 60% (P13) and above the window's length share | that day and window COVERED ≥ 80% | — |
| C4 longest stretch without a check | — | — | — | whole stretch COVERED (by construction) | P9: ≥ 30 min |
| C5 checks, highest/lowest day | ≥ 10 checks on each day | ≥ 1 per covered hour | ≥ 1.5× | each day ≥ 80% Fio COVERED | — |
| Global floor (P5) | — | — | — | the week needs ≥ 4 usable days for any statement | — |

**Q6. Wording (OD-F10).** Draft for your approval (numbers fill in; nothing else varies):
- C1: "Riyo saw the most notifications per hour on {Day} ({x} an hour) and the fewest on {Day} ({y} an hour)."
- C2: "Riyo saw {x} notifications an hour Monday–Friday and {y} an hour Saturday–Sunday."
- C3: "On {Day}, {p}% of the notifications Riyo saw came between {12:00 and 17:59}."
- C4: "Your longest observed stretch without a phone check was {Day}, {start}–{end} ({duration})."
- C5: "Phone checks per hour were highest on {Day} ({x}) and lowest on {Day} ({y})."
- Frozen already: "Nothing stood out this week." · "Riyo had limited visibility into part of this week." · "Based on
  your digital activity, notifications and the moments you recorded."
- Why (fixed end sentence): "Riyo chose this by a fixed rule. It doesn't know whether this matters to you."
- Lexicon additions to confirm: the stems interrupt-, busy/busiest, product-, distract-, calm-, peace-, rest-, and
  superlatives such as "quietest". **Note:** C1 and C5 must state both extremes (Freeze §18), so the draft uses the
  neutral count words "most / fewest / highest / lowest". Recommendation: ban judgment-laden superlatives (quietest,
  busiest, best, worst) and allow those four neutral ones. Confirm.

**Q7. C4 and the night (P6 = 24 hours).** With the whole day counted, the longest stretch without a phone check will
almost always be the overnight one, which is true but rarely telling (Freeze §19: no statement "merely because it
is technically true"). Options: (a) keep C4 as is; (b) C4 counts only stretches that start and end between 06:00
and 23:00 (a fixed, visible window like C3's); (c) drop C4 from 2C-1. Recommendation: (b), with the window stated in
the statement.

**Q8. Validation details (OD-F13).** Needed for the product gate, not for building:
- how many participants;
- the pass thresholds;
- how tester data is consented and handled;
- how the swapped-data control is produced.

This can be answered later, before the product test.

## 7. Not in 2C-1

2C-2 (Intentions, Texture, Rhythms with the 3-week baseline, Life Weather), Mio, 2D Protecting, People, multi-week
trends, push, reminders (unless Q1 says otherwise), any language model.

## 8. Owner decisions (FINAL, 2026-10-05): M1–M8

These answer §6. They sit below D1–D13 / B1–B7 / A–E in the authority order above, and above the Freeze where the Freeze
left the item open.

| # | Question | Decision |
|---|---|---|
| M1 | Q1 Where the Mirror lives; reminder | A **"Your week"** entry in Riyo Centre and at the top of Lio. **No reminder** in 2C-1. No new tab, no badge |
| M2a | Q2a Rule version of past Mirrors | Each past Mirror keeps the rule and parameter version it was first generated with |
| M2b | Q2b After evidence expires | Show the fixed line **"Riyo no longer keeps the data behind some of this week's observations."** Moments, labels and notes remain |
| M3 | Q3 Several domains in one view | Side-by-side display of several domains without relating them is **not a bridge**. Bridges stay OFF by default; every template stays single-domain |
| M4 | Q4 C2 day groups | **Monday–Friday vs Saturday–Sunday**, named explicitly in every C2 statement |
| M5 | Q5 Numbers | Approved exactly as §6 Q5: C1 ≥ 15 notifications per day, ≥ 1 per covered hour absolute, ≥ 1.5× relative, each day ≥ 80% of its hours covered. C2 ≥ 15 per group, ≥ 1 per hour, ≥ 1.5×, ≥ 80% coverage, ≥ 20 covered hours per group. C3 ≥ 15 that day, share ≥ 60% and above the window's length share, day and window ≥ 80% covered. C4 ≥ 30 min, fully covered. C5 ≥ 10 checks per day, ≥ 1 per hour, ≥ 1.5×, ≥ 80% Fio coverage. Global: the week needs ≥ 4 usable days |
| M6 | Q6 Wording and lexicon | The C1–C5 wording in §6 Q6 is approved, and so is the fixed "Why" sentence. Neutral **most / fewest / highest / lowest** are allowed. **Banned:** judgment language, including quietest, busiest, best, worst, and the stems calm-, peace-, rest-, distract-, product- (productivity), interrupt-, busy-, plus the Freeze §18 list |
| M7 | Q7 C4 and the night | **Option B.** C4 considers only stretches whose **start and end both fall within 06:00–23:00 local time**, and the statement **must disclose the 06:00–23:00 window** |
| M8 | Q8 Validation details (OD-F13) | **Deferred** to product-test preparation: participant count, pass thresholds, tester consent and data handling, and how the swapped-data control is produced. Not needed before engineering |

**C4 wording after M6 + M7 (derived; the only change is the window disclosure M7 requires):**
"Between 06:00 and 23:00, your longest observed stretch without a phone check was {Day}, {start}–{end} ({duration})."
Flagged to the owner with this commit; engineering uses it unless the owner rewords it.

No 2C-1 product question remains open for engineering. Q8 is required before the 2C-1 product test.

## 9. Owner decisions (FINAL, 2026-10-05): N1–N5 and two details

Found while confirming implementation points. Same authority level as §8 (M1–M8).

| # | Decision |
|---|---|
| N1 | C4 stretches must **start and end within the same local calendar day's 06:00–23:00 window**. A stretch crossing midnight is not eligible |
| N2 | Eligible comparison templates are ranked by their normalized effect ratio: C1, C2 and C5 by their comparison ratio, C3 by share ÷ window-length share. **C4 has no ratio and ranks after the comparison templates.** Ties go to the earlier date |
| N3 | "One statement per measure": **C1 + C2 are one measure** (notifications per hour; at most one selected). C3, C4 and C5 are each a separate measure |
| N4 | Before the first complete week: **"Your first week appears after it ends, on Monday at 06:00."** Past weeks use previous/next navigation back to the earliest week with available data |
| N5 | The one timeline contains your Moments and eligible observed stretches without a phone check (≥ 30 min, same-day 06:00–23:00 rule), in chronological order, with no connecting lines and no causal or relational language. **Notification and phone-check counts appear only in "The week's shape"**, never repeated in the timeline |
| Detail | A **covered hour** is a whole local hour Riyo fully observed (coverage state COVERED over the entire hour) |
| Detail | A day's coverage is measured against **that local calendar day's actual length**, including 23-hour and 25-hour DST days |

## 10. Implementation status (0.40.0, versionCode 71, 2026-10-05)

Commits: d6b28c5 (engine), ff55efb (storage and repository, DB v20), e8db13e (UI). Gate: **1091 tests, 0 failures**;
lint and builds pass. Device Erase test (emulator only, real SQLCipher) passes, including the Mirror tables.
**Not installed. No product test run.**

| Freeze §26 technical exit criterion | Proof |
|---|---|
| 100% of statements map to stored evidence and pass the allowlist | `MirrorRepositoryTest.generation_isLinkedToEvidence_pinned_andIdempotent` |
| Lexicon lint finds nothing | `MirrorEngineTest.lexiconLint_…`; screen text lint in `MirrorRepositoryTest.staticChecks_…` |
| Statements suppressed below coverage | `MirrorEngineTest.c1_thresholds_…`, `…belowTheGlobalFloor_…` |
| No statement crosses a disabled bridge | `MirrorRepositoryTest.everyStatement_staysInsideItsOwnDomain_noBridge` (M3) |
| "Not true" persists across restart and replay; P11 switch-off; re-enable | `MirrorRepositoryTest.notTrue_…` |
| Unobserved time never quiet; missing data never absence; no template expresses absence | `MirrorEngineTest.c4_unobservedTime_…`, `…belowTheGlobalFloor_…` (rates null, never 0), absence lint |
| Expired, deleted or revoked evidence never supports a statement | `MirrorRepositoryTest.expiredEvidence_…` (M2b line), `…revocation_…` |
| Deterministic, symmetric, not personalised; min counts, per-covered-hour, coverage gating | `MirrorEngineTest.selection_…`, `…ties_…`, `MirrorRepositoryTest.deterministic_acrossIndependentDatabases` |
| "Nothing stood out" renders | `MirrorEngineTest.nothingStoodOut_…`; screen |
| Notes and Moment text never read | `MirrorRepositoryTest.staticChecks_…` (engine; note readers limited to Mirror storage and screen) |
| Replay makes no duplicate statements | `MirrorRepositoryTest.generation_…` (re-open, fresh instance) |
| No Home indicator; no push | `MirrorRepositoryTest.staticChecks_…` (Home, relay, widget; no notification or alarm APIs) |
| Erase removes Mirror data, notes, suppressions | `MirrorRepositoryTest.eraseEverything_…`; `EvidenceEraseDeviceTest` (emulator) |
| Rule and parameter version pinned (M2a); DST day lengths; C4 same-day 06:00–23:00 (N1) | `MirrorRepositoryTest.generation_…`; `MirrorEngineTest.dstDays_…`, `…c4_sameDay_…` |
| Migration 19 → 20 | `MirrorRepositoryTest.migration19to20_…` |

**Open for the owner (reported, not decided):**
1. **Interpretation:** the global floor "≥ 4 usable days" is applied per template domain (Dio days for C1–C3, Fio days
   for C4–C5). Provisional until confirmed.
2. **Screen text written during implementation** (neutral, lexicon-clean, not owner-approved): "Previous week", "Next
   week", "notifications: limited visibility", "phone checks: limited visibility", "(x of N hours covered)", "Based on N
   evidence records.", "Optional", "Timeline", Learned "Not shown: you marked it "Not true" in two weeks." and "Show
   again", and the "Why" explanation sentences (Freeze §20 content plus the approved end sentence). Number format: one
   decimal for rates, 24-hour times, "2 h 15 min", whole percentages.

### Installed on the OnePlus 13R (2026-10-05 15:52): first device check

0.40.0 (versionCode 71) was installed over 0.39.0 at the owner's "install". The DB 19 → 20 migration ran on the real
encrypted database (Riyo started normally, listener connected, 0 crashes). "Your week" opens from the top of Lio and
from Riyo Centre, and shows N4 ("Your first week appears after it ends, on Monday at 06:00.") because the first complete
week is 5–11 October (2A began observing on 4 October). Home shows nothing about the Mirror. The two §10 owner items
remain open. The first real Mirror can be checked from Monday 12 October 06:00. Product testing waits for Q8.

## 11. Owner decisions (FINAL, 2026-10-05): O1–O2

| # | Decision |
|---|---|
| O1 | The global floor "≥ 4 usable days" (M5) applies **per template domain**: Dio-usable days for C1–C3, Fio-usable days for C4–C5. The implemented behaviour is confirmed |
| O2 | The screen text written during implementation (§10 item 2) is **approved as implemented**, including the "Why" explanation sentences and the number formats |

No 2C-1 owner item remains open for engineering. Q8 (validation details) is still required before the product test.
