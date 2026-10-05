# Riyo — Phase 3: Behaviour (plan)

Engineering phase: **Phase 3 — Behaviour**. What the user sees: **Srio** ("What am I doing with my attention?").

This document covers the whole phase. **Only Phase 3A is built now**, and we stop after it.

## 0. Audit (at `dc5e5fe`, 0.8.0, Room v7, 395 tests)

| Area | Finding |
|---|---|
| Phase 2 attention | Complete: capture, understanding, events, NOW/TODAY/LATER, rules, modes, learning, reminders, explanations. **Unchanged by Phase 3.** |
| Room | v7: notifications, rules, behavior (learning counts), corrections, daily_stats, spaces, reminders, rule_log. Nothing about device usage. |
| Notification data | Arrival time, app, Space, level, lifecycle, shade reaction (opened / swiped). This is the input for 3B's link from notification to usage. |
| Modes | Manual Normal/Work/Focus/Sleep/Weekend with `modeAtArrival`. Gives 3B context (focus periods, sleep). |
| Srio UI shell | **None exists.** The bottom bar was Home / Spaces / Digest / Settings. |
| Digest | **Removed at the user's request** (screen, tab, generator, Home's "While you were away" card, the mode summary card). Srio takes its tab: **Home · Spaces · Srio · Settings.** |
| Permissions | Notification listener, optional READ_CONTACTS, Quick Settings tile binding. **No INTERNET.** |
| Real data (phone, today) | 316 notifications; the v7 database is intact after upgrading to 0.8.0; the new Space cards show counts only. |

## 1. Philosophy

- **A mirror, not a judge.** Riyo states facts ("52 min above your usual") and never judges ("wasted", "addicted", "bad habit", "failed", "too much"). Tests enforce this.
- **Screen time ≠ behaviour.** Screen time is one signal. Usage is never labelled good or bad by duration.
- **Measurement before intelligence.** Phase 3A only *measures*. It adds no patterns, insights, suggestions, goals or rewards.
- **The user decides.** Nothing in Phase 3 changes the phone by itself.
- **Success = the user needs Riyo less.** [Superseded by contract v1.7 #27: success is real-life value from meaningful engagement.] No engagement loops, streak pressure or points; opening Riyo is never rewarded.

## 2. Behaviour model (whole phase)

```
RAW OBSERVATION   Android UsageEvents (read, never copied)
      ↓
NORMALIZED        app sessions (one app in the foreground, start → end)
      ↓
AGGREGATION       day summary + per-app day
      ↓
BASELINE          your usual (weekday / weekend), only once there is enough data
      ↓
PATTERN (3B)      early signal → pattern → strong pattern
      ↓
INSIGHT (3B)      what / when / how often / compared with what
      ↓
SUGGESTION (3C)   evidence-based, and you decide
      ↓
EXPERIMENT (3C)   try → measure → compare
```

The UI never reads raw events: `UsageEvents → UsageCollector → SessionBuilder → DailyAggregator → Room → Srio`.

## 3. Android data sources (audit)

| Source | Gives | Doesn't give | Permission | Limits | Privacy / battery |
|---|---|---|---|---|---|
| **UsageStatsManager.queryEvents** (chosen) | App foreground changes (`ACTIVITY_RESUMED` / `PAUSED` / `STOPPED`), screen on/off (API 28+), unlocks via `KEYGUARD_HIDDEN` (API 28+), shutdown/startup (API 29+) | Intent, what was on screen, other apps' content | `PACKAGE_USAGE_STATS`, special access the user grants in system Settings | Android keeps events for about 7–10 days (varies by OEM); ColorOS can restrict background apps; events can be missing around reboots | Timestamps and package names only. **No polling:** Riyo reads events Android already recorded. |
| queryUsageStats (daily buckets) | Pre-aggregated totals | Exact day boundaries, sessions | same | Buckets shift across days and time zones | Not used: sessions are rebuilt from events. |
| NotificationListenerService (existing) | Notification arrival and shade reaction | App use | Already granted | — | Used in 3B for the link from notification to session. |
| AccessibilityService | Everything on screen | — | Very invasive | Play policy | **Rejected.** No product reason justifies it. |
| Screen-state broadcasts | Screen on/off live | History | none | Needs a running receiver | Not needed: usage events already contain screen on/off. |

## 4. What 3A measures

| Metric | 3A | How |
|---|---|---|
| Screen time | ✅ | The **union** of apps' foreground periods (split-screen and picture-in-picture aren't double-counted). Home screen, System UI and "android" are excluded, as in Android's Digital Wellbeing. Cut at screen-off and shutdown. |
| App sessions | ✅ | One app in the foreground, start → end. Gaps of 2 s or less inside the same app are merged. Sessions under 1 s are dropped. A session counts on the day it started. |
| Per-app time and sessions | ✅ | Per app, split exactly at midnight. |
| Unlocks | stored, **not shown** | Kept for 3B "phone checks". |
| Phone checks, focus, interruptions, context switching, intentional/unplanned, reclaimed time | ❌ 3B/3C | Srio says **"Not measured yet"**. No numbers are invented. |

