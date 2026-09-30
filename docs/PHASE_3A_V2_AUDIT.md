# Phase 3A V2 — Audit and plan

Audit of Riyo 0.9.1 (commit `75a4e03`) before any Phase 3A V2 code. Written first, as the spec asks.

## 1. What already exists

**Behaviour measurement (Phase 3A)**
- `AndroidUsageSource` reads `UsageStatsManager.queryEvents` with the user's Usage access. It reads
  activity resumed / paused / stopped, screen interactive / non-interactive, keyguard hidden
  (unlock), device shutdown and startup. It reads package names and times only.
- `SessionBuilder` turns events into app foreground sessions. Same-app screens are merged when the
  gap is ≤ 2 s; sessions under 1 s are dropped; the launcher and System UI are excluded. This was
  validated against `dumpsys usagestats` on the Oppo CPH2691: every app matched to within seconds.
- `DailyAggregator` produces day totals: screen time is the union of intervals, split at midnight;
  sessions are counted on the day they start; each day records unlocks, `measuredFrom` and
  `complete`.
- `BehaviourRepository` collects from a cursor (no polling) and applies `MEASUREMENT_VERSION`
  rebuilds. It stores:
  - `usage_sessions`: app sessions plus unlock instants, `kind` = APP / UNLOCK, kept 14 days;
  - `usage_days` and `usage_app_days`: kept 180 days, or 2 days when history is off.
- `Baseline`: separate weekday and weekend baselines from complete days only. It uses the median
  and needs 5 weekdays or 3 weekend days within 28 days. Today is compared by the same time of day.
- `SrioText`: neutral wording plus the `JUDGING` word list.

**Srio UI**
- Today total, the baseline comparison or "still forming", a list of the top 8 apps with progress
  bars, and seven day bars.

**Threads (0.9.1)**
- `ThreadResolver` gives a stable id from app + group conversation, else app + person, else the
  notification alone.
- The planner aggregates threads; Home renders thread cards; the Thread detail screen is
  reveal-on-tap.
- Space threads use the same identity. All of this is derived, with no schema change.

## 2. What is currently wrong

**Privacy leaks in collapsed UI**

| Where | What leaks |
|---|---|
| `NotificationRow` (History list, History search, Space search results, expanded Space threads) | notification **title and body text**, event amounts/counterparty (`EventLine`) |
| Home thread card title, Space thread title, Thread header | raw sender, i.e. **full phone numbers** (`+91 73311 32223`) |
| Thread card "why" line (`Explainer`) | `Direct message from <counterparty>`, `Money requested by <UPI id>` |
| Card menus / snackbars | `Prioritize +91 73311 32223`, `Riyo will rank <number> lower` |

Other gaps:
- Privacy is handled screen by screen; there is no central policy, and UI components take raw
  `RiyoNotification`s.
- Srio is a screen-time list: one number, app bars, day bars. It has:
  - no rhythm, checks, switching or patterns;
  - no notification relationship;
  - no reclaimed time;
  - no separation of Riyo's own use (Riyo shows up as one of the top apps).
- Unlocks are stored but not shown, and screen-on / screen-off periods are not stored at all, so
  "quick checks" can't be measured yet.

## 3. What needs to change (minimum)

1. **`PrivacyPresentationPolicy`**, one place, with:
   - a safe identity (contact names as-is; phone numbers masked to the country code plus the last
     3 digits, e.g. `+91 ••••• ••223`, so two unknown numbers stay distinguishable);
   - a masker for phone numbers, emails, UPI ids, URLs and long digit runs (codes, accounts);
   - `SafeRow`, the only model list rows render.

   `NotificationRow`, `ThreadSummary`, `SpaceThread` titles, menus and snackbars all go through it.
   Text is revealed only in the Notification detail and on Thread detail after "Show messages".
2. **Store screen-on periods.** They go into the existing `usage_sessions` table with a new `kind`
   value, `SCREEN`. `MEASUREMENT_VERSION` 3 rebuilds from Android's own records, so there is no
   schema change.
3. **Behaviour metrics** (`domain/behaviour/Insights.kt`): pure functions over stored sessions,
   unlocks, screen periods and notifications. Every metric has a written definition (§5) and a
   minimum sample.
4. **Srio redesigned** as **Today · Patterns · Progress**. Today tells the story: overview, rhythm,
   where time went (categories, then apps), switching, notification-followed opens and reclaimed
   time. Riyo's own use is shown separately and never rewarded.
5. **App categories, reliable only.** Precedence:
   1. what the user sets;
   2. Riyo's own evidence (it has seen person-to-person conversations from that app);
   3. the developer's declared `ApplicationInfo.category`.

   Otherwise the app is "Not categorised"; Srio never guesses. User choices are kept in DataStore.

## 4. Database changes actually necessary

**None.**
- Thread ids are derived.
- Screen periods fit the existing `usage_sessions.kind` column.
- Category overrides and dismissed pattern prompts are preferences (DataStore).
- Trends up to 14 days use kept sessions. Longer trends use the metrics already in `usage_days`
  (screen time, sessions, unlocks).

Deliberately deferred:
- Per-day columns for quick checks, switches and the longest stretch beyond 14 days. That would be
  an additive `usage_days` migration, needed only once 30-day trends of those metrics are wanted.
- Recording `onNotificationRemoved(reason = CLICK)` would be an additive `notifications` column.

## 5. What is genuinely measurable on Android (and the definitions used)

