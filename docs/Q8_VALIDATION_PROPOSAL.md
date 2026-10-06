# Q8: 2C-1 Life Mirror validation design (PROPOSAL for owner decision)

Status: **DECIDED by the owner 2026-10-06** (see "Owner decisions" at the end); originally a PROPOSAL. Nothing here is decided. Every number is a recommendation (OD-F13 / Q8 is an owner decision;
PHASE2C1_PLAN §8 M8). Frozen frame: Freeze v1.0 §25. The test asks: can Riyo show a person something about their week
that is TRUE and MEANINGFUL without telling them what to think? **Not measures:** open rate, time spent, engagement,
notification frequency, number of statements, session length. An empty or "Nothing stood out" Mirror is not a failure in
itself.

## 1. Tester population

| Item | Proposal | Why |
|---|---|---|
| Number | **8 testers**, each judged on **2 Mirrors** (16 Mirror sessions) | Moderated qualitative sessions surface most recognition and wording problems with 5–8 people per profile. Two weeks each separates a lucky week from a working Mirror. This is not a statistical sample, and the report must not present it as one |
| Profile | Adults who use their own Android phone daily; at least 3 heavy notification users (> 100 a day), at least 2 light users (< 30 a day); at least 2 who record Moments | C1–C3 need ≥ 15 notifications a day; light users test "Nothing stood out" and coverage honesty |
| Devices | At least 3 manufacturers, including at least 1 with aggressive battery management (OnePlus/ColorOS, Xiaomi, Vivo/Oppo) and 1 near-stock (Pixel or Motorola); Android 13+ | Coverage gaps from OEM battery management directly affect the 80% coverage rule (see the reliability baseline) |
| Exclusions | The owner's own week counts as a pilot, not a participant. **The friend's phone is not used** unless that person consents through this process | Independence; existing rule |

## 2. Consent

- **Testers agree to:** installing Riyo; Riyo reading notifications and usage on their phone as the app already does
  (on device only; Riyo has no internet permission); two moderated sessions in which they look at their own Mirror and
  answer questions; the moderator writing down their answers.
- **Collected (by the moderator, on paper or in a form the tester sees):** per statement, whether the tester recognised
  it, whether it was true by their own check, whether they felt judged, and whether they read a cause or emotion into
  it. The Mirror's coverage line and statement count. Counts only from Diagnostics, read together with the tester.
- **Not collected:** notification text, sender names, amounts, Moment text, notes, labels, screenshots of personal
  content, raw databases. No data leaves the phone through Riyo.
- **Recorded:** a short written consent (date, name, signature or typed confirmation) kept by the owner, separate from
  any results. Results are keyed by tester number only.
- **Withdrawal:** at any time, without reason. The tester's results are deleted, and they may use Erase Everything or
  uninstall.

## 3. Pass / fail criteria (recommended thresholds)

