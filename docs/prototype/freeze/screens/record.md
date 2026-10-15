# DIO freeze wave 2 — RECORD stream: Changes, Archive, Search (PROTOTYPE)

Branch `dio-w-record` from `dio-freeze` @ `68084e2`. Owner decisions OWNER-DIO-DESIGN-FREEZE-1015 / OWNER-DIO-FINAL-IMPL-1015.
Package `app/src/main/java/com/riyo/app/ui/dio/freeze/screens/record/`; tests
`app/src/test/java/com/riyo/app/ui/dio/freeze/screens/record/DioRecordLogicTest.kt`. Conflicts:
[`../../conflicts/freeze-record.md`](../../conflicts/freeze-record.md) (FR-1…).

## Screens and routes

| Route | Screen (file) | Mockup | Reached from |
|---|---|---|---|
| `dio/w/changes` | `DioRecordChangesScreen` (DioRecordChangesScreen.kt) | 6 Changes (P0) | world stream: While You Were Away "See all", landing |
| `dio/w/archive` | `DioRecordArchiveScreen` (DioRecordArchiveScreen.kt) | 9 Archive (P1) | world / area streams |
| `dio/w/search` | `DioRecordSearchScreen` (DioRecordSearchScreen.kt) | 10 Search (P1) | world stream (search icon) |

