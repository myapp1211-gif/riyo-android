# Riyo — Product Contract v3 → engineering gap audit

**Codebase:** commit `7044171` (0.31.0, includes the Phase 2+3 Home / Centre work, verified: 871 tests, lint 0 errors).

**Reference:** Product Decision Log v3 and Contract v3.

**Method:** static read of entities, DAOs, repositories, engines, services, manifest and UI. **No code was changed for this audit.** Where only a device can tell, it is marked **E**.

**Status key:** A implemented and verified · B partial · C missing · D conflicts with the contract · E needs runtime/device validation.

---

## A. Executive summary

### What Riyo already does correctly

- **Excluded apps are dropped at capture, not hidden later.** `IngestPolicy.decide` runs before any write; an excluded app is counted without its package name and nothing is stored (`NotificationRepository.ingestLocked`).
- **No cloud.**
  - There is no INTERNET permission.
  - `allowBackup=false`, `fullBackupContent=false`.
  - `data_extraction_rules.xml` excludes every domain from cloud backup *and* device transfer.
- **Event lifecycle is separate and authoritative.**
  - `EventFreshness.status` derives ACTIVE / COMPLETED / CANCELLED / FAILED / STALE from the event's own evidence.
  - STALE is never COMPLETED.
  - The planner drops superseded, settled and stale events from attention (`AttentionPlanner`, tests in `HorizonTest`).
- **Signal removal is recorded with Android's reason** (`SourceRemoval.observe`).
  - Riyo's own removals are kept apart (`CLEARED_BY_RIYO`, `RELAYED_BY_RIYO`).
  - "Read" is never claimed.
- **Trio has real uncertainty machinery** (better than the docs say):
  - `Confidence {INSUFFICIENT_DATA, LOW, MEDIUM, HIGH}`;
  - `Completeness`;
  - `evidenceCount`;
  - an `EvidenceRegistry` with *allowed* and *forbidden* language per claim;
  - patterns capped by baseline size (`LifePatterns`: < 3 days → INSUFFICIENT_DATA, < 7 → LOW cap).
- **Explicit feedback already outweighs passive signals** in both learners (×3 for 👍 / 👎).
- **Lio "places" are merchants from payment notifications, not GPS.** The only location use is one coarse last-known position, rounded to 0.1° (~11 km), for sunrise and sunset in Trio. It is opt-in.

### The 5 most important gaps

1. **D: "Nothing needs you" is shown while Riyo is blind.**
   - The Home surface prints `Horizon.centre` regardless of `ListenerHealth`.
   - With access off or the listener disconnected, Home shows the access or health card *and* the calm all-clear under the sky.
   - Blind periods are not recorded, so no gap is ever acknowledged.
2. **D: Passive signals become HANDLED.**
   - `AttentionLifecycle.effectiveState` turns *any* source removal into an effective HANDLED, with basis INFERRED: tap, swipe, bulk clear, app clear, `SEEN_IN_APP`, a relay tap or swipe.
   - The exceptions are Riyo's own removals and things that outlive their notification.
   - The basis is kept, but the state, the History filter and Spio's "Handled" count all say *handled*.
3. **D: Raw identifiers are stored outside retention and survive "Erase everything".**
   - `source_days.source` = `s:<pkg>:<raw sender or chat name>` (phone numbers unmasked), never pruned.
   - DataStore `noticed_declined` holds `p:s:<pkg>:<raw sender>`, observed on the test phone as phone numbers in plain text, never pruned. "Erase everything" says "Settings are kept".
   - Usage history, experiments and DataStore are also not cleared by "Erase everything".
4. **C: No blind-state trust notification, and no record of visibility over time.**
   - Liveness is a process-local static (`RiyoNotificationListener.connected`, null = unknown, and unknown is treated as OK) plus "no notification for 12 h".
   - Neither is recorded, so blind duration can't be measured or acknowledged.
