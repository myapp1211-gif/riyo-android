# Life Tree: architecture audit and plan

*Phase A deliverable. No code has been written for Life Tree. The repository (0.17.0, commit 6201431) is the source of truth.*

> Riyo observes. Srio understands. Life Tree reflects. The user decides.
> This is not a screen-time app with a tree on top. It is a behavioural intelligence system whose most
> human representation is a living tree.

---

## 1. Contract check (master contract §70/§72)

| Question | Answer |
|---|---|
| Principle | §44–56 Behaviour: mirror, not judge. §54 reclaimed time with evidence. §56 "phone is input, life is output". |
| Phase | Phase 3 (Behaviour) visual and intelligence layer, with Phase 4 links (experiments, recognition). |
| Classification | **B, a new requirement that fits.** The one exception is navigation (below). |
| Conflict | **§64 says the bottom navigation is Home / Spaces / Srio / Settings.** This request makes it Home / Spaces / Srio / Life Tree, with Settings at the top right. The owner is asking for it, so the contract needs amendment **v1.2** (§64, §65). I will apply the amendment with Phase H, not silently. |
| Privacy | No content enters Life Tree. It uses aggregates only, stays on the device, and has no internet access. |
| Lifecycle / Spaces / Threads | Untouched. |
| Android limits | There is no sleep sensor, so Life Tree uses an "estimated rest window" from phone inactivity. Activity needs an optional permission. Sunrise needs a location, or an approximation from the time zone. |
| Database | Additive migration v11 → v12 (4 tables). |

---

## 2. Architecture audit (what exists today)

**Stack**
- Kotlin 2.0.21, Compose BOM 2024.10.01, Room v11, DataStore and Robolectric.
- 21.3k lines of Kotlin, 24 screens, 596 tests.

**Packages**
- `domain/engine`: notification intelligence, attention, ledger, moments.
- `domain/behaviour`: usage, rollups, baseline, patterns, insights, experiments, life minutes, forecast.
- `data/local`: Room entities and DAOs.
- `data/repository`, `data/prefs`.
- `service`: the listener, widget, digest, reminders, focus nudge.
- `ui`: view-models plus `screens/` and `design/`.

**Navigation**
- `ui/RiyoApp.kt` defines `Routes`, plus `topLevel` = Home, Spaces, Srio, Settings in the bottom bar (`RiyoNavItem`).
- Screens use `RiyoScaffold` (title, subtitle, header, actions).

**Permissions**
- PACKAGE_USAGE_STATS (Usage access, granted by the user in Settings).
- READ_CONTACTS (optional, off by default).
- POST_NOTIFICATIONS (opt-in).
- **No INTERNET, no ACTIVITY_RECOGNITION, no location.**

**Behaviour data that already exists**

| Store | What it holds | Kept for |
|---|---|---|
| `usage_sessions` | App sessions, plus SCREEN and UNLOCK periods (kinds) | 14 days |
| `usage_days` / `usage_app_days` | Daily screen time, sessions and unlocks; per-app time | 180 days |
| `behaviour_days` (`DayRollup`) | Checks, switches, longest stretch, repeated runs, late-night ms, focus ms, notification bursts, linked opens, and 24-hour arrays (screen min, unlocks, checks, short sessions, switches, linked) | 180 days |
| `behaviour_goals` / `behaviour_experiments` | Phase 3C goals and experiments with baselines and results | Until cleared |
| `event_ledger` / `source_days` | Real-world events; per-source received and mattered counts | Long-term |
| DataStore | Mode history (30 days), behaviour settings, `firstMeasuredAt` / `lastCollectedAt` | — |

**Intelligence to reuse rather than duplicate**
- `Baseline` / `DayType`: weekday and weekend personal baselines with "picture is forming".
- `PatternEngine` (+ `Confidence`): late-night use, repeated short sessions, high switching, long stretch, notification-linked, time-window checking, weekday/weekend difference.
- `InsightEngine`, `BehaviourProfile`: templated observations with "See why".
- `Experiments`, `Suggestions`, `HoldPolicy`: user-approved, time-limited, measured before → during → after.
- `LifeMinutesCalc`: phone-free waking time and reclaimed time above the user's own usual.
- `AttentionForecast`, `AttentionValue` relevance, `Ledger`.
- `AttentionCategory` (Communication, Social, Work, Learning, Entertainment, News, Maps, Photos…). This is the basis for branches.

