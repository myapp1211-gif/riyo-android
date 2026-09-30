# Phase 3B — Audit and plan (Behaviour Intelligence)

Audit of Riyo 0.10.0 (commit `ddfcf28`) before any Phase 3B code.

## 1. What Phase 3A V2 already measures

| Data | Where | Kept |
|---|---|---|
| App foreground sessions (pkg, start, end) | `usage_sessions` kind APP | 14 days |
| Unlocks (KEYGUARD_HIDDEN instants), **exact**: 108 = Android's 108 on 30 Sep | `usage_sessions` kind UNLOCK | 14 days |
| Screen-on periods (SCREEN_INTERACTIVE → NON_INTERACTIVE) | `usage_sessions` kind SCREEN | 14 days |
| Day totals: screen time, sessions, unlocks, complete flag | `usage_days` | 180 days (2 without history) |
| Per app per day: time, sessions | `usage_app_days` | 180 days |
| Derived on screen (not stored): quick checks, returns, rhythm, switches, longest stretch, after-notification opens, short-repeated, checking windows | `Insights.kt` | — |

## 2. UsageStats events read

ACTIVITY_RESUMED / PAUSED / STOPPED, SCREEN_INTERACTIVE / NON_INTERACTIVE, KEYGUARD_HIDDEN,
DEVICE_SHUTDOWN / STARTUP. Package names and times only.

## 3. Notification timestamps available

`notifications.postedAt`, package, conversation identity (for `ThreadResolver`), event type and
level. Kept for the notification retention window (default 7 days, maximum 30).

**Correction (Phase 3C audit):** Riyo *does* record taps. `onNotificationRemoved(REASON_CLICK)` sets
`shadeReaction = OPENED` with its time. 3B used timing only; 3C adds exact taps to rollups.

## 4. Thread and conversation data

`ThreadResolver.threadId` (app + group, else app + person, else the notification alone) is derived
from stored fields. It's available to Behaviour through the notification entities.

## 5. Modes and context

- Only the **current** mode and when it began (`attention_mode`, `attention_mode_since` in
  DataStore). There is **no mode history**, so past Focus / Work periods can't be reconstructed.
- Every mode change goes through `SettingsRepository.setMode` (Home, Modes and the Quick Settings
  tile), so it's one place to record history.

## 6. What can be reliably correlated

| Correlation | Reliable? | How it's said |
|---|---|---|
| Notification (app X, time t) → a session of app X starting within 2 min | Timing is exact on both sides; the cause is unknown | "opened X shortly after a notification" (INFERRED) |
| Thread-first: several notifications from one thread close together = **one burst** | Yes (ThreadResolver + a gap rule) | "1 conversation, 4 notifications" |
| Screen-on period ↔ unlock ↔ app sessions | Yes (same clock) | OBSERVED |
| Mode period ↔ checks, switches, linked interactions | Only once mode history is recorded (from 0.11.0 on) | OBSERVED |
| Why the screen came on (user vs notification wake) | **No**: Android doesn't say | never claimed |

## 7. Missing data

1. **Precomputed daily behaviour aggregates.** Today everything is recomputed from 14 days of raw
   sessions on every Srio refresh, and anything older than 14 days is lost except the three day
   totals. This is also needed for performance (spec §31).
2. **Mode history.**
3. **Per-app hourly** detail is not kept beyond 14 days. Only category lanes for the selected day
   need it, and those are built from that day's sessions.

## 8. Minimum schema changes

- **Room v9 (additive):** a new table `behaviour_days`, one row per measured day holding the Phase
  3B metrics as numbers and 24-slot hour vectors (comma-separated integers). There is no content and
  no package list except `repeatedApps`: the packages with repeated short runs and their counts.
  - Kept like `usage_days` (180 days, or 2 when history is off), and cleared by "Clear Behaviour
    history".
  - Rebuilt by `MEASUREMENT_VERSION`.
  - Notification-linked columns are null when notification analysis is off.
- **Mode history** is a bounded DataStore set, recorded by `setMode` and pruned to 30 days. It's
  settings metadata, so no table.
- Nothing else changes. Notifications, rules, Spaces, lifecycle and learning are untouched.

## 9. Metric definitions (configurable in `BehaviourThresholds`)