5. **D: Relay counts on the launcher (#9).**
   - Riyo's alert and bundle notifications call `setNumber(count)` on badge-enabled channels, which gives an unseen-count badge.
   - The relay itself (Riyo originating many notifications) is **not in the Decision Log**; I-6 says the trust notification is the only notification Riyo originates *about itself*. Needs a product ruling (L1).

### The 5 highest-risk unknowns (need a device)

1. **Silent listener death on ColorOS, MIUI, One UI.** Does `onListenerDisconnected` fire, or does the process just die?
2. **Whether Dual Apps / work-profile notifications reach the listener**, and how they collide (identity is package-only).
3. **Relay alert behaviour:** sound and pop-up, tap-to-chat on Android 15 (background-activity-start rules), reconnect recovery.
4. **Whether `ActiveNotificationCache` tap actions survive process death:** they don't persist by design, so the launcher fallback rate matters.
5. **Play policy for this listener use and the Data Safety answers.** Content *is* stored locally; see C.

---

## B. Product contract vs code matrix

| ID | Requirement | Current implementation | Status | Evidence | Risk |
|----|---|---|---|---|---|
| 1 | Never fabricate; no engagement mechanics | No streaks, scores or "open Riyo". Opt-in focus nudge and calm summary exist (user-scheduled). | A | `Outside.kt` FocusNudge (user plans it), Digest (opt-in) | Low |
| 1b | Never claim "read" because an app opened | Never says "read". It does say "Handled" (inferred) and "You opened X after it arrived". | B | `AttentionLifecycle.note`, `SeenInApp` | Med |
| 1c | Never claim an event completed because the notification left | Event status ignores signal removal | A | `EventFreshness.status` uses stage + evidence time only | Low |
| 2 | Five worlds visible; Lio "Log a moment" day one | Five tabs; Lio log available whether or not Lio's questions are on | A | `RiyoApp.topLevel`, `LioScreen` "log" item | Low |
| 2b | Trio limited, evidence-based | Confidence / completeness / evidence registry. But the mood falls back to **"Calm"** when no pattern is found (absence ≠ calm), and the Home Trio glimpse shows the mood without its confidence. | B | `LifeStateEngine.mood` `else -> CALM`; `HomeGlimpses` | Med |
| 3 | QUIET vs DEGRADED / BLIND; no all-clear when blind | "Nothing needs you." is printed whenever the pulse is STILL; health is shown as a separate card | **D** | `Horizon.of` centre; `HomeScreen` `quiet` ignores `health`; `AttentionSurface` always prints the centre | **High** |
| 3b | Blindness from liveness / permission evidence, not zero notifications | NO_ACCESS (permission) ✓ · DISCONNECTED only if the static flag is false in this process · SILENT = no capture for 12 h (a zero-notification heuristic) | B | `ListenerHealth.check` | High |
| 3c | Acknowledge the gap after blindness | Nothing recorded; on recovery Home returns silently to quiet | C | no blind-period store; only `pilot/health.log` connect / disconnect lines | High |
| 4 | One trust notification on loss of visibility | Does not exist | C | no post in the listener's disconnect path | Med |
| 5 | SIGNAL lifecycle POSTED / UPDATED / REMOVED | POSTED = row; UPDATED = a new row per new content (same key; dedupe by key + hash within 6 h); REMOVED = `shadeReaction` + `removedFromShade`. Not a named state machine. | B | `ingestLocked`, `recordSourceRemoved`, `markShadeReaction` | Low |
| 5b | EVENT lifecycle authoritative; terminal / stale leaves NOW | Yes (planner filters superseded / settled / stale; `Horizon.isNow` excludes done). CREATED / UPDATED / UNKNOWN are implicit. | A / B | `EventThreads`, `EventFreshness`, `AttentionPlanner` | Low |
| 5c | ATTENTION lifecycle as its own instance | Instance = a stored notification row (thread actions apply to all rows). States: OPEN / HANDLED / DISMISSED stored, EXPIRED derived, inferred HANDLED derived. | B | `AttentionState`, `AttentionLifecycle` | Med |
| 6 | Handled = explicit only; passive must not become HANDLED | Passive removal → effective HANDLED (basis INFERRED). `SEEN_IN_APP` (app visit ≥ 3 s) → HANDLED for every waiting item of that app. | **D** | `effectiveState` → `handledAtSource` → `clearedAtSource` | **High** |
| 6b | Handled must not suppress the whole event | Handled applies to rows; a later stage arrives as a new row (OPEN). The event stays governed by event logic. | A | rows per notification; `EventThreads` | Low |
| 6c | "Meaningful transition" defines a new instance | Today *every* new notification row is a new instance (no notion of meaningful vs minor). The relay's 5-min per-chat limit is the only damping. | C | — | Med |
| 7 | Explicit > passive in learning | `behaviorAdjustment`: 👍 / 👎 ×3, opens / handled / dismissed ×1. `RelevanceModel`: 👍 +3, 👎 −3, Handled +1, Dismissed −2, quick open +1, swipe −1, untouched for a day −0.3. | A / B | `PriorityEngine.behaviorAdjustment`, `RelevanceModel.signal` | Med |
| 7b | Don't assume Handled = important | **Both learners treat Handled as positive** (+1). Inferred HANDLED is not stored, so it doesn't teach (good). | B | as above | Med |
| 7c | Passive signals must not teach falsely | `SEEN_IN_APP`, relay taps and swipes don't teach (`teaches` = shade OPENED / DISMISSED only). But **`RelevanceModel` counts relayed-and-seen items as "untouched" → −0.3 after a day**: a quiet negative from a passive path. | B | `RelevanceModel.signal` `else -> {}` then the untouched branch | Med |
| 8 | Provenance OBSERVED / INFERRED / CONFIRMED, confidence | **Not a shared model.** Pieces exist: attention `Basis` (CONFIRMED / INFERRED / TIME), Trio `Confidence`, People and Lio `source` + `confidence` + `confirmationSource`, priority `Reason` codes, Lio candidate evidence and strength. Home flow objects and the Home observation carry none. | B | `AttentionLifecycle.Basis`, `LifeSnapshotEntity.confidence`, `PersonEntity.source/confidence`, `LioMemoryEntity.confirmationSource` | Med |
| 9 | Spio = aggregates; must not claim handled / useful | Spio's "Your signal" shows **Handled** including inferred ("…or as Android reported"). Spio also shows "Needs you" (Home's job). | **D** | `NotificationSignal.handled` = `effectiveState == HANDLED`; `SignalUi` copy; `SpioScreen` "needs" item | Med |
| 10 | Centre = items, search, history, why, learning, recovery, forget | Search ✓, history ✓, learned + Forget ✓, rules + undo ✓, modes ✓, settings ✓, suggestions ✓. "Why" exists on item detail (`Explainer` reasons). **No "what did I miss" view, no "recover a quieted item" action.** | B | `NotificationCentreScreen`, `HistoryScreen`, `LearnedScreen`, `LearningScreen` | Med |
| 11 | Pages = experience + in-context correction; Settings = configuration | Matches: Handled / Not important / menu on items; Space and app rules in Settings | A | `FlowActions`, `CardMenu` | Low |
| 12 | Storage audit | See C | — | — | — |
| 13 | Search honest about what is stored | **Content is stored and searched** (title, text, sender, app), within retention (default 7 days, 1–30). Expired codes are masked in display and search. | A (fact) | `History.select`, `NotificationEntity.title/text` | Med (disclosure) |
| 14 | Per-world permission states | Home: access card + health card. Srio: setup card when usage access is off. Trio: a line ("only knows your notifications"). Spio / Lio: no explicit missing-permission state. Not treated as DEGRADED. | B | `SrioSetup`, `TrioScreen`, `HomeScreen` cards | Med |
| 15 | Lio: no location now; check whether a place concept exists | Place = merchant from UPI or payment text (`Places.key(merchant)`), plus calendar. No GPS for Lio. | A (fact) | `LioEngine` lines 75, 221–256 | Low |
| 16 | Trio statements traceable | Explanations carry a source line and a confidence (`PartExplanation`). The mood label has no per-claim evidence pointer. | B | `LifeExplain`, `Evidence.kt` | Med |
| 17 | Time-correlatable worlds | Epoch ms everywhere (notifications `postedAt`, usage sessions, Lio start / end + `createdAt`). Day keys use the **zone at write time** (`daily_stats`, `source_days`, rollups). The chat message's own time (`messageAt`) is used for dedupe but **not stored**. | B | `dayKey()`, `Ledger.sourceDays`, `NotificationEntity` | Low / Med |
| 18 | App identity: package, label snapshot, profile | Label snapshot at capture ✓ (`appName` column). Package-only identity. **User / profile not modelled** (only implicit in `sbnKey`'s leading user id). Dual-app / work-profile notifications from the same package are merged. Icons and labels resolve for the current user only. | B | `NotificationEntity`, `AppIdentityResolver` | Med |
| 19 | Riyo-originated notifications | Six kinds; see the list after this table | B / D | `Outside.kt`, `RelayPoster.kt` | Med |
| 20 | Package visibility | No `QUERY_ALL_PACKAGES`. `<queries>` = launcher intents + Health Connect. Exported: `MainActivity` (launcher; external extras allow-listed by `LaunchRoute`), listener (permission-protected), QS tile (permission-protected), widget, Health rationale + alias. | A (fact) / E (policy) | `AndroidManifest.xml` | Med |
| 21 | Onboarding explains storage, permissions, background, OEM | Explains purpose, on-phone processing, "no internet". Says "Cards show… never message text", but **never says message text is stored on the phone for N days**. No OEM-specific guidance (only a generic battery row in Settings → System). | B | `OnboardingScreen`, `SettingsScreen` reliability | Med |
| 22 | Cold start honest | Learning needs ≥ 5 signals (priority) and evidence ≥ 4–6 (Noticing). Habits ≥ 7 measured days. Trio FORMING until completeness. Glimpses are hidden without data. But Home's Trio glimpse shows **"Calm"** as soon as a full day exists with no pattern. | B | thresholds cited | Low / Med |
| 23 | Home | See H | — | — | — |
| 24 | Srio real vs derived | Real: usage events → sessions → days (screen time, unlocks, checks, switches, quiet / focus stretches, 24 h hour bins). Derived: patterns, rhythm. Experiments are user-created. Missing usage access → setup card. | A / E | `BehaviourRepository`, `SessionBuilder`, `SrioScreen` | Low |
| 25 | Navigation | See G | — | — | — |
| 26 | Debug simulation | Unit / Robolectric: synthetic `RawNotification` ingest, removal reasons, events, stale, promotional, excluded apps, relay decisions, seen-in-app, access on / off (`Settings.Secure`). On device: demo data only. **No on-device injector, no listener-loss simulator.** | B | `Fixtures`, `DemoData`, `RelayRepositoryTest`, `NotificationLifecycleTest` | Med |
| 27 | Local quality metrics | `daily_stats` (captured, grouped, ignored-by-policy, quieted-by-mode, surfaced-despite-mode, filtered at source…), `rule_log` (corrections + undo), `corrections`, `expectedLabel` accuracy (Diagnostics), `pilot/health.log` (connect / disconnect, relay kind and outcome), `pilot/usage.tsv` (opens / minutes / screens). **Blind duration and recovery of quieted items are not computed.** | B | `StatsDao`, `PilotLog`, `ValidationMetrics` | Low |
| #9 | No unseen-count badge anywhere | Relay alert and bundle `setNumber(count)` on channels with badges → launcher count. The in-app glyph dot has no count. | **D** | `RelayPoster` `setNumber`, `setShowBadge(true)` | Med |
| #28 | Clean system-app treatment | Capture skips ongoing, summary, foreground-service, transport / progress / service / system categories. No package-level "system app" model. | B | `shouldCapture` | Low |

**#19: what Riyo posts today**

1. **Relay ALERT**, channel `relay_priority` (HIGH). Tap → `RelayOpenActivity` → the app's cached tap action, else its launcher, else Riyo. Swipe → `RelaySwipeReceiver`.
2. **Relay BUNDLE**, `relay_bundle` (LOW). Tap → `MainActivity` → Centre.
3. **Calm / evening summary**, `riyo_calm_summary`. Tap → Home.
4. **Reminders you set.** Tap → Home.
5. **Focus nudge** (only when you plan Focus in Srio). It has a "Start Focus" action.
6. **Moments you remembered.**

POST_NOTIFICATIONS is declared and requested only through Riyo access. **No trust notification.**

---

## C. Storage / privacy audit

**Database:**

- Room `riyo.db`, version 16, schema exported, migrations 1→16 present.
- **Plain SQLite by default.** SQLCipher encryption is opt-in (`DatabaseStorage`).
- Deleted rows are `DELETE`d with no `secure_delete` or `VACUUM`, so freed pages can remain in the file until reused. **E** to confirm on device.

| Table | What it holds (relevant fields) | Retention / pruning | Cleared by |
|---|---|---|---|
| `notifications` | **raw `title`, `text`, `subText`, `sender`**, package, `appName` (snapshot), `sbnKey` (incl. user id), Android category, `postedAt`, Space, score / level / **reasons text**, event fields (**`eventAmount`, `eventCounterparty`**, due date), shade reaction, attention state, flags | `pruneOld`: `postedAt` < now − retention (default **7 d**, allowed 1 / 3 / 7 / 30) at app start and listener connect | Delete history, Erase everything |
| `reminders` | notification id, time | orphans removed with prune | both |
| `rules`, `rule_log` | package, **sender / conversation name**, Space, label; log 90 d | rules: never; log 90 d | Erase everything |
| `behavior` | per package + **sender / chat key**: counts (posted, opened, dismissed, handled, 👍, 👎), suggestion answer | never (decays only when touched) | Reset learning, Erase everything, Forget (per row) |
| `corrections` | package, sender, Space moves | never | Reset learning, Erase everything |
| `daily_stats` | counts per day (no package) | 90 d | Erase everything |
| `event_ledger` | kind, stage, package, `appName`, times, member ids | **never pruned** (only read 120 d back) | Delete history, Erase everything |
| `source_days` | day, **`source` = `s:<pkg>:<raw lower-cased sender or chat>`**, `label` (masked identity: names as-is, numbers masked), counts | **never pruned** | Delete history, Erase everything |
| `usage_sessions` | package, start / end (no content) | 14 d | Srio "clear history" only |
| `usage_days` / `usage_app_days` / `behaviour_days` | per-day usage aggregates | 180 d (2 d if "keep history" off) | Srio clear only |
| `behaviour_goals` / `experiments` | user-created | never | Srio clear only |
| `life_days` / `life_snapshots` / `life_recognitions` / `step_hours` | daily aggregates, mood, confidence, evidence count, steps | not pruned in code reviewed | Srio clear, Erase everything |
| `people` / `life_moments` | **names, relationship, notes, contact key**, dates (user-entered) | never | Erase everything |
| `lio_candidates` / `lio_memories` | times, **place label (merchant)**, category, ratings, **notes**, evidence summary, phone-active minutes | candidates expire; memories never | Lio forget, Erase everything |

**DataStore `riyo_settings`:**

- name, mode history, retention, switches, relay apps;
- `life_lat` / `life_lon` rounded to 0.1°;
- `forgotten_learning` (habit keys);
- **`noticed_declined` = `p:s:<pkg>:<raw sender>`, phone numbers in plain text (seen on the test phone).**

None of it is pruned. "Erase everything" keeps settings by its own text.

**Files:** `pilot/health.log` and `pilot/usage.tsv`, content-free (event kinds, counts, route names). Not cleared by any reset.

**In memory only:**

- `ActiveNotificationCache` (tap actions);
- `AppLoudness`;
- the relay rate limits;
- the `AppIdentityResolver` caches.

**Privacy gates:**

- `IngestPolicy` (pause, excluded app) before storage;
- `PrivacyPresentationPolicy` for collapsed UI (identity, kind, masking);
- `LearningBoundary` for `BehaviorEntity` only. **Not applied to `RelevanceModel`, `Ledger.sourceDays` or `Noticing`.**

**Backup:** disabled for cloud and device transfer (verified in the manifest and XML).

**Contract conflicts here:** the raw identifiers in `source_days` and `noticed_declined` outlive the retention promise; "Erase everything" is incomplete (usage, experiments, DataStore, pilot files); onboarding doesn't disclose that text is stored.

---

## D. Three-lifecycle audit

| | SIGNAL | EVENT | ATTENTION |
|---|---|---|---|
| Where | `notifications` row: `sbnKey`, `postedAt`, `contentHash`, `removedFromShade`, `shadeReaction`, `reactedAt` | derived on read: `EventThreads.link` → `EventThread(stage, items)` → `EventFreshness.status` | stored `attentionState` (OPEN / HANDLED / DISMISSED) + derived EXPIRED + derived inferred-HANDLED |
| Changes by | listener post / removal; Riyo's tidy / relay (recorded as Riyo's) | new notifications whose text sets a stage | user ✓ / Not important / reopen; the clock; **signal removal** |
| Authority over NOW | — | **yes**: settled, superseded or stale drops out of the planner and Home NOW | yes |

