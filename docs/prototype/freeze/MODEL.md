# DIO design freeze — the shared world model (Stream 1)

**Status: PROTOTYPE.** Owner decision OWNER-DIO-DESIGN-FREEZE-1015 (+ addendum OWNER-DIO-FINAL-IMPL-1015). Branch
`dio-freeze-model` from `dio-prototype` @ `a91ca18`. Never merged to main without the owner's review gate.

Code: `app/src/main/java/com/riyo/app/domain/engine/dio/world/DioWorldModel.kt` (contract + `DioWorldModel.of`),
`DioLastLooked.kt` (lastLooked store). Tests: `app/src/test/java/com/riyo/app/domain/dio/world/DioWorldModelTest.kt`.
Paths below are under `app/src/main/java/com/riyo/app/`; `W:` = `domain/engine/dio/world/DioWorldModel.kt`.

## Entry point

```kotlin
DioWorldModel.of(source: DioSource, now: Long, zone: ZoneId, lastLooked: Long?,
                 observation: DioObservation = DioObservation.NOT_PROVIDED): DioWorld
```

`source` is the foundation's one shared read (`ui/dio/DioPrototypeData.kt:55`, `dioSourceFlow`). `observation` is the only
addition to the brief's signature: the Visibility state and the stored periods are Android-side state the screen observes
(`rememberDioCoverage`, `c.visibility.observePeriods(since)`), not part of `DioSource`. Without it the model cannot vouch
for coverage, so everything is `PARTIAL`, never `COVERED` (and the gap list is empty because none was provided, not
because there were none).

## Grammar rules → source

| Rule | Implemented at | Source of truth (read-only) |
|---|---|---|
| **NEEDS_ME** = Home's needs-you set, one situation per Home object, in Home's order | W:227-243 | `ui/HomeFlow.kt:69` (THE definition: `FlowObject.needsYou`); objects built by `ui/HomeFlow.kt:82-148` from `HomeUiModel.build` (`ui/HomeUiState.kt:133-235`) with the inputs `HomeViewModel` uses (`ui/ViewModels.kt:172-211`) and the split `ui/screens/HomeScreen.kt:187-200` uses; replicated read-only in `homeBands` (W:343-355) |
| …which objects need you | — | urgent threads (planner NOW minus learned-wait, `ui/HomeUiState.kt:166-167`, `ui/HomeFlow.kt:106-108`); live events with `alert` (`HomeFlow.kt:181`, `domain/engine/LiveLayer.kt:78`: plan-change stages or phase ACTION_REQUIRED/FAILED); people waiting (`HomeFlow.kt:110-113`, one object); dated items on their due day or overdue (OD-1, `HomeFlow.kt:120-131`) |
| …per area | W:236, W:363-369 | area of the object's lead notification (`leadOf`, W:360) via `SpaceLenses.spaceOf` (`domain/engine/SpaceLens.kt:59`) |
| …never UNKNOWN | W:460-461 | a Home needs-you object is placed by the planner, so it always carries confidence 1 |
| Matching a Home object to an existing situation (for stages and sources) | W:229-235 | EVENT by key (`"e:"+event.key` = `DioSituations.eventKey`, `domain/engine/dio/situations/DioSituations.kt:175`); DUE by lead (`"d:"+leadId`, `DioSituations.kt:221`); THREAD by lead or member id; WAITING never matched. A situation is used once; a second Home object on the same situation becomes its own `h:` situation, so the count stays 1:1 |
| **HAPPENING** = every other open situation, uncapped | W:245-250 | `DioSituations.of` (`DioSituations.kt:124-150`): event threads neither complete nor "Not important" (including "No recent update", `:160-165`), open conversations (`:178-182`), coming-up dated items (`AttentionInputs.comingUp`, all of them, `:145`) |
| …plus Home's other NEXT/LATER objects (open requests, threads) not already a situation | W:252-260 | `HomeFlow.kt:133-144` |
| **UNKNOWN** = a Home NEXT/LATER object no detector typed (no event stage from `EventThreads.stageOf`, no `ExtractedEvent`, not a conversation) | W:449-461 | confidence 0; interpretation "Riyo can't tell what this is about." |
| **SETTLED**: an event at a terminal stage | W:262-270, W:501-521 | DioArchive's rule (`domain/engine/dio/archive/DioArchive.kt:70`), `EventThread.isComplete` (`domain/engine/EventThreads.kt:143`) |
| SETTLED: an event the user marked Not important | W:265-268 | `DioSituations.kt:134` / `LiveLayer.kt:67` (no longer followed) |
| SETTLED: a conversation that settled or lapsed (only ones that were surfaced or carried a reach signal) | W:271-276, W:523-549 | `CommunicationThreads.derive` states (`domain/engine/Threads.kt:131-133`) |
| Internal `state` | W:404-412 (open), W:473-477 (Home-only), W:505-508, W:527-531 | events: `EventFreshness.status` STALE → WAITING (`EventThreads.kt:572-578`), one update → NEW, else ACTIVE, terminal → RESOLVED; conversations: PERSISTENT → ESCALATING (internal only, never on screen), NEW → NEW; dated: today/overdue → ACTIVE, later → WAITING; settled: all Handled or passive → ACKNOWLEDGED, Not important → NO_ACTION_REQUIRED, lapsed → EXPIRED |
| `expiresAt` | W:427, W:495 | `AttentionLifecycle.expiresAt` of the lead (`domain/engine/AttentionLifecycle.kt:61`) |
| `confidence` | W:461 | Stored rows carry no detector probability (`Classification.confidence`, `domain/engine/NotificationClassifier.kt:9`, is not persisted). Value = detector MATCH: 1 when an event stage, an extracted event, a conversation identity or the planner placed it; 0 when none did |
| `stages` + `expectedNext` | W:558-568, W:417, W:494 | the paths of `DioSituations.PATHS` (`DioSituations.kt:106`, equal to `LiveLayer.kt:49-58`); `at` = first time Riyo recorded that stage (null when it was skipped); `expectedNext` = next label on the path only when the current stage is on it and the event is not stale |
| `interpretation` | W:418-422, W:482-488, W:597-612 | one line from type + stage/state ("Your package: out for delivery.", "Card payment: due tomorrow.", conversation's hedged note from `DioSituations.kt:197-201`); null when nothing honest exists. Never an ETA or distance |
| `activityLevel` | W:328 | kept notifications in the last 24 h per area, `sqrt(kept / busiest)` = SpioMap's weight rule (`domain/engine/SpioMap.kt:64`) |
| Area list and order | W:312-318 | `Dashboard.summarizeSpaces` order (`domain/engine/Attention.kt:461`): 9 defaults, Other only with content, then enabled custom areas; plus any area a situation sits in |

## Changes since lastLooked → source

All changes are first computed within retention (`retentionDays`, 1–30), newest first; `changesSince` keeps `at > lastLooked`.
No `lastLooked` (the user never left the landing) = no changes since (nothing to compare with). `DioSituation.changeType`
is that situation's latest change. Only changes that belong to a situation in the world are kept (a superseded one-time
code is not a situation).