| Metric | Source | Definition | Shown when |
|---|---|---|---|
| Screen attention | app sessions | union of foreground intervals (launcher/System UI excluded) | always (measured) |
| App sessions | app sessions | foreground stretches, same-app screens ≤ 2 s apart merged, ≥ 1 s | always |
| Unlocks (phone checks) | `KEYGUARD_HIDDEN` | count of unlocks | always |
| Quick checks | screen periods + unlocks | an unlocked screen-on period shorter than 60 s | screen periods measured for the day |
| Returned within 5 min | screen periods + unlocks | an unlock ≤ 5 min after the previous screen-off | screen periods measured |
| Attention rhythm | app sessions, unlocks | minutes of screen attention and unlocks per clock hour | always |
| Context switches | app sessions + screen periods | the next app session starts ≤ 60 s after the previous one ended, in a different app, with no screen-off between | ≥ 10 sessions |
| Longest single-app stretch | app sessions | the longest merged session (not called "focus": Android can't see intent) | ≥ 1 session |
| Opened after a notification | Riyo's stored notifications + app sessions | a session of app X starting ≤ 2 min after a notification from X. **Correlation only**: "within 2 minutes of one of its notifications" | notification access on; only for the notification retention window |
| Short, repeated sessions | app sessions | ≥ 10 sessions of the app that day **and** median session < 60 s | same |
| Reclaimed / available time | baseline | usual-by-this-time − today-so-far, when positive and past the "about the same" threshold | the baseline is Ready |
| Patterns | 14 days of sessions/unlocks | a 2-hour window with ≥ 5 unlocks on ≥ 4 of the last 7 complete days of the same type **and** among your 3 busiest windows | ≥ 5 complete days of that type |

Not measurable, so never shown:
- what the user did with reclaimed time (walks, family);
- intent or "focus";
- why an app was opened (causation);
- in-app activity;
- "work" vs "leisure" use of the same app;
- comparisons with other people.

## 6. Proposed Srio information architecture

**SRIO** — "What did you do with your attention today?"

The segmented header offers **Today · Patterns · Progress**.

**Today:**
1. **Overview:** screen attention (big), unlocks, quick checks, returned within 5 min, and the
   comparison with your usual (or "Your picture is still forming").
2. **Attention rhythm:** a 24-hour timeline with day parts (Morning / Afternoon / Evening / Late
   night). Tap an hour to see its minutes, unlocks and top apps. Earlier days (sessions kept 14
   days) can be picked.
3. **Where your time went:** categories first; tap one to drill into its apps. Uncategorised apps
   are said plainly and can be assigned.
4. **Apps:** secondary. Time, sessions and "short, repeated sessions" only when the definition is met.
5. **Switching:** context switches and the longest single-app stretch.
6. **After notifications:** app opens within 2 min of a notification from that app, by app.
7. **Time available:** reclaimed time vs your usual, only with a Ready baseline.
8. **Riyo itself:** its own time and sessions, kept out of "where your time went". If Riyo is being
   opened often, Srio says so plainly: Riyo aims to be needed less.

**Patterns:** detected windows with evidence (days seen, typical unlocks, short sessions). An
optional "Want to keep non-urgent notifications quiet during this time?" offers [Yes], which opens
Modes for the user to set it; it never changes anything by itself. [Not now] hides it for 7 days.
Otherwise it says "Not enough data yet" and how much is needed.

**Progress:** 7 days (and 30 days once more than 7 days are measured):
- screen attention, sessions and unlocks per day;
- quick checks, longest stretch and available time where sessions are kept;
- no streaks, points or scores.

## 7. Privacy architecture

```
Raw notification (Room) → Intelligence (classifier, priority, threads, behaviour)
                        → PrivacyPresentationPolicy → safe models (ThreadSummary, SafeRow, SpaceThread, Srio models)
                        → Home / Spaces / History / Search / Srio
Detail screens (intentional): Notification detail; Thread detail after "Show messages".
```

Srio models contain only app labels, categories, numbers and times. They never include
notification content.

## 8. Thread aggregation architecture (done in 0.9.1, kept)

- Pipeline: notification → `ThreadResolver.threadId` (identity only) → the planner groups qualified
  items → `AttentionThread` (lead = most urgent member; members = active ones) →
  `ThreadSummary` (safe) → the Home card.
- Space threads use the same id.
- Lifecycle actions apply to every active member; nothing is merged in storage.

## 9. Test plan

- **Privacy:** the policy masks phone numbers, emails, UPI ids, URLs and codes. `ThreadSummary`,
  `SafeRow` and `SpaceThread` never contain a body, OTP, amount text, URL or phone number, using
  synthetic data. Srio models contain no notification content and no `JUDGING` words.
- **Threads:** the existing `ThreadTest` and `ThreadRepositoryTest`: same/different sender,
  same/different conversation, count, latest time, priority, lifecycle, individual storage.
- **Behaviour:**
  - screen periods built from events;
  - quick checks and returns within 5 min;
  - hourly rhythm splitting across hours;
  - context switches (and none across a screen-off);
  - longest stretch;
  - notification-followed opens (window edges, same app only);
  - short-repeated only above both thresholds;
  - category precedence (user > evidence > declared > none);
  - patterns need a sample and are absent without one;
  - reclaimed time only with a Ready baseline and when below usual;
  - Riyo's own usage kept separate;
  - `MEASUREMENT_VERSION` 3 rebuild.
- **Regression:** the full suite, including migrations v1→v8.
- **Real device:** install, collect, and compare unlocks and screen periods with
  `dumpsys usagestats`. Record counts only in `docs/PHASE_3A_V2_VALIDATION.md`.
