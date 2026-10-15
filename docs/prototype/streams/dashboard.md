# DIO prototype — dashboard stream (S-DASH)

**PROTOTYPE / PROPOSED** (OWNER-DIO-PROTOTYPE-1015). Branch `dio-proto-dashboard` from `6927916`. Paths under
`app/src/main/java/com/riyo/app/`. Conflicts and new copy: [`../conflicts/dashboard.md`](../conflicts/dashboard.md)
(C-20…C-30).

## What was built

The deep dashboard inside DIO, `dio/explore`, entered deliberately from the landing's "Explore your digital world".
Calm and prose-first: soft rounded `DioSurface`s, a few meaningful numbers, one soft rhythm strip, no charts, no tables,
no scores, no "needs you". The foundation stub body in `ui/dio/explore/DioExploreScreen.kt` is replaced.

| File | What |
|---|---|
| `ui/dio/explore/DioExploreScreen.kt` | the screen + `dioExploreRoutes` (only `dio/explore`; no sub-routes needed) |
| `ui/dio/explore/DioExploreModel.kt` | pure read-model `DioExploreModel.of(source, period, periods)`, prototype copy functions, `DioExploreViewModel` |
| `domain/engine/dio/explore/DioExploreRhythm.kt` | pure rhythm: 24 clock hours / 7 days, tone levels, peak line, spoken description |
| `test/.../ui/dio/explore/DioExploreModelTest.kt` | 6 tests: mapping, empty states, uncapped in-progress, rhythm, gaps, banned words |

## Screen, top to bottom (route `dio/explore`; reach: Dio tab → "Explore your digital world")

1. Storage notices; the shipped coverage notice (`Visibility.headline`) with its action when Riyo is not observing.
2. Today / 7 Days segment (`SpioPeriod`, the landing's).
3. **Your rhythm**: one sentence of Riyo's record, three figures (kept · surfaced · held quietly), the rhythm strip
   (outlined cell = nothing kept; tone = more), a peak line only when one window clearly leads; entry to Your signal.
4. **In progress**: every live event and coming-up item (uncapped; first 5 then "Show all {n}"), each → existing item
   detail `notification/{id}`.
5. **Your areas**: a 2-column tile per area (stable order), "{n} kept · {h} held quietly · {p} in progress" + the
   area's SpaceStats numbers, each → `dio/area/{id}` (areas stream).
6. **Held quietly**: count line (W-06 shipped / W-05 WR candidate), "You marked {n} as not important.", entries to the
   existing Held quietly (`space/FILTERED`) and History screens.
7. **Look closer**: Situations (real in-progress count), Threads, Changes, Archive → `dio/situations|threads|changes|archive`.
8. **What Riyo can see**: OBSERVING line or the shipped headline + action; recovered gaps ≥30 min in the period
   (shipped `Visibility.noticeText`, up to 3) + entry to the Centre's gap log; retention scope line.
9. **More in Dio**: Worth it, Life ledger. (Held quietly, Your signal and History are reachable above.)

## Data mapping (source → UI)

| UI | Source | Code |
|---|---|---|
| one read of notifications, areas, rules, settings, reminders | `dioSourceFlow(c)` (foundation) | `DioExploreModel.kt:198-202` |
| unobserved intervals (content-free) | `c.visibility.observePeriods(now − 8 d)` (the Centre's source) | `DioExploreModel.kt:199` |
| kept / surfaced / held quietly / not important | `NotificationSignal.of(all, now − period, now)` (= Your signal) | `DioExploreModel.kt:86` |
| areas, stable order, kept per area | `Dashboard.summarizeSpaces` → `SpaceLenses.build` → `SpioMap.nodes` (= landing) | `DioExploreModel.kt:88-91` |
| held quietly per area | `!needsAttention && level.isFiltered` (the Signal / rev 2.6 rule) grouped by `spaceOf` | `DioExploreModel.kt:95` |
| area numbers line | `SpaceLens.summary.stats` (count > 0, first 2); the lens headline is NOT used (W-16/W-17) | `DioExploreModel.kt:96-100` |
| in progress (uncapped) | `LiveEvents.of(all, now, max = Int.MAX_VALUE)` + `inputs.comingUp(…, max = Int.MAX_VALUE)` (Home's snoozes/bill links); area via the lead notification | `DioExploreModel.kt:117-130` |
| rhythm strip | posting times of the period's kept notifications | `DioExploreModel.kt:103-104`, `DioExploreRhythm.kt` |
| gaps in the period | Centre's rule: recovered, `GapLevel.NOTICE_AND_NOTIFY` (≥30 min), touching the period | `DioExploreModel.kt:132-134` |
| coverage | `rememberDioCoverage` (foundation; `Visibility.state`) | `DioExploreScreen.kt` top |
| retention | `RiyoSettings.retentionDays` | `DioExploreModel.kt` `retentionLine` |

Counts agree by construction: area kept sums to the signal's kept, area held sums to held quietly, area in-progress
sums to the list (tested).

## Empty and partial states

- No notifications in the period: "Riyo kept no notifications {span}."; when not observing, the same sentence adds
  "Riyo can't fully see your notifications right now, so this may be incomplete." Area tiles: "No notifications kept
  {span}." Strip: all cells outlined; spoken "No notifications kept in the last 24 hours." No peak claim under 4 items.
- Nothing in progress: the landing's strings ("No live updates in Riyo right now." only while OBSERVING, else
  "Live updates appear here while Riyo can see your notifications.").
- Held: "Riyo held nothing quietly {span}." (W-05 candidate).
- No gaps: "Riyo recorded no gaps of 30 minutes or more {span}." (a statement about the record, not about the world).
- Loading: "Opening your digital world…".

## Known gaps

- "Today" for counts is the last 24 hours (existing convention); the hourly strip shows the last 24 clock hours, so an
  item posted in the first part of the oldest hour of the window is in the count but not in the strip. Spoken
  description uses the strip's own numbers.
- Threads / Changes / Archive tiles show only an entry line (the concepts stream owns their logic; a count here would
  duplicate or diverge from it).
- Gaps shown are the Centre's ≥30 min recovered ones; 10–30 min intervals (Home's inline notice) are not listed.
- The ongoing coverage loss is shown by the coverage headline, not as a gap line.
- No emulator pass (Master's stage); visuals reviewed only by code against DioTheme/DioSurfaces.
