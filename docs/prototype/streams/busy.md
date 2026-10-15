# Stream: busiest apps (BUSY) — PROTOTYPE

Branch `dio-proto-busy` (from `dio-prototype` integration @ `a91ca18`). Owner request OWNER-DIO-REDESIGN-1015: a DIO
thread for "high usage" apps, where high usage = **notification volume** (never screen time; A9). No foundation file,
shared file, existing screen, engine, schema, permission or test was edited. Conflict rows: [`../conflicts/busy.md`](../conflicts/busy.md).

## What was built

| Piece | File |
|---|---|
| Read-model `DioBusyApp` + `DioBusyApps.of(source, period, now, zone, max = 10)` (pure; the interface the concept designers code against) and `DioBusyWords` (copy) | `app/src/main/java/com/riyo/app/domain/engine/dio/busy/DioBusyApps.kt` |
| Default screen `DioBusyScreen`, `DioBusyViewModel` (one `dioSourceFlow` collection), `NavGraphBuilder.dioBusyRoutes(nav)` registering `dio/busy` | `app/src/main/java/com/riyo/app/ui/dio/busy/DioBusyScreen.kt` |
| Tests | `app/src/test/java/com/riyo/app/domain/dio/busy/DioBusyAppsTest.kt` |

Reaching it: **not reachable yet**. `DioNavGraph.kt` is foundation-frozen, so `dioBusyRoutes(nav)` is defined but not
called. Foundation REQUEST: add `dioBusyRoutes(nav)` (+ `import com.riyo.app.ui.dio.busy.dioBusyRoutes`) inside
`dioPrototypeGraph`, and an entry from the landing/Explore to `DioBusyRoutes.BUSY` ("dio/busy"), owned by whoever
Master routes it to.

## Data mapping (source → UI)

| Field | Source |
|---|---|
| kept | stored notifications with `now - postedAt in 0..DAY*period.days` (same window as `DioSource.within`, Explore, the landing), grouped by `packageName` |
| heldQuietly | `!needsAttention && level.isFiltered` (Explore / Your signal rule) |
| inProgress | `LiveEvents.of(all, now, Int.MAX)` + `inputs.comingUp(all, now, zone, Int.MAX)` (Explore's uncapped in-progress list), counted by their `packageName` |
| label | `PrivacyPresentationPolicy.row(latest).appName` (app name only, never a person) |
| areaId | the area (`DioSource.spaceOf`) holding most of the app's kept items; tie → the one with the newest item |
| topKinds | per item: `EventThreads.link` kind label → `PrivacyPresentationPolicy.kind` (if not "Notification") → `category.label`; top 3 by count, ties by label |
| peakLabel | local hour → part of day (night 22–04, morning 05–11, afternoon 12–16, evening 17–21); named only with ≥ 4 items, ≥ half and strictly ahead |
| share / sinceFirst | kept / total kept in period (all apps, before `max`) / earliest kept `postedAt` |
| "Don't collect" | `IngestPolicy.excludedPackages(rules)` filtered out (nothing is stored for them anyway) |

## Empty states

No kept notifications: `DioEmptyState("Riyo kept no notifications {span}." | "Riyo can't fully see your notifications
right now, so this may be incomplete.", "Apps that send you notifications appear here, …")`; the coverage notice
(areas stream's `dioAreaCoverage`) shows above whenever Riyo is not observing.

## Known gaps

- An app whose notifications fall in several areas opens its item view in its main area only (the areas stream's app
  item view is per area).
- The screen reuses areas-stream internals (`DioAreaRowView`, `DioPeriodSwitch`, `dioAreaCoverage`, `DioAreaTextLines`,
  `DioAreaLoading`); a change there changes this screen.
- No emulator capture (Master's pass).
