# DIO prototype — real-data map (Track 9 audit)

Base `cc2630f`. Paths under `app/src/main/java/com/riyo/app/`. Cross-checked with Master's read-only audit
`riyo-ios/docs/master/DIO_PROTOTYPE_AUDIT_2026-10-15.md` (§1.6, §2, §6), which has the full file:line detail.
Nothing below needs a new table, column, permission or engine; every concept is a read-only view.

## What feeds Dio today

| Source | Where | Notes |
|---|---|---|
| Stored notifications (within retention, default 7 days, 1–30) | `NotificationRepository.observeAll()` | the one table every Dio view reads |
| Areas (9 defaults + user areas) | `catalogOf(c)` (`ui/ViewModels.kt`), `SpaceCatalog`, `Category` | Calendar is a default area too; Other only with content |
| Rules, settings, reminders/snoozes | `observeRules()`, `settings.settings`, `observeReminders()` | needed so "coming up" equals Home's (DUETODAY parity) |
| Coverage | `Visibility.state/headline` + `rememberNotificationAccess()` + `RiyoNotificationListener.connected/lastAliveAt/reconciling` | same rule as Home (V4 D9) |
| Gaps | `c.visibility.observePeriods()` (`CentreViewModel.gaps`) | not on the landing yet (candidate for the dashboard) |
| Daily counters (90 days) | `observeStatsSince()` (`SignalViewModel`) | received per day, beyond retention |
| Event ledger (90 days, content-free) | `event_ledger` via `LedgerViewModel` / `LifeLedger.month` | kind, stage, app, dates, updates, done |

The rev 2.6 Dio tab uses `SpioViewModel` (areas → `SpaceLenses.build` → `SpioMap.nodes`) and `SignalViewModel`
(`NotificationSignal.of`), i.e. two reads of `observeAll()`. The prototype landing uses one (`dioSourceFlow`).

## Per concept

| Concept | Real data available | Read-model to use | Honest limits |
|---|---|---|---|
| **Areas** (landing world, area page) | per area: kept count in period, 24 hourly / 7 daily counts, state ACTIVE/STEADY/QUIET/EMPTY, lens headline, stats ("3 transactions"), volume, noise % | `SpaceLenses.build`, `SpioMap.nodes`, `SpaceDetailViewModel` (threads per area) | zero ≠ quiet (W-03); lens lines include W-16 "Busier/Quieter" and W-17 "waiting on you" (REVISE) — don't show them verbatim |
| **Today / week** | last 24 h / 7 days, same window as Home | `DioSource.within(period)` | "today" = last 24 h (existing convention) |
| **Held quietly** | `!needsAttention && level.isFiltered` count; list via `space/FILTERED` | `SpioViewModel` formula | "Nothing needed holding" is W-05 REVISE |
| **In progress / active** | live events (ride, food, delivery, trip, stay, return, service, application) with stage and path; coming-up dues/appointments (OD-1 windows, snoozes honoured) | `LiveEvents.of` (caps at 4, drops settled/stale), `AttentionInputs.comingUp` | uncapped list needs a new read-only function for Situations (don't change `LiveEvents.of`) |
| **Situations** | Communication Threads (`CommunicationThreads.derive`, states NEW/ACTIVE/PERSISTENT/REACHED/SETTLED/LAPSED), Event Threads (`EventThreads.link`, stage, status, `isSettled/isStale`), Obligations (`Obligations.Index`, windows), attention instances (`instanceId/instanceEnd`) | new read-model in `ui/dio/situations/` | no detectors for Travel/Work Request/Invitation/Commitment as types (rev 2.6 :459); no "needs you" labels (V4:340) |
| **Threads** | conversation threads (one person/chat in one app) and event threads (one real-world thing) | `ThreadResolver`, `CommunicationThreads`, `EventThreads`; existing `ThreadScreen` (`thread/{tid}`) | **nothing groups across kinds/apps** (a "trip" made of flight + hotel + cab): show the PROPOSED empty state, never infer (AM-7) |
| **Changes** | stored `instanceEnd` SUPERSEDED / EVENT_SETTLED; event stage sequences (`EventThread.stages/progress`); alert stages (gate change, delay, cancelled, meeting moved); OD-1 amount/deadline updates in place; Home's `lastSeenAt` | new read-model in `ui/dio/changes/` | within retention only; never an absence-as-change; name collides with Fio's `ChangeRepository` (experiments) — use `DioChanges…` in code |
| **Archive** | History filters Handled / Not important / Expired / Kept quiet (`History.select`); settled event threads; `event_ledger` done events (90 d) | `History`, `EventThreads.isSettled`, `LifeLedger` | no signed basis for "Archive" (rev 2.6 :379, :673); passive dispositions are never "handled" (V4:78) |
| **Life ledger** | month of real-world events from `event_ledger` | `LedgerViewModel` | W-75 "went quiet" REVISE |
| **History** | every kept item within retention, filters, search | `HistoryViewModel` | W-09 subtitle REVISE |
| **Obligations** | dated bills/EMIs/card dues, T-3…T-0, overdue | `Obligations`, `ComingUp` | NOW placement is Home's (#48, OD-1) |
| **Signal** | received / surfaced / held quietly / not important; by area; 30 days per day | `NotificationSignal.of`, `SignalViewModel` | counts need coverage context (W-01, O-1) |

## Home (boundary stream)

Home = `HomeScreen.kt` + `HomeViewModel` (`ui/ViewModels.kt:157-408`) + `HomeFlow`/`HomeFlowUi`/`HomeSurface`/
`HomeUiState`. Owner direction for the prototype: Home keeps a calm NOW. Narrowest form consistent with #48 is Master's
AM-4: planner NOW stays on Home as compact lines; NEXT/LATER objects (coming up, further ahead, open requests, events
not in NOW, people waiting) move to Dio › Situations, never labelled "needs you". What would move (not done in this
stage): Home's NEXT and LATER bands, the live-event tracks not in NOW, the "Coming up" pair, and the notification
signal line. Pinned by `HomeFlowTest`, `HomeV3Test`, `Od1ObligationTest`, `DueTodayParityTest`,
`SharedAttentionCountTest`, `WidgetCountParityTest`, `RiyoUiTest` (Home "NOW", "Handled").

## Design references found

- `docs/design/home-valley/` (approved Gate 8, Home only): `calm.png`, `needs-you.png`, `night.png`, `icons.png`,
  `riyo-valley-v2.html`. Used for the visual language. Lower Home layout in those mockups is explicitly NOT approved.
- `docs/RIYO_DESIGN_SYSTEM.md`, `RIYO_BRAND_GUIDELINES.md`, `RIYO_ICON_SYSTEM.md`, `RIYO_COMPONENT_LIBRARY.md`.
- No Dio/Orbit design artifact exists (rev 2.6 §6, G0 §6; D4 OPEN). `riyo-ios/design/` holds only fonts. No owner
  concept images reached this stage.

## Tests that pin the Dio tab

`RiyoUiTest.spacesAreStatisticsFirst` (Dio shows text containing "notifications"; no message text) and
`navigationReachesEveryTopLevelScreen` (Dio shows "Your digital world, at a glance.", no old names, Riyo's glyph, no
Settings icon). The prototype landing keeps all of these true without editing the tests. `ScreenTourShots`
(`SpioTourShots`) run only with `-Driyo.screens=true`. `SpioMapTest` tests the unchanged `SpioMap` engine.