Outgoing links (exact shared strings, `DioRecordRoutes`): `dio/w/situation/{id}` (id URL-encoded) from every change,
archive row and result; `dio/w/area/{areaId}` from an Area intent in Search; `Routes.CENTRE` ("Review coverage": the
Centre's gap log); `Routes.ACCESS` / `Routes.PRIVACY` when Riyo isn't observing. Back = `nav.back()` (48 dp, labelled).
All three are registered in `dioFreezeRecordRoutes` (the hook DioNavGraph already calls).

## Data (one ViewModel per screen, `DioRecordData.kt`)

`dioRecordWorldFlow`: `dioSourceFlow(c)` + `DioLastLooked.of(c.settings).value` + `c.visibility.observePeriods(now − 31 d)`
(`catch` → null = "couldn't read", never "no gap") + the visibility state the screen pushes in from `rememberDioCoverage`
→ `DioWorldModel.of(source, now, zone, lastLooked = RETAINED (0), DioObservation(state, periods))` with
`flowOn(Dispatchers.Default)`, `stateIn(WhileSubscribed(5 s))`. Writes nothing (only the landing writes lastLooked).

**Period view derivation (asked in the brief).** The model only exposes `changesSince`, computed as
`changes.filter { it.at > lastLooked }` over every change within retention (DioWorldModel.kt:310); lastLooked is read
nowhere else. So the screen asks the model ONCE with lastLooked = 0 (every retained change) and filters:
"since you last looked" = `at > realLastLooked`, Today = `at > now − 24 h` (Dio's existing Today window), 7 days =
`at > now − 7 d`. `DioRecordLogicTest.oneModelRunEqualsTheModelAskedWithEachLastLookedOrPeriodStart` asserts this equals
calling `DioWorldModel.of` with lastLooked = that start, for six starts and every scope. One model run instead of two.

## Mapping (pure, `DioRecordLogic.kt`)

- **Changes**: scope chips Since you last looked (only when lastLooked exists; otherwise a line says so and the default
  is Today) / Today / 7 days; type chips All / Needs me / Moved forward / Changed / Settled with counts (labels = the
  ChangeCard vocabulary `DioChangeStyle`; Needs me = `DioChangeType.NEEDS_YOU`). Window `from < at ≤ now`, newest first
  (at, situationId, type). Day groups: Today, Yesterday, Earlier this week (last 7 local days), Earlier. Each
  `ChangeCard` → `dio/w/situation/{situationId}`. 7 days with retention < 7 says it covers only what Riyo keeps.
- **Archive**: the model's SETTLED situations with `updatedAt ∈ [now − retention (1..30) d, now]` (bound re-applied),
  newest first. All = This week (last 7 local days) / Earlier this month / {Month}; Apps = by first source (app label),
  groups ordered by most recent item; Areas = by area (label from `DioWorld.areas`); Dates = by local day ("Today",
  "Yesterday", "Mon 28 Sep"). Rows = `ArchiveItem`. Retention line: "Riyo keeps notifications for {n} days, then deletes
  them automatically." (existing wording: DioArchive.retentionLine / SignalUi.kt:154 / PrivacyCenterScreen.kt:66) + new
  "What settled before that is no longer here." No ledger, no new storage.
- **Search**: `SearchSurface` whose intent rows = two fixed phrases ("Show me what needs my attention" → grammar
  NEEDS_ME; "My upcoming travel" → HAPPENING ∩ {TRAVEL_BOOKING, RIDE, FLIGHT}) + `DioSearchIntents.suggest`. Tapping a
  phrase / Section / Kind / App intent narrows the list ("Showing: …" + Clear) and clears the query; Area →
  `dio/w/area/{id}`; Situation → `dio/w/situation/{id}`. Chips: All; Conversations = CONVERSATION; Orders = DELIVERY,
  FOOD_ORDER; Payments = BILL, PAYMENT, REFUND; Travel = FLIGHT, TRAVEL_BOOKING, RIDE (MEETING, APPLICATION, OTHER under
  All only). Matching: every query word is a prefix of a word of title + statusLine + sources + app labels — nothing else
  (never message text, interpretation or actions). Results are `SituationCard`s grouped Needs me (Prototype marker) /
  Happening / Not sure yet / Settled, newest first. The query lives in ViewModel memory only: nothing stored, no Recent
  searches (FR-6 / FU-6).

## Empty, UNKNOWN and coverage

- Window coverage (`DioWindowCoverage`, mirrors the model's private Cov rule): NOT_OBSERVED when paused / no access /
  disconnected; PARTIAL when gaps couldn't be read, a gap (≥ 10 min, as the model filters) overlaps the window, or the
  state is unknown; COVERED otherwise (never by default).
- Changes empty: COVERED → "Nothing changed since you last looked." / "… in the last 24 hours." / "… in the last 7 days.";
  PARTIAL → "Riyo found no change {span}, but it couldn't observe all of this time, so something may have changed without
  Riyo seeing it."; NOT_OBSERVED → Riyo's existing Visibility headline + "Riyo can't tell what changed while it isn't
  observing."; filtered → "No change of this kind {span}." Non-empty but not covered → "Riyo couldn't observe all of this
  time, so this list may be incomplete."
- Every gap in the window → `CoverageBanner` (3 most recent, then "Riyo also couldn't observe {n} other time(s)…");
  not observing → Riyo's Visibility headline/body + the existing fix action.
- Archive empty: COVERED → "Nothing has settled within what Riyo keeps."; otherwise says what Riyo couldn't see.
- Search: UNKNOWN situations appear only under "Not sure yet" (neutral tone), never in the Needs me list or its count.

## Accessibility / performance

Lazy lists everywhere; no animation of our own; ≥ 48 dp targets (components + back); headings on titles and group
headers; polite live regions on empty lines; meaning never by colour alone (component signs and labels). Night/Dawn via
`DioFreezeTheme` (no hard-coded colours). One model run per data emission; view derivations are `remember`ed pure filters.

## Known gaps

No screenshot pass (no emulator in this stream). FLIGHT is never produced by the model (F1-11), so the Travel chip shows
trips and rides. Sources are app names from stored rows; `rememberAppLabel` resolves labels where they are packages.

## Resolved in the wave 3 integration (dio-freeze)

The integration commit applied the stream REQUESTS: `DioSituation.sourcePackages` (parallel to `sources`; packages for
icons and opening apps, labels for text, `packageOf` / `packageFor`), `DioAppProvenance.Item.packageName` / `pkg`,
`DioWorld.changes` (every retained change; `changesSince` is its `at > lastLooked` filter), the public
`DioWorldModel.windowCoverage` / `gapsIn` / `coverageGaps`, `WhileAwayCard(compact, headline)`, a `footer` slot on
`SituationCard` and the three grammar sections, `UnknownCard(onOpen)`, public `DioPrimaryButton` / `DioIconButton`,
`SituationLifecycle(orientation = VERTICAL)`, public `ChangeSign`, `AppProvenanceRow(line)`. The private wrappers here
were replaced by those components; the Dio tab shows `DioWorldHome` on devices/emulator (Robolectric keeps the previous
landing for RiyoUiTest). Tests: `domain/dio/world/DioWorldModelIntegrationTest.kt`.