**Design system**
- `RiyoTheme` tokens (sand, cream, aqua, teal) and the Manrope font.
- `RiyoSky`, already a living sky: sun and moon, stars, tide, waves, day line, reduced motion, plus `RiyoAmbient` for tests.
- 61 layered icons.

**Tests**
- About 85 test classes, including Robolectric UI and screenshot tests.
- Migration tests use `MigrationTestHelper`.

---

## 3. What is missing

| Capability | Status | Plan |
|---|---|---|
| Rest / "sleep" estimate | Missing | **Estimated rest window**: the longest overnight screen-off gap from SCREEN sessions, between 8 PM and noon. Labelled "estimated from phone inactivity", never "sleep". Stored daily before sessions expire at 14 days. |
| Physical activity | Missing | **Optional and off by default.** Uses the on-device step counter (`Sensor.TYPE_STEP_COUNTER` plus the runtime permission ACTIVITY_RECOGNITION). No Google Play services and no internet. Without the permission, the Body branch says "not measured". Health Connect is a later option. |
| Sunrise / sunset | Missing | NOAA solar algorithm, offline. The location comes from (a) optional coarse location with one tap, or (b) a built-in table of time-zone reference coordinates (approximate). It is labelled "approximate" in case (b). |
| Long windows (30/90 days) for signals that need sessions | Partial | New `life_days` daily summary (§6), kept as long as behaviour history. |
| Evidence registry, health language policy | Missing | New. |
| Data completeness | Implicit | New explicit model. |
| Season and atmosphere with persistence | Missing | New, with hysteresis. |
| Recognition and personal records | Missing | New. No points, no ranks. |
| Tree renderer | Missing | New procedural Canvas renderer driven only by a render model. |

---

## 4. Data sources (real data only)

| Source | Signals | Needs | Gaps |
|---|---|---|---|
| UsageEvents / sessions (existing) | Screen periods, unlocks, foreground sessions, switches, categories, time of day | Usage access | Without it, there is no phone-use data and the UI says so. |
| Rollups (existing) | Checks, switches, longest stretch, late-night, focus, linked opens, hour arrays | Usage access | — |
| Notifications (existing) | Volume, timing, bursts, opened-from-shade, surfaced vs held | Notification access | A tap is never called an unlock. These are labelled as "notification behaviour". |
| Mode history (existing) | Focus / Sleep / Work periods | — | — |
| Step counter (new, optional) | Steps per hour, active minutes (proxy: ≥100 steps/min ≈ walking) | ACTIVITY_RECOGNITION | Only counts while the phone is carried, and the UI says so. |
| Location (new, optional) | Sunrise and sunset only | Coarse location (one tap) or the time-zone table | Never stored as a trail; only the latitude and longitude, rounded to 0.1°. |
| Experiments / ledger (existing) | Interventions, events | — | — |

---

## 5. Pipeline

```
RAW (UsageEvents, sessions, notifications, steps)          ← already collected (except steps)
 → DAILY AGGREGATE  life_days (one row per day, incremental, once a day + "today so far")
 → PERSONAL BASELINE  per signal: median + MAD over 7/14/30/90 days, weekday vs weekend
 → DEVIATION  (current window vs baseline, robust z-score)
 → PERSISTENCE  (k of n recent days beyond threshold)
 → TREND  (slope over 14/30 days, sign + strength)
 → CORRELATION  (same-direction co-movement of two signals, labelled association only)
 → CONFIDENCE  (data quality × persistence × agreement × baseline stability × evidence)
 → LIFE PATTERNS → LIFE STATE (cached daily snapshot: life_snapshots)
 → RENDER MODEL  (pure, deterministic) → CANVAS
```

- The UI reads only `LifeTreeRenderModel` plus explanation text.
- Analytics run in a background-safe repository on the day rollover (and for "today so far" every 15 minutes while the page is open), never in Compose.

---

## 6. Proposed models

### 6.1 `LifeDay` (stored, table `life_days`), one per day, aggregates only

