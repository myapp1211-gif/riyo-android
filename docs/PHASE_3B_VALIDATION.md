# Phase 3B — Validation

Riyo 0.11.0 (versionCode 13), commit `0954ca7`. The plan and audit are in `docs/PHASE_3B_PLAN.md`.
Every figure below is a count. No message text, contact name, phone number or package name is
recorded here.

## 1. Status at a glance

| Acceptance item | Status |
|---|---|
| Notification → interaction correlation (where measurable) | Done. Timing only, thread-first bursts, behind the existing opt-in |
| Phone-check foundation | Done. Unlocks are **exact**; phone checks are labelled **estimated** |
| Repeated checking | Done. Configurable thresholds (`BehaviourThresholds`) |
| Time of day | Done. Hourly vectors, day parts, lanes |
| Weekday / weekend separated | Done. Patterns, baselines and summaries by day type |
| Focus interruptions | Done from 0.11.0 on. Mode history starts recording at install; earlier days show "measured from this version on" |
| Context switching | Done. Switches, back-and-forth, high-switch hours, longest stretch |
| Patterns from evidence, with confidence and expiry | Done. 7 detectors |
| Insights explain their evidence | Done. What / why / usual / observed / window / confidence / calculation / kind |
| Personal baseline; no social comparison | Done |
| No judgement, causation, fake metrics or AI text | Enforced by templates and tests |
| No raw content; thread-first intact | Done |
| Phase 2 / 3A not regressed | 502 tests pass |
| **Installed on the device** | **Not yet.** The phone reported USB debugging as *unauthorized* (needs "Allow" on the phone) |
| **Several days of normal use** | **Not done.** The code is validated on 8 days of real data already on the phone (§3), not over new days |

## 2. Automated tests

**502 tests, 0 failures, 3 skipped.** The skipped ones are the opt-in real-database checks.

New tests:
- **`Phase3BTest` (24 tests):**
  - linked vs unlinked notifications;
  - many messages from one conversation = one burst;
  - analysis off = not measured;
  - repeated runs and threshold changes;
  - a long session breaks a run;
  - estimated checks ignore blips;
  - switches, back-and-forth and high-switch hours;
  - hourly aggregation;
  - focus interruptions, and none without mode history;
  - insufficient baseline;
  - weekend days excluded from weekday patterns;
  - pattern evidence and confidence (MEDIUM with 5 days, HIGH with 10);
  - confidence levels;
  - expiry;
  - late night;
  - the usual range;
  - comparisons only for parts of the day that have ended;
  - app sessions above the usual whole day;
  - the headline needs MEDIUM or better;
  - insights never judge, claim a cause, say "saved" or "always", and carry no thread ids;
  - the profile uses measures, not labels;
  - separate weekday / weekend summaries;
  - rhythm lanes.
- **`Phase3BRepositoryTest` (5 tests):**
  - rollups stored on collection;
  - cleared with the Behaviour history;
  - built on the upgrade from v3;
  - mode history recorded across changes;
  - the **v8 → v9 migration** keeps all data.

**Regression:**
- Phase 2: lifecycle, rules, modes, Spaces, threads, privacy.
- Migrations v1 → v9.
- Phase 3A / V2 measurement.

## 3. Real data (pulled copy from 30 Sep, 20:24)

The Phase 3B rollup code was run offline over the copy of the phone's database pulled for the 3A V2
validation, which holds 8 days of sessions, unlocks and screen periods. This validates the
calculations on real behaviour. It doesn't validate the installed app (see §1).

| Day | Unlocks | Estimated checks | Quick checks | Switches | Back-and-forth | Longest (min) | Runs | Late night (min) | Screen (min) |
|---|---|---|---|---|---|---|---|---|---|
| 23 Sep* | 38 | 43 | 21 | 71 | 22 | 5 | 8 | 0 | 69 |
| 24 Sep | 104 | 135 | 47 | 147 | 42 | 60 | 18 | 0 | 401 |
| 25 Sep | 70 | 100 | 33 | 167 | 36 | 46 | 16 | 52 | 371 |
| 26 Sep | 75 | 92 | 34 | 200 | 28 | 74 | 15 | 133 | 483 |
| 27 Sep | 80 | 115 | 41 | 107 | 32 | 17 | 13 | 28 | 185 |
| 28 Sep | 116 | 162 | 54 | 236 | 42 | 28 | 22 | 7 | 307 |
| 29 Sep | 93 | 122 | 45 | 136 | 24 | 20 | 14 | 13 | 241 |
| 30 Sep (to 20:24) | 108 | 129 | 40 | 352 | 109 | 33 | 31 | 106 | 496 |

\* partly measured (measurement began that day).

- **Unlocks on 30 Sep: 108, the same as Android's 108** `KEYGUARD_HIDDEN` (3A V2 check).
- **Estimated checks** are higher than unlocks every day. They include lock-screen glances (the
  screen on for 2 s or more without an unlock); Android doesn't say whether the user or a
  notification woke the screen, which is why they're labelled "estimated".
- **Notifications (30 Sep only).** Earlier days' notifications were outside the phone's stored
  window.
  - 343 notifications formed 320 bursts. Most are one-off, non-conversation notifications, each its
    own thread; messages from one conversation grouped.
  - 23 app opens came within 2 min of that app's notification, and 12 bursts were followed by one.
  - On the phone notification analysis is **off** (opt-in), so the installed app will show "off"
    until the user turns it on. This check passed the notification times directly.
- **Patterns: none.** The weekday history has 4 of the 5 complete weekdays needed, so Srio shows
  "Your picture is still forming". That's correct, and nothing was invented.
- **Profile:** 5 dimensions at MEDIUM confidence (7 complete days of both kinds). Notification
  responsiveness and the communication / entertainment shares are "not enough data".
- **30 Sep stands out** (352 switches, 109 back-and-forth, 106 late-night minutes). Some of that
  was during development and testing of Riyo on this phone, so it isn't a normal day. The numbers
  are reported as measured.

## 4. Discrepancies and limitations

- **Estimated checks vs unlocks:** a difference by definition, not an error (see above).
- **Switch counting:** app → home screen → another app within 60 s counts as one switch, since the
  home screen isn't app use. It measures movement, not distraction.
- **Hourly minutes are rounded per hour.** The day's rollup total can differ from `usage_days` by a
  few minutes; `usage_days` stays the reference for screen time.
- **Focus:** there is no mode history before 0.11.0. Focus interruptions are measured from install
  on, and only for Focus and Work mode periods.
- **Notification correlation is timing only.** Riyo doesn't store taps on notifications
  (`onNotificationRemoved` reasons), so "opened because of" is never claimed.
- **Communication / entertainment lanes and shares** need categories. Uncategorised apps stay out
  and "Everything else" collects the rest.
- **Performance:** Srio reads rollups plus only the selected day's rows. Rollups are rebuilt at
  collection (at most once a minute from Srio, every 30 min from the listener), not on each render.

## 5. Still to do on the device

1. Accept "Allow USB debugging" on the phone, then install 0.11.0. Data is kept; migration
   v8 → v9 and measurement v4 build rollups for the 14 kept days.
2. Use the phone normally for several days, then pull a copy and re-run
   `RealDeviceBehaviourTest` / `RealDeviceEventsTest` against `dumpsys usagestats`. Record the
   results here.
3. Optionally turn on notification analysis to validate notification-linked interactions in the
   app itself.
4. Look at Srio's Today / Patterns / Profile / History on the phone. They haven't been viewed on
   the device yet.