## 5. Missing data and coverage

- **Permission off:** "Usage data unavailable", never zeros.
- **Coverage.**
  - `measuredFrom` is the earliest event Android actually returned. A day is **complete** only if measurement began before its midnight and ran past its end (or to now, for today).
  - Days that start after measurement began are shown as partial ("Measured since 2:10 PM"), and baselines never use them.
- **Permission off and on again:** Android keeps recording, so Riyo catches up from its cursor within Android's roughly 7-day history. Older gaps stay marked incomplete.
- **Restart:** an app still open at a shutdown is closed at the shutdown event. With no shutdown event, it is closed at the last event before startup, so time the phone was off is never counted.
- **Still in use:** the app open right now counts provisionally up to *now*, and is re-read next time, never stored twice.

## 6. Baseline ("your usual")

- Compared only with **you**: no other users, no percentiles.
- Weekday and weekend baselines are kept separately.
- Built from **complete** days in the last 28 days. A weekday baseline needs ≥ 5 weekdays; a weekend baseline needs ≥ 3 weekend days. Until then: "Your picture is still forming (2 of 5 weekdays)".
- Usual = the **median**.
- **Like with like:** today so far is compared with the median of *the same time of day* on your baseline days. Wording is neutral: "36 min above your usual by this time", "About the same as usual".

## 7. Data model (Room v8, additive)

| Table | Contents | Retention | Why |
|---|---|---|---|
| `usage_sessions` | package, start, end | **14 days** | Same-time-of-day baselines and 3B's link from notification to session; Android keeps only about a week. |
| `usage_days` | day, screen time, sessions, unlocks, measured-from, complete | **180 days** | One row per day; trends and future week and month views. |
| `usage_app_days` | day, package, time, sessions | **180 days** | "Where time went" per app, without keeping sessions. |

- Nothing about what was on screen is stored: package names and timestamps only.
- **Clear Behaviour history** empties all three tables.
- 3B/3C tables (patterns, insights, goals, experiments) are **not** created now.

## 8. Collection and battery

Collection happens only when Riyo is already awake:
- on Srio open or resume;
- at app start;
- at most every 30 minutes when the notification listener is already processing a notification.

No polling, no wake locks, no alarms, no new background service. Each run reads only the events since the last cursor.

## 9. Srio (3A)

The Srio tab, "What you did with your attention". A mirror, not a dashboard:

1. **Setup**, if Usage access isn't on:
   - what Srio is;
   - what is measured;
   - privacy (it stays on this device);
   - grant Usage access;
   - confirm and return.
2. **Today:** screen time and app sessions, with "Measured since …" when partial.
3. **Compared with your usual:** "N above / below your usual by this time", or "Your picture is still forming".
4. **Where your time went:** the top apps by time, with sessions.
5. **The last 7 days:** one line per day, partial days marked.
6. A muted line: "Phone checks, focus time and reclaimed time: not measured yet."

No scores, streaks, points or rewards.

## 10. User controls (Settings → Behaviour & privacy)

- **Behaviour measurement** on/off.
- **Per-app detail** on/off (off: only daily totals).
- **Keep Behaviour history** on/off (off: only the last 2 days are kept).
- **Notification behaviour analysis:** a 3B control, off, and doing nothing yet.
- Usage access status with a link to system settings, **Clear Behaviour history**, and retention in plain words.

## 11. Testing (3A)

- **Sessions:** multiple sessions, gap merge, overlapping apps (the union), screen-off cut, shutdown and restart, open at window end, excluded packages, noise.
- **Aggregation:** midnight split, time zone, sessions counted on their start day, coverage and partial days, missing events.
- **Baseline:** forming, weekday vs weekend, median, same time of day, partial days excluded.
- **Language:** no judging words in any Srio text.
- **Privacy:** no INTERNET; Behaviour tables hold no content; counts-only diagnostics.
- **Controls:** off means no collection; clear empties everything; no permission means unavailable, not zero.
- **Migration:** v7→v8, v2→v8, and a real device snapshot.

## 12. Roadmap

- **3A (now):** Usage access, sessions, daily aggregation, screen time, per-app usage, a basic baseline, Srio, controls.
- **3B:** notification → session correlation (factual wording: "7 notifications were followed by a session", never "caused"); phone checks and unlocks; repeated checking; time-of-day and weekday/weekend patterns; focus interruptions; context switching; confidence levels; explainable insights.
- **3C:** your goals, corrections, experiments (try → measure → compare), evidence-based suggestions (Try it / Not now / Don't suggest), a defensible reclaimed-time model, real-life outcomes that you report.