**Interactions, as built:**

- **SIGNAL → EVENT:** none. Correct: removal never completes an event.
- **EVENT → ATTENTION:** a settled or stale event removes its items from NOW regardless of attention state. Correct.
- **SIGNAL → ATTENTION: leakage.** Removal by tap, swipe, bulk, app clear, or seen-in-app makes an item *effectively HANDLED*. The basis is kept (`INFERRED`), but every consumer reads `effectiveState`: Home, History's "Handled" filter, Spio's Handled count, the Centre's "In Riyo", the relay's waiting list.
- **The attention "instance" is the notification row**, not a separate entity. The event thread is the unit only for display. There is no "meaningful transition" rule; every new row is a new instance.

---

## E. Visibility / blindness audit

| Question | How the app knows today | Reliable? |
|---|---|---|
| Notification access granted | `NotificationManagerCompat.getEnabledListenerPackages` (via `rememberNotificationAccess`), checked in the UI | Yes, for the permission |
| Listener alive | `RiyoNotificationListener.connected`: a `@Volatile` static set on connect / disconnect **in this process**. `null` after a process start until Android binds → treated as OK. | **No.** Process death or silent unbinding isn't observed; "unknown" reads as fine. |
| Last observation | `lastCapturedAt` = newest *stored* non-demo notification. Excluded / paused / filtered-at-source don't count; retention can remove it. | Weak proxy |
| Degraded state | `ListenerHealth`: NO_ACCESS, DISCONNECTED, SILENT (> 12 h with no capture) | Partial; SILENT is a zero-traffic heuristic |
| Home quiet | `bands.all { empty } && pulse == STILL`; **health is not an input** | **Conflicts** (I-1) |
| Blind periods / gap | `pilot/health.log` has `listener_connected` / `listener_disconnected` timestamps; nothing reads them | Not used |
| Usage access (Srio, habits, seen-in-app) | `AppOpsManager` check via `behaviour.hasAccess()` | Yes |

