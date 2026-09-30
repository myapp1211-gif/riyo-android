# Phase 3C — Audit and plan (Behaviour change, experiments, coaching)

Audit of Riyo 0.11.0 (commit `2a60a8d`) before any Phase 3C code.

## 1. What already exists (reusable)

| Layer | What | Reuse in 3C |
|---|---|---|
| Measurement (3A) | `usage_days`, `usage_app_days` (180 d), `usage_sessions` (14 d): screen time, sessions, exact unlocks, screen periods | Screen-time baselines, per-app sessions, "time available" |
| Rollups (3B) | `behaviour_days`: estimated checks, switches, runs, late night, linked opens, focus-mode figures, **24-slot hour vectors** | **Every experiment metric is computed from rollups**, per day, per time window |
| Patterns (3B) | `PatternEngine` (7 detectors, evidence, confidence, expiry) | Evidence for suggestions: a suggestion exists only if a pattern does |
| Insights (3B) | `InsightEngine` (templates, OBSERVED vs INFERRED) | Suggestion and result wording follows the same rules |
| Profile (3B) | `BehaviourProfile` (8 dimensions) | Grows by 2: experiment response, preferred experiment types |
| Srio UI | Today / Patterns / Profile / History, "See why" sheet | Becomes **Today / Patterns / Experiments / Progress** (Profile and History move into Progress) |
| Privacy | `PrivacyPresentationPolicy`, thread-first, counts-only behaviour | Experiments store numbers, windows and package names only |
| Threads | `ThreadResolver`, bursts | Unchanged |
| Modes | 5 attention modes; mode history since 0.11.0 (DataStore) | Focus-window metrics; Riyo's modes don't silence the phone |
| Listener | Riyo can `cancelNotification` (the `autoClearNoise` opt-in) and **records taps**: `onNotificationRemoved(REASON_CLICK)` → `shadeReaction = OPENED` with its time | The hold intervention (below); **exact** "opened from a notification" counts |

**Correction to the 3B plan.** It said taps aren't recorded, but they are, as `shadeReaction` and
`shadeReactionAt` on each notification. 3C adds `tapped` (notifications opened from the shade that
day) to rollups. It's an exact figure, next to the timing-based "linked" one.

## 2. What needs to change

1. **Goals:** a measurable metric + direction + target, with a baseline taken from your own days.
2. **Experiments:**
   - a hypothesis, an intervention, a metric, a baseline, a target and a duration;
   - an explicit approval, then a result, feedback and optional reflection;
   - lifecycle: PROPOSED → ACTIVE → COMPLETED / STOPPED / EXPIRED.
3. **Suggestions:** only from active 3B patterns (MEDIUM+). Learning from explicit feedback is
   bounded, visible and resettable.
4. **Progress:** trends against your own earlier weeks, plus results; no points or streaks.
5. **Preferences:**
   - may Riyo suggest experiments;
   - may Riyo hold notifications after approval (default **off**);
   - default duration;
   - preferred quiet and focus periods;
   - behaviour on Home (default **off**).

## 3. Metrics experiments and goals can use (all from rollups / app days)

| Metric | Definition | Direction |
|---|---|---|
| Estimated checks in a window | Σ `hourChecks[h]` for h in window | lower |
| Screen minutes in a window | Σ `hourScreenMin[h]` | lower |
| Late-night minutes | `lateNightMs` (11 PM–5 AM) | lower |
| App switches in a window | Σ `hourSwitches[h]` | lower |
| Notification-linked opens in a window | Σ `hourLinked[h]` (needs analysis on) | lower |
| Sessions of one app | `usage_app_days.sessions` | lower |
| Longest uninterrupted stretch | `longestMs` (minutes) | higher |
| Screen time (whole day) | `usage_days.screenTimeMs` (minutes) | lower |

Rules:
- A day counts only when it's **complete** (measured midnight to midnight). A day whose metric
  wasn't measured (e.g. linked opens with analysis off) is **skipped, never zero**.
- A **window** is whole clock hours [start, end), and may wrap past midnight.

## 4. Baseline, result, confidence

- **Baseline:** the median over the last up-to-14 complete days before the start (at least 5), with
  the 25th–75th percentile as "your usual range". Too few days means the experiment can still run,
  but the result will say "not enough data before it started".
- **Result:**
  - the mean over the complete days during the experiment, against the baseline median;
  - the change is stated in % and in units;
  - the direction is described **conservatively**: "lower than your usual" only if the mean is
    below the 25th percentile, "higher" only above the 75th, otherwise "about the same";
  - the wording is "during the experiment", never "because of" and never "Riyo caused". "Coincided
    with" is used only when the change is outside the usual range **and** confidence is MEDIUM+.
- **Confidence:**
  - INSUFFICIENT with < 3 experiment days or < 5 baseline days;
  - LOW with 3–4 experiment days;
  - MEDIUM with ≥ 5 experiment days and ≥ 7 baseline days;
  - HIGH with ≥ 10 and ≥ 14.
