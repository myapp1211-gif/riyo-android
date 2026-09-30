# Phase 3C — Validation

Riyo 0.12.0 (versionCode 14), commit `d2b7f20`. The plan is in `docs/PHASE_3C_PLAN.md`. Every
figure below is a count or a measure; no message content, names or numbers are recorded.

## 1. Status at a glance

| Success criterion | Status |
|---|---|
| Users can create behaviour goals | Done. Templates only (all measurable), target, 2 / 4 weeks or ongoing |
| Riyo proposes evidence-based experiments | Done. Only from MEDIUM+ patterns; none on this phone yet (no pattern yet, see §3) |
| The user explicitly approves experiments | Done. `start(approved = false)` is refused; the UI requires "Start experiment" / "Allow and start" |
| Measurable metrics, baselines, before / after | Done. Real-data baselines in §3 |
| Feedback and learning from it | Done. Useful / not / not sure, ease, keep; declined twice = not suggested again; resettable |
| Progress visible | Done. Trends vs your own earlier weeks, results, profile, history |
| Reclaimed-time foundation | Done. "N minutes less phone use a day than your baseline"; where the time went is optional and user-stated only |
| No judgement, unsupported causation, fake metrics or gamification | Enforced by templates and tests. No points, badges, streaks, or notifications about experiments |
| No automatic system control | Done. Nothing changes without approval; hold needs an off-by-default preference plus approval; no DND or system settings (verified: `zen_mode=0`, 0 Riyo notifications) |
| No raw content | Done. Experiments store metric specs, numbers and at most a package name |
| Riyo not optimised for engagement | Done. Learning only from explicit answers; the Home line is off by default; Riyo's own use is outside every metric |
| Phase 2 / 3A / 3B intact; migration passes | Done. 528 tests; v9 → v10 tested and done on the device |
| **Real-device experiment run (3 days)** | **Not done.** Needs the user to start an experiment on the phone and 3 complete days; I don't start experiments on the user's behalf |

## 2. Automated tests

**528 tests, 0 failures, 3 skipped.** The skipped ones are the opt-in real-database checks.

- **`Phase3CTest` (18 tests):**
  - metric values; windows that wrap midnight; not measured = null;
  - a spec round trip;
  - baseline, and insufficient baseline, with the confidence levels;
  - before / after: -43 %, "lower", "coincided" only at MEDIUM+, 38 min less phone use;
  - within the usual range → "about the same" and never "coincided";
  - low confidence never says "coincided";
  - no measured days → no result;
  - result wording never judges, and never says "caused", "saved", "reclaimed" or "exceeded";
  - goal measurement, target met and progress;
  - suggestions need MEDIUM+ evidence; weekday / weekend differences are never suggestions;
  - repeated rejection and Not now hiding;
  - accepted and useful types first, not-useful types later;
  - a running experiment isn't re-suggested;
  - the hold policy: Low / Noise only, protected items, the preference off, outside the window,
    unapproved, stopped, self-directed, after the last day, across midnight;
  - protected items: codes, money, security, pinned, calls, alarms;
  - experiment data holds no content.
- **`ChangeRepositoryTest` (8 tests):**
  - nothing starts without approval;
  - holding needs the preference (and a window), and turning it off stops holding at once;
  - the lifecycle with baseline and frozen result (7-day baseline 14 → 8 checks, MEDIUM, 40 min
    less screen time), then feedback and reflection;
  - stop and cancel;
  - goals complete or expire at their end;
  - learning only from explicit answers, with reset;
  - clearing Behaviour history clears goals and experiments;
  - the **v9 → v10 migration** keeps all data.
- **Regression:**
  - lifecycle, threads, privacy;
  - migrations v1 → v10;
  - 3A / 3B measurement, patterns and insights.

## 3. Real device (Oppo CPH2691, Android 16), 30 Sep, 23:49

Installed over 0.11.0 with data kept. I didn't touch the phone's UI: the home screen was showing
and Riyo wasn't open. The app's own collection ran when the listener rebound; a copy was pulled
afterwards.

| Check | Result |
|---|---|
| Database upgraded v9 → v10 (via `ALL_MIGRATIONS`), data intact | Yes: 8 measured days, rollups rebuilt by measurement v5 |
| Exact taps in rollups | 30 Sep: 2 notifications opened from the shade. Earlier days: 0 (their notifications are no longer stored) |
| Goals / experiments present | 0 / 0 (none created: that's the user's choice) |
| Notifications posted by Riyo | 0 |
| Do Not Disturb | off (`zen_mode=0`); Riyo has no access to change it |
| Suggestions | 0. Patterns need 5 complete weekdays and there are 4, so none is proposed without evidence |
| Trends | "Not enough data yet": 5 more earlier complete days needed |

Baselines Riyo would use if an experiment started today (last 6 complete days):

| Metric | Median | Usual range (middle half) |
|---|---|---|
| Estimated checks, 9–11 PM | 22 | 18–23 |
| Late-night screen minutes | 21 | 9–46 |
| App switches, 9–11 AM | 10.5 | 5–31 |
| Screen time (min) | 338 | 258–394 |

These wide ranges are why results are described only when they fall outside the usual range, and
why confidence needs at least 5 experiment days and 7 baseline days to reach MEDIUM.

## 4. Android and intervention limitations (also shown in the UI)

- **Holding isn't silencing.** Riyo sees a notification after Android has played its sound or
  vibration. Holding (snoozing until the window ends) only keeps it out of the shade.
- Riyo doesn't use Do Not Disturb (notification policy access), block apps, or change other apps'
  or system settings.
- Riyo never holds calls, alarms, reminders, calendar events, codes, money, security or pinned
  items, or anything it rated above Low.
- **Measurement delay:** an experiment's day counts once it's complete (after midnight). Day 1
  shows "Measured from the first complete day".
- Baselines mix weekdays and weekends from the last 14 days. A weekday-only experiment compared
  with a mixed baseline is noted as a known limitation for later refinement.

## 5. To finish real-device validation

1. On the phone:
   - Srio → Experiments → New experiment → e.g. "Fewer checks, 9–11 PM" → 3 days → Start.
   - Optionally, turn on "Riyo may hold notifications for approved experiments" first to test
     holding.
2. After 3 complete days, pull a copy and run `RealDeviceBehaviourTest`. Record the baseline, the
   result and the confidence here, the number of notifications held (Diagnostics → Experiments &
   goals), and confirm that nothing else changed.
3. Look at the new Srio tabs on the phone. They haven't been viewed on the device yet.