| Type | Rule | Source |
|---|---|---|
| NEEDS_YOU | a NEEDS_ME situation's entry moment (W:375-389): start of the due day (OD-1 payment) or the due time (other dated), never before the alert arrived; latest update for threads and events; latest lead for people waiting | `HomeFlow.kt:120-131`, `Obligations.window` (`domain/engine/Obligations.kt:55`). The planner's exact moment is not stored, so this is a lower bound |
| PROGRESSED | DioChanges `NEXT_STAGE` | `domain/engine/dio/changes/DioChanges.kt:84-97` |
| CHANGED | DioChanges `PLAN_CHANGE` (gate changed, delayed, schedule changed, cancelled), `REPLACED` (stored `instanceEnd = SUPERSEDED`), `DUE_DATE`, `AMOUNT` (OD-1, updated in place) | `DioChanges.kt:91`, `:111-116`, `:121-126` |
| SETTLED | a SETTLED situation's end (`updatedAt`); DioChanges `LAST_STAGE` maps here too. A settling replaces a stage move recorded at the same moment (W:302-306) | `DioChanges.kt:92`; `AttentionLifecycle.expiresAt` for lapsed conversations |

A gate change yields CHANGED and, because Home flags it, NEEDS_YOU at the same moment (both kept: they are different facts).

## Coverage → source

- `coverageGaps`: stored Visibility periods (`BlindPeriod`, `domain/engine/Visibility.kt:27`) of 10 min or more
  (`Visibility.level` not RECORD_ONLY, `:70`, Decision 9 ladder) or still open (end = now), clipped to retention (W:622-631).
- Situation and area coverage (W:633-640): open and Riyo not observing now (PAUSED / NO_ACCESS / DISCONNECTED) →
  NOT_OBSERVED; any gap overlapping its span → PARTIAL; observation not provided or UNKNOWN → PARTIAL; else COVERED. Areas
  use the last 24 h. Nothing is ever called quiet: an area with nothing kept still reports its coverage, and is never
  COVERED by default.

## lastLooked

`DioLastLooked` (in memory + DataStore key `dio_last_looked_at` in `data/prefs/SettingsRepository.kt`, beside Home's
`home_last_seen_at`; listed in `data/local/DataInventory.kt` under "Cursors, versions, flags and counters about this
phone"). The landing calls `DioLastLooked.of(c.settings).markLeft(now)` when it is left (ON_STOP or dispose, like
`HomeViewModel.markSeen`) and reads `DioLastLooked.of(c.settings).value`. New operational key: conflict row F1-6.

## Per type: what is supported

