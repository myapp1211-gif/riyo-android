# Invariant 8 — exhaustive audit (2026-10-04, build 0.36.0)

**Invariant 8 (Contract v4):** "Riyo never converts uncertainty into certainty. Every claim carries provenance
(OBSERVED, INFERRED, CONFIRMED) and confidence, and unknown is shown honestly."

**Method.**
1. Static scan of every user-facing string in `ui/`, `domain/` and `service/` with claim language (usually, often,
   typically, likely, looks like, pattern, forecast, tomorrow, always, never, most…): 107 lines in 40 files.
2. Each line traced to where it is shown.
3. Every surface added since the partial audit in `PHASE1_FINAL_ENGINEERING_REVIEW.md` §19 (0.32.x) checked by hand:
   the phone-paused notice, hidden text, Coming up dates, the bill merge, the setup gate and storage screens.
4. Privacy promises ("never shared", "always stays on your phone") describe Riyo's own behaviour, not the user; they
   are out of scope (about 70 of the 107).

**No code was changed by this audit.** Each fix below is a wording or UI change for product approval.

## Findings

| # | Severity | Surface | What it says today | Provenance shown | Confidence shown | Problem | Proposed fix (for approval) |
|---|---|---|---|---|---|---|---|
| 1 | **High** | Notification detail (and Home/Centre levels) for text Android hid (PD-2) | Priority level such as "Low", computed from the placeholder "Sensitive notification content hidden" | none | none | A confident rating from no evidence: the words were withheld | Show "Not rated: Android hid its text" instead of a level for these items; keep them protected (already) |
| 2 | **High** | Notification detail → Details → "How Riyo decided" (`DecisionTrace`) | "You usually act on these (raised)", "You often mark these not important (lowered)" | only the "Learning" layer column | none | The same learned claim that was fixed in "Why" (0.32.3) is unlabelled on this path | Same wording as the approved "Why" fix: "… (inferred)" plus the counts ("from 3 useful, 1 pinned, 0 not important") |
| 3 | Medium | Srio: tomorrow's attention forecast | Headline "Tomorrow looks like a usual weekday.", "~3 interruptions" per part of day | source stated elsewhere ("from your own last N similar days") | **none** | An estimate shown without how sure it is | Add a confidence word from N similar days ("rough estimate · 4 similar days"; "steadier · 10+ days") |
| 4 | Medium | Home: habit observation ("Riyo noticed") | "On Fridays, you often open Swiggy, usually around 8 PM" | "RIYO NOTICED" label | **none** | Pattern without strength | Add "seen on 3 of your last 4 Fridays" (the habit's own evidence) |
| 5 | Medium | Learned screen: habits and people | Habit and person lines with day counts | "Inferred" | evidence days, **no level** | Confidence implied, not stated | Add a level word from the existing evidence (low / medium / steady) |
| 6 | Medium | Home / Coming up: one bill across apps (PD-4) | "Card payment · Wed — Also in PhonePe, Paytm" | none for the merge | none | A merge Riyo inferred is shown as a fact | "Also in PhonePe, Paytm · matched by card ending" (or "· same issuer and date"), from the match reason |
| 7 | Medium | Home / Coming up: due dates | "Card payment · Wed" | none | none | The date is read from the alert's text and can be misread | In the item's detail: "Due date read from the alert"; no change on Home (Home stays name-level) |
| 8 | Medium (product-approved wording) | Phone-paused notice (PD-1) | "Your phone paused Riyo between … and …. Riyo caught up when it resumed." | none | stated as certain | "Caught up" rests on Android delivering queued callbacks, proven on one device (4/4), not verified per gap | Keep (approved), or soften to "Riyo caught up with what Android kept for it"; flagged so the tension with Invariant 8 is a recorded product choice |
| 9 | Low | "Why", Details, noise labels | "It keeps repeating and you never act on it", "Repeated updates you never act on" | implicit OBSERVED | n/a | "Never" over-states a finite window | "… and you haven't acted on it in the last 2 weeks" |
| 10 | Low | Lio prompt ("Was this a coffee break?") | Question plus "+/− reasons" | phrased as a question | strength not shown | Minor: the question form already signals uncertainty | Optional: "Riyo isn't sure" when the score is weak |
| 11 | Low | Home horizon | "5 people are waiting on you" | implicit | n/a | "Waiting" is inferred from unanswered chats | Optional: none; the detail lists who and how long (observed) |
| 12 | Info | Category reason | "Sender looks like a bank" | hedged wording | stored confidence not shown | Already hedged; the detail adds "It can be wrong" | None needed |

**Passing (spot-checked):**
- "Why" learned lines ("(inferred)" + counts, 0.32.3);
- Centre suggestions and "Same bill?" (counts and evidence lines);
- Trio (provenance enum + confidence);
- Worth It (Inferred · days);
- Srio patterns and insights (Inferred + confidence);
- People, Spio and History counts (observed);
- storage screens (SD-7: intact vs deleted vs unknown);
- setup gate ("Checking Riyo's connection" instead of an all-clear);
- the digest offer (measured days vs defaults);
- the widget (visibility-gated since 0.32.3).

## Verdict

Invariant 8 is **not fully met**: 2 high, 6 medium and 3 low findings. #1 and #2 are the ones that state certainty
from no or unlabelled evidence. #8 is a product-approved wording that should be explicitly accepted as an exception or
softened.

**Update (0.37.0):** all findings that had a proposed change are fixed (table below); #8 was softened. No device
observation of the new wording yet.

## Fixes applied (approved "fix all", 2026-10-04; build 0.37.0)

| # | Fix | Where | Test |
|---|---|---|---|
| 1 | Hidden-text items show "Not rated: Android hid its text" instead of a level | `ClaimWords.levelLabel`; detail chip, thread screen | `Invariant8FixesTest.hiddenText_isNotRated` |
| 2 | "… (inferred, raised/lowered)" in How Riyo decided, with the counts shown under the step | `DecisionTrace`, detail screen | `decisionTrace_learnedSteps_areLabelledInferred` |
| 3 | Forecast source line starts with a strength word ("Rough estimate · from your own last 4 similar days …") | `SrioLive`, `ClaimWords.strength` | `strengthWords_followTheEvidence` |
| 4 | Home routine: second line "Seen on 3 Fridays in the last 28 days measured"; today's observation ends "(seen on …)" | `HomeFlow.routines`, `HomeGlimpses.observation` | `homeRoutine_carriesItsEvidence`, `HomeGlimpsesTest` |
| 5 | Learned habits and people: "Inferred · <strength> · <evidence>" | `LearnedViewModel` | (wording via `ClaimWords.strength`) |
| 6 | "Also in PhonePe, Paytm · matched by card ending" / "· same issuer and date" / "· you said it's the same bill" | `Obligations.Index.matchedBy`, `HomeFlow` | `mergedBill_saysWhyItWasMerged` |
| 7 | "What Riyo understood" always states its source; for dated items "…, the due date included. It can be wrong." (it was hidden for bills behind the payment note) | detail screen | (UI wording) |
| 8 | PD-1 softened: "Riyo caught up with what Android kept for it." | `Visibility.noticeText/recovered` | `phonePausedNotice_claimsOnlyWhatAndroidKept`, `VisibilityTest` |
| 9 | "you haven't acted on it in the last 2 weeks" (the real 14-day window) instead of "never" | `PriorityEngine`, `Explainer`, `NoiseFingerprint`, `DecisionTrace` | `repeatedNoise_saysTheWindow_notNever` |
| 10 | Lio "Why" sheet: "Inferred · fairly confident" / "Inferred · Riyo isn't sure, so it asks without guessing" (a weak candidate already asks openly) | `LioScreen.WhySheet` | (UI wording) |
| 11, 12 | No change proposed (observed counts; already hedged) | — | — |