- **Time available:** the mean screen time during the experiment vs the baseline median, shown only
  when lower, as "N minutes less phone use than your baseline". Where the time went is **only what
  the user says** (optional chips), never inferred.

## 5. Interventions, and Android's limits

A small set, in keeping with "the smallest reliable set supported by Android":

1. **Your own plan (self-directed).** The user does something themselves (puts the phone away,
   turns on the phone's own Do Not Disturb). **Riyo changes nothing; it only measures.** This is
   the default.
2. **Hold low-priority notifications during the window.**
   - During the window, Riyo *snoozes* (`NotificationListenerService.snoozeNotification`) only new
     notifications that Riyo rated **Low or Noise**. It never holds safety-critical items, calls,
     alarms, one-time codes, money events, prioritised people or apps, pinned items, or ongoing /
     foreground notifications.
   - Android re-shows held notifications when the window ends, and Riyo still stores each one.
   - It needs the preference *"Riyo may hold notifications for approved experiments"* **and** an
     explicit Allow dialog for each experiment. It stops automatically when the experiment ends,
     is stopped, or the preference is turned off.
   - **Limitation, said in the UI:** Android has already played the app's sound or vibration by the
     time Riyo sees a notification. Holding keeps it out of the shade; it doesn't make it silent.
     Riyo doesn't touch Do Not Disturb or system settings.

Not built (out of scope or not possible):
- app blocking, lockouts or limits;
- DND control;
- changing other apps' notification settings;
- scheduled Riyo mode switches;
- any "you exceeded" screens.

## 6. Learning (explicit feedback only)

- Stored per experiment type: accepted, declined ("Not now") and feedback (useful / not /
  not sure).
- A type **declined twice** isn't suggested again until the user resets it. A declined suggestion
  hides for 14 days.
- Accepted or useful types are suggested first.
- The profile adds "Experiment response" (e.g. "2 of 3 experiments felt useful") and "Preferred
  experiment types".
- Visible and resettable in Behaviour & privacy.
- Never learned from Riyo opens, sessions or engagement.
- **Riyo posts no notifications for experiments**: results wait in Srio. Riyo's own use stays
  separate and outside every metric.

## 7. Database: Room v10 (additive)

- `behaviour_goals`: id, title, metric (encoded spec), direction, baseline?, baselineLow?,
  baselineHigh?, baselineDays, target, unit, startDay, endDay?, status, createdAt, updatedAt.
- `behaviour_experiments`:
  - identity and plan: id, goalId?, type, title, hypothesis, intervention, metric, direction,
    target?, durationDays, startDay, endDay, status;
  - baseline: baseline?, baselineLow?, baselineHigh?, baselineDays, baselineScreenMin?;
  - approval and result: approvedAt?, resultValue?, resultDays?, resultScreenMin?, resultConfidence?;
  - feedback: feedback?, ease?, keep?, timeUse?, heldCount;
  - timestamps: createdAt, updatedAt.
- `behaviour_days` + `tapped INTEGER` (nullable).
- **Not created:** separate observation / result / feedback / profile tables. Observations are
  derived from rollups, and the result and feedback are columns frozen at completion. Learning
  counters and preferences go in DataStore.
- Nothing existing is touched. Deleting experiments / goals is part of "Clear Behaviour history".

## 8. UI

**Srio: Today · Patterns · Experiments · Progress**
- **Today:** as in 3B, plus the active experiment in one line (day x of y).
- **Patterns:** as in 3B. A pattern with a suggestion shows "Would you like to try something?",
  which opens the proposal.
- **Experiments:**
  - suggestions (evidence + [Try for N days] / [Not now]);
  - active experiments: day x / y, baseline / current / target and a calm progress bar, stop;
  - completed experiments: before / after, change, confidence, "Did this feel useful?", optional
    ease / keep / "Where did the time go?";
  - goals, with New experiment / New goal (templates with parameters only; no free-text metric).
- **Progress:**
  - trends (last 7 days vs your earlier days): repeated checks, longest stretch, linked opens,
    late night, screen time;
  - experiment results;
  - the profile (moved here);
  - history (moved here).
- **Settings → Behaviour & privacy:** the new preferences and "Reset what Riyo learned about
  suggestions".
- **Home:** only if the user turns it on, one calm line for an active experiment.
- **Diagnostics:** goals and experiments as numbers (baseline / current / target / duration /
  result / confidence).

## 9. Test plan

- Goals and experiments:
  - goal creation and measurement;
  - experiment proposal, activation (only with approval), completion, stop, expiry;
  - baseline (and insufficient baseline);
  - before / after with conservative wording;
  - confidence;
  - feedback.
- Learning: repeated rejection stops a type, repeated acceptance ranks it first, reset.
- The hold policy: only Low / Noise non-protected items, only in an approved active window, never
  without the preference, and the window wraps midnight.
- Privacy: experiment and goal models / strings carry no content, numbers or ids.
- Wording: no judging words, "caused", "saved" or "reclaimed".
- Migration v9 → v10, plus the full regression suite (lifecycle, threads, migrations, 3A / 3B).