| DioSituationType | From | Stages (path) | expectedNext | Status line |
|---|---|---|---|---|
| DELIVERY | EventKind.DELIVERY; EventType.DELIVERY (Home thread) | Order placed → Shipped → In transit → Out for delivery → Delivered | yes, on path | stage label / "No recent update" |
| FOOD_ORDER | EventKind.FOOD | Order confirmed → Preparing → Out for delivery → Arriving → Delivered | yes | stage label |
| RIDE | EventKind.RIDE; EventType.RIDE | Ride booked → Driver assigned → Driver arriving → Trip started → Trip completed | yes | stage label |
| TRAVEL_BOOKING | EventKind.TRAVEL (Booked → Check-in open → Boarding → Departed → Arrived), STAY (Booked → Checked in → Checked out); EventType.TRAVEL_CHANGE | per kind | yes on path; never for Gate changed / Delayed / Schedule changed (off path) | stage label |
| BILL | dated BILL_DUE / CARD_DUE / EMI_DUE / AUTOPAY (ComingUp, OD-1) | none | no | "Due today", "Due tomorrow", "Due {day}", "Overdue" |
| PAYMENT | EventKind.PAYMENT; EventType DEBIT / CREDIT / UPI_REQUEST / PAYMENT_FAILED | none (no linear path in Riyo) | no | stage or Home label |
| REFUND | EventKind.RETURN (Return requested → Return approved → Pickup → Refund processing → Refunded); EventType.REFUND | RETURN path | yes | stage label |
| CONVERSATION | Communication Threads; Home threads, asks, people waiting | none | no | "1 new message" / "{n} new messages" / "Open request" / Home's "Longest {x}" |
| MEETING | EventKind.MEETING; EventType.MEETING_CHANGE | none (Scheduled / Changed / Cancelled are not a path) | no | stage label |
| APPLICATION | EventKind.APPLICATION (Submitted → Under review → Approved) | path | yes | stage label |
| OTHER | EventKind.SERVICE, dated APPOINTMENT, security alerts, codes, statements, work requests, untyped | SERVICE keeps its Riyo path | SERVICE only | Riyo label |
| FLIGHT | **never produced** | — | — | — |

Actions (only what Riyo can do today): open items "Open in {app}", "Open in Riyo", and while the lead is OPEN "Handled",
"Not important" (`AttentionLifecycle.transition`, `AttentionLifecycle.kt:45-50`); settled items "Open in {app}",
"Open in Riyo".

## NOT supported (shown as UNKNOWN, omitted, or left empty)

- **FLIGHT**: Riyo's TRAVEL kind does not tell a flight from a train or bus; flights are TRAVEL_BOOKING.
- **ETAs, distances, times**: "Expected by 4:20 PM", "in 2 hours", "Arriving in 25 mins", "Your package is nearby",
  "Check-in opens in 8 hours": no source. `expectedNext` is a stage name only, never a time.
- **Message content**: flight number, route, seat, terminal, PNR, boarding pass, order id, item name, address, amounts.
- **Replies, typing, presence**: "Awaiting your reply", "waiting on you", "Typing…", "Now" chips on people, per-person unread
  badges (#49, AD-15). People waiting keep Home's count but are titled by name ("Asha" or "{n} people") with Home's own
  "Longest {x}" line.
- **Avatars and media kinds** ("Photo"): not modelled.
- **Cross-app trips** ("Bangalore trip" from flight + hotel + cab): AM-7, no grouping.
- **App-level counters** ("12 active conversations", "8 new emails", "2 new videos", "3 new mentions"): not in this model.
- **Settled dated obligations** (a bill handled or expired): not a SETTLED situation; they stay in History / Archive counts
  (`DioArchive.kt:233-234`).
- **The exact moment something entered needs-you**: not stored; NEEDS_YOU uses the evidence-based lower bound above.
- **Per-app coverage**: Visibility is global; every area has the same coverage.
- **Detector probability**: not stored; confidence is 1/0 (match / no match).

## Determinism and performance

- Ids: `e:<event key>`, `c:<conversation id>`, `d:<lead id>` (DioSituations keys) and `h:<Home flow key>`. Order: NEEDS_ME
  (Home's order), HAPPENING (DioSituations order: Today, Coming up, Ongoing, No recent update; then Home-only objects),
  UNKNOWN and SETTLED (newest first, then id). Same inputs → equal worlds (test `sameInputs_sameIdsAndOrder`; the id set
  does not depend on row order).
- Performance: the model itself makes ONE pass over the rows (W:193-202: id index, area per row, kept-today per area) and
  then works on derived structures with hash maps (O(n)). The read-only engines it reuses make their own passes and are
  not changed: `Dashboard.build` + `HomeUiModel.build` (planner), `DioSituations.of`, `DioChanges.of`,
  `CommunicationThreads.derive` and one `EventThreads.link` (each O(n log n); `link` dominates and several engines call it
  internally). Overall O(n log n) for n stored rows (bounded by retention, default 7 days), once per `DioSource` emission,
  off the main thread (collect with `flowOn(Dispatchers.Default)` as `DioWorldViewModel` does). Sharing one
  `EventThreads.link` result across engines would need engine signature changes; not done (engines are read-only here).
