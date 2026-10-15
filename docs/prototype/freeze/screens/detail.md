# DIO freeze wave 2: situation detail (`dio-w-detail`) — PROTOTYPE

Route `dio/w/situation/{id}` (`DioSituationDetailRoutes.ROUTE`; build links with `DioSituationDetailRoutes.situation(id)`,
id = `DioSituation.id` URL-encoded). Registered by the `dioFreezeSituationDetailRoutes` hook. Code:
`app/src/main/java/com/riyo/app/ui/dio/freeze/screens/detail/` (Routes, `SituationDetailModel.kt` pure,
`SituationDetailViewModel.kt`, `SituationDetailScreen.kt`). Tests: `app/src/test/.../ui/dio/freeze/screens/detail/SituationDetailModelTest.kt`.
Conflicts: [`../../conflicts/freeze-detail.md`](../../conflicts/freeze-detail.md).

## One generic story (no per-app code)

1. Cinematic header: `SituationScene(type)` full width, washed with the area hue (`colors.area(areaId)`), a text scrim;
   top bar = 48 dp back button + Prototype marker; status pill = grammar in words (`DioGrammarStyle.title/tone`; dot + words).
2. Title (headline) + statusLine (tagline) + "Next: {stage}" only when `expectedNext` is a stage name and the situation is
   open and recognised (never a time; time-like values dropped).
3. `SituationLifecycle` (horizontal) when each stage has ≥ 72 dp × font scale; a private vertical path on narrow widths or
   font scale ≥ 1.3 (`SituationDetailLayout`). Nothing when the type has no stages.
4. ONE interpretation line in a strong `GlassSurface` when `DioSituation.interpretation` is non-null (not for UNKNOWN).
5. Callout for CHANGED / PROGRESSED / SETTLED (NEEDS_YOU is the pill): ChangeCard vocabulary (shape + label + line), time
   only when the change is in `changesSince`.
6. Details: Source (`SourceBadge` per source, icon when the lead's package is known), Started, Updated, Evidence ("Based on N
   notifications"), Coverage (honest words for PARTIAL / NOT_OBSERVED, coverage tone), Confidence ("Recognised" / "Riyo isn't sure what this is").
7. Actions: only `DioSituation.actions` that resolve to a real lead (below). UNKNOWN: `UnknownCard` at the top (Open source /
   Was this useful? → acknowledgement only, nothing stored). Not found / expired / malformed id: honest card + Back.

## Data

`SituationDetailViewModel(c, id)` via `dioViewModelFactory`: `combine(dioSourceFlow(c), DioLastLooked.of(c.settings).value,
c.visibility.observePeriods(now − 31 d), visibility)` → `DioWorldModel.of(s, s.now, s.zone, lastLooked, DioObservation(vis, periods))`
→ `SituationDetailMapper.state(id, world, s, s.paused)`, `flowOn(Dispatchers.Default)`. `visibility` is set by the screen from
`rememberDioCoverage` (null until then → the model says PARTIAL, never COVERED).

Lead (`SituationLeadResolver`, the same notification DioWorldModel computes the actions on): `e:` event thread latest;
`c:` conversation latest + thread id; `d:` the dated lead; `h:` Home's object lead (`DioWorldModel.leadOf`), thread target as
HomeScreen.kt:285-288; Home's "people waiting" with several people = ambiguous (no lead-bound action).

Actions → existing paths: "Open in {app}" → `ActiveNotificationCache.open(key, package)` (item detail's button; omitted for
a demo row); "Open in Riyo" → `nav.thread(tid)` or `nav.notification(id)`; "Handled" → `repository.markHandled(lead)` then
back; "Not important" → `repository.markNotImportant(lead)` (stays, like the item detail). Handled/Not important only while
the lead is OPEN. Anything else is listed in `SituationDetailScreenModel.omitted` with a reason (none is produced today).

"Hide names": a conversation's title is re-derived as its app name when `prefs.hideNames` is on (the model's identity
already respects the global flag; this re-applies it at the screen).

## Known gaps / requests

- REQUEST (components): `SituationLifecycle` vertical orientation (a private vertical wrapper is used here); make
  `ChangeSign` public (a private copy of its shapes is used for the callout).
- Nothing on this branch links to `dio/w/situation/{id}` yet; the world / record / apps streams link by the route string.
- Handled/Not important act on the lead notification only (item detail semantics), not on every member of an event thread.
- The change time is only known for changes since lastLooked (`DioWorld` exposes no full change list).

## Resolved in the wave 3 integration (dio-freeze)

The integration commit applied the stream REQUESTS: `DioSituation.sourcePackages` (parallel to `sources`; packages for
icons and opening apps, labels for text, `packageOf` / `packageFor`), `DioAppProvenance.Item.packageName` / `pkg`,
`DioWorld.changes` (every retained change; `changesSince` is its `at > lastLooked` filter), the public
`DioWorldModel.windowCoverage` / `gapsIn` / `coverageGaps`, `WhileAwayCard(compact, headline)`, a `footer` slot on
`SituationCard` and the three grammar sections, `UnknownCard(onOpen)`, public `DioPrimaryButton` / `DioIconButton`,
`SituationLifecycle(orientation = VERTICAL)`, public `ChangeSign`, `AppProvenanceRow(line)`. The private wrappers here
were replaced by those components; the Dio tab shows `DioWorldHome` on devices/emulator (Robolectric keeps the previous
landing for RiyoUiTest). Tests: `domain/dio/world/DioWorldModelIntegrationTest.kt`.