| Metric | Definition | Label |
|---|---|---|
| Unlocks | KEYGUARD_HIDDEN count | exact |
| Estimated phone checks | screen-on periods lasting ≥ 2 s (a user or notification wake: Android doesn't say which) | "estimated checks" |
| Quick checks | an unlocked screen-on period < 60 s | derived |
| Notification burst | notifications of one **thread** with no gap > 5 min between them | thread-first |
| Notification-linked interaction | a session of app X starting ≤ 2 min after any notification of a burst from X; each session counted once | INFERRED, timing only |
| Response rate | bursts followed by a linked interaction ÷ bursts | INFERRED |
| Repeated short sessions (a "run") | ≥ 3 sessions of one app, each ≤ 60 s, with ≤ 5 min between consecutive ones | derived |
| Context switch | the next session starts ≤ 60 s after the previous one ends, in another app, with the screen on | derived |
| Back-and-forth | A → B → A within switch gaps | derived |
| High-switch hour | an hour with ≥ 10 switches and ≥ 2× that day's median of active hours | derived |
| Longest uninterrupted stretch | the longest single-app session (and its hour) | derived, not "focus" |
| Late-night use | screen minutes between 11 PM and 5 AM | derived |
| Focus-mode interruptions | during a Focus or Work mode period: screen-on periods, unlocks, switches and linked interactions | OBSERVED (mode history needed) |

## 10. PatternDetector architecture

```
behaviour_days (rollups) ──► BehaviourHistory (complete days by type, newest first)
        │
        ▼
PatternDetector (interface) ── detect(history, today, thresholds) → List<BehaviourPattern>
   ├ TimeWindowChecking      (2-h windows of estimated checks, top 3)
   ├ RepeatedShortSessions   (runs per day; the app with the most runs)
   ├ NotificationLinked      (response rate, needs analysis on)
   ├ LateNightUse
   ├ HighContextSwitching    (2-h windows of high-switch hours)
   ├ LongUninterruptedStretch(longest ≥ 25 min; usual part of day)
   └ WeekdayWeekendDifference(both baselines ready; ≥ 20 % apart)

BehaviourPattern(type, window, dayType, evidence: PatternEvidence, confidence, lastObserved)
PatternEvidence(observedDays, consideredDays, typical, usualRange, sample, metric definition)
Confidence: INSUFFICIENT_DATA < LOW < MEDIUM < HIGH  (from observed/considered and n)
Expiry: not observed on any of the last 3 comparable days → not active
```

Considered days are complete days of **today's type** (weekday vs weekend kept apart), the 10
most recent within 28 days. The minimum is 5 weekdays or 3 weekend days (as for the baseline).

## 11. InsightEngine architecture

```
patterns + today (rollup-shaped, computed live) + usual ranges (p25–p75 of comparable days)
   ──► InsightEngine ──► List<Insight>
Insight(id, basis: OBSERVED | INFERRED, title, summary, evidence[label → value], window,
        confidence, calculation, related patterns)
```

- Today vs usual only for **completed** day parts (never a half evening against whole ones), or
  when today has already passed the usual whole-day range.
- Templated language only; no LLM. Words are checked against `SrioText.JUDGING`.
- "One observation" on Today = the highest-confidence insight (MEDIUM+), otherwise nothing.

**Personal Attention Profile** (`BehaviourProfile`): dimensions with a neutral statement, a typical
value and confidence. There are no labels or scores.
- notification responsiveness;
- repeated checking;
- focus continuity;
- context switching;
- evening checking;
- night use;
- communication share;
- entertainment share.

## 12. Srio information architecture (3B)

**Today · Patterns · Profile · History**

- **Today:**
  - screen attention;
  - unlocks (exact), estimated checks, notification-linked interactions and switches;
  - an **attention rhythm with lanes**: category lanes, a repeated-checking lane, a switching lane
    and focus-mode periods;
  - **one observation** ("See why" opens the insight detail);
  - collapsible sections: Checking, Focus, Where time went, Movement.
- **Patterns:** each pattern with a confidence dot, expandable, and "See why" opening the detail:
  what we noticed / why / your usual / observed / confidence / how it's calculated / related.
- **Profile:** the Personal Attention Profile dimensions.
- **History:** 7 / 30 days from rollups (screen, unlocks, checks, switches, linked, longest
  stretch), plus weekday and weekend described separately.

## Phase 3C boundary (not built)

Goals, experiments, interventions, automatic coaching, reclaimed-time attribution, user corrections
and automatic mode or notification changes are Phase 3C. The 3A V2 pattern prompt ("Want to try Focus
during this time?") is an intervention suggestion, so it moves to 3C. In 3B a pattern can only be
explained or hidden for a week.