The day is identified by `day` and `dayType`. Each field below can be null; null means unknown.

| Group | Fields |
|---|---|
| Phone use | `screenMs`, `unlocks`, `checks`, `switches`, `repeatedRuns`, `longestFocusMs`, `focusStretches` (≥ 25 min) |
| Rest window | `restStart`, `restEnd`, `restMs` (estimated from phone inactivity) |
| Late night | `lateNightMs` (23–05), `firstUseAt`, `lastUseAt` |
| By category | `categoryMinutes` (Work, Learning, Communication, Social, Entertainment, Creation = Photos, Navigation = Maps, …) |
| Notifications | `notifSurfaced`, `notifHeld`, `pulls` (linked opens, if analysis is on) |
| Life minutes | `awayMs` (phone-free waking) |
| Steps | `steps`, `activeMinutes` (null when not permitted) |
| Modes | `focusModeMs` |
| Completeness | `completeness`: FULL / PARTIAL / LIMITED / INSUFFICIENT, with `coverage` = measured hours ÷ 24 |

### 6.2 `SignalBaseline` (computed, not stored; 180 rows is cheap)
- Per signal and `DayType`: `median`, `mad`, `n`, and windows 3/7/14/30/90.
- `stable` = n ≥ 7 and MAD ÷ median < 1.

### 6.3 `LifePattern`
- `type`, `direction` (↑ ↓), `magnitude` (robust z), `persistence` (k of n), `trend`, `confidence`, `evidence` (day list), and `relatedSignals` (association only).
- **Types** (extending the existing `PatternEngine`, not replacing it):
  - `LATE_RHYTHM`, `RHYTHM_STABLE`, `RHYTHM_UNSTABLE`
  - `FRAGMENTED`, `DEEP_FOCUS`, `SWITCHING`, `REPEATED_CHECKING`
  - `MORE_ACTIVE`, `LESS_ACTIVE`, `SEDENTARY_STRETCHES`
  - `EVENING_DIGITAL_UP`, `REST_DISRUPTED`, `REST_IMPROVING`
  - `TIME_RETURNED`, `RECOVERY_AFTER_CHANGE`, `BALANCED`, `SATURATED`
  - `USUAL_OFFLINE_WINDOW_LOST` (what did the phone replace)

### 6.4 `LifeState` (cached in `life_snapshots`, one per day)
- **States:** `primary` ∈ {CALM, RESTORATIVE, ACTIVE, FOCUSED, FRAGMENTED, DIGITALLY_HEAVY, LATE_RHYTHM, RECOVERING, UNSTABLE_RHYTHM, BALANCED, FORMING}.
- **Root, trunk and branches:**
  - `rootStability` 0..1: slow EMA, recovery foundations;
  - `trunkStability` 0..1: slow EMA, overall rhythm;
  - `branches`: domain → {GROWING, STABLE, QUIET, MORE_ACTIVE, RECOVERING, UNKNOWN}.