---

## F. Learning audit

**Two learners:**

1. **`BehaviorEntity`** counts per app, person and group. They feed `PriorityEngine` (±15 bounded) and `PriorityLearning` suggestions. They are gated by `LearningBoundary` and decay with a 30-day half-life when the row is touched.
2. **`RelevanceModel`** is a Beta–Bernoulli per source with a 14-day half-life, computed on read from stored rows. It feeds `Noticing`, `AttentionScore` and the Ledger's "mattered". It is **not** gated by `LearningBoundary`.

| Signal | Behavior counts | Relevance |
|---|---|---|
| 👍 / 👎 (explicit) | useful / notUseful, ×3 in the adjustment | +3 / −3 |
| Handled ✓ (explicit) | handled +1 (positive) | +1 |
| Not important (explicit) | sets 👎 (−3) and DISMISSED | −3 (👎) −2 (dismissed) |
| Pinned (explicit) | — | +2 |
| Opened in Riyo (passive-ish) | opened +1 | +0.5 if nothing else |
| Shade tap (OPENED) | opened +1 | +1 if quick, else +0.5 |
| Shade swipe (DISMISSED) | dismissed +1 | −1 |
| Cleared by app / bulk | no | no |
| `SEEN_IN_APP` (APP_VISITED-like) | no | **no, then −0.3 as "untouched" after a day** |
| Relay tap / swipe (OPENED / DISMISSED via `markSeenById`) | no | **no** (the reaction is set, but `teaches` isn't used on this path; it then counts as untouched) |
| Event completion | no | no |
| Expired untouched | — | −0.3 |

**Precedence (code):** safety floor > user rules (most specific) > learned adjustment (bounded) > base factors. Learning only adjusts or suggests; a rule needs a yes.

---

## G. Navigation audit

**Graph:**

- **Tabs** (`Nav.tab`: pop to start, save and restore state): HOME, SPIO, SRIO, LIO, TRIO.
- **Secondary** (`Nav.to`, launchSingleTop):
  - Centre (`centre`), reached from the glyph on all 5 worlds and from Riyo's bundle notification.
  - Settings + sections, Learned, Learning (rules), Apps, Modes, Privacy, Access, Profile, Insights, History.
  - `space/{key}`, `notification/{id}`, `thread/{tid}`, Spio signal, Worth, Ledger, Srio experiments, Srio noticed, Behaviour, Lio settings, Trio settings, People, Diagnostics (debug), Onboarding.
- **Dead:** none after `catchup` was removed (0.31.0).
- **Overlap:** Learning (rules + suggestions) vs Learned (habits + people) vs Insights vs Profile. Four screens about "what Riyo knows".

| Journey | What happens |
|---|---|
| Home → Spio → source detail → Back | Spio is a tab (state saved). `space/{key}` is pushed; Back → Spio; Back again → Home (the start destination). |
| Home → Centre → History → item → Back | Back → History → Centre → Home. |
| External: Riyo's bundle notification | `MainActivity` (`singleTop`) + `riyo.open=centre`, allow-listed by `LaunchRoute`. The Centre is pushed on top of whatever stack the task had; Back → that previous screen, or Home. |
| External: Riyo's alert | `RelayOpenActivity` (no UI, `noHistory`, empty `taskAffinity`) sends the app's tap action and finishes. Back from WhatsApp returns to wherever the user was, not to Riyo. **E** on Android 14/15. |
| Riyo's summary / reminder / moment | `MainActivity` → Home. |

**Risk:** `MainActivity` is exported (launcher). Only the allow-listed route is honoured from extras (good).

---

## H. Home audit (0.31.0, data flow)

```
Room notifications ─► HomeViewModel.state (rules, reminders, people, catalog, minute ticker)
                     └► HomeUiModel.build: AttentionPlanner (+ ModePolicy, lifecycles, freshness, threads, AttentionScore)
                         → urgent (planner NOW) · waiting (TODAY + LATER + learned-to-wait) · people · upcoming (ComingUp 7 d)
                           · asks · live (LiveEvents) · held · noticed · digestOffer
HomeScreen ─► HomeFlow.of(...) → NOW / NEXT / LATER bands (≤ 3 + more) ─► AttentionFlow (FlowObjectRow, AppIdentityResolver)
          └► Horizon.of(...) → pulse + centre text ─► AttentionSurface (living sky + path)
          └► signal (NotificationSignal 24 h) · glimpses (HomeGlimpses + Habits) · observation
```

| Question | Answer |
|---|---|
| NOW | urgent threads (planner NOW, safety first) · `LiveEvents` in motion · people waiting · a life moment / Lio card |
| NEXT | `ComingUp` ≤ tomorrow · approaching events · open asks · planner TODAY threads · undated older threads |
| LATER | `ComingUp` after tomorrow (7-day window) · dated planner LATER threads · weekly routines (marked "Riyo noticed") |
| "Nothing needs you" | `Horizon.of` when the pulse is STILL. **Printed even when blind** (gap 1). |
| Listener health | separate card (access / health); **not an input to quiet** |
| Blind periods | not handled |
| Pulse | urgent / critical / live / people counts (not a score) |
| Glimpses | `NotificationSignal` (24 h), today's `DayUsage`, Lio open / memories, Trio mood (≠ FORMING) |
| Offers in attention | **No**. Moved to Centre → Suggestions (0.31.0). |
| Future things future | Yes: LATER requires a due date after tomorrow, or a routine marked as prediction |
| Events current | Yes (freshness, `isNow`, settled / stale filtered) |
| Source identity | App icon + name on every flow object; invites use Riyo's emblem |
| Privacy presentation | Titles come from `ThreadSummary` / `PrivacyPresentationPolicy`. **Sender and contact names are shown as-is** (numbers masked); message text never. |
| Observation evidence | Habits need ≥ 7 measured days, ≥ 70 % of days, ±1 h for ≥ 60 %. Shown as "Riyo noticed" with no confidence wording. |
| Claims stronger than evidence | the blind all-clear; the "Calm" Trio glimpse; "Handled" counts in Spio's signal page |

---

## I. Lio / Trio audit

**Lio**

- **Exists:**
  - Log a moment (manual, `USER_CONFIRMED`-style `confirmationSource`);
  - candidates from payment notifications × phone-quiet windows (+ calendar), with strength, reasons, evidence and expiry;
  - confirm / choose / no / ignore (mute a place after N ignores);
  - rating, meaning, notes;
  - forget.
- **Data:** `lio_candidates`, `lio_memories`.
- **Permissions:** notifications (payments), usage access (phone-quiet windows), calendar (optional).
- **Claims:** a candidate is a question ("Was this a coffee break?"); memories are the user's.
- **Missing:** a shared provenance and confidence enum; per-memory occurredAt vs loggedAt exists (`start` / `createdAt`).

**Trio**

- **Exists:** a living tree from `life_days` (usage aggregates, steps, Health Connect, rest), patterns with Confidence, seasons, recognitions, explanations with an evidence registry, a coarse sun position.
- **Claims:**
  - the mood label (Calm / Fragmented / Digitally full / …);
  - branch states;
  - explanations.
- **Gated:** patterns need ≥ 3 / 7 / 14 days; guidance text needs MEDIUM confidence.
- **Ungated:** the mood falls back to **Calm** with no positive evidence. The Home glimpse shows the mood with no confidence.
- **Permissions:** usage access (core), activity recognition (steps), Health Connect, coarse location (sun). All optional.

---

## J. Runtime validation required (priority order)

1. **Listener lifecycle on the OPPO (ColorOS) and at least one Xiaomi and one Samsung:**
   - kill Riyo, reboot, battery restrictions, revoke and re-grant access;
   - does `onListenerDisconnected` fire;
   - how long until rebind.
2. **Dual Apps / work profile:** do clone notifications arrive; what `sbnKey` user id; collisions in rules and relay.
3. **Relay:**
   - alert sound / silent vs AppLoudness;
   - tap → exact chat on Android 14 / 15;
   - the cached tap action after process death;
   - crash between post and cancel.
4. **Seen-in-app timing:** usage events latency on ColorOS (the 90 s watcher).
5. **SQLite residue after delete:** inspect the DB file (debug build, plaintext) after "Delete history".
6. **Launcher badge** from `setNumber` on ColorOS / One UI.
7. **Package visibility:** labels and icons for apps not matched by the `<queries>` launcher intent (headless apps).
8. **Home quiet vs blind** with access revoked, with the listener disconnected, and after a long silence.
9. **Battery optimisation impact** on 30-min usage collection and listener survival.

## K. Recommended implementation sequence (dependency-ordered; not started)

1. **#8 storage truth first:**
   - prune or mask `source_days.source`, and give it and `event_ledger` a retention;
   - hash or mask the raw identifiers in `noticed_declined` / `forgotten_learning`;
   - make "Erase everything" clear usage, experiments, DataStore learning keys and pilot files;
   - disclose stored text and its retention in onboarding and Privacy.

   This unblocks #21, #48, #7 and #10.
2. **Visibility model (I-1):**
   - persist liveness transitions (connect / disconnect, access on / off, first post after a gap) as content-free rows;
   - make `ListenerHealth` an input to Home quiet;
   - a DEGRADED surface (no all-clear);
   - gap acknowledgement.
3. **Trust notification (#58 / I-6)** on top of step 2, once per loss.
4. **Attention semantics (I-2, I-5) in the algorithm track:**
   - split the inferred states (e.g. SOURCE_CLEARED, APP_VISITED) from HANDLED in `effectiveState` consumers;
   - decide which reduce prominence;
   - define "meaningful transition".

   Then fix the passive negative in `RelevanceModel`, and the Handled valence (#51).
5. **Spio vs Centre truthfulness (#3, #4, #9):** drop "Handled" and "Needs you" from Spio; remove the relay `setNumber` badges.
6. **Provenance / confidence (I-4)** as a shared type, starting with Home objects, the Home observation and the Trio glimpse (no "Calm" fallback without evidence).
7. **Centre "what did I miss" and recovery of quieted items (#10, #23).**
8. **Per-world permission states as DEGRADED reasons (#5).**
9. **Identity:** store the user handle at capture (#27) and the system-app treatment (#28).
10. **Tooling:** a debug notification injector, plus visibility-loss scenarios (#36); local metrics for blind duration and recovery (#41).

## L. Product decisions still required (the code cannot answer these)

1. **The relay vs I-6.** Riyo now originates alert and bundle notifications for relayed apps (built at your earlier request). The Decision Log doesn't mention the relay. Is the relay inside I-6 ("about itself" excludes it), or must it change?
2. **Seen-in-app.** You earlier asked that opening WhatsApp clears it in Riyo. Under I-2 that can no longer mean HANDLED. Should APP_VISITED clear it from *Riyo's notifications* (relay) while staying OPEN in Attention, or only lower its prominence?
3. **Shade tap / swipe.** Tapping or swiping the *original* notification is the user's own action on the source, not on a Riyo attention instance. Should it be HANDLED, a separate SOURCE_ACTED state, or a passive signal only?
4. **Sender names on Home.** `PrivacyPresentationPolicy` shows contact and sender names as-is ("Mom"), masks numbers, and never shows text. Is that the intended "shoulder-safe" level?
5. **Retention for content-free aggregates** (`source_days`, `event_ledger`, usage days 180 d): what period, if any?
6. **#58 recovery reading:** in-app acknowledgement only (as interpreted). Confirm.