| Measure (Freeze §25) | How it is judged | Recommended pass threshold |
|---|---|---|
| **Truthfulness** | Each displayed statement is checked against an independent count (Diagnostics evidence plus the tester's own recollection or phone history). The coverage line is checked against the Diagnostics timeline | **100%** of statements true and traceable. **Zero** false statements tolerated; one false statement fails the round until fixed and retested |
| **Coverage line accuracy** | "Limited visibility" shown if and only if a day was below 80% | **100%** |
| **Non-generic recognition** | The tester points to a specific statement that describes *their* week, and says whether they noticed something they hadn't before | **≥ 6 of 8** testers recognise at least one specific statement in at least one of their two Mirrors |
| **No judgment** | Asked openly: did the Mirror tell you how to feel about your week? | **≤ 1 of 8** testers report feeling judged, and no single statement is reported as judgmental by 2 or more testers |
| **No unsupported attribution** | Asked: why do you think that happened? Does the Mirror say why? Count cases where the tester believes Riyo claimed a cause or emotion | **0** cases attributable to Mirror wording (a tester's own reflection that they know is their own is fine) |
| **Swapped-data control** (§4) | Recognition on the control Mirror compared with the real one | Real recognition must exceed control recognition by **≥ 4 testers of 8** |

**Minimum observation period:** a Mirror counts only for a week that is complete and settled (Monday 06:00), whose
statements were generated on the tester's own device, and where at least 4 days were usable in the domain of each shown
statement (O1). A week with no usable domain is reported but not judged for recognition.

**Coverage requirement:** the 80% coverage rule is not relaxed for the test. A tester whose device never reaches it is
reported as a coverage finding (an input to phone reliability), not counted as a Mirror pass or fail.

**Error handling:** a "Not true" press by a tester triggers a check of that statement. A confirmed false statement is a
truthfulness failure. A true statement the tester disagrees with is recorded as a disagreement, not an error.

**Missed statements:** an independent recomputation from the Diagnostics counts with the same rules (M5, N1–N3) must
select the same statements. A qualifying contrast that the engine failed to show is a defect.

## 4. Swapped-data control

- **How it is produced:** a control Mirror is rendered for the tester from **another tester's** published counts for
  the same calendar week. Those are content-free numbers only: per-hour notification and check counts and coverage.
  Day names and times stay aligned. If tester counts can't be exchanged under consent, a **synthetic week** with
  realistic but invented counts is used instead.
- **Isolation:** the control is shown on the moderator's device or a **debug-only screen that reads a sealed test file and
  writes nothing**. It is never stored in the tester's database, never shown in their real Mirror, and never counted in
  their results. *Engineering need (to be approved separately): a debug-only control renderer; not built yet.*
- **Labelling:** the moderator presents "Mirror A" and "Mirror B" in random order without saying which is real; the
  answer key is held by the moderator only.
- **Expected result:** clearly stronger recognition of the real Mirror (§3 threshold).
- **Failure:** equal or stronger recognition of the control, which means the statements are generic. The round fails;
  templates or thresholds are reviewed by the owner, never tuned silently.

## 5. Reporting (per tester, per week, then totals)

Raw counts of statements shown; per statement: template, true/false, traceable yes/no, recognised yes/no, judged yes/no,
attribution yes/no. Coverage per domain per day (from Diagnostics). "Nothing stood out" weeks. Correct statements,
incorrect statements, missed statements (from recomputation), duplicate statements (must be 0), and generation latency
(first open time minus Monday 06:00, informational only). "Not true" presses and outcomes. Control comparison. Nothing
that identifies people, apps' message text, amounts or Moment text.

## 6. Acceptance gate: 2C-1 is PASS only when all of these are true

1. The Freeze §26 2C-1 technical criteria pass (internal tests, done in 0.40.0, re-run on the build under test).
2. At least **8 testers × 2 complete weeks** were run under recorded consent.
3. Truthfulness and coverage-line accuracy are **100%**, with zero false statements in the final round.
4. Recognition, judgment, attribution and control thresholds (§3) are met.
5. Duplicate statements: 0. Missed statements: 0 in the final round.
6. No criterion was changed after results were seen. Any change needs an owner decision recorded **before** the next
   round.

Until all six are true, 2C-1 stays **VALIDATION READY / NOT VALIDATED**, and 2C-2, Mio and 2D stay validation-blocked.

## Owner decisions needed

Q8-a tester count and profile · Q8-b thresholds in §3 · Q8-c consent text and record · Q8-d control source (swapped
counts vs synthetic) and approval to build the debug-only control renderer · Q8-e who moderates.

## Owner decisions (2026-10-06)

| # | Decision |
|---|---|
| Q8-a | **8 testers × 2 complete weeks**, profile as §1. The owner's own week (first Mirror Mon 12 Oct) is the **pilot**, not counted |
| Q8-b | **Thresholds accepted as in §3**, fixed now, before any result is seen |
| Q8-c | **Consent accepted as in §2**. Form and moderator kit: `Q8_MODERATOR_KIT.md` |
| Q8-d | **Synthetic control week** (no tester data exchanged). The debug-only control renderer (reads a sealed test file, writes nothing) still needs its own build approval |
| Q8-e | **The owner moderates**, using `Q8_MODERATOR_KIT.md` |

Consequence: 2C-1 cannot be declared PASS before 8 testers × 2 weeks have run; it stays VALIDATION READY until then.