- **Today, season and atmosphere:** `leaf` (today's leaf type), `season`, `seasonSince`, `atmosphere`.
- **Meta:** `confidence`, `completeness`, `evidenceCount`.
- Every field is nullable or UNKNOWN when unknown. Nothing is fabricated.

---

## 7. Algorithms

### 7.1 Personal baseline
- **Method:** robust median and MAD per signal and day type. Weekday and weekend are kept separate once each has ≥ 5 days, and merged before that.
- **Deviation:** `z = (current7 − median30) / max(1.4826·MAD, floor)`, with a per-signal floor so tiny baselines don't explode.
- **Windows:** 3, 7, 14, 30 and 90 days, as asked for. The 90-day window comes from `life_days`.

### 7.2 Persistence and change speed (temporal realism)
- **A signal is "persistent"** when |z| ≥ 1 on k of the last n comparable days.
- **Defaults** (configurable, tested):
  - 1 day changes nothing;
  - 3 of 4 is subtle;
  - 5 of 7 is visible;
  - 7+ of 10 is established.
- **Smoothing:** roots and trunk move by an exponential moving average, α = 0.12 per day for roots and 0.08 for the trunk.
  - So one bad night moves roots by 12% of the gap at most, and only if the night was "persistent".
  - 7 disrupted nights produce a visible change; 7 good nights gradually restore it.
- **Visual clamp:** visual intensity = clamp(magnitude × persistence × confidence × relevance, 0, 1).

### 7.3 Confidence
- **Formula:** `confidence = dataQuality × persistence × signalAgreement × baselineStability × evidenceStrength`, mapped to the existing `Confidence` enum.
- **Days needed:** fewer than 3 days gives at most LOW; 7 days gives at most MEDIUM; 14+ days with a stable baseline can be HIGH.
- **Contradiction:** contradicting signals reduce agreement. For example, "late rhythm" alongside a stable rest window lowers confidence in a rhythm shift.

### 7.4 Correlation is not causation
- **Associations:** two signals moving together on ≥ 5 of 7 days produce an `Association`, worded only with "coincided with", "appeared alongside" or "may be related".
- **Causal wording** requires an `EvidenceRegistry` entry marked CAUSAL plus a user-specific experiment result. In practice it is never shown in v1.

### 7.5 Season engine (behaviour, not calendar)
- **Seasons:**
  - **SPRING:** positive trend in ≥ 2 signals, persisting ≥ 7 days.
  - **SUMMER:** stable and active (rhythm stable, activity or focus at or above baseline), ≥ 10 days.
  - **AUTUMN:** a pattern is changing (any established pattern flips direction), ≥ 7 days.
  - **WINTER:** low behavioural energy (activity, focus and variety all below baseline), ≥ 10 days.
- **Hysteresis:** a new season needs its condition to hold for `minPersistence` days, and the season can't change again for 7 days.
- **Never** mapped to mental-health language. Tested.

### 7.6 Atmosphere engine
- **States:** CLEAR, SOFT_CLOUD, WIND, MIST, STILL, SUNRISE, SUNSET, NIGHT, RESTLESS_NIGHT.
- **Time of day:** sunrise, day, sunset and night come from real solar time.
- **Behaviour overlays, each with persistence:**
  - **Wind:** switching z.
  - **Mist:** fragmented, repeated checking.
  - **Still:** deep focus.
  - **Restless night:** late-night z, persistent.
- **Never** storms for screen time.

### 7.7 Life state engine
- **Pure function:** (LifeDays, baselines, patterns, evidence, completeness, time) → LifeState, with every input traceable.
- **Work-heavy weeks:** high Work-category time with low switching and a stable rest window give FOCUSED/BALANCED, not DIGITALLY_HEAVY. This is tested against the demo "work-heavy week".
- **Social time:** Communication or Social time is never treated as distraction by itself.

### 7.8 Time-returned engine
- Builds on `LifeMinutesCalc`.
- **Returned** = this window's phone-free waking time minus the personal baseline for the same window (for example, evenings 6–11 PM), only if it persists over ≥ 3 comparable days.
- **"Returned to what"** is attributed only to measured activities in that window: steps or active minutes (if permitted), a long focus stretch in a Learning or Work app, an earlier rest window. The rest is unattributed: "returned to life".

### 7.9 "What did your phone replace?"
- Finds the user's **usual phone-free window** from baseline Life Minutes (for example, 7–8 PM away on ≥ 70% of days).
- If, on ≥ 4 of the last 7 days, digital activity filled that window, it says:
  > "Your usual quiet 7–8 PM stretch didn't appear on most recent evenings, while phone activity rose then."
- Only when the evidence holds; no accusation.

### 7.10 Rest window estimate
- **Method:** the longest gap between SCREEN sessions that starts after 8 PM and ends before 12 PM the next day, at least 3 hours long.
- **Outputs:** start, end and length, plus consistency (MAD of the start and end times over 7 and 14 days).
- **Label:** always "estimated from phone inactivity". It is not compared to sleep guidance unless confidence is MEDIUM or higher, and then only as context.

---

## 8. Evidence model

**`EvidenceRegistry`** is static, versioned data, kept out of the UI code. Each entry has:
- `id`, `domain`, `claim`, `population`;
- `strength` ∈ {ESTABLISHED_GUIDANCE, ASSOCIATION, POSSIBLE, USER_OBSERVATION, UNKNOWN};
- `source`, `allowedLanguage[]`, `disallowedLanguage[]`, and `requires` (min confidence, min days, signals).

**Initial entries** (sources to be re-verified before release; wording stays population-level):

| Id | Domain | Claim | Strength | Source |
|---|---|---|---|---|
| SLEEP_ADULT_DURATION | SLEEP | Adults generally need 7 or more hours of sleep per night | ESTABLISHED_GUIDANCE | CDC; AASM/SRS consensus (2015) |
| SLEEP_REGULARITY | SLEEP | Regular sleep timing is associated with better outcomes | ASSOCIATION | Peer-reviewed reviews on sleep regularity |
| EVENING_SCREEN_SLEEP | SCREEN_USE | Evening screen use is associated with later and shorter sleep, more consistently in young people | ASSOCIATION | Systematic reviews and meta-analyses |
| ACTIVITY_ADULT | PHYSICAL_ACTIVITY | Adults: 150–300 min of moderate activity per week | ESTABLISHED_GUIDANCE | WHO 2020 guidelines |
| SEDENTARY_LIMIT | SEDENTARY | Limiting and breaking up sedentary time is recommended | ESTABLISHED_GUIDANCE | WHO 2020 |
| FRAGMENTED_ATTENTION | DIGITAL | Frequent interruptions are associated with lower task focus | POSSIBLE | Interruption/attention research |

**`HealthLanguagePolicy`** gates every health-adjacent sentence through four types:
- OBSERVATION: "Your phone was active later than usual."
- ASSOCIATION: "This coincided with a shorter rest window."
- POSSIBLE IMPACT: "That pattern may affect how rested you feel."
- GUIDANCE CONTEXT: "Guidance for adults is 7+ hours."

A test-enforced deny-list covers "addict", "unhealthy", "damage", "years lost", "you have", "depress", "disorder", "wasted" and "bad habit".

Medical questions point to professional care.

---

## 9. Data completeness

- **FULL:** Usage access is on, ≥ 20 measured hours today, and ≥ 7 days of history.
- **PARTIAL:** measuring, but less than that.
- **LIMITED:** notifications only (no Usage access). It says: "This view currently reflects notification behaviour, not full phone usage."
- **INSUFFICIENT:** fewer than 2 days. It says: "Your picture is still forming." **The tree is a sapling** (see §11, idea 1).

---

## 10. The tree: visual mapping (every visual has a data basis)

| Visual | Driven by | Speed |
|---|---|---|
| Overall form, growth | `completeness` and days of history (seedling → sapling → tree) | Weeks |
| **Roots** depth, spread and steadiness | Rest-window consistency, late-night z (inverse), routine stability | EMA α 0.12 |
| **Water table** under the roots | Rest-window length vs the user's baseline (estimated) | Daily, smoothed |
| **Trunk** straightness and texture | Rhythm stability, fragmentation (inverse), balance | EMA α 0.08 |
| **Growth rings** (tap trunk) | One ring per completed week or month: width = stability, grain = fragmentation | Permanent history |
| **Branches** (Work, Learning, Body, Rest, Connection, Creation, Digital, Personal) | Category minutes vs baseline over 14 to 30 days. UNKNOWN branches are drawn faint and labelled. | Weeks |
| **Leaves** = days (last 30–90) | Leaf type from the day's signature: stable, focused, active, connected, digitally heavy, fragmented, recovery, mixed. No good or bad colours; shapes and veins differ. | Daily |
| **Leaf shape** | The day's 24-hour rhythm becomes the vein pattern ("your day's fingerprint"), deterministic | Daily |
| **Fallen leaves → soil** | Fragmented or disrupted days fall and compost into soil richness, which later feeds growth (recovery narrative, non-judgmental) | Daily |
| **Blossoms / buds** | An experiment grafts a bud on its branch; an ESTABLISHED recognition blooms | On evidence |
| **Fireflies** at dusk | Returned time: one firefly per 10 minutes, attributed or not | Daily |
| **Season** (palette, leaf density, blossom) | SeasonEngine with hysteresis | ≥ 7 days |
| **Atmosphere** | Real solar time, plus behaviour overlays (wind, mist, still, restless night) | Persistent only |
| **Shadow** | Real sun azimuth and elevation from the NOAA calculation | Live |
| **Ground vitality** | Steps or active minutes vs baseline (if permitted), else neutral and labelled | Weekly |

**Unique ideas added to the brief**
1. **The tree starts as a seed.** On day 1 there is no fake tree. A seedling grows as Riyo actually learns. Data completeness is visible, which makes "your picture is still forming" honest and beautiful.
2. **Growth rings.** Tap the trunk and the tree's cross-section shows one ring per week or month, read like dendrochronology: wide and even rings for steady periods, tight and grainy ones for fragmented ones. A real, private biography of your attention that only builds up over time.
3. **Leaves are fingerprints.** Each day's leaf is shaped from that day's own 24-hour rhythm, so no two days look alike. Tap a leaf to see that day.
4. **Nothing is wasted.** Fragmented days fall as leaves and become soil that feeds the next growth. It's a recovery story told without judgement.
5. **Experiments graft buds; real change blooms.** Recognition becomes nature, not a badge. For example, "Night Protector, established" appears as a night-blooming flower near the roots.
6. **Fireflies of returned time.** At dusk, each firefly is 10 real minutes returned to life above your own usual.
7. **Your real sun.** The light, shadow and sunrise follow your actual location and season, offline.
8. **Day replay as a time-lapse.** About 20 seconds from sunrise to night: the environment moves with the day's real signals. It ends with one line, "What changed today?"
9. **The life scale is a forest path, not a countdown.** In the 100-year view, each year is a ring on a long path, with the current year softly lit. No remaining-life maths, ever. Age is optional; without it the path is generic.

---

## 11. Main page (Phase H design)

**Layout**
- **Header:** "Life Tree", with a Settings icon at the top right (the same control is added to Home, Spaces and Srio).
- **The tree:** about 70% of the screen, the hero.
- **One sentence below it,** for example "Your evenings have been quieter this week.", with a subtle "See what changed".
- **Zoom chips:** Life · Year · Month · Week · Day, as a pinch or a chip row.
- **Replay:** a small ▷ "Replay today".
- **Empty space is intentional.**

**Interaction (taps open a bottom sheet, not cards)**
- **Roots:** recovery and rest window.
- **Trunk:** rhythm and growth rings.
- **Branch:** that life domain.
- **Leaf:** that day.
- **Sky:** digital weather.
- **Season badge:** the longer trend.

---

## 12. Privacy model

- **On the device only.** Aggregates only; no message text, OTPs, amounts or names.
- **Location is optional.** It is a rounded latitude and longitude for sunrise only and is never logged as a trail.
- **Steps are optional.** They are counted per hour.
- **Controls:**
  - pause measurement (existing);
  - "Clear Life Tree history" (wipes `life_days`, `life_snapshots`, records and recognitions);
  - "What data Life Tree uses" (a screen listing each signal and its source);
  - Android permissions.
- **Retention:** follows Behaviour history (180 days, or 2 days if the user turns history off). Raw sessions stay at 14 days.

---

## 13. Database migration plan (v11 → v12, additive)

| Table | Purpose |
|---|---|
| `life_days` | Daily aggregate (§6.1), derived. Written once per completed day plus "today so far". |
| `life_snapshots` | Daily cached LifeState: season, root and trunk stability, leaf type, atmosphere, confidence (for rings and history). |
| `life_records` | Personal bests (user vs self): longest focus, quietest evening, most consistent rest window, longest phone-free stretch, most returned. |
| `life_recognitions` | Recognition: id, state ∈ DISCOVERED / PRACTICED / ESTABLISHED / EMBEDDED / INACTIVE, evidence and dates. |

- The plan reuses `behaviour_experiments` (no new experiments table) and computes baselines (no baseline table).
- **Migration test:** create v11 with data, migrate, validate, and check counts.
- **Backfill:** on the first run, `life_days` is backfilled from `behaviour_days` and `usage_days` (180 days). The rest-window fields only cover the last 14 days, because sessions expire after that. This is stated in the UI.

---

## 14. Test plan

New test classes:
- `LifeDayAggregatorTest`, `BaselineEngineTest`, `LifePatternEngineTest`, `ConfidenceEngineTest`;
- `SeasonEngineTest`, `AtmosphereEngineTest`, `TimeReturnedEngineTest`, `RestWindowTest`;
- `EvidenceRegistryTest`, `HealthLanguagePolicyTest`, `DataCompletenessTest`;
- `LifeStateEngineTest`, `LifeTreeRenderModelTest`, `LifeTreeInteractionTest` (Robolectric);
- `LifeTreeMigrationTest`, `LifeTreePrivacyTest`, `SolarTest`, `DemoWeeksTest`.

All 15 required cases are covered, including:
1. One bad night causes almost no change.
2. Repeated late nights shift the atmosphere gradually; improvement restores it gradually.
3. Without Usage access, there is no screen data (LIMITED).
4. Taps are never unlocks.
5. A single heavy day produces no warning.
6. A work-heavy week is not "unhealthy".
7. Social time is not distraction.
8. No invented steps or sleep.
9. Cautious wording is enforced by the deny-list.
10. Weekday and weekend baselines are separate.
11. Render is deterministic: the same LifeState gives the same render model.
12. Animation never feeds the calculations.
13. Clearing history actually deletes the data.

**Demo datasets** (labelled demo, never shown as real): restorative, fragmented, work-heavy, recovery. `DemoWeeksTest` asserts that they produce distinct LifeStates and render models, and that work-heavy is not FRAGMENTED or DIGITALLY_HEAVY.

---

## 15. Device validation plan (minimum 7 days, preferably 14–30)

**Daily checks**
- A counts-only dump of `life_days` and `life_snapshots`: coverage, completeness, rest window start and end, confidence, season, atmosphere. No content and no screenshots of private screens.
- Battery: the Life Tree page open for 5 minutes; the frame rate and that animation stops when the app is in the background.

**Acceptance**
- On day 1 the tree is a seedling with honest "forming" text.
- By day 7 the baseline has formed and the tree differs, with every change explainable from the "See why" sheets.

---

## 16. Implementation order (each phase: build → test → commit → stop if asked)

| Phase | Scope |
|---|---|
| B | `LifeDay` aggregator, rest-window estimate, solar calculation, completeness. Optional step counter and coarse location (off by default). Migration v12. |
| C | Daily aggregation job (day rollover plus "today so far") and backfill. |
| D | Baseline engine (windows, weekday/weekend, robust stats). |
| E | Life pattern engine (extends the existing one), associations, confidence, evidence registry, language policy. |
| F | LifeState engine, season and atmosphere with hysteresis, time-returned, "what did the phone replace". |
| G | `LifeTreeRenderModel` (pure, deterministic, seeded per install). |
| H | Static tree UI, Life Tree page, **navigation change (Settings to the top right) plus contract amendment v1.2.** |
| I | Animation (wind, leaves, water, fireflies); lifecycle-paused, about 30 fps, reduced motion. |
| J | Season and atmosphere visuals, real sun and shadow. |
| K | Interactions, bottom sheets, zoom (Life to Day), growth rings, day replay. |
| L | Experiments from Life Tree (reusing Phase 3C), with buds grafted. |
| M | Recognition (blooms) and personal records. |
| N | Real-device validation (7–30 days) and its report. |

### Decisions for the owner before Phase B
1. **Navigation:** amend contract §64 to Home / Spaces / Srio / Life Tree, with Settings at the top right? (This request implies yes.)
2. **Steps:** add the optional ACTIVITY_RECOGNITION permission for the on-device step counter (off until the user taps)?
3. **Sunrise:** optional coarse location (one tap) or the time-zone approximation only?
4. **Age for the life scale:** allow an optional age (off by default; generic path without it)?

### Owner decisions (2026-10-01)
1. **Navigation:** yes. Contract amendment v1.2: the bottom bar becomes Home / Spaces / Srio / Life Tree, and Settings becomes a top-right icon (applied in Phase H).
2. **Steps:** yes, an optional on-device step counter (ACTIVITY_RECOGNITION), off until the user taps.
3. **Sunrise:** optional coarse location (one tap, rounded, never a trail). Without it, an approximation from the time zone, labelled approximate.
4. **Age:** optional, off by default. Without it the life scale is generic. Never a lifespan prediction.
